package app.nocturne

import app.nocturne.data.*
import app.nocturne.net.*
import app.nocturne.playback.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class VerticalFeedTest {
    private val hd = Streams.Video("example", 720, "video/mp4", true, 720, 1280)
    private val sd = hd.copy(width = 480, height = 854, quality = 480)
    private val song = Track("source", "Midnight City", "M83", duration = 240.0)

    @Test fun realDimensionsAreRequired() {
        val wrong = listOf(hd.copy(width = 1280, height = 720), hd.copy(height = 720),
            hd.copy(width = 0, height = 0), sd.copy(width = 360))
        for (mode in listOf(FeedMode.Clip, FeedMode.Amv))
            assertNull(Streams.portrait(wrong, 720, mode))
        assertNull(Streams.portrait(listOf(sd), 720, FeedMode.Amv))
        assertEquals(hd, Streams.portrait(listOf(sd, hd), 480, FeedMode.Amv))
        assertEquals(sd, Streams.portrait(listOf(sd, hd), 480, FeedMode.Clip))
        assertEquals(hd, Streams.portrait(listOf(sd, hd), 720, FeedMode.Clip))
    }

    @Test fun likesBreakRelevanceOrderOnlyInAmv() {
        val first = Film(song, hd)
        val next = Film(song.copy(id = "next"), hd.copy(likes = 540))
        val best = Film(song.copy(id = "best"), hd.copy(likes = 1540))
        assertEquals(best, selectFilm(FeedMode.Amv, listOf(first, next, best)))
        assertEquals(first, selectFilm(FeedMode.Clip, listOf(first, next, best)))
        assertEquals(first, selectFilm(FeedMode.Amv, listOf(first, next.copy(video = hd))))
        assertNull(selectFilm(FeedMode.Amv, emptyList()))
    }

    @Test fun shortsAreOnlyUsedByFlow() {
        val response = Json.parseToJsonElement("""[
          {"shortsLockupViewModel":{"onTap":{"innertubeCommand":{"reelWatchEndpoint":{"videoId":"abcdefghijk"}}},
            "overlayMetadata":{"primaryText":{"content":"M83 Midnight City #AMV"}}}},
          {"reelItemRenderer":{"videoId":"lmnopqrstuv","headline":{"simpleText":"Other song #AMV"}}}
        ]""")
        assertTrue(Innertube.youtubeTracks(response).isEmpty())
        val shorts = Innertube.youtubeTracks(response, true)
        assertEquals(2, shorts.size)
        assertTrue(shorts.all { it.isShort })
        assertEquals("abcdefghijk", ClipMatch.best(song, FeedMode.Amv, shorts)?.id)
        assertNull(ClipMatch.best(song, FeedMode.Clip, shorts))
    }

    @Test fun onlyTenFutureItemsEvenWithSimultaneousResults() {
        var count = 0
        for (page in 0..120) {
            repeat(30) { if (hasVideoRoom(page, count)) count++ }
            assertEquals(10, count - page - 1)
            assertFalse(hasVideoRoom(page, count))
        }
    }
}
