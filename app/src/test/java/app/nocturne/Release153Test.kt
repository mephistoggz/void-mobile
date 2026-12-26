package app.nocturne

import app.nocturne.data.*
import app.nocturne.net.*
import app.nocturne.playback.PlayerWidget
import app.nocturne.ui.PlaybackDeadline
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.*

class Release153Test {
    @Test fun leavingCancelsRadioRequest() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Boolean>()
        val client = okhttp3.OkHttpClient.Builder().addInterceptor { chain ->
            started.complete(Unit)
            val until = System.nanoTime() + 3_000_000_000L
            while (!chain.call().isCanceled() && System.nanoTime() < until) Thread.sleep(10)
            stopped.complete(chain.call().isCanceled())
            throw java.io.IOException("Simulated stalled radio")
        }.build()
        try {
            val job = launch { Innertube(client).related("example1234") }
            withTimeout(4000) { started.await() }
            job.cancelAndJoin()
            assertTrue(withTimeout(4000) { stopped.await() })
        } finally { client.dispatcher.executorService.shutdown() }
    }

    @Test fun reentryKeepsOnlyFreshMatchingSessions() {
        val history = listOf(Track("one","Song","Artist"))
        val ids = listOf("one")
        val cache = app.nocturne.ui.UpcomingFeed(FeedMode.Clip,ids,history,100L,emptyList())
        assertTrue(cache.reusable(FeedMode.Clip,ids,history,101))
        assertFalse(cache.reusable(FeedMode.Amv,ids,history,101))
        assertFalse(cache.reusable(FeedMode.Clip,ids,history.toMutableList(),101))
        assertFalse(cache.reusable(FeedMode.Clip,ids,history,180101))
        assertFalse(cache.reusable(FeedMode.Clip,listOf("two"),history,102))
    }

    @Test fun failedCandidatesDoNotExtendDeadline() {
        val timer = PlaybackDeadline(800)
        for (time in 800L..12799L step 350) assertFalse(timer.expired(time))
        assertTrue(timer.expired(12800))
    }

    @Test fun pauseAndRealProgressExtendDeadline() {
        val timer = PlaybackDeadline(0)
        timer.suspended = true
        assertFalse(timer.expired(90000))
        timer.suspended = false
        assertFalse(timer.expired(100000))
        timer.progress(100001)
        assertFalse(timer.expired(112000))
        assertTrue(timer.expired(112001))
    }

    @Test fun landscapeOnlyForClips() {
        val wide = Streams.Video("example",720,"video/mp4",true,1280,720)
        val tall = wide.copy(width=720,height=1280)
        assertEquals(wide, Streams.forPlayback(listOf(wide),720,FeedMode.Clip))
        assertEquals(tall, Streams.forPlayback(listOf(wide,tall),720,FeedMode.Clip))
        assertNull(Streams.forPlayback(listOf(wide),720,FeedMode.Amv))
    }

    @Test fun unofficialVerticalDoesNotWin() {
        val track = Track("origin","Night Ride","Snow Road", duration=210.0)
        val fake = track.copy(id="fan", title="Snow Road - Night Ride Official Vertical Video",artist="Fan Group")
        val real = track.copy(id="real", title="Night Ride (Official Video)",artist="SnowRoadVEVO")
        assertEquals(listOf(real), ClipMatch.ranked(track,FeedMode.Clip,listOf(fake,real)))
    }

    @Test fun verticalGestureUsesPhysicalDistance() {
        assertEquals(1,app.nocturne.ui.swipeDirection(-140f,2f))
        assertEquals(-1,app.nocturne.ui.swipeDirection(140f,2f))
        assertEquals(0,app.nocturne.ui.swipeDirection(40f,2f))
    }

    @Test fun canvasDoesNotDependOnAudioPosition() {
        val t = Track("a","Song","Artist")
        val source = Streams.Video("example",480,"video/mp4",true,854,480)
        val cache = app.nocturne.ui.CanvasMemory(t.id,app.nocturne.playback.Film(t,source),500)
        assertTrue(cache.valid("a",16000))
        assertTrue(cache.valid("a",250000))
        assertFalse(cache.valid("other",16000))
        assertFalse(cache.valid("a",301000))
    }

    @Test fun canvasMetadataAndCrop() {
        val song = Track("test","Blinding Lights","The Weeknd",duration=200.0)
        val official = Track("4NRXx6U8ABQ","The Weeknd - Blinding Lights (Official Video)","The Weeknd",duration=263.0)
        assertEquals(official, ClipMatch.best(song, FeedMode.Clip,listOf(official)))
        val (x,y) = app.nocturne.ui.cropFactors(9f/16,16f/9)
        assertTrue(x > 3f && y == 1f)
        assertEquals(1f to 1f,app.nocturne.ui.cropFactors(9f/16,9f/16))
    }

    @Test fun recommendationsAreNotHistory() {
        fun shelf(name:String) = Json.parseToJsonElement("""
            {"musicCarouselShelfRenderer":{"header":{"musicCarouselShelfBasicHeaderRenderer":{"title":{"simpleText":"$name"}}},
            "contents":[{"musicTwoRowItemRenderer":{"title":{"simpleText":"Test"},
            "navigationEndpoint":{"browseEndpoint":{"browseId":"VLPL1234"}}}}]}}
        """)
        assertTrue(Innertube.recentPlaylists(shelf("Suggested"),false).isEmpty())
        assertEquals("VLPL1234",Innertube.recentPlaylists(shelf("Yeniden dinle"),false).single().id)
    }

    @Test fun resizeAcrossAllShapes() {
        for ((w,h,layout) in listOf(Triple(55,55,R.layout.widget_dot),Triple(124,55,R.layout.widget_mini),
            Triple(270,55,R.layout.widget_player),Triple(130,125,R.layout.widget_cover),
            Triple(270,130,R.layout.widget_wide),Triple(200,290,R.layout.widget_portrait),
            Triple(290,290,R.layout.widget_square))) assertEquals(layout,PlayerWidget.layoutFor(w,h))
    }
}
