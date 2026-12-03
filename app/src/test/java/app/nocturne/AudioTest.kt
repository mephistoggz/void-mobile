package app.nocturne

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import app.nocturne.audio.Blend
import app.nocturne.audio.BlendProcessor
import app.nocturne.audio.Equalizer
import app.nocturne.audio.Leveler
import app.nocturne.audio.ToneProcessor
import app.nocturne.audio.limit
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/** The sound effects, checked on plain numbers: what a tone, a loud song or the end of a song turns into. */
class AudioTest {
    private val rate = 48000

    private fun tone(hz: Double, amplitude: Double, seconds: Double, channels: Int = 2): FloatArray {
        val frames = (seconds * rate).toInt()
        return FloatArray(frames * channels) { i -> (amplitude * sin(2 * PI * hz * (i / channels) / rate)).toFloat() }
    }

    private fun level(x: FloatArray, from: Int = 0): Double {
        var sum = 0.0
        for (i in from until x.size) sum += x[i] * x[i]
        return 10 * log10(sum / (x.size - from))
    }

    @Test fun limiterLeavesNormalSoundAloneAndNeverPassesFullScale() {
        assertEquals(0.5f, limit(0.5f), 0f)
        assertEquals(-0.8f, limit(-0.8f), 0f)
        assertTrue(limit(0.9f) < 0.9f && limit(0.9f) > 0.8f)
        assertTrue(limit(5f) <= 1f && limit(-5f) >= -1f)
    }

    @Test fun flatEqualizerChangesNothing() {
        val eq = Equalizer().apply { configure(rate, 2) }
        val x = tone(440.0, 0.5, 0.2)
        val before = x.copyOf()
        eq.process(x, x.size / 2)
        assertTrue(eq.flat)
        assertArrayEquals(before, x, 0f)
    }

    @Test fun eachBandRaisesItsOwnPartOfTheSound() {
        for (band in Equalizer.BANDS.indices) {
            val eq = Equalizer().apply { configure(rate, 2) }
            eq.set(FloatArray(5) { if (it == band) 8f else 0f })
            val own = eq.response(Equalizer.BANDS[band].toDouble())
            val far = eq.response(Equalizer.BANDS[if (band < 2) 4 else 0].toDouble())
            assertTrue("band $band raises itself ($own dB) over the far end ($far dB)", own - far > 5.0)
        }
    }

    @Test fun equalizerDoesToATonesWhatItsCurveSays() {
        val eq = Equalizer().apply { configure(rate, 2) }
        eq.set(floatArrayOf(6f, 3f, 0f, 0f, -6f))
        for (hz in listOf(60.0, 900.0, 12000.0)) {
            eq.reset()
            val x = tone(hz, 0.25, 1.0)
            val before = level(x, x.size / 2)
            eq.process(x, x.size / 2)
            assertEquals("at $hz Hz", eq.response(hz), level(x, x.size / 2) - before, 0.3)
        }
        // Bass up, treble down: the low tone ends well above the high one.
        assertTrue(eq.response(60.0) - eq.response(12000.0) > 8.0)
    }

    @Test fun cuttingBandsNeedsNoHeadroom() {
        val eq = Equalizer().apply { configure(rate, 2) }
        eq.set(floatArrayOf(0f, 0f, -6f, 0f, 0f))
        assertEquals(0.0, eq.response(60.0), 0.5)
        assertEquals(-6.0, eq.response(910.0), 0.5)
    }

    private fun play(leveler: Leveler, x: FloatArray): FloatArray {
        val block = 4096
        var at = 0
        val part = FloatArray(block * 2)
        while (at < x.size) {
            val n = minOf(part.size, x.size - at)
            System.arraycopy(x, at, part, 0, n)
            leveler.process(part, n / 2)
            System.arraycopy(part, 0, x, at, n)
            at += n
        }
        return x
    }

