package app.nocturne.net

import app.nocturne.data.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.text.Normalizer
import kotlin.math.abs

/** One song of a list that is being brought in from somewhere else. Only what is needed to find it again. */
data class ForeignSong(val title: String, val artists: String, val duration: Double = 0.0) {
    val firstArtist: String get() = artists.split(',', '&', ';').first().trim()
}

data class ForeignList(
    val name: String,
    val owner: String,
    val cover: String?,
    val songs: List<ForeignSong>,
    /** True when the page only showed the beginning of a longer list. */
    val cut: Boolean = false,
)

/**
 * Reads public Spotify playlists and albums without an account or a key, from the small player
 * page Spotify offers for embedding on other sites. That page lists at most the first
 * [PAGE_LIMIT] songs; longer or private lists come in through a file instead ([Lists.read]).
 */
object Spotify {
    const val PAGE_LIMIT = 100
    private val LINK = Regex("open\\.spotify\\.com/(?:intl-[A-Za-z-]+/)?(?:embed/)?(playlist|album)/([A-Za-z0-9]{22})")
    private val URI = Regex("spotify:(playlist|album):([A-Za-z0-9]{22})")
    private val SHORT = Regex("https://spotify\\.link/[A-Za-z0-9]+|https://spotify\\.app\\.link/[A-Za-z0-9]+")
    private val DATA = Regex("<script id=\"__NEXT_DATA__\"[^>]*>(.*?)</script>", RegexOption.DOT_MATCHES_ALL)
    private val parser = Json { ignoreUnknownKeys = true }

    data class Ref(val kind: String, val id: String)

    /** The playlist or album a link or "spotify:" address points at. */
    fun parse(text: String): Ref? {
        val m = LINK.find(text) ?: URI.find(text) ?: return null
        return Ref(m.groupValues[1], m.groupValues[2])
    }

    /** A shortened share link, which only says where it leads once it is followed. */
    fun shortLink(text: String): String? = SHORT.find(text)?.value

    fun mentions(text: String): Boolean = parse(text) != null || shortLink(text) != null

    private fun get(http: OkHttpClient, url: String): Pair<String, String> {
        val request = Request.Builder().url(url).header("User-Agent", Innertube.USER_AGENT)
            .header("Accept-Language", "en").build()
        try {
            http.newCall(request).execute().use { response ->
                if (response.code != 200) throw Issue(Issue.Kind.Browse)
                return response.request.url.toString() to (response.body?.string() ?: throw Issue(Issue.Kind.Browse))
            }
        } catch (e: Issue) {
            throw e
        } catch (e: IOException) {
            throw Issue(Issue.Kind.Offline, e)
        }
    }

    /** Fetches the list a link points at. Fails with [Issue.Kind.Browse] when it is private or gone. */
    suspend fun load(http: OkHttpClient, text: String): ForeignList = withContext(Dispatchers.IO) {
        var ref = parse(text)
        if (ref == null) {
            val short = shortLink(text) ?: throw Issue(Issue.Kind.Browse)
            val (landed, body) = get(http, short)
            ref = parse(landed) ?: parse(body) ?: throw Issue(Issue.Kind.Browse)
        }
        val (_, html) = get(http, "https://open.spotify.com/embed/${ref.kind}/${ref.id}")
        read(html) ?: throw Issue(Issue.Kind.Browse)
    }

