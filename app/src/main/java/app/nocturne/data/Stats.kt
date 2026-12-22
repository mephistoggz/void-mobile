package app.nocturne.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.Executors

/** What is remembered about a song that was listened to, so the summary can show it even after it left the library. */
@Serializable
data class Heard(val title: String, val artist: String, val cover: String? = null)

/** One day of listening. */
@Serializable
data class DayLog(
    /** Seconds listened, per song id. */
    val seconds: Map<String, Int> = emptyMap(),
    /** How often each song was really played: half a minute or more in one go. */
    val plays: Map<String, Int> = emptyMap(),
    /** Seconds listened in each hour of the day, 24 numbers. */
    val hours: List<Int> = emptyList(),
)

@Serializable
data class StatsData(
    /** Keyed by date, "2026-12-02". */
    val days: Map<String, DayLog> = emptyMap(),
    val songs: Map<String, Heard> = emptyMap(),
)

/** The listening diary the summary is made from. It only ever stays on the phone. */
class Stats(private val file: File, private val zone: () -> ZoneId = { ZoneId.systemDefault() }) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val writer = Executors.newSingleThreadExecutor { Thread(it, "stats-writer").apply { isDaemon = true } }
    private val _state = MutableStateFlow(
        runCatching { json.decodeFromString(StatsData.serializer(), file.readText()) }.getOrDefault(StatsData())
    )
    val state: StateFlow<StatsData> get() = _state
    val data: StatsData get() = _state.value

    /** Notes [seconds] of listening to [track] that ended at [at]; [played] counts it as one play. */
    @Synchronized
    fun add(track: Track, seconds: Int, played: Boolean, at: Long = System.currentTimeMillis()) {
        if (seconds <= 0 && !played) return
        val time = Instant.ofEpochMilli(at).atZone(zone())
        val key = time.toLocalDate().toString()
        val old = _state.value
        val day = old.days[key] ?: DayLog()
        val hours = (if (day.hours.size == 24) day.hours else List(24) { 0 }).toMutableList()
        hours[time.hour] += seconds
        val next = old.copy(
            days = old.days + (key to day.copy(
                seconds = day.seconds + (track.id to (day.seconds[track.id] ?: 0) + seconds),
                plays = if (played) day.plays + (track.id to (day.plays[track.id] ?: 0) + 1) else day.plays,
                hours = hours,
            )),
            songs = old.songs + (track.id to Heard(track.title, track.artist, track.cover)),
        )
        _state.value = next
        writer.execute {
            if (next !== _state.value) return@execute
            runCatching {
                file.parentFile?.mkdirs()
                val temp = File(file.path + ".tmp")
                temp.writeText(json.encodeToString(StatsData.serializer(), next))
                if (!temp.renameTo(file)) {
                    temp.copyTo(file, overwrite = true)
                    temp.delete()
                }
            }
        }
    }

    @Synchronized
    fun replace(data: StatsData) { _state.value = data }
}

/** The stretch of time a summary looks back over. */
data class HistorySummary(val songs: Int, val artists: Int, val extra: List<Track>)

fun historySummary(data: StatsData, remote: List<Track>): HistorySummary {
    val ids = data.songs.keys.toMutableSet()
    val keys = data.songs.values.mapTo(mutableSetOf()) { Discovery.songKey(it.title, it.artist) }
    val artists = data.songs.values.mapTo(mutableSetOf()) { Discovery.songKey("", it.artist).removeSuffix("/") }
    val unique = remote.distinctBy { it.id }.distinctBy { Discovery.songKey(it.title, it.artist) }
    val extra = unique.filter { ids.add(it.id) && keys.add(Discovery.songKey(it.title, it.artist)) }
    extra.forEach { artists.add(Discovery.songKey("", it.artist).removeSuffix("/")) }
    return HistorySummary(keys.size, artists.count { it.isNotBlank() }, extra)
}

enum class Span { Month, Year, All }

data class TopSong(val id: String, val song: Heard, val plays: Int, val seconds: Int)
data class TopArtist(val name: String, val seconds: Int, val plays: Int, val cover: String?, val coverId: String?)

