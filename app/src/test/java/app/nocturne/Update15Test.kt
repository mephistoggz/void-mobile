package app.nocturne

import app.nocturne.data.*
import app.nocturne.net.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class Update15Test {
    private val local = Track("local", "Split", "Night")
    private val remote = Track("remote", "Silver", "Dawn")
    @Test fun historyDoesNotInventPlaysOrDates() {
        val data = StatsData(mapOf("2026-10-12" to DayLog(mapOf(local.id to 101), mapOf(local.id to 1))),
            mapOf(local.id to Heard(local.title, local.artist)))
        val h = historySummary(data, listOf(local.copy(id = "video", title = "Split (Official Video)"), remote, remote))
        assertEquals(2, h.songs)
        assertEquals(2, h.artists)
        assertEquals(listOf(remote), h.extra)
        val recap = Recap.of(data, Span.All)!!
        assertEquals(101L, recap.seconds)
        assertEquals(1, recap.plays)
        assertNull(Recap.of(data, Span.Month, LocalDate.parse("2026-11-12")))
        assertEquals(1, historySummary(data, emptyList()).songs)
    }
    @Test fun votesAreIdempotentAndExplicit() {
        val data = LibraryData().add(remote)
        val good = Discovery.rate(data, remote, true)
        assertEquals(good, Discovery.rate(good, remote, true))
        assertEquals(good, Discovery.feedback(good, Pick(remote, "Night"), 120))
        assertEquals(listOf(remote), Discovery.seeds(good, StatsData(), emptyList()))
        val bad = Discovery.rate(good, remote, false)
        assertTrue(Discovery.mix(bad, StatsData(), emptyList(), listOf(local to listOf(remote, remote.copy(id = "copy")))).isEmpty())
        assertTrue(Discovery.seeds(bad, StatsData(), listOf(remote)).isEmpty())
    }
    @Test fun audioQualityUsesActualFormats() {
        fun source(n: Int, ext: String = "webm") = AudioSource("url", "audio/" + ext, ext, n, 0, 0)
        val all = listOf(source(48), source(64), source(128), source(256), source(960,"flac"))
        assertEquals(64, Streams.pickAudio(all, AudioQuality.Saver).bitrate)
        assertEquals(128, Streams.pickAudio(all, AudioQuality.Normal).bitrate)
        assertEquals(256, Streams.pickAudio(all, AudioQuality.High).bitrate)
        assertEquals("flac", Streams.pickAudio(all, AudioQuality.Lossless).extension)
        assertEquals(256, Streams.pickAudio(all.dropLast(1), AudioQuality.Lossless).bitrate)
    }
    @Test fun noAudioOnlyVideosOrChannelOnlyAmv() {
        val candidate = remote.copy(title = "Night Split (Official Audio)", artist = "Night", duration = 203.0)
        assertTrue(ClipMatch.ranked(local, FeedMode.Clip, listOf(candidate)).isEmpty())
        assertTrue(ClipMatch.ranked(local, FeedMode.Amv, listOf(candidate.copy(title = "Night Split", artist = "AMV"))).isEmpty())
    }
}
