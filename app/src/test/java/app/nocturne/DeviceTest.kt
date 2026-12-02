package app.nocturne

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.nocturne.data.Account
import app.nocturne.data.Library
import app.nocturne.data.Track
import app.nocturne.download.DownloadService
import app.nocturne.audio.Blend
import app.nocturne.audio.MixStyle
import app.nocturne.audio.BlendProcessor
import app.nocturne.audio.Equalizer
import app.nocturne.audio.Leveler
import app.nocturne.audio.ToneProcessor
import app.nocturne.data.Covers
import app.nocturne.data.DownloadEntry
import app.nocturne.data.Settings
import app.nocturne.playback.Catalog
import app.nocturne.playback.PlaybackService
import app.nocturne.playback.PlayerWidget
import app.nocturne.ui.Strings
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.widget.FrameLayout
import android.widget.TextView
import org.junit.Assert.assertFalse
import app.nocturne.playback.toMediaItem
import app.nocturne.playback.toTrack
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import java.io.File
import kotlin.random.Random

/** Checks that need Android classes, run in a simulated phone. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class DeviceTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>() as NocturneApp

    @Test
    fun downloadIsFetchedInRangesAndMatchesTheSource() {
        val bytes = Random(7).nextBytes(5 * 1024 * 1024 + 123)
        val ranges = ArrayList<String>()
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val range = request.getHeader("Range") ?: return MockResponse().setResponseCode(400)
                ranges += range
                val (from, to) = range.removePrefix("bytes=").split("-").map { it.toLong() }
                val end = minOf(to, bytes.size - 1L)
                return MockResponse().setResponseCode(206)
                    .setHeader("Content-Range", "bytes $from-$end/${bytes.size}")
                    .setBody(Buffer().write(bytes, from.toInt(), (end - from + 1).toInt()))
            }
        }
        server.start()
        val target = File(app.cacheDir, "ranged.part")
        runBlocking { app.downloads.copy(server.url("/audio").toString(), target, "x") }
        server.shutdown()
        assertEquals(3, ranges.size)
        assertEquals("bytes=0-2097151", ranges.first())
        assertArrayEquals(bytes, target.readBytes())
    }

    @Test
    fun downloadWorksWhenTheServerIgnoresRanges() {
        val bytes = Random(9).nextBytes(300_000)
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody(Buffer().write(bytes)))
        server.start()
        val target = File(app.cacheDir, "whole.part")
        runBlocking { app.downloads.copy(server.url("/audio").toString(), target, "y") }
        server.shutdown()
        assertArrayEquals(bytes, target.readBytes())
    }

    @Test
    fun refusedDownloadFailsInsteadOfSavingAnEmptyFile() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(403))
        server.start()
        val target = File(app.cacheDir, "refused.part")
        val result = runCatching { runBlocking { app.downloads.copy(server.url("/audio").toString(), target, "z") } }
        server.shutdown()
        assertTrue(result.isFailure)
    }

    @Test
    fun playbackServiceStartsRestoresItsQueueAndStops() {
        val track = Track("gAjR4_CbPpQ", "Harder, Better, Faster, Stronger", "Daft Punk", album = "Discovery", duration = 224.0, setId = "S")
        File(app.filesDir, "queue.json").writeText(
            """{"tracks":[{"id":"gAjR4_CbPpQ","title":"Harder, Better, Faster, Stronger","artist":"Daft Punk"}],"index":0,"position":42000}"""
        )
        val controller = Robolectric.buildService(PlaybackService::class.java).create()
        assertNotNull(controller.get())
        controller.destroy()
        // What was restored is written back when the service stops.
        assertTrue(File(app.filesDir, "queue.json").readText().contains("gAjR4_CbPpQ"))

        val item = track.toMediaItem()
        assertEquals("nocturne://track/gAjR4_CbPpQ", item.localConfiguration?.uri.toString())
        assertEquals(track, item.toTrack())
        val local = Track("local:ab", "File", "Me", file = "content://media/1", cover = "file:///art.jpg")
        assertEquals("content://media/1", local.toMediaItem().localConfiguration?.uri.toString())
        assertEquals(local, local.toMediaItem().toTrack())
    }

    @Test
    fun downloadServiceStartsWithoutDownloads() {
        val controller = Robolectric.buildService(DownloadService::class.java).create()
        assertNotNull(controller.get())
        controller.destroy()
    }

    @Test
    fun libraryIsSavedAndReadBack() {
        val file = File(app.cacheDir, "lib-test.json").apply { delete() }
        val library = Library(file)
        val track = Track("gAjR4_CbPpQ", "Song", "Artist")
        assertTrue(library.toggleFavorite(track))
        val list = library.createPlaylist("Mine", listOf(track))
        library.recordPlayed(track)
        Thread.sleep(600)
        val again = Library(file).data
        assertEquals(listOf("gAjR4_CbPpQ"), again.favorites)
        assertEquals(listOf("gAjR4_CbPpQ"), again.history)
        assertEquals("Mine", again.lists.first { it.id == list }.name)
        assertEquals(6, again.lists.size)
    }

    @Test
    fun sessionCookieIsOnlyAcceptedWhenItCanSignRequests() {
        assertNull(Account.parse("VISITOR_INFO1_LIVE=abc; YSC=def"))
        assertEquals("xyz", Account.parse("SID=1; SAPISID=xyz; HSID=2")?.sapisid)
        assertEquals("p3", Account.parse("__Secure-3PAPISID=p3")?.sapisid)
    }

    @Test
    fun soundSettingsAreKeptAcrossRestarts() {
        Settings(app).update {
            it.copy(equalizer = true, eqPreset = "custom", eqGains = listOf(6f, 3f, 0f, -2f, 4f), normalize = true, crossfade = 7, autoUpdate = false, skippedVersion = "1.3.0")
        }
        val again = Settings(app).value
        assertTrue(again.equalizer && again.normalize)
        assertEquals("custom", again.eqPreset)
        assertEquals(listOf(6f, 3f, 0f, -2f, 4f), again.eqGains)
        assertEquals(7, again.crossfade)
        assertFalse(again.autoUpdate)
        assertEquals("1.3.0", again.skippedVersion)
    }

    @Test
    fun theChosenSquareOfAPictureBecomesTheCover() {
        val library = Library(File(app.cacheDir, "lib-cover.json").apply { delete() })
        val covers = Covers(app, library)
        val list = library.createPlaylist("Mine")
        // Left half red, right half blue.
        val picture = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
        for (x in 0 until 400) for (y in 0 until 200) picture.setPixel(x, y, if (x < 200) Color.RED else Color.BLUE)
        assertTrue(covers.save(list, picture, 200, 0, 200))
        val saved = BitmapFactory.decodeFile(covers.fileFor(list)!!.path)
        assertEquals(200, saved.width)
        assertEquals(200, saved.height)
        val pixel = saved.getPixel(100, 100)
        assertTrue("the right half was kept", Color.blue(pixel) > 200 && Color.red(pixel) < 60)
        // A square that reaches past the picture is pulled back inside instead of failing.
        assertTrue(covers.save(list, picture, 350, 150, 500))
        assertEquals(50, BitmapFactory.decodeFile(covers.fileFor(list)!!.path).width)

        // A picture file is read back whole for the crop page.
        val file = File(app.cacheDir, "photo.png")
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val loaded = covers.load(Uri.fromFile(file))
        assertEquals(400, loaded?.width)
        assertEquals(200, loaded?.height)
    }

    @Test
    fun widgetShowsTheSongAndItsButtons() {
        val idle = PlayerWidget.views(app).apply(app, FrameLayout(app))
        assertEquals("Void", idle.findViewById<TextView>(R.id.widget_title).text.toString())
        PlayerWidget.show(app, PlayerWidget.Now("id", "Nightcall", "Kavinsky", playing = true))
        val shown = PlayerWidget.views(app).apply(app, FrameLayout(app))
        assertEquals("Nightcall", shown.findViewById<TextView>(R.id.widget_title).text.toString())
        assertEquals("Kavinsky", shown.findViewById<TextView>(R.id.widget_artist).text.toString())
        assertNotNull(shown.findViewById<android.view.View>(R.id.widget_play))
        val tile = PlayerWidget.tile(Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) })
        assertEquals(168, tile.width)
        // The corners are cut away, the middle is the picture.
        assertEquals(0, Color.alpha(tile.getPixel(0, 0)))
        assertEquals(Color.GREEN, tile.getPixel(84, 84))
        PlayerWidget.show(app, null)
    }

    @Test
    fun theCarSeesTheLibraryAndASongPlaysItsWholeList() {
        val library = Library(File(app.cacheDir, "lib-car.json").apply { delete() })
        val a = Track("aaaaaaaaaaa", "First", "One")
        val b = Track("bbbbbbbbbbb", "Second", "Two")
        val c = Track("ccccccccccc", "Third", "Three")
        library.toggleFavorite(a)
        library.toggleFavorite(b)
        val mine = library.createPlaylist("Road", listOf(a, b, c))
        library.change { it.copy(downloads = mapOf(c.id to DownloadEntry(c.id, "c.m4a", at = 5))) }
        val catalog = Catalog({ library.data }, { false }, { Strings(turkish = true) })

        val top = catalog.children(Catalog.ROOT)!!
        assertEquals(listOf("Favoriler", "İndirilenler", "Son dinlenen şarkılar", "Çalma listeleri"), top.map { it.mediaMetadata.title.toString() })
        assertTrue(top.all { it.mediaMetadata.isBrowsable == true && it.mediaMetadata.isPlayable == false })

        val favorites = catalog.children(Catalog.FAVORITES)!!
        assertEquals(listOf("Second", "First"), favorites.map { it.mediaMetadata.title.toString() })
        assertTrue(favorites.all { it.mediaMetadata.isPlayable == true })
        assertEquals(listOf("Third"), catalog.children(Catalog.DOWNLOADS)!!.map { it.mediaMetadata.title.toString() })

        val lists = catalog.children(Catalog.LISTS)!!
        val road = lists.first { it.mediaMetadata.title.toString() == "Road" }
        assertEquals(Catalog.LIST + mine, road.mediaId)
        val songs = catalog.children(road.mediaId)!!
        assertEquals(3, songs.size)
        // Picking the second song of the list queues the whole list and starts there.
        val (queue, start) = catalog.queueFor(songs[1].mediaId)!!
        assertEquals(listOf(a, b, c), queue)
        assertEquals(1, start)
        assertEquals("Second", catalog.item(songs[1].mediaId)?.mediaMetadata?.title.toString())
        assertEquals(road.mediaId, catalog.item(road.mediaId)?.mediaId)

        // Things that are not in the tree are simply not found.
        assertNull(catalog.children("void:list|nope"))
        assertNull(catalog.queueFor("aaaaaaaaaaa"))
        assertNull(catalog.queueFor(Catalog.PLAY + mine + "|zzzzzzzzzzz"))
    }

    /** The real audio output of the player, fed two songs the way the player feeds it. */
    @Test
    fun theRealAudioOutputBlendsOneSongIntoTheNext() {
        val heard = java.io.ByteArrayOutputStream()
        val listener = org.robolectric.shadows.ShadowAudioTrack.OnAudioDataWrittenListener { _, data, _ -> heard.write(data) }
        org.robolectric.shadows.ShadowAudioTrack.addAudioDataListener(listener)
        val blend = Blend().apply { seconds = 1 }
        val sink = androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(app)
            .setAudioProcessors(
                arrayOf(
                    ToneProcessor(Equalizer(), Leveler()),
                    BlendProcessor(blend),
                )
            ).build()
        val format = androidx.media3.common.Format.Builder()
            .setSampleMimeType(androidx.media3.common.MimeTypes.AUDIO_RAW)
            .setPcmEncoding(androidx.media3.common.C.ENCODING_PCM_16BIT).setChannelCount(2).setSampleRate(44100).build()
        var timeUs = 0L
        fun song(value: Short, tenths: Int) {
            repeat(tenths) {
                val buffer = java.nio.ByteBuffer.allocateDirect(4410 * 4).order(java.nio.ByteOrder.nativeOrder())
                repeat(4410 * 2) { buffer.putShort(value) }
                buffer.flip()
                var tries = 0
                while (!sink.handleBuffer(buffer, timeUs, 1)) check(++tries < 1000) { "the output never took the sound" }
                timeUs += 100_000
            }
        }
        sink.configure(format, 0, null)
        sink.play()
        song(8000, 30)
        // The player announces the next song's format, then simply keeps handing over sound.
        sink.configure(format, 0, null)
        sink.handleDiscontinuity()
        song(-4000, 30)
        sink.playToEndOfStream()
        var tries = 0
        while (!sink.isEnded && tries++ < 200) sink.playToEndOfStream()
        org.robolectric.shadows.ShadowAudioTrack.removeAudioDataListener(listener)
        sink.reset()

        val samples = java.nio.ByteBuffer.wrap(heard.toByteArray()).order(java.nio.ByteOrder.nativeOrder()).asShortBuffer()
        val all = ShortArray(samples.remaining()).also { samples.get(it) }
        // Three seconds and three seconds, one of them shared.
        assertEquals(5 * 44100 * 2, all.size)
        val start = 2 * 44100 * 2
        val end = 3 * 44100 * 2
        // The output itself fades in over the first instant after a start; after that the song is untouched.
        assertTrue(all.slice(8820 until start).all { it == 8000.toShort() })
        assertTrue(all.drop(end).all { it == (-4000).toShort() })
        // In between the old song sinks as the new one rises, with no jump anywhere.
        assertTrue(all[start] in 7900..8000 && all[end - 1] in -4000..-3900)
        var step = 0
        for (i in start + 2 until end) step = maxOf(step, kotlin.math.abs(all[i] - all[i - 2]))
        assertTrue("largest step $step", step < 20)
    }

    /** The smart transition through the same real output: nothing is lost, repeated or left hanging. */
    @Test
    fun theRealAudioOutputMixesTwoSongsTheSmartWay() {
        val rate = 44100
        // A kick on every beat over a held note; the second song a little faster.
        fun song(bpm: Double, seconds: Int, hz: Double): ShortArray {
            val x = ShortArray(seconds * rate * 2)
            val beat = 60.0 / bpm
            for (f in 0 until seconds * rate) {
                val t = f.toDouble() / rate
                val s = t % beat
                val kick = if (s < 0.18) 0.5 * Math.exp(-s * 22) * Math.sin(2 * Math.PI * (55 + 60 * Math.exp(-s * 40)) * s) else 0.0
                val v = ((kick + 0.12 * Math.sin(2 * Math.PI * hz * t)) * 30000).toInt().toShort()
                x[f * 2] = v
                x[f * 2 + 1] = v
            }
            return x
        }
        val a = song(120.0, 22, 220.0)
        val b = song(124.0, 16, 330.0)
        for (worker in listOf<java.util.concurrent.Executor?>(java.util.concurrent.Executor { it.run() }, null)) {
            val heard = java.io.ByteArrayOutputStream()
            val listener = org.robolectric.shadows.ShadowAudioTrack.OnAudioDataWrittenListener { _, data, _ -> heard.write(data) }
            org.robolectric.shadows.ShadowAudioTrack.addAudioDataListener(listener)
            val blend = (if (worker != null) Blend(worker) else Blend()).apply { seconds = 8; smart = true }
            val sink = androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(app)
                .setAudioProcessors(arrayOf(ToneProcessor(Equalizer(), Leveler()), BlendProcessor(blend))).build()
            val format = androidx.media3.common.Format.Builder()
                .setSampleMimeType(androidx.media3.common.MimeTypes.AUDIO_RAW)
                .setPcmEncoding(androidx.media3.common.C.ENCODING_PCM_16BIT).setChannelCount(2).setSampleRate(rate).build()
            var timeUs = 0L
            fun feed(samples: ShortArray) {
                var at = 0
                while (at < samples.size) {
                    val n = minOf(8820, samples.size - at)
                    val buffer = java.nio.ByteBuffer.allocateDirect(n * 2).order(java.nio.ByteOrder.nativeOrder())
                    buffer.asShortBuffer().put(samples, at, n)
                    buffer.limit(n * 2)
                    var tries = 0
                    while (!sink.handleBuffer(buffer, timeUs, 1)) check(++tries < 1000) { "the output never took the sound" }
                    timeUs += 100_000
                    at += n
                    // The second run has the study done on its own thread, as on a phone: leave it time.
                    if (worker == null) Thread.sleep(2)
                }
            }
            sink.configure(format, 0, null)
            sink.play()
            feed(a)
            sink.configure(format, 0, null)
            sink.handleDiscontinuity()
            feed(b)
            sink.playToEndOfStream()
            var tries = 0
            while (!sink.isEnded && tries++ < 400) sink.playToEndOfStream()
            org.robolectric.shadows.ShadowAudioTrack.removeAudioDataListener(listener)
            sink.reset()

            val samples = java.nio.ByteBuffer.wrap(heard.toByteArray()).order(java.nio.ByteOrder.nativeOrder()).asShortBuffer()
            val all = ShortArray(samples.remaining()).also { samples.get(it) }
            val seconds = all.size / 2.0 / rate
            // Shorter than the two songs end to end by the stretch they share, and by no more than that allows.
            assertTrue("$seconds s came out", seconds in 27.5..37.6)
            val d = blend.lastDecision
            if (worker != null) {
                assertNotNull(d)
                assertEquals(MixStyle.Beat, d!!.style)
                val expected = (a.size + b.size) / 2.0 / rate - (d.end - d.start)
                assertEquals(expected, seconds, 0.35)
            }
            // The first song opens untouched, and the second one closes untouched.
            assertTrue((8820 until 4 * rate).all { all[it] == a[it] })
            assertTrue((1 until 4 * rate).all { all[all.size - it] == b[b.size - it] })
            // No stretch of silence anywhere in the middle.
            var quiet = 0
            var longest = 0
            for (i in 0 until all.size step 2) {
                quiet = if (kotlin.math.abs(all[i].toInt()) < 40) quiet + 1 else 0
                longest = maxOf(longest, quiet)
            }
            assertTrue("a gap of ${longest * 1000 / rate} ms", longest < rate / 20)
        }
    }
}