    @Test fun levelerTurnsALoudSongDownAndAQuietOneUp() {
        val aim = 10 * log10(Leveler.AIM)
        val loud = Leveler().apply { configure(rate, 2); enabled = true }
        val out = play(loud, tone(300.0, 0.7, 30.0))
        assertEquals(aim, level(out, out.size * 2 / 3), 1.0)
        assertTrue(loud.gainDb < -5)

        val quiet = Leveler().apply { configure(rate, 2); enabled = true }
        val soft = tone(300.0, 0.1, 30.0)
        val before = level(soft)
        val raised = play(quiet, soft)
        val gain = level(raised, raised.size * 2 / 3) - before
        assertTrue("raised by $gain dB", gain > 3.0 && gain <= 6.1)
    }

    @Test fun levelerOffIsSilentAboutItAndSilenceDoesNotRaiseTheGain() {
        val off = Leveler().apply { configure(rate, 2) }
        val x = tone(300.0, 0.7, 1.0)
        val before = x.copyOf()
        play(off, x)
        assertTrue(off.idle)
        assertArrayEquals(before, x, 1e-6f)

        val on = Leveler().apply { configure(rate, 2); enabled = true }
        play(on, FloatArray(rate * 2 * 10))
        assertEquals(0.0, on.gainDb, 0.01)
    }

    @Test fun levelerNeverClips() {
        val leveler = Leveler().apply { configure(rate, 2); enabled = true }
        // Ten quiet seconds raise the gain; then the song gets loud all at once.
        val x = tone(200.0, 0.05, 10.0) + tone(200.0, 0.95, 2.0)
        play(leveler, x)
        assertTrue(x.all { abs(it) <= 1f })
    }

    // ---- crossfade ----

    private class Sink {
        var data = ShortArray(0)
        var buffer = ShortArray(0)
        val room = { n: Int -> if (buffer.size < n) ShortArray(n).also { buffer = it } else buffer }
        fun took(n: Int) { data += buffer.copyOf(n) }
    }

    private fun feed(blend: Blend, sink: Sink, value: Short, seconds: Double) {
        var left = (seconds * rate).toInt() * 2
        while (left > 0) {
            val n = minOf(left, 3840)
            sink.took(blend.push(ShortArray(n) { value }, n, sink.room))
            left -= n
        }
    }

    @Test fun withoutCrossfadeSoundPassesStraightThrough() {
        val blend = Blend().apply { configure(rate, 2) }
        val sink = Sink()
        val input = ShortArray(9600) { (it % 2000 - 1000).toShort() }
        sink.took(blend.push(input.copyOf(), input.size, sink.room))
        sink.took(blend.end(another = true, sink.room))
        assertArrayEquals(input, sink.data)
        assertFalse(blend.blending)
    }

    @Test fun theEndOfASongIsLaidOverTheStartOfTheNext() {
        val blend = Blend().apply { configure(rate, 2); seconds = 2 }
        val sink = Sink()
        feed(blend, sink, 8000, 10.0)
        // Sound starts at once, but the last two seconds are still held back.
        assertEquals((10 - 2) * rate * 2, sink.data.size)
        assertTrue(sink.data.all { it == 8000.toShort() })
        sink.took(blend.end(another = true, sink.room))
        assertEquals((10 - 2) * rate * 2, sink.data.size)
        assertTrue(blend.blending)

        feed(blend, sink, -4000, 10.0)
        sink.took(blend.end(another = false, sink.room))
        // Two songs of ten seconds, two of them shared: eighteen seconds in all.
        assertEquals(18 * rate * 2, sink.data.size)
        val start = 8 * rate * 2
        val end = 10 * rate * 2
        // The blend goes from the old song to the new one without a jump.
        assertEquals(8000.0, sink.data[start].toDouble(), 60.0)
        assertEquals(-4000.0, sink.data[end - 1].toDouble(), 60.0)
        var biggestStep = 0
        for (i in start + 2 until end) biggestStep = maxOf(biggestStep, abs(sink.data[i] - sink.data[i - 2]))
        assertTrue("largest step $biggestStep", biggestStep < 20)
        // Half way both are heard at the same strength.
        val middle = sink.data[(start + end) / 2].toDouble()
        assertEquals((8000 - 4000) * sqrt(0.5), middle, 80.0)
        assertTrue(sink.data.drop(end).all { it == (-4000).toShort() })
    }

