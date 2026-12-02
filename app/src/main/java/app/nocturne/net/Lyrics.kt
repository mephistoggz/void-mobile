package app.nocturne.net

import app.nocturne.data.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import kotlin.math.abs

/** Time-synced lyrics from LRCLIB (keyless). Only the track title and artist are sent. */
object Lyrics {
    data class Line(val id: Int, val time: Double?, val text: String)

    @Serializable
    private data class Row(val duration: Double? = null, val syncedLyrics: String? = null, val plainLyrics: String? = null)

    private val json = Json { ignoreUnknownKeys = true }
    private val NOISE = Regex("\\s*[(\\[][^)\\]]*[)\\]]")

    /** "[01:02.50] words" lines; a line may carry several stamps when it repeats. */
    fun parse(lrc: String): List<Line> {
        val found = ArrayList<Pair<Double, String>>()
        for (raw in lrc.lines()) {
            var rest = raw
            val stamps = ArrayList<Double>()
            while (rest.startsWith("[")) {
                val end = rest.indexOf(']')
                if (end < 0) break
                val parts = rest.substring(1, end).split(":")
                val m = parts.getOrNull(0)?.toDoubleOrNull()
                val s = parts.getOrNull(1)?.toDoubleOrNull()
                if (parts.size != 2 || m == null || s == null) break
                stamps += m * 60 + s
                rest = rest.substring(end + 1)
            }
            val text = rest.trim()
            if (text.isNotEmpty()) stamps.forEach { found += it to text }
        }
        return found.sortedBy { it.first }.mapIndexed { i, (time, text) -> Line(i, time, text) }
    }

    /** YouTube titles carry noise such as "(Official Video)" and often already name the artist. */
    fun query(track: Track): String {
        val title = NOISE.replace(track.title, "").trim()
        val known = track.isLocal || " - " !in title
        val artist = track.artist.removeSuffix(" - Topic")
        return (if (known && artist !in setOf("YouTube Music", "YouTube", "")) "$artist " else "") + title
    }

    suspend fun fetch(track: Track, http: OkHttpClient): List<Line> = withContext(Dispatchers.IO) {
        val rows = runCatching {
            val url = "https://lrclib.net/api/search".toHttpUrl().newBuilder().addQueryParameter("q", query(track)).build()
            val request = Request.Builder().url(url).header("User-Agent", "Void (Android music player)").build()
            http.newCall(request).execute().use { response ->
                if (response.code != 200) emptyList()
                else json.decodeFromString(ListSerializer(Row.serializer()), response.body?.string() ?: "[]")
            }
        }.getOrDefault(emptyList())
        choose(rows.map { Triple(it.duration, it.syncedLyrics, it.plainLyrics) }, track.duration)
    }

    /** Prefers the recording whose length matches what is playing, so the timing lines up. */
    fun choose(rows: List<Triple<Double?, String?, String?>>, duration: Double): List<Line> {
        fun <T> closest(list: List<T>, length: (T) -> Double?): T? =
            if (duration > 0) list.minByOrNull { abs((length(it) ?: 0.0) - duration) } else list.firstOrNull()
        closest(rows.filter { !it.second.isNullOrBlank() }) { it.first }?.second?.let { synced ->
            val lines = parse(synced)
            if (lines.isNotEmpty()) return lines
        }
        val plain = closest(rows.filter { !it.third.isNullOrBlank() }) { it.first }?.third ?: ""
        return plain.lines().filter { it.isNotBlank() }.mapIndexed { i, text -> Line(i, null, text) }
    }

    /**
     * Where the singing begins and ends, from lyrics with times: seconds from the start to the first
     * line, and to the end of the last one (its length is guessed from how long lines usually take).
     * Null when the lyrics carry no times.
     */
    fun voice(lines: List<Line>): Pair<Double, Double>? {
        val times = lines.mapNotNull { it.time }
        if (times.size < 4) return null
        val gaps = times.zipWithNext { a, b -> b - a }.filter { it > 0.3 }.sorted()
        val usual = if (gaps.isEmpty()) 4.0 else gaps[gaps.size / 2]
        return times.first() to times.last() + usual.coerceIn(2.0, 7.0)
    }

    fun current(lines: List<Line>, seconds: Double): Int? =
        lines.lastOrNull { (it.time ?: Double.POSITIVE_INFINITY) <= seconds + 0.25 }?.id
}