    /** Picks the list out of the embed page. Null when the page holds none. */
    fun read(html: String): ForeignList? {
        val raw = DATA.find(html)?.groupValues?.get(1) ?: return null
        val json = runCatching { parser.parseToJsonElement(raw) }.getOrNull() ?: return null
        val entity = Innertube.first("entity", json) as? JsonObject ?: return null
        val rows = entity["trackList"] as? JsonArray ?: return null
        val songs = rows.mapNotNull { row ->
            val o = row as? JsonObject ?: return@mapNotNull null
            val title = Innertube.string(o["title"])?.trim().orEmpty()
            if (title.isEmpty()) return@mapNotNull null
            // Artists are separated by a comma and a non-breaking space.
            val artists = Innertube.string(o["subtitle"]).orEmpty().replace(' ', ' ').trim()
            ForeignSong(title, artists, (number(o["duration"]) ?: 0.0) / 1000.0)
        }
        if (songs.isEmpty()) return null
        val cover = (Innertube.first("sources", entity["coverArt"]) as? JsonArray)?.firstOrNull()
            ?.let { Innertube.string((it as? JsonObject)?.get("url")) }
            ?: ((Innertube.first("image", entity["visualIdentity"]) as? JsonArray)?.lastOrNull() as? JsonObject)
                ?.let { Innertube.string(it["url"]) }
        return ForeignList(
            name = Innertube.string(entity["name"]) ?: Innertube.string(entity["title"]) ?: "Spotify",
            owner = Innertube.string(entity["subtitle"]).orEmpty().replace(' ', ' '),
            cover = cover?.takeIf { it.startsWith("https://") },
            songs = songs,
            cut = Innertube.string(entity["type"]) == "playlist" && songs.size >= PAGE_LIMIT,
        )
    }

    private fun number(value: JsonElement?): Double? = (value as? JsonPrimitive)?.content?.toDoubleOrNull()
}

/**
 * Song lists kept in a file: the CSV that export tools write (Exportify, TuneMyMusic, Soundiiz) or
 * plain text with one "Artist - Title" per line.
 */
object Lists {
    private val TITLE = setOf("track name", "track", "title", "name", "song", "song name", "şarkı", "parça adı")
    private val ARTIST = setOf("artist name(s)", "artist name", "artist", "artists", "sanatçı")
    private val LENGTH = setOf("duration (ms)", "track duration (ms)", "duration_ms", "duration")

    fun read(text: String): List<ForeignSong> {
        val lines = text.removePrefix("﻿").lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return emptyList()
        val head = cells(lines.first()).map { it.trim().lowercase() }
        val title = head.indexOfFirst { it in TITLE }
        if (title >= 0) {
            val artist = head.indexOfFirst { it in ARTIST }
            val length = head.indexOfFirst { it in LENGTH }
            return lines.drop(1).mapNotNull { line ->
                val c = cells(line)
                val name = c.getOrNull(title)?.trim().orEmpty()
                if (name.isEmpty()) return@mapNotNull null
                val raw = c.getOrNull(length)?.trim()?.toDoubleOrNull() ?: 0.0
                // Durations are milliseconds in every export seen; small numbers can only be seconds.
                ForeignSong(name, c.getOrNull(artist)?.trim().orEmpty(), if (raw > 10_000) raw / 1000.0 else raw)
            }
        }
        return lines.mapNotNull { line ->
            val cut = line.indexOf(" - ").takeIf { it > 0 } ?: line.indexOf(" – ").takeIf { it > 0 }
            when {
                line.startsWith("#") || line.startsWith("http") -> null
                cut == null -> ForeignSong(line, "")
                else -> ForeignSong(line.substring(cut + 3).trim(), line.substring(0, cut).trim())
            }
        }
    }

    /** Splits one CSV line, minding quotes and doubled quotes inside them. */
    fun cells(line: String): List<String> {
        val separator = if (line.count { it == ';' } > line.count { it == ',' }) ';' else ','
        val out = ArrayList<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                quoted && ch == '"' && line.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                ch == '"' -> quoted = !quoted
                ch == separator && !quoted -> { out += cell.toString(); cell.clear() }
                else -> cell.append(ch)
            }
            i++
        }
        out += cell.toString()
        return out
    }
}