    @Test fun theFirstSecondsAfterAStartStillPlayAtOnce() {
        val blend = Blend().apply { configure(rate, 2); seconds = 6 }
        val sink = Sink()
        sink.took(blend.push(ShortArray(3840) { 5 }, 3840, sink.room))
        assertEquals(1920, sink.data.size)
    }

    @Test fun aJumpDropsWhatWasHeldBack() {
        val blend = Blend().apply { configure(rate, 2); seconds = 2 }
        val sink = Sink()
        feed(blend, sink, 8000, 5.0)
        blend.end(another = true, sink.room)
        blend.flush(keepTail = true)
        assertTrue(blend.blending)
        blend.flush(keepTail = false)
        assertFalse(blend.blending)
        sink.data = ShortArray(0)
        feed(blend, sink, 100, 1.0)
        assertTrue(sink.data.all { it == 100.toShort() })
    }

    @Test fun aSongShorterThanTheBlendStillPlays() {
        val blend = Blend().apply { configure(rate, 2); seconds = 4 }
        val sink = Sink()
        feed(blend, sink, 3000, 6.0)
        sink.took(blend.end(another = true, sink.room))
        val before = sink.data.size
        feed(blend, sink, 1000, 1.0)
        sink.took(blend.end(another = true, sink.room))
        // The short song is heard at once, under the end of the one before.
        assertTrue(sink.data.size > before && sink.data[before] in 2900..3000)
        feed(blend, sink, -1000, 8.0)
        sink.took(blend.end(another = false, sink.room))
        assertEquals((-1000).toShort(), sink.data.last())
        assertTrue(sink.data.size > (8 + 3) * rate * 2)
    }

    // ---- inside the player ----

    private val format = AudioFormat(rate, 2, C.ENCODING_PCM_16BIT)

    private fun bytes(samples: Int, value: Short): ByteBuffer =
        ByteBuffer.allocateDirect(samples * 2).order(ByteOrder.nativeOrder()).apply {
            repeat(samples) { putShort(value) }
            flip()
        }

    private fun drain(p: androidx.media3.common.audio.AudioProcessor): ShortArray {
        val out = p.output
        val shorts = ShortArray(out.remaining() / 2)
        out.asShortBuffer().get(shorts)
        return shorts
    }

    @Test fun thePlayersOwnSequenceOfCallsBlendsTwoSongs() {
        val blend = Blend().apply { seconds = 1 }
        val p = BlendProcessor(blend)
        assertEquals(format, p.configure(format))
        p.flush()
        var heard = 0
        repeat(50) {
            val input = bytes(9600, 6000)
            p.queueInput(input)
            assertEquals(0, input.remaining())
            heard += drain(p).size
        }
        assertEquals((5 - 1) * rate * 2, heard)
        // The next song is announced while this one still plays, then this one ends.
        p.configure(format)
        p.queueEndOfStream()
        p.queueEndOfStream()
        assertEquals(0, drain(p).size)
        assertTrue(p.isEnded)
        p.flush()
        assertFalse(p.isEnded)
        assertTrue(blend.blending)
        // The player ends and flushes the empty stream once more before the new song's sound comes.
        p.queueEndOfStream()
        assertEquals(0, drain(p).size)
        p.flush()
        assertTrue(blend.blending)
        p.queueInput(bytes(9600, 0))
        val first = drain(p)
        // The new song is silent here, so what is heard is the old one fading out.
        assertTrue(first.isNotEmpty() && first[0] in 5800..6000 && first.last() < first[0])
        // The very last song is played to its end: the player says that nothing follows.
        p.last = true
        p.queueEndOfStream()
        assertTrue(drain(p).isNotEmpty())
        assertTrue(p.isEnded)
    }

