package app.nocturne

import app.nocturne.data.*
import app.nocturne.net.ClipMatch
import app.nocturne.net.Streams
import org.junit.Assert.*
import org.junit.Test

class FlowTest {
    val song = Track("original", "Midnight City", "M83", duration = 243.0)
    val clip = Track("clip", "M83 - Midnight City (Official Video)", "M83VEVO", duration = 250.0)
    val edit = Track("edit", "Anime Mix | M83 - Midnight City [AMV]", "Editor", duration = 241.0)

    @Test fun modesSeparateEditsAndOfficialVideos() {
        assertEquals(FeedMode.Clip, Prefs().feedMode)
        val matches = listOf(clip, edit)
        assertEquals(clip, ClipMatch.best(song, FeedMode.Clip, matches))
        val vertical = clip.copy(title = clip.title + " Vertical")
        assertEquals(vertical, ClipMatch.best(song, FeedMode.Clip, matches + vertical))
        assertEquals(edit, ClipMatch.best(song, FeedMode.Amv, matches))
        assertNull(ClipMatch.best(song, FeedMode.Normal, matches))
        assertNull(ClipMatch.best(song, FeedMode.Clip, listOf(edit)))
    }

    @Test fun unrelatedAndWrongVersionsFallBack() {
        assertNull(ClipMatch.best(song, FeedMode.Amv, listOf(
            edit.copy(title = "Midnight City AMV"), edit.copy(title = "M83 - Midnight City AMV sped up"),
            edit.copy(title = "M83 - Outro AMV"), edit.copy(duration = 550.0))))
        assertNull(ClipMatch.best(song, FeedMode.Clip, listOf(clip.copy(title = "M83 Midnight City Lyrics"))))
    }

    @Test fun boundVideoQualityAndRequireAudio() {
        val low = Streams.Video("low", 360, "video/mp4", false)
        val mid = low.copy(quality = 480, separateAudio = true)
        val high = mid.copy(quality = 720)
        val all = listOf(low, mid, high, high.copy(quality = 1080))
        assertEquals(mid, Streams.select(all, 480, true))
        assertEquals(high, Streams.select(all, 720, true))
        assertEquals(low, Streams.select(all, 720, false))
        assertNull(Streams.select(listOf(high), 480, true))
    }

    @Test fun acceptsLongOfficialIntrosAndUntaggedArtistUploads() {
        val hit = Track("radio", "Blinding Lights", "The Weeknd", duration = 200.0)
        val long = Track("film", "The Weeknd - Blinding Lights (Official Video)", "The Weeknd", duration = 263.0)
        assertEquals(long, ClipMatch.best(hit, FeedMode.Clip, listOf(long)))
        val tr = Track("radio", "Senden Daha Güzel", "Duman - Topic", duration = 239.0)
        val film = Track("film", "Duman - Senden Daha Guzel", "Duman", duration = 239.0)
        assertEquals(film, ClipMatch.best(tr, FeedMode.Clip, listOf(film)))
        assertNull(ClipMatch.best(tr, FeedMode.Clip, listOf(film.copy(artist = "Duman - Topic"))))
    }

    @Test fun allowsShortEditsButRejectsAmbiguousNamesAndUnrelatedSongs() {
        val tr = Track("radio", "Senden Daha Güzel", "Duman", duration = 239.0)
        val short = Track("edit", "Naruto - Senden Daha Güzel (Edit/AMV)", "Studio", duration = 36.0)
        assertEquals(short, ClipMatch.best(tr, FeedMode.Amv, listOf(short)))
        assertNull(ClipMatch.best(tr, FeedMode.Amv, listOf(short.copy(duration = 16.0))))
        assertNull(ClipMatch.best(tr, FeedMode.Clip, listOf(short)))
        assertNull(ClipMatch.best(tr.copy(title = "Gitme"), FeedMode.Amv, listOf(short.copy(title = "Gitme AMV"))))
    }

    @Test fun returnsDistinctFallbacksAndAlternateQueries() {
        val other = clip.copy(id = "other", title = "M83 - Midnight City (Music Video)")
        assertEquals(listOf(clip, other), ClipMatch.ranked(song, FeedMode.Clip, listOf(other, clip, clip)))
        assertEquals(2, ClipMatch.queries(song, FeedMode.Amv).distinct().size)
        assertEquals(2, ClipMatch.queries(song, FeedMode.Clip).distinct().size)
        assertTrue(ClipMatch.queries(song, FeedMode.Normal).isEmpty())
    }

    @Test fun offsetsLeaveRoomForTheWholePreview() {
        for (seconds in listOf(20.0, 36.0, 42.0, 90.0, 300.0)) {
            val start = app.nocturne.playback.previewStart(seconds)
            assertTrue(start in 0L..75000L)
            assertTrue(start + 20000 <= seconds * 1000)
        }
    }

    @Test fun feedbackRewardsFinishingAndPenalizesQuickSkips() {
        val a = Track("a", "A", "First")
        val b = Track("b", "B", "Second")
        val data = LibraryData(history = listOf("a", "b"), tracks = mapOf("a" to a, "b" to b))
        val pick = Pick(song, "Second")
        assertEquals(data, Discovery.feedback(data, pick, 0))
        assertEquals(data, Discovery.feedback(data, pick, 12900))
        val liked = Discovery.feedback(data, pick, 19350)
        assertEquals(b, Discovery.seeds(liked, StatsData(), emptyList()).first())
        assertEquals(data, Discovery.feedback(liked, pick, 1300))
        val fewer = Discovery.feedback(data, pick, 1500)
        val other = Track("other", "Other", "Third")
        val rows = listOf(a to listOf(song, other))
        assertEquals(other, Discovery.mix(fewer, StatsData(), emptyList(), rows).first().track)
        assertFalse(Discovery.mix(liked.copy(previewIds = listOf(song.id)), StatsData(), emptyList(), rows).any { it.track == song })
    }
}
