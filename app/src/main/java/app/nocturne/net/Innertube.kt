package app.nocturne.net

import app.nocturne.data.AccountList
import app.nocturne.data.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/** A failure the screens can explain in the user's language. */
class Issue(val kind: Kind, cause: Throwable? = null, val code: Int = 0) : IOException(kind.name, cause) {
    enum class Kind { Search, Browse, Write, SignedOut, NoAccountLists, Offline, Stream }
}

data class Link(val title: String, val subtitle: String, val cover: String?, val id: String, val params: String?)

sealed interface Item {
    data class Song(val track: Track) : Item
    data class Page(val link: Link) : Item
}

data class Section(val title: String, val items: List<Item>) {
    val tracks: List<Track> get() = items.mapNotNull { (it as? Item.Song)?.track }
    val links: List<Link> get() = items.mapNotNull { (it as? Item.Page)?.link }
}

data class BrowsePage(
    val title: String?,
    val subtitle: String?,
    val cover: String?,
    val sections: List<Section>,
    /** Index of the section that is the playlist's or album's own track list. */
    val trackShelf: Int?,
) {
    val tracks: List<Track> get() = trackShelf?.let { sections[it].tracks } ?: sections.flatMap { it.tracks }
}

data class Credentials(val cookie: String, val sapisid: String)

/**
 * One of the YouTube Music libraries a single Google sign-in can open: the person's own channel, a
 * brand account that hangs off the same e-mail address, or another Google account signed in beside it.
 */
data class Identity(
    val name: String,
    val note: String,
    val photo: String?,
    /** The brand account's page id; null for the Google account's own channel. */
    val page: String?,
    /** Which of the signed-in Google accounts this belongs to, counted from 0. */
    val user: Int,
    val selected: Boolean,
    /** The channel's @name, when it has one. */
    val handle: String = "",
    /** Name and address of the Google account this hangs off, as its own account page heads the list. */
    val owner: String = "",
    val email: String = "",
) {
    val key: String get() = "$user:${page ?: ""}"
}

enum class SearchKind { Songs, Playlists, Artists, Albums }

/** How a playlist leaves the account: deleted for good, or only taken out of the library. */
enum class Removal { Delete, Unsave }

/**
 * Keyless YouTube Music data (search, explore, charts, playlists, albums, artists), read from the
 * endpoint music.youtube.com itself uses. Parsing is deliberately loose: it looks for the few
 * renderers it understands wherever they sit, so layout changes in the response rarely break it.
 */
