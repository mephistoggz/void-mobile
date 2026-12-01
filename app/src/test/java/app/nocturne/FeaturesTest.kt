package app.nocturne

import androidx.compose.ui.geometry.Offset
import app.nocturne.net.Updates
import app.nocturne.playback.SleepTimer
import app.nocturne.ui.CropMath
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The update check, the sleep timer and the cover crop, checked on plain numbers and text. */
class FeaturesTest {
    @Test fun versionsAreComparedNumberByNumber() {
        assertTrue(Updates.newer("1.2.0", "1.1.0"))
        assertTrue(Updates.newer("1.10.0", "1.9.3"))
        assertTrue(Updates.newer("v2.0", "1.9.9"))
        assertFalse(Updates.newer("1.2", "1.2.0"))
        assertFalse(Updates.newer("1.1.9", "1.2.0"))
        assertFalse(Updates.newer("", "1.0.0"))
    }

    @Test fun onlyANewerVersionWithASafeAddressIsOffered() {
        val file = """{"version":"1.3.0","apk":"https://example.org/Void-Android-1.3.0.apk","notes":"Faster.","notes_tr":"Daha hızlı."}"""
        val release = Updates.parse(file, "1.2.0", turkish = true)
        assertEquals("1.3.0", release?.version)
        assertEquals("https://example.org/Void-Android-1.3.0.apk", release?.url)
        assertEquals("Daha hızlı.", release?.notes)
        assertEquals("Faster.", Updates.parse(file, "1.2.0", turkish = false)?.notes)
        // The same or an older version is no news.
        assertNull(Updates.parse(file, "1.3.0", turkish = false))
        assertNull(Updates.parse(file, "2.0.0", turkish = false))
        // Anything that is not a plain https address is refused, and so is a page that is not the file.
        assertNull(Updates.parse("""{"version":"9.0","apk":"http://example.org/a.apk"}""", "1.0", false))
        assertNull(Updates.parse("""{"version":"9.0"}""", "1.0", false))
        assertNull(Updates.parse("<html>404</html>", "1.0", false))
    }

    @Test fun theCheckReadsTheFileFromTheNetwork() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""{"version":"1.2.1","apk":"https://example.org/x.apk"}"""))
        server.enqueue(MockResponse().setResponseCode(404))
        server.start()
        val http = OkHttpClient()
        val address = server.url("/version.json").toString()
        assertNotNull(runBlocking { Updates.check(http, address, "1.2.0", false) })
        assertTrue(runCatching { runBlocking { Updates.check(http, address, "1.2.0", false) } }.isFailure)
        server.shutdown()
    }

    @Test fun sleepTimerCountsDownOnItsOwnClock() {
        var clock = 1_000L
        val timer = SleepTimer { clock }
        assertNull(timer.state.value)
        timer.start(30)
        val sleep = timer.state.value!!
        assertEquals(30 * 60_000L, timer.remaining(sleep))
        clock += 29 * 60_000L
        assertEquals(60_000L, timer.remaining(sleep))
        clock += 5 * 60_000L
        assertEquals(0L, timer.remaining(sleep))
        timer.endOfSong()
        assertTrue(timer.state.value!!.endOfSong)
        timer.cancel()
        assertNull(timer.state.value)
    }

    @Test fun theFadeGoesSmoothlyDownToSilence() {
        assertEquals(1f, SleepTimer.volume(SleepTimer.FADE_MS), 0f)
        assertEquals(1f, SleepTimer.volume(SleepTimer.FADE_MS * 3), 0f)
        assertEquals(0f, SleepTimer.volume(0), 0f)
        var last = 1f
        for (left in SleepTimer.FADE_MS downTo 0 step 500) {
            val v = SleepTimer.volume(left)
            assertTrue(v <= last && last - v < 0.04f)
            last = v
        }
    }

    @Test fun aPictureAlwaysCoversTheCropFrame() {
        // A wide photo, 4000 by 2000, behind a frame 500 pixels wide.
        val math = CropMath(4000, 2000, 500f)
        assertEquals(0.25f, math.base, 0f)
        // Untouched, the middle square is taken.
        assertEquals(Triple(1000, 0, 2000), math.source(1f, Offset.Zero))
        // It cannot be dragged so far that the frame shows an empty edge, and not up or down at all.
        assertEquals(Offset(250f, 0f), math.offset(900f, 300f, 1f))
        assertEquals(Triple(0, 0, 2000), math.source(1f, math.offset(900f, 0f, 1f)))
        assertEquals(Triple(2000, 0, 2000), math.source(1f, math.offset(-900f, 0f, 1f)))
        // Zoomed in twice, half as much of the picture fills the frame and there is room to move up and down.
        assertEquals(Triple(1500, 500, 1000), math.source(2f, Offset.Zero))
        assertEquals(Offset(0f, 250f), math.offset(0f, 400f, 2f))
        assertEquals(Triple(1500, 0, 1000), math.source(2f, Offset(0f, 250f)))
        // The zoom has limits at both ends.
        assertEquals(1f, math.scale(0.3f), 0f)
        assertEquals(CropMath.MAX_SCALE, math.scale(40f), 0f)
    }

    @Test fun theCropNeverReachesOutsideThePicture() {
        val math = CropMath(301, 997, 333f)
        for (scale in listOf(1f, 1.7f, 5f)) for (x in listOf(-5000f, 0f, 5000f)) for (y in listOf(-5000f, 13f, 5000f)) {
            val (left, top, side) = math.source(scale, math.offset(x, y, scale))
            assertTrue(left >= 0 && top >= 0 && side >= 1 && left + side <= 301 && top + side <= 997)
        }
    }
}