    @Test fun anOutputSetUpTwiceAtASongChangeStillBlends() {
        // What a Redmi on Android 16 does between two songs, taken from its own report: the output is
        // configured, ended and flushed, a first sliver of the new song arrives, and then it is
        // configured, ended and flushed again, and ended once more with nothing announced.
        val blend = Blend().apply { seconds = 1 }
        val p = BlendProcessor(blend)
        p.configure(format)
        p.flush()
        repeat(50) { p.queueInput(bytes(9600, 6000)); drain(p) }
        p.configure(format)
        p.queueEndOfStream()
        p.flush()
        assertTrue(blend.blending)
        p.queueInput(bytes(960, 0))
        val sliver = drain(p)
        p.configure(format)
        p.queueEndOfStream()
        assertTrue(p.isEnded)
        p.flush()
        p.queueEndOfStream()
        p.flush()
        assertTrue("the old song is still there to be faded out", blend.blending)
        var heard = sliver.toList()
        repeat(12) { p.queueInput(bytes(9600, 0)); heard = heard + drain(p).toList() }
        // The new song is silent, so all that is heard is the old one going down over its second.
        assertTrue(heard.first() in 5800..6000)
        assertTrue(heard.zipWithNext().all { (a, b) -> b <= a })
        assertTrue(heard.last() < 4500)
        assertFalse(blend.blending)
        // The very last song still plays to its end when the player says nothing follows.
        p.last = true
        p.queueEndOfStream()
        assertTrue(drain(p).isNotEmpty() && p.isEnded)
    }

    @Test fun aSeekRightAfterTheNextSongStartedDropsTheOldOne() {
        val blend = Blend().apply { seconds = 1 }
        val p = BlendProcessor(blend)
        p.configure(format)
        p.flush()
        repeat(20) { p.queueInput(bytes(9600, 6000)); drain(p) }
        p.configure(format)
        p.queueEndOfStream()
        p.flush()
        p.queueInput(bytes(9600, 0))
        drain(p)
        assertTrue(blend.blending)
        p.flush()
        assertFalse(blend.blending)
    }

    @Test fun aSeekInsideThePlayerForgetsTheOldSong() {
        val blend = Blend().apply { seconds = 1 }
        val p = BlendProcessor(blend)
        p.configure(format)
        p.flush()
        repeat(20) { p.queueInput(bytes(9600, 6000)); drain(p) }
        p.flush()
        p.queueInput(bytes(9600, 100))
        assertTrue(drain(p).all { it == 100.toShort() })
        assertFalse(blend.blending)
    }

    @Test fun aSongInAnotherFormatIsPlayedOutInsteadOfBlended() {
        val blend = Blend().apply { seconds = 1 }
        val p = BlendProcessor(blend)
        p.configure(format)
        p.flush()
        repeat(20) { p.queueInput(bytes(9600, 6000)); drain(p) }
        p.configure(AudioFormat(44100, 2, C.ENCODING_PCM_16BIT))
        p.queueEndOfStream()
        assertEquals(rate * 2, drain(p).size)
        p.flush()
        assertFalse(blend.blending)
    }

    @Test fun toneProcessorPassesSoundUntouchedWhenEverythingIsOff() {
        val p = ToneProcessor(Equalizer(), Leveler())
        p.configure(format)
        p.flush()
        val input = bytes(4800, 1234)
        p.queueInput(input)
        assertEquals(0, input.remaining())
        assertTrue(drain(p).let { it.size == 4800 && it.all { v -> v == 1234.toShort() } })
    }

    @Test fun toneProcessorAppliesTheEqualizer() {
        val eq = Equalizer().apply { set(floatArrayOf(0f, 0f, -12f, 0f, 0f)) }
        val p = ToneProcessor(eq, Leveler())
        p.configure(format)
        p.flush()
        val x = tone(910.0, 0.5, 1.0)
        val input = ByteBuffer.allocateDirect(x.size * 2).order(ByteOrder.nativeOrder())
        x.forEach { input.putShort((it * 32767).toInt().toShort()) }
        input.flip()
        p.queueInput(input)
        val out = drain(p)
        val after = FloatArray(out.size) { out[it] / 32768f }
        assertEquals(-12.0, level(after, after.size / 2) - level(x, x.size / 2), 0.6)
    }
}