class Innertube(
    private val http: OkHttpClient = defaultClient(),
) {
    @Volatile var credentials: Credentials? = null
    /** The brand account requests are made as, or null for the Google account's own channel. */
    @Volatile var page: String? = null
    @Volatile var authUser: Int = 0
    @Volatile var language: String = "en"
    @Volatile var country: String = "US"

    // region Requests

    suspend fun call(body: JsonObject, path: String = "browse", query: String = "", asOwner: Boolean = false): JsonElement =
        withContext(Dispatchers.IO) {
            val brand = page?.takeIf { credentials != null && !asOwner }
            val payload = buildJsonObject {
                body.forEach { (k, v) -> put(k, v) }
                putJsonObject("context") {
                    putJsonObject("client") {
                        put("clientName", "WEB_REMIX")
                        put("clientVersion", "1.20250101.01.00")
                        put("hl", language)
                        put("gl", country)
                    }
                    if (brand != null) putJsonObject("user") { put("onBehalfOfUser", brand) }
                }
            }
            val request = Request.Builder()
                .url("https://music.youtube.com/youtubei/v1/$path?prettyPrint=false$query")
                .post(payload.toString().toRequestBody(JSON))
                .header("User-Agent", USER_AGENT)
                .header("Origin", "https://music.youtube.com")
                .header("Referer", "https://music.youtube.com/")
                .apply {
                    credentials?.let { c ->
                        // Signed in: private playlists and the user's library become readable.
                        header("Cookie", c.cookie)
                        header("Authorization", authorization(c.sapisid, System.currentTimeMillis() / 1000))
                        header("X-Goog-AuthUser", authUser.toString())
                        if (brand != null) header("X-Goog-PageId", brand)
                    }
                }
                .build()
            val kind = when (path) {
                "search" -> Issue.Kind.Search
                "browse", "next", "account/accounts_list" -> Issue.Kind.Browse
                else -> Issue.Kind.Write
            }
            try {
                // A dismissed feed must release its pending radio requests immediately.
                if (path == "next") return@withContext kotlinx.coroutines.suspendCancellableCoroutine<JsonElement> { result ->
                    val pending = http.newCall(request)
                    result.invokeOnCancellation { pending.cancel() }
                    pending.enqueue(object : okhttp3.Callback {
                        override fun onFailure(call: okhttp3.Call, e: IOException) {
                            result.resumeWith(Result.failure(e))
                        }
                        override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                            result.resumeWith(runCatching {
                                response.use {
                                    if (it.code != 200) throw Issue(kind, code = it.code)
                                    parser.parseToJsonElement(it.body?.string() ?: throw Issue(kind))
                                }
                            })
                        }
                    })
                }
                http.newCall(request).execute().use { response ->
                    if (response.code != 200) throw Issue(kind, code = response.code)
                    parser.parseToJsonElement(response.body?.string() ?: throw Issue(kind))
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Issue) {
                throw e
            } catch (e: IOException) {
                throw Issue(Issue.Kind.Offline, e)
            } catch (e: Exception) {
                throw Issue(kind, e)
            }
        }

    // endregion
    // region Pages

    suspend fun load(id: String, params: String? = null): BrowsePage {
        var json = call(buildJsonObject {
            put("browseId", id)
            if (params != null) put("params", params)
        })
        val header = HEADERS.firstNotNullOfOrNull { first(it, json) as? JsonObject }
        val artist = text(header?.get("straplineTextOne"))
        var sections = sections(json, artist)
        var trackShelf: Int? = null
        val collection = id.startsWith("MPRE") || id.startsWith("VL")
        if (collection) {
            val shelf = first("musicPlaylistShelfRenderer", json) ?: first("musicShelfRenderer", json)
            if (shelf != null) {
                // Related shelves stay on screen, but only the actual track list is the playlist.
                json = JsonObject(mapOf("musicShelfRenderer" to shelf))
                val primary = sections(json, artist).firstOrNull()
                if (primary != null) trackShelf = sections.indexOfFirst { it.items == primary.items }.takeIf { it >= 0 }
            }
        }
        if (trackShelf != null) {
            val seen = HashSet<String>()
            while (seen.size < 60) {
                val token = continuation(json) ?: break
                if (!seen.add(token.first)) break
                coroutineContext.ensureActive()
                json = if (token.second) call(buildJsonObject { put("continuation", token.first) })
                else call(JsonObject(emptyMap()), query = "&ctoken=${token.first}&continuation=${token.first}&type=next")
                val more = items(json, artist)
                if (more.isEmpty()) break
                sections = sections.toMutableList().also { it[trackShelf] = it[trackShelf].copy(items = it[trackShelf].items + more) }
            }
        }
        val subtitle = listOfNotNull(artist, text(header?.get("subtitle")), text(header?.get("secondSubtitle")))
            .filter { it.isNotBlank() }.joinToString(" • ").ifEmpty { null }
        return BrowsePage(
            title = text(header?.get("title")),
            subtitle = subtitle,
            cover = cover(header?.get("thumbnail") ?: header?.get("foregroundThumbnail")),
            sections = sections,
            trackShelf = trackShelf,
        )
    }

    /** A continuation token and whether it is the newer command style. */
    private fun continuation(json: JsonElement): Pair<String, Boolean>? {
        string((first("continuationCommand", json) as? JsonObject)?.get("token"))?.let { return it to true }
        string((first("nextContinuationData", json) as? JsonObject)?.get("continuation"))?.let { return it to false }
        return null
    }

    // endregion
    // region Search

    suspend fun search(term: String, kind: SearchKind): Section = when (kind) {
        SearchKind.Songs -> Section("", searchSongs(term).map { Item.Song(it) })
        else -> Section("", searchCollections(term, kind).map { Item.Page(it) })
    }

    suspend fun searchSongs(term: String): List<Track> = coroutineScope {
        // Catalogue songs carry the cleanest titles and artwork, but YouTube Music only returns
        // them to some sessions; music videos are the keyless fallback, then plain YouTube.
        val songs = async { runCatching { musicSearch(term, SONGS) } }
        val videos = async { runCatching { musicSearch(term, VIDEOS) } }
        val found = (songs.await().getOrDefault(emptyList()) + videos.await().getOrDefault(emptyList())).distinctBy { it.id }
        if (found.isNotEmpty()) return@coroutineScope found
        val plain = runCatching { youtubeSearch(term) }
        plain.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return@coroutineScope it }
        val error = songs.await().exceptionOrNull() ?: videos.await().exceptionOrNull() ?: plain.exceptionOrNull()
        if (error != null) throw error
        emptyList()
    }

    private suspend fun musicSearch(term: String, params: String): List<Track> {
        val json = call(buildJsonObject { put("query", term); put("params", params) }, path = "search")
        return sections(json, null).flatMap { it.tracks }.distinctBy { it.id }
    }

    suspend fun searchCollections(term: String, kind: SearchKind): List<Link> {
        val (params, prefix) = when (kind) {
            SearchKind.Albums -> "EgWKAQIYAWoMEA4QChADEAQQCRAF" to "MPRE"
            SearchKind.Playlists -> "EgWKAQIoAWoMEA4QChADEAQQCRAF" to "VL"
            SearchKind.Artists -> "EgWKAQIgAWoMEA4QChADEAQQCRAF" to "UC"
            SearchKind.Songs -> return emptyList()
        }
        val json = call(buildJsonObject { put("query", term); put("params", params) }, path = "search")
        return sections(json, null).flatMap { it.links }.filter { it.id.startsWith(prefix) }.distinctBy { it.id }
    }

    /** The keyless search endpoint youtube.com itself uses; "EgIQAQ==" limits results to videos. */
    suspend fun youtubeSearch(term: String, preview: Boolean = false): List<Track> = withContext(Dispatchers.IO) {
        val payload = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", "WEB")
                    put("clientVersion", "2.20250101.00.00")
                    put("hl", language)
                    put("gl", country)
                }
            }
            put("query", term)
            if (!preview) put("params", "EgIQAQ==")
        }
        val request = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/search?prettyPrint=false")
            .post(payload.toString().toRequestBody(JSON))
            .header("User-Agent", USER_AGENT)
            .build()
        val requestCall = http.newCall(request)
        if (preview) requestCall.timeout().timeout(4, TimeUnit.SECONDS)
        kotlinx.coroutines.suspendCancellableCoroutine { waiting ->
            waiting.invokeOnCancellation { requestCall.cancel() }
            requestCall.enqueue(object : okhttp3.Callback {
                override fun onFailure(call: okhttp3.Call, e: IOException) {
                    waiting.resumeWith(Result.failure(Issue(Issue.Kind.Offline, e)))
                }
                override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                    waiting.resumeWith(runCatching {
                        response.use {
                            if (it.code != 200) throw Issue(Issue.Kind.Search)
                            youtubeTracks(parser.parseToJsonElement(it.body?.string() ?: throw Issue(Issue.Kind.Search)), preview)
                        }
                    }.recoverCatching { throw if (it is Issue) it else Issue(Issue.Kind.Search, it) })
                }
            })
        }
    }

    // endregion
    // region Recommendations

    /** The radio YouTube Music would play after this song. */
    suspend fun related(videoId: String): List<Track> {
        val json = call(
            buildJsonObject {
                put("videoId", videoId)
                put("playlistId", "RDAMVM$videoId")
                put("isAudioOnly", true)
            },
            path = "next",
        )
        val rows = ((first("playlistPanelRenderer", json) as? JsonObject)?.get("contents") as? JsonArray) ?: return emptyList()
        val seen = hashSetOf(videoId)
        return rows.mapNotNull { row ->
            val entry = (row as? JsonObject)?.get("playlistPanelVideoRenderer") as? JsonObject ?: return@mapNotNull null
            val id = valid(string(entry["videoId"]), video = true) ?: return@mapNotNull null
            if (!seen.add(id)) return@mapNotNull null
            val title = text(entry["title"]) ?: return@mapNotNull null
            track(id, title, text(entry["shortBylineText"]) ?: "", null, text(entry["lengthText"]), cover = cover(entry["thumbnail"]))
        }
    }

    // endregion
    // region Account

    /** Recent shelves only. Keep this separate from the local diary and its play counts. */
    suspend fun musicHistory(): List<Track> = historySnapshot().first

    suspend fun historySnapshot(): Pair<List<Track>, List<Link>> {
        if (credentials == null) throw Issue(Issue.Kind.SignedOut)
        val reply = call(buildJsonObject { put("browseId", "FEmusic_history") })
        val lists = recentPlaylists(reply, true)
        val tracks = try { historyRows(reply) } catch (e: Issue) {
            if (lists.isEmpty()) throw e else emptyList()
        }
        return tracks to lists
    }

    suspend fun recentShelves(): List<Link> {
        val owner = credentials ?: return emptyList()
        val channel = page
        val user = authUser
        val results = mutableListOf<Link>()
        for (id in listOf("FEmusic_home", "FEmusic_library_landing")) {
            coroutineContext.ensureActive()
            if (credentials !== owner || channel != page || user != authUser) return emptyList()
            try {
                val data = call(buildJsonObject { put("browseId", id) })
                results += recentPlaylists(data, false)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
              catch (_: Exception) { continue }
            if (results.isNotEmpty()) break
        }
        return results
    }

    // Walk the history shelves when history or the all-time recap is opened. No write-back.
    suspend fun extendedHistory(): List<Track> {
        val identity = credentials ?: return emptyList()
        val channel = page
        val user = authUser
        var reply = call(buildJsonObject { put("browseId", "FEmusic_history") })
        val tracks = historyRows(reply).associateByTo(linkedMapOf()) { it.id }
        val seen = mutableSetOf<String>()
        while (seen.size < 30 && credentials === identity && page == channel && authUser == user) {
            coroutineContext.ensureActive()
            val (token, command) = continuation(reply) ?: break
            if (!seen.add(token)) break
            try {
                reply = if (command) call(buildJsonObject { put("continuation", token) })
                    else call(JsonObject(emptyMap()), query = "&ctoken=$token&continuation=$token&type=next")
                val next = historyRows(reply)
                if (next.isEmpty()) break
                next.forEach { tracks.putIfAbsent(it.id, it) }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
              catch (_: Exception) { break }
        }
        return tracks.values.toList()
    }

    /** Report a real play only when enabled. Bind both requests to the same selected channel. */
    suspend fun reportPlay(id: String, enabled: () -> Boolean) {
        val c = credentials ?: return
        val channel = page
        val user = authUser
        fun current() = enabled() && credentials === c && page == channel && user == authUser
        if (!current() || valid(id, true) == null) return
        val player = call(buildJsonObject { put("videoId", id) }, path = "player")
        val tracking = first("videostatsPlaybackUrl", (player as? JsonObject)?.get("playbackTracking")) as? JsonObject
        val base = trackingUrl(string(tracking?.get("baseUrl"))) ?: throw Issue(Issue.Kind.Write)
        val url = base.newBuilder().setQueryParameter("ver", "2").setQueryParameter("c", "WEB_REMIX")
            .setQueryParameter("cpn", java.util.UUID.randomUUID().toString().replace("-", "").take(16)).build()
        withContext(Dispatchers.IO) {
            coroutineContext.ensureActive()
            if (!current()) return@withContext
            val request = Request.Builder().url(url)
                .header("User-Agent", USER_AGENT).header("Origin", "https://music.youtube.com")
                .header("Referer", "https://music.youtube.com/")
                .header("Cookie", c.cookie).header("Authorization", authorization(c.sapisid, System.currentTimeMillis() / 1000))
                .header("X-Goog-AuthUser", user.toString())
                .apply { if (channel != null) header("X-Goog-PageId", channel) }.build()
            http.newBuilder().followRedirects(false).retryOnConnectionFailure(false).build()
                .newCall(request).execute().use { if (it.code != 204) throw Issue(Issue.Kind.Write) }
        }
    }

    // Writes to the signed-in account. These change the user's real YouTube Music library.
    private suspend fun write(path: String, body: JsonObject): JsonObject? {
        if (credentials == null) throw Issue(Issue.Kind.SignedOut)
        val json = call(body, path) as? JsonObject
        val status = string(json?.get("status"))
        if (status != null && status != "STATUS_SUCCEEDED") throw Issue(Issue.Kind.Write)
        return json
    }

    suspend fun like(video: String, on: Boolean) = write(
        if (on) "like/like" else "like/removelike",
        buildJsonObject { putJsonObject("target") { put("videoId", video) } },
    )

    /** Browse ids are "VL" + playlist id. */
    private suspend fun edit(list: String, action: JsonObject) = write(
        "browse/edit_playlist",
        buildJsonObject {
            put("playlistId", list.removePrefix("VL"))
            put("actions", buildJsonArray { add(action) })
        },
    )

    suspend fun addToAccountList(list: String, video: String) = edit(list, buildJsonObject {
        put("action", "ACTION_ADD_VIDEO")
        put("addedVideoId", video)
        put("dedupeOption", "DEDUPE_OPTION_SKIP")
    })

    suspend fun removeFromAccountList(list: String, track: Track) {
        val setId = track.setId ?: throw Issue(Issue.Kind.Write)
        edit(list, buildJsonObject {
            put("action", "ACTION_REMOVE_VIDEO")
            put("setVideoId", setId)
            put("removedVideoId", track.id)
        })
    }

    /** Places one entry of a playlist directly before another, or at the end when there is no successor. */
    suspend fun moveInAccountList(list: String, setId: String, beforeSetId: String?) {
        edit(list, buildJsonObject {
            put("action", "ACTION_MOVE_VIDEO_BEFORE")
            put("setVideoId", setId)
            if (beforeSetId != null) put("movedSetVideoIdSuccessor", beforeSetId)
        })
    }

    /** Creates a private playlist in the account, optionally with songs, and returns its browse id ("VL…"). */
    suspend fun createAccountList(title: String, videos: List<String> = emptyList()): String {
        val json = write("playlist/create", buildJsonObject {
            put("title", title)
            put("description", "")
            put("privacyStatus", "PRIVATE")
            if (videos.isNotEmpty()) put("videoIds", buildJsonArray { videos.forEach { add(it) } })
        })
        val id = valid(string(json?.get("playlistId")), video = false) ?: throw Issue(Issue.Kind.Write)
        return "VL$id"
    }

    /**
     * Takes a playlist out of the account: the user's own playlists are deleted for good, playlists
     * saved from someone else are only removed from the library. Which one applies is read from the
     * playlist's page first, so nothing is sent on a guess.
     */
    suspend fun removeAccountList(list: String): Removal {
        if (credentials == null) throw Issue(Issue.Kind.SignedOut)
        val id = removableId(list) ?: throw Issue(Issue.Kind.Write)
        val kind = removal(call(buildJsonObject { put("browseId", "VL$id") }), id) ?: throw Issue(Issue.Kind.Write)
        when (kind) {
            Removal.Delete -> write("playlist/delete", buildJsonObject { put("playlistId", id) })
            Removal.Unsave -> write("like/removelike", buildJsonObject { putJsonObject("target") { put("playlistId", id) } })
        }
        return kind
    }

    /** Adds many songs to an account playlist, a hundred per request, skipping ones it already has. */
    suspend fun addAllToAccountList(list: String, videos: List<String>) {
        for (part in videos.chunked(100)) {
            write("browse/edit_playlist", buildJsonObject {
                put("playlistId", list.removePrefix("VL"))
                put("actions", buildJsonArray {
                    part.forEach { video ->
                        add(buildJsonObject {
                            put("action", "ACTION_ADD_VIDEO")
                            put("addedVideoId", video)
                            put("dedupeOption", "DEDUPE_OPTION_SKIP")
                        })
                    }
                })
            })
        }
    }

    /**
     * The libraries this sign-in can open. One Google address often has several: the person's own
     * channel and any brand accounts. Asked as the owner, so the answer does not depend on the choice.
     */
    suspend fun identities(): List<Identity> {
        for (ask in ACCOUNT_ASKS) identities(accounts(ask.second)).takeIf { it.isNotEmpty() }?.let { return it }
        return emptyList()
    }

    /** The raw answer to one spelling of "which accounts does this sign-in have" (see [ACCOUNT_ASKS]). */
    suspend fun accounts(ask: JsonObject): JsonElement {
        if (credentials == null) throw Issue(Issue.Kind.SignedOut)
        return call(ask, path = "account/accounts_list", asOwner = true)
    }

    /** Every playlist in the signed-in library (including Liked Music) with its tracks. */
    suspend fun accountLists(): List<AccountList> {
        val links = load("FEmusic_liked_playlists").sections.flatMap { it.links }.filter { it.id.startsWith("VL") }.distinctBy { it.id }
        if (links.isEmpty()) throw Issue(Issue.Kind.NoAccountLists)
        return links.map { link ->
            coroutineContext.ensureActive()
            val tracks = runCatching { load(link.id).tracks }.getOrDefault(emptyList())
            AccountList(id = link.id, name = link.title, tracks = tracks)
        }
    }

    // endregion

    companion object {
        private const val SONGS = "EgWKAQIIAWoMEA4QChADEAQQCRAF"
        private const val VIDEOS = "EgWKAQIQAWoMEA4QChADEAQQCRAF"
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        private val JSON = "application/json".toMediaType()
        private val parser = Json { ignoreUnknownKeys = true }
        private val HEADERS = listOf(
            "musicResponsiveHeaderRenderer", "musicImmersiveHeaderRenderer", "musicVisualHeaderRenderer",
            "musicDetailHeaderRenderer", "musicHeaderRenderer",
        )
        private val SHELVES = listOf(
            "musicCarouselShelfRenderer", "musicShelfRenderer", "musicPlaylistShelfRenderer", "gridRenderer",
        )
        private val VIDEO_ID = Regex("^[A-Za-z0-9_-]{11}$")
        private val OTHER_ID = Regex("^[A-Za-z0-9_-]{2,120}$")
        private val LENGTH = Regex("^\\d{1,2}(:\\d{2}){1,2}$")
        private val SIZE = Regex("=w\\d+-h\\d+.*$")
        // "Song • Artist • Album": the first part names the kind of result in mixed lists.
        private val KINDS = setOf("song", "video", "şarkı", "episode", "bölüm")

        internal fun trackingUrl(raw: String?) = raw?.toHttpUrlOrNull()?.takeIf {
            it.isHttps && it.port == 443 && it.host in setOf("music.youtube.com", "www.youtube.com") &&
                it.username.isEmpty() && it.password.isEmpty() && it.encodedPath == "/api/stats/playback"
        }

        internal fun recentPlaylists(reply: JsonElement, history: Boolean): List<Link> {
            val titles = setOf("listen again", "recently played", "recent playlists", "play again",
                "yeniden dinle", "tekrar dinle", "tekrar çal", "son dinlenenler", "son çalınanlar",
                "son dinlediğin listeler", "son dinlenen çalma listeleri", "son dinlediklerin")
            val rows = if (history) items(reply, null).mapNotNull { (it as? Item.Page)?.link }
                else sections(reply, null).filter { it.title.trim().lowercase() in titles }.flatMap { it.links }
            return rows.filter { it.id.startsWith("VL") && it.id.length > 2 && it.title.isNotBlank() }
                .distinctBy { it.id }.take(12)
        }

        internal fun historyRows(reply: JsonElement): List<Track> {
            val list = (first("sectionListRenderer", reply) ?: first("sectionListContinuation", reply)
                ?: first("appendContinuationItemsAction", reply) ?: first("musicShelfContinuation", reply)) as? JsonObject
                ?: throw Issue(Issue.Kind.Browse)
            val rows = (list["contents"] ?: list["continuationItems"]) as? JsonArray ?: throw Issue(Issue.Kind.Browse)
            if (first("musicNotifierShelfRenderer", rows) != null) throw Issue(Issue.Kind.Browse)
            val songs = rows.flatMap { row ->
                val shelf = (row as? JsonObject)?.get("musicShelfRenderer") as? JsonObject
                ((shelf?.get("contents") as? JsonArray)?.toList() ?: listOf(row)).mapNotNull {
                    ((it as? JsonObject)?.let { r -> item(r, null) } as? Item.Song)?.track
                }
            }.distinctBy { it.id }
            if (songs.isEmpty() && rows.isNotEmpty()) throw Issue(Issue.Kind.Browse)
            return songs
        }

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()

        /** The playlist id behind a browse id, unless it is one of the built-in lists that cannot be removed. */
        fun removableId(list: String): String? {
            val raw = list.removePrefix("VL")
            return valid(raw, video = false)?.takeIf { it !in setOf("LM", "SE", "WL", "LL") }
        }

        /** Whether a playlist page belongs to the signed-in user (delete) or was only saved (unsave). */
        fun removal(json: JsonElement, playlistId: String): Removal? {
            val editable = first("musicEditablePlaylistDetailHeaderRenderer", json) as? JsonObject
            if (editable != null && string(editable["playlistId"]) == playlistId) return Removal.Delete
            val header = first("musicResponsiveHeaderRenderer", json) as? JsonObject
            for (button in (header?.get("buttons") as? JsonArray).orEmpty()) {
                val play = first("watchPlaylistEndpoint", button) as? JsonObject
                if (string(play?.get("playlistId")) == playlistId) return Removal.Unsave
                val watch = first("watchEndpoint", button) as? JsonObject
                if (string(watch?.get("playlistId")) == playlistId) return Removal.Unsave
                val like = first("likeEndpoint", button) as? JsonObject
                if (string((like?.get("target") as? JsonObject)?.get("playlistId")) == playlistId) return Removal.Unsave
            }
            return null
        }

        private val PAGE_ID = Regex("^\\d{5,40}$")
        private val AUTH_USER = Regex("[?&]authuser=(\\d{1,2})")
        private val PAGE_IN_LINK = Regex("[?&]pageid=(\\d{5,40})")

        /**
         * Collects the accounts of an account-switcher answer wherever they sit. Each Google account
         * signed in comes as a section with its name and address on top and its channels under it.
         */
        fun identities(json: JsonElement): List<Identity> {
            val found = ArrayList<Identity>()
            fun visit(node: JsonElement?, owner: String, email: String) {
                when (node) {
                    is JsonObject -> {
                        val item = (node["accountItem"] ?: node["accountItemRenderer"]) as? JsonObject
                        val name = text(item?.get("accountName"))
                        if (item != null && !name.isNullOrBlank()) {
                            if ((item["isDisabled"] as? JsonPrimitive)?.content != "true") {
                                val link = string(first("signinUrl", item)).orEmpty()
                                val page = string(first("pageId", item)) ?: PAGE_IN_LINK.find(link)?.groupValues?.get(1)
                                found += Identity(
                                    name = name,
                                    note = text(item["accountByline"]).orEmpty(),
                                    photo = cover(item["accountPhoto"]),
                                    page = page?.takeIf { PAGE_ID.matches(it) },
                                    user = AUTH_USER.find(link)?.groupValues?.get(1)?.toIntOrNull() ?: 0,
                                    selected = (item["isSelected"] as? JsonPrimitive)?.content == "true",
                                    handle = text(item["channelHandle"]).orEmpty(),
                                    owner = owner,
                                    email = email,
                                )
                            }
                        } else {
                            val head = (node["header"] as? JsonObject)?.get("googleAccountHeaderRenderer") as? JsonObject
                            if (head != null) {
                                val person = text(head["name"]).orEmpty()
                                val address = text(head["email"]).orEmpty()
                                node.values.forEach { visit(it, person, address) }
                            } else node.values.forEach { visit(it, owner, email) }
                        }
                    }
                    is JsonArray -> node.forEach { visit(it, owner, email) }
                    else -> {}
                }
            }
            visit(json, "", "")
            return found.distinctBy { it.key }
        }

        /**
         * The two ways the accounts are asked for: as YouTube Music's own "Switch account" entry does
         * it, and as the channel switcher of YouTube does.
         */
        val ACCOUNT_ASKS: List<Pair<String, JsonObject>> = listOf(
            "menu" to buildJsonObject { put("hack", true) },
            "switcher" to buildJsonObject {
                put("requestType", "ACCOUNTS_LIST_REQUEST_TYPE_CHANNEL_SWITCHER")
                put("callCircumstance", "SWITCHING_USERS_FULL")
            },
        )
        private val UNTOLD = setOf("responseContext", "trackingParams", "clickTrackingParams")

        /** Whether YouTube took the request that got this answer as signed in: "in=1", "in=0", or nothing when it does not say. */
        fun taken(json: JsonElement?): String {
            val services = ((json as? JsonObject)?.get("responseContext") as? JsonObject)?.get("serviceTrackingParams") as? JsonArray
            for (service in services.orEmpty()) {
                for (param in ((service as? JsonObject)?.get("params") as? JsonArray).orEmpty()) {
                    val d = param as? JsonObject ?: continue
                    if (string(d["key"]) == "logged_in") return "in=" + string(d["value"]).orEmpty() + " "
                }
            }
            return ""
        }

        /**
         * How an answer is built, without anything it says: the names of its fields, nested, with the
         * first item standing for a list. Enough to see why an answer was not understood, and safe to copy.
         */
        fun shape(json: JsonElement?, limit: Int = 420): String {
            val out = StringBuilder()
            fun visit(node: JsonElement?, depth: Int) {
                if (out.length > limit) return
                when (node) {
                    is JsonObject -> {
                        out.append('{')
                        var first = true
                        for ((key, value) in node) {
                            if (key in UNTOLD) continue
                            if (!first) out.append(',')
                            first = false
                            out.append(key)
                            if (depth < 12 && (value is JsonObject || value is JsonArray)) visit(value, depth + 1)
                        }
                        out.append('}')
                    }
                    is JsonArray -> {
                        out.append('[')
                        node.firstOrNull()?.let { visit(it, depth + 1) }
                        if (node.size > 1) out.append('x').append(node.size)
                        out.append(']')
                    }
                    else -> {}
                }
            }
            visit(json, 0)
            return if (out.length > limit) out.take(limit).toString() + "…" else out.toString()
        }

        /**
         * The accounts in what the signed-in page brought back (`assets/accounts.js`): several tries,
         * the first that names anybody wins. With nobody named, the second value says what each try got.
         */
        fun pageIdentities(answer: String): Pair<List<Identity>, List<String>> {
            val notes = ArrayList<String>()
            val whole = runCatching { parser.parseToJsonElement(answer) }.getOrNull()
            val tries = (whole as? JsonObject)?.get("tries") as? JsonArray
            if (tries == null) {
                // A single answer, as it is.
                val found = whole?.let { identities(it) }.orEmpty()
                if (found.isEmpty()) notes += "page " + if (whole != null) taken(whole) + shape(whole) else answer.take(80).replace(Regex("\\s+"), " ")
                return found to notes
            }
            for (one in tries) {
                val d = one as? JsonObject ?: continue
                val how = string(d["how"]).orEmpty()
                val status = (d["status"] as? JsonPrimitive)?.content.orEmpty()
                val body = string(d["body"]).orEmpty()
                val json = runCatching { parser.parseToJsonElement(body) }.getOrNull()
                if (status == "200" && json != null) identities(json).takeIf { it.isNotEmpty() }?.let { return it to emptyList() }
                // An answer that is not JSON is an error text or a page, and its start names nobody.
                notes += "page $how $status " + if (json is JsonObject) taken(json) + shape(json) else body.take(80).replace(Regex("\\s+"), " ")
            }
            if (tries.isEmpty()) notes += "page asked nothing"
            return emptyList<Identity>() to notes
        }

        fun authorization(sapisid: String, time: Long): String {
            val digest = MessageDigest.getInstance("SHA-1").digest("$time $sapisid https://music.youtube.com".toByteArray())
            return "SAPISIDHASH ${time}_" + digest.joinToString("") { "%02x".format(it) }
        }

        fun string(value: JsonElement?): String? = (value as? JsonPrimitive)?.takeIf { it.isString }?.content

        fun text(value: JsonElement?): String? {
            val d = value as? JsonObject ?: return null
            string(d["simpleText"])?.let { return it }
            val runs = d["runs"] as? JsonArray ?: return null
            return runs.mapNotNull { string((it as? JsonObject)?.get("text")) }.joinToString("")
        }

        /** Depth-first search for a key, in document order. */
        fun first(key: String, json: JsonElement?): JsonElement? {
            when (json) {
                is JsonObject -> {
                    json[key]?.let { return it }
                    for (v in json.values) first(key, v)?.let { return it }
                }
                is JsonArray -> for (v in json) first(key, v)?.let { return it }
                else -> {}
            }
            return null
        }

        // Ids end up in request bodies and URLs, so only YouTube's own alphabet passes.
        fun valid(id: String?, video: Boolean): String? =
            id?.takeIf { (if (video) VIDEO_ID else OTHER_ID).matches(it) }

        fun seconds(length: String?): Double =
            (length ?: "").split(":").fold(0.0) { total, part -> total * 60 + (part.trim().toDoubleOrNull() ?: 0.0) }

        /** The largest thumbnail; YouTube Music artwork is resized to a sharp square. */
        fun cover(source: JsonElement?): String? {
            val url = ((first("thumbnails", source) as? JsonArray)?.lastOrNull() as? JsonObject)?.let { string(it["url"]) } ?: return null
            val full = if (url.startsWith("//")) "https:$url" else url
            return if ("googleusercontent.com" in full) SIZE.replace(full, "=w544-h544-l90-rj") else full
        }

        /** Square artwork only: video stills are fetched by id instead, which gives a cleaner crop. */
        private fun art(source: JsonElement?): String? = cover(source)?.takeIf { "googleusercontent.com" in it }

        fun track(
            id: String, title: String, by: String, fallback: String?, length: String?,
            setId: String? = null, cover: String? = null, album: String = "",
        ): Track {
            var parts = by.split(" • ").map { it.trim() }.filter { it.isNotEmpty() }
            if (parts.size > 1 && parts.first().lowercase() in KINDS) parts = parts.drop(1)
            val artist = parts.firstOrNull() ?: ""
            val time = length ?: parts.lastOrNull()?.takeIf { parts.size > 1 && LENGTH.matches(it) }
            return Track(
                id = id, title = title, artist = artist.ifEmpty { fallback ?: "YouTube Music" }, album = album,
                duration = seconds(time), cover = cover?.takeIf { "googleusercontent.com" in it }, setId = setId,
            )
        }

        private fun link(title: String, subtitle: String, source: JsonElement?, endpoint: JsonElement?): Link? {
            val e = endpoint as? JsonObject
            val id = valid(string(e?.get("browseId")), video = false) ?: return null
            return Link(title, subtitle, cover(source), id, valid(string(e?.get("params")), video = false))
        }

        fun item(json: JsonObject, artist: String?): Item? {
            (json["musicResponsiveListItemRenderer"] as? JsonObject)?.let { r ->
                val columns = (r["flexColumns"] as? JsonArray).orEmpty().map {
                    ((it as? JsonObject)?.get("musicResponsiveListItemFlexColumnRenderer") as? JsonObject)?.get("text")
                }
                val cols = columns.map { text(it) ?: "" }
                val title = cols.firstOrNull()?.takeIf { it.isNotEmpty() } ?: return null
                val sub = cols.getOrNull(1) ?: ""
                val endpoint = (r["navigationEndpoint"] as? JsonObject)?.get("browseEndpoint")
                if (endpoint != null) link(title, sub, r["thumbnail"], endpoint)?.let { return Item.Page(it) }
                valid(string(first("videoId", r)), video = true)?.let { id ->
                    // The third column of a playlist row links to the album.
                    val album = columns.getOrNull(2)?.takeIf { string(first("browseId", it))?.startsWith("MPRE") == true }
                    return Item.Song(
                        track(
                            id, title, sub, artist, text(first("text", r["fixedColumns"])),
                            setId = string((r["playlistItemData"] as? JsonObject)?.get("playlistSetVideoId")),
                            cover = art(r["thumbnail"]), album = text(album) ?: "",
                        )
                    )
                }
                return link(title, sub, r, endpoint)?.let { Item.Page(it) }
            }
            (json["musicTwoRowItemRenderer"] as? JsonObject)?.let { r ->
                val title = text(r["title"]) ?: return null
                val nav = r["navigationEndpoint"] as? JsonObject
                val sub = text(r["subtitle"]) ?: ""
                valid(string((nav?.get("watchEndpoint") as? JsonObject)?.get("videoId")), video = true)?.let { id ->
                    return Item.Song(track(id, title, sub, artist, null, cover = art(r["thumbnailRenderer"])))
                }
                return link(title, sub, r["thumbnailRenderer"] ?: r, nav?.get("browseEndpoint"))?.let { Item.Page(it) }
            }
            (json["musicNavigationButtonRenderer"] as? JsonObject)?.let { r ->
                val title = text(r["buttonText"]) ?: return null
                return link(title, "", null, (r["clickCommand"] as? JsonObject)?.get("browseEndpoint"))?.let { Item.Page(it) }
            }
            return null
        }

        fun sections(json: JsonElement, artist: String?): List<Section> = when (json) {
            is JsonObject -> {
                var found: List<Section>? = null
                for (name in SHELVES) {
                    val shelf = json[name] as? JsonObject ?: continue
                    val rows = (shelf["contents"] ?: shelf["items"]) as? JsonArray
                    val items = rows.orEmpty().mapNotNull { (it as? JsonObject)?.let { row -> item(row, artist) } }
                    val title = text(first("title", shelf["header"]) ?: shelf["title"]) ?: ""
                    found = if (items.isEmpty()) emptyList() else listOf(Section(title, items))
                    break
                }
                found ?: json.values.flatMap { sections(it, artist) }
            }
            is JsonArray -> json.flatMap { sections(it, artist) }
            else -> emptyList()
        }

        /** Continuation responses carry bare rows without a shelf around them. */
        fun items(json: JsonElement, artist: String?): List<Item> = when (json) {
            is JsonObject -> item(json, artist)?.let { listOf(it) } ?: json.values.flatMap { items(it, artist) }
            is JsonArray -> json.flatMap { items(it, artist) }
            else -> emptyList()
        }

        /** Collects every videoRenderer wherever it sits. */
        fun youtubeTracks(json: JsonElement, includeShorts: Boolean = false): List<Track> = when (json) {
            is JsonObject -> {
                val short = if (includeShorts) (json["shortsLockupViewModel"] ?: json["reelItemRenderer"]) as? JsonObject else null
                val v = (json["videoRenderer"] as? JsonObject) ?: short
                val endpoint = first("reelWatchEndpoint", short) as? JsonObject
                val caption = first("primaryText", short) as? JsonObject
                val id = valid(string(v?.get("videoId") ?: endpoint?.get("videoId")), video = true)
                val title = text(v?.get("title")) ?: text(short?.get("headline")) ?: string(caption?.get("content"))
                if (v != null && id != null && title != null) {
                    listOf(
                        Track(
                            id = id, title = title, artist = text(v["ownerText"] ?: v["shortBylineText"]) ?: "YouTube",
                            duration = seconds(text(v["lengthText"])), isShort = short != null,
                        )
                    )
                } else json.values.flatMap { youtubeTracks(it, includeShorts) }
            }
            is JsonArray -> json.flatMap { youtubeTracks(it, includeShorts) }
            else -> emptyList()
        }
    }
}