/** Everything the summary pages show, worked out once. */
data class Recap(
    val span: Span,
    val year: Int,
    /** 1 to 12. */
    val month: Int,
    val seconds: Long,
    val plays: Int,
    val songCount: Int,
    val artistCount: Int,
    val topSongs: List<TopSong>,
    val topArtists: List<TopArtist>,
    /** Seconds per hour of the day. */
    val hours: List<Int>,
    val activeDays: Int,
    val longestStreak: Int,
    val bestDay: LocalDate?,
    val bestDaySeconds: Int,
    /** The song the span opened with: the most listened one of its first day with music. */
    val first: TopSong? = null,
    val firstDay: LocalDate? = null,
    /**
     * The number one song through the span: seconds of it in each stretch. A stretch is a day of the
     * month for [Span.Month] and a month otherwise; [journeyLabels] holds the day or month number of each.
     */
    val journey: List<Int> = emptyList(),
    val journeyLabels: List<Int> = emptyList(),
) {
    /** The stretch in which the number one song was listened to most, as an index into [journey]. */
    val journeyPeak: Int get() = journey.indices.maxByOrNull { journey[it] } ?: -1

    val minutes: Int get() = (seconds / 60).toInt()

    /** 0 night, 1 morning, 2 afternoon, 3 evening: the part of the day with the most listening. */
    val dayPart: Int get() {
        fun sum(range: IntRange) = range.sumOf { hours.getOrElse(it) { 0 } }
        val parts = listOf(sum(0..4) + sum(22..23), sum(5..11), sum(12..17), sum(18..21))
        return parts.indices.maxByOrNull { parts[it] } ?: 0
    }
    val peakHour: Int get() = hours.indices.maxByOrNull { hours[it] } ?: 0

    companion object {
        /** Null when nothing was listened to in the span. */
        fun of(data: StatsData, span: Span, today: LocalDate = LocalDate.now()): Recap? {
            val days = data.days.mapNotNull { (key, log) ->
                val date = runCatching { LocalDate.parse(key) }.getOrNull() ?: return@mapNotNull null
                val inside = when (span) {
                    Span.Month -> date.year == today.year && date.month == today.month
                    Span.Year -> date.year == today.year
                    Span.All -> true
                }
                if (inside) date to log else null
            }.sortedBy { it.first }
            val seconds = HashMap<String, Int>()
            val plays = HashMap<String, Int>()
            val hours = IntArray(24)
            var best: LocalDate? = null
            var bestSeconds = 0
            var streak = 0
            var longest = 0
            var last: LocalDate? = null
            var active = 0
            for ((date, log) in days) {
                val total = log.seconds.values.sum()
                if (total <= 0 && log.plays.isEmpty()) continue
                active++
                log.seconds.forEach { (id, n) -> seconds.merge(id, n, Int::plus) }
                log.plays.forEach { (id, n) -> plays.merge(id, n, Int::plus) }
                log.hours.forEachIndexed { h, n -> if (h < 24) hours[h] += n }
                if (total > bestSeconds) {
                    bestSeconds = total
                    best = date
                }
                streak = if (last != null && last.plusDays(1) == date) streak + 1 else 1
                longest = maxOf(longest, streak)
                last = date
            }
            val all = seconds.values.sumOf { it.toLong() }
            if (all < 30) return null
            fun heard(id: String) = data.songs[id] ?: Heard(id, "")
            val songs = seconds.keys.map { TopSong(it, heard(it), plays[it] ?: 0, seconds[it] ?: 0) }
                .sortedWith(compareByDescending<TopSong> { it.plays }.thenByDescending { it.seconds }.thenBy { it.song.title })
            val artists = songs.filter { it.song.artist.isNotBlank() }.groupBy { it.song.artist.trim().lowercase() }.map { (_, of) ->
                val lead = of.maxByOrNull { it.seconds }!!
                TopArtist(lead.song.artist.trim(), of.sumOf { it.seconds }, of.sumOf { it.plays }, lead.song.cover, lead.id)
            }.sortedWith(compareByDescending<TopArtist> { it.seconds }.thenBy { it.name })
            val opening = days.firstOrNull { (_, log) -> log.seconds.values.any { it > 0 } }
            val first = opening?.second?.seconds?.maxByOrNull { it.value }?.key?.let { id -> songs.firstOrNull { it.id == id } }
            // The road of the number one song: by day inside a month, by month inside a year, and over
            // the last twelve months when everything is looked at.
            val top = songs.firstOrNull()?.id
            val stretches: List<Pair<Int, (LocalDate) -> Boolean>> = when (span) {
                Span.Month -> (1..today.lengthOfMonth()).map { d -> d to { date: LocalDate -> date.dayOfMonth == d } }
                Span.Year -> (1..12).map { m -> m to { date: LocalDate -> date.monthValue == m } }
                Span.All -> (11 downTo 0).map { back ->
                    val month = today.minusMonths(back.toLong())
                    month.monthValue to { date: LocalDate -> date.year == month.year && date.monthValue == month.monthValue }
                }
            }
            val journey = if (top == null) emptyList() else stretches.map { (_, inside) ->
                days.filter { inside(it.first) }.sumOf { it.second.seconds[top] ?: 0 }
            }
            return Recap(
                span = span, year = today.year, month = today.monthValue, seconds = all, plays = plays.values.sum(),
                songCount = songs.size, artistCount = artists.size, topSongs = songs.take(5), topArtists = artists.take(5),
                hours = hours.toList(), activeDays = active, longestStreak = longest, bestDay = best, bestDaySeconds = bestSeconds,
                first = first, firstDay = opening?.first,
                journey = journey, journeyLabels = stretches.map { it.first },
            )
        }
    }
}
