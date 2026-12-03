package app.nocturne.net

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** One playlist of the signed-in Spotify library. The liked songs come as the list with the id "liked". */
data class SpotifyPlaylist(val id: String, val name: String, val owner: String, val image: String?, val count: Int)

/** How far the page in the hidden web view has come, as the script in it reports. */
data class SpotifyStatus(
    val path: String,
    /** The player loaded or shows something only a signed-in session gets. */
    val signedIn: Boolean,
    /** The page offers to log in, so it is not signed in. */
    val wall: Boolean,
    /** Playlists of the library noted so far. */
    val lists: Int,
    /** The list the page is on, if it is on one. */
    val list: String?,
    /** Songs of that list noted so far, and how many it has in all (below zero while unknown). */
    val got: Int,
    val total: Int,
    /** The part of the page that is being scrolled is at its end. */
    val end: Boolean,
    /** The report as it came, for passing on when nothing could be read. */
    val raw: String,
)

/**
 * Reading the user's own playlists out of Spotify's web player, which they signed in to on
 * Spotify's own page inside the app. The script in assets/spotify.js listens to what that player
 * loads and shows; this is the side that understands its notes. No request to Spotify is made from
 * here, and the password never passes through the app.
 */
object SpotifyPage {
    const val HOME = "https://open.spotify.com/"
    const val LOGIN = "https://accounts.spotify.com/login?continue=https%3A%2F%2Fopen.spotify.com%2F"
    /** The web player only lays its lists out for a desktop browser. */
    const val DESKTOP = Innertube.USER_AGENT
    const val LIKED = "liked"
    /** As many songs of one list as are taken over. */
    const val MOST = 2000
    private val ID = Regex("^[A-Za-z0-9]{10,40}$")
    private val parser = Json { ignoreUnknownKeys = true; isLenient = true }

    fun address(list: String): String? = when {
        list == LIKED -> HOME + "collection/tracks"
        ID.matches(list) -> HOME + "playlist/" + list
        else -> null
    }

    /** The session cookie Spotify sets at sign-in is there. */
    fun signedIn(cookie: String?): Boolean =
        cookie.orEmpty().split(";").any { it.trim().startsWith("sp_dc=") && it.trim().length > 12 }

    /** The names of the cookies in a cookie header, for taking them back at sign-out. */
    fun cookieNames(cookie: String?): List<String> =
        cookie.orEmpty().split(";").mapNotNull { it.substringBefore('=', "").trim().ifEmpty { null } }

    private fun obj(text: String?): JsonObject? = runCatching { parser.parseToJsonElement(text ?: return null) as? JsonObject }.getOrNull()
    private fun str(v: JsonElement?): String = (v as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
    private fun int(v: JsonElement?): Int = (v as? JsonPrimitive)?.content?.toDoubleOrNull()?.toInt() ?: -1
    private fun flag(v: JsonElement?): Boolean = (v as? JsonPrimitive)?.content == "true"

    fun status(json: String?): SpotifyStatus? {
        val o = obj(json) ?: return null
        return SpotifyStatus(
            path = str(o["path"]), signedIn = flag(o["me"]) || flag(o["signedIn"]), wall = flag(o["wall"]),
            lists = int(o["lists"]).coerceAtLeast(0), list = str(o["list"]).ifEmpty { null },
            got = int(o["got"]).coerceAtLeast(0), total = int(o["total"]), end = flag(o["end"]), raw = json.orEmpty().take(600),
        )
    }

    private fun picture(url: String): String? = url.takeIf { it.startsWith("https://") }

    fun library(json: String?): List<SpotifyPlaylist> {
        val all = runCatching { parser.parseToJsonElement(json ?: return emptyList()) as? JsonArray }.getOrNull() ?: return emptyList()
        return all.mapNotNull { it as? JsonObject }.mapNotNull { o ->
            val id = str(o["id"])
            if (address(id) == null) null
            else SpotifyPlaylist(id, str(o["name"]).trim(), str(o["owner"]).trim(), picture(str(o["image"])), int(o["count"]))
        }.filter { it.name.isNotEmpty() || it.id == LIKED }.distinctBy { it.id }
    }

    /** The songs of one list as the page gave them, under [known]'s name when the page did not say one. */
    fun songs(json: String?, known: SpotifyPlaylist?): ForeignList? {
        val o = obj(json) ?: return null
        val list = o["list"] as? JsonObject
        val songs = (o["songs"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { s ->
            val title = str(s["name"]).trim()
            if (title.isEmpty()) null
            else ForeignSong(
                title = title,
                artists = (s["artists"] as? JsonArray).orEmpty().map { str(it).trim() }.filter { it.isNotEmpty() }.joinToString(", "),
                duration = (int(s["ms"]).coerceAtLeast(0)) / 1000.0,
            )
        }
        if (songs.isEmpty()) return null
        return ForeignList(
            name = known?.name?.ifBlank { null } ?: str(list?.get("name")).trim(),
            owner = known?.owner?.ifBlank { null } ?: str(list?.get("owner")).trim(),
            cover = known?.image ?: picture(str(list?.get("image"))),
            songs = songs.take(MOST),
            cut = songs.size > MOST,
        )
    }
}

/**
 * Decides, from one report after another, when a page has given all it has. The lists are long and
 * load as the page is scrolled, and some rows (podcast episodes, files on the user's computer) never
 * become songs, so "all" is either the number the page named or nothing new for a while at the end.
 */
class SpotifyWatch(private val clock: () -> Long = System::currentTimeMillis) {
    enum class Verdict { Wait, Done, SignedOut, Failed }

    private var began = clock()
    private var last = -1
    private var still = 0

    fun restart() {
        began = clock()
        last = -1
        still = 0
    }

    fun library(s: SpotifyStatus?): Verdict {
        val waited = clock() - began
        if (s == null) return if (waited > 25_000) Verdict.Failed else Verdict.Wait
        if (s.wall && !s.signedIn && waited > 8_000) return Verdict.SignedOut
        still = if (s.lists == last) still + 1 else 0
        last = s.lists
        return when {
            s.lists > 0 && s.end && still >= 4 -> Verdict.Done
            waited > 40_000 -> if (s.lists > 0) Verdict.Done else Verdict.Failed
            s.lists == 0 && waited > 25_000 -> Verdict.Failed
            else -> Verdict.Wait
        }
    }

    fun tracks(s: SpotifyStatus?, list: String): Verdict {
        val waited = clock() - began
        if (s == null || s.list != list) return if (waited > 25_000) Verdict.Failed else Verdict.Wait
        if (s.total > 0 && s.got >= minOf(s.total, SpotifyPage.MOST)) return Verdict.Done
        still = if (s.got == last) still + 1 else 0
        last = s.got
        return when {
            s.total == 0 && waited > 5_000 -> Verdict.Failed
            s.got > 0 && s.end && still >= 8 -> Verdict.Done
            still >= 40 -> if (s.got > 0) Verdict.Done else Verdict.Failed
            else -> Verdict.Wait
        }
    }
}