/** Finds the YouTube Music song that is the same recording as a song named elsewhere. */
object Match {
    private val NOTES = Regex("\\((?:feat|ft|with)[^)]*\\)|\\[(?:feat|ft|with)[^]]*]|\\b(?:feat|ft)\\.? .*$", RegexOption.IGNORE_CASE)
    private val EDITION = Regex(
        " - (?:\\d{4} )?(?:remaster(?:ed)?|single version|radio edit|album version|mono|stereo|bonus track|original mix|from [^-]*)(?: \\d{4})?.*$",
        RegexOption.IGNORE_CASE,
    )
    private val BRACKETS = Regex("\\([^)]*\\)|\\[[^]]*]")
    private val MARKS = Regex("\\p{M}+")
    private val OTHER = Regex("[^\\p{L}\\p{N}]+")
    /** Words that change which recording it is, so they must agree on both sides. */
    private val VERSION = setOf("live", "remix", "acoustic", "akustik", "instrumental", "karaoke", "cover", "slowed", "sped", "nightcore", "canlı")

    fun words(text: String): List<String> {
        val plain = MARKS.replace(Normalizer.normalize(text.lowercase().replace('ı', 'i'), Normalizer.Form.NFD), "")
        return OTHER.split(plain).filter { it.isNotEmpty() }
    }

    /** The title without the notes that differ from one catalogue to the next. */
    fun core(title: String): String =
        BRACKETS.replace(EDITION.replace(NOTES.replace(title, " "), ""), " ").trim().ifEmpty { title }

    fun query(song: ForeignSong): String = (song.firstArtist + " " + core(song.title)).trim()

    /** 0 to 1: how sure it is that [found] is [wanted]. */
    fun score(wanted: ForeignSong, found: Track): Double {
        val title = words(core(wanted.title))
        if (title.isEmpty()) return 0.0
        val foundTitle = words(found.title).toSet()
        val foundAll = foundTitle + words(found.artist)
        val titleHit = title.count { it in foundTitle }.toDouble() / title.size
        val artist = words(wanted.firstArtist)
        // Channel names run words together ("QueenVEVO"), so a longer word may also sit inside another.
        fun named(word: String) = word in foundAll || (word.length >= 4 && foundAll.any { word in it })
        val artistHit = if (artist.isEmpty()) 0.6 else artist.count { named(it) }.toDouble() / artist.size
        var score = 0.62 * titleHit + 0.38 * artistHit
        // The right title under a name that appears nowhere is somebody else's cover of the song.
        if (artist.isNotEmpty() && artistHit == 0.0) score -= 0.2
        // A live take or a remix is another recording, whichever side names it.
        val asked = words(wanted.title).filter { it in VERSION }.toSet()
        val got = foundTitle.filter { it in VERSION }.toSet()
        if (asked != got) score -= 0.45
        if (wanted.duration > 0 && found.duration > 0) {
            val off = abs(wanted.duration - found.duration)
            score += when {
                off <= 4 -> 0.12
                off <= 12 -> 0.04
                off <= 40 -> -0.08
                else -> -0.3
            }
        }
        return score.coerceIn(0.0, 1.0)
    }

    /** Words fans put on their own uploads of somebody else's song. */
    private val FAN = setOf("lyrics", "lyric", "sub", "subtitulado", "español", "letra", "çeviri", "sözleri", "altyazılı", "thaisub", "가사", "和訳")

    /**
     * A small push towards the artist's own upload among results that are equally the same song:
     * the artist named as the uploader, and no fan's notes in the title.
     */
    private fun lean(wanted: ForeignSong, found: Track): Double {
        val artist = words(wanted.firstArtist)
        val by = words(found.artist).toSet()
        var lean = 0.0
        if (artist.isNotEmpty() && artist.all { word -> word in by || (word.length >= 4 && by.any { word in it }) }) lean += 0.04
        if (words(found.title).any { it in FAN }) lean -= 0.03
        return lean
    }

    /** The best of [found], or null when none is convincing. Earlier results win ties. */
    fun pick(wanted: ForeignSong, found: List<Track>): Track? {
        var best: Track? = null
        var top = -1.0
        for (track in found.take(12)) {
            val s = score(wanted, track)
            if (s < 0.72) continue
            val rank = s + lean(wanted, track)
            if (rank > top + 1e-9) {
                top = rank
                best = track
            }
        }
        return best
    }
}
