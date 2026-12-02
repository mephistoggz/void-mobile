package app.nocturne

import app.nocturne.audio.Analysis
import app.nocturne.audio.Blend
import app.nocturne.audio.Features
import app.nocturne.audio.MixStyle
import app.nocturne.audio.Mixing
import app.nocturne.audio.Stretch
import app.nocturne.audio.VoiceHint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Executor
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/** The smart transition, tried on sound made here: drum patterns at known tempos, chords in known keys. */
class MixTest {
    private val rate = 48000

    /**
     * A bar of a simple dance track: a kick on every beat, a hat between beats, and a chord held
     * underneath. [tick] is the pitch of a short blip on each beat, which lets a test find the
     * beats of one song inside a mix of two.
     */
    private fun song(
        bpm: Double, seconds: Double, chord: DoubleArray = doubleArrayOf(261.63, 329.63, 392.0), tick: Double = 0.0,
        firstBeat: Double = 0.0, seed: Int = 1,
    ): ShortArray {
        val frames = (seconds * rate).toInt()
        val x = FloatArray(frames)
        val beat = 60.0 / bpm
        val random = Random(seed)
        var t = firstBeat
        while (t < seconds) {
            val at = (t * rate).toInt()
            for (i in 0 until (0.18 * rate).toInt()) {
                if (at + i >= frames) break
                val s = i.toDouble() / rate
                x[at + i] += (0.55 * exp(-s * 22) * sin(2 * PI * (55 + 60 * exp(-s * 40)) * s)).toFloat()
                if (tick > 0 && s < 0.03) x[at + i] += (0.25 * sin(2 * PI * tick * s)).toFloat()
            }
            val hat = ((t + beat / 2) * rate).toInt()
            for (i in 0 until (0.04 * rate).toInt()) {
                if (hat + i >= frames) break
                x[hat + i] += (0.12 * exp(-i.toDouble() / rate * 90) * (random.nextFloat() * 2 - 1)).toFloat()
            }
            t += beat
        }
        for (i in 0 until frames) {
            val s = i.toDouble() / rate
            var c = 0.0
            for (f in chord) c += sin(2 * PI * f * s) + 0.5 * sin(2 * PI * 2 * f * s)
            x[i] += (0.05 * c).toFloat()
        }
        return ShortArray(frames * 2) { (x[it / 2].coerceIn(-1f, 1f) * 30000).toInt().toShort() }
    }

    private fun study(samples: ShortArray): Features = Analysis.study(samples, samples.size, 2, rate)

    @Test fun theBeatIsFoundAtTheRightSpeedAndPlace() {
        for (bpm in listOf(92.0, 100.0, 120.0, 128.0, 140.0, 174.0)) {
            val f = study(song(bpm, 12.0, firstBeat = 0.21))
            val found = f.bpm
            // A count at half or double the speed is the same beat.
            val ratio = listOf(found / bpm, found / bpm * 2, found / bpm / 2).minByOrNull { abs(it - 1) }!!
            assertEquals("tempo of $bpm read as $found", 1.0, ratio, 0.012)
            assertTrue("beat of $bpm is clear enough: ${f.beatTrust}", f.beatTrust > 0.2)
            val period = 60.0 / bpm / (if (found > bpm * 1.5) 2 else 1)
            val off = ((f.beatAt - 0.21) % period + period) % period
            assertTrue("beat of $bpm found ${minOf(off, period - off)} s away", minOf(off, period - off) < 0.03)
        }
    }

    @Test fun aShortOpeningIsEnoughToReadTheBeat() {
        val f = study(song(126.0, Mixing.LOOK, firstBeat = 0.1))
        assertEquals(126.0, f.bpm, 2.0)
    }

    @Test fun soundWithoutABeatHasNone() {
        val pad = ShortArray(rate * 2 * 8) { (6000 * sin(2 * PI * 220 * (it / 2) / rate)).toInt().toShort() }
        val f = study(pad)
        assertTrue("trust ${f.beatTrust}", f.beatTrust < 0.15)
    }

    @Test fun theKeyIsHeardFromTheNotes() {
        // C major, then A minor (its relative), then F sharp major, as far from C as a key can be.
        val c = study(song(120.0, 10.0, doubleArrayOf(261.63, 329.63, 392.0, 523.25)))
        val a = study(song(120.0, 10.0, doubleArrayOf(220.0, 261.63, 329.63, 440.0)))
        val fs = study(song(120.0, 10.0, doubleArrayOf(185.0, 233.08, 277.18, 369.99)))
        assertTrue("C major read as ${c.key}", Analysis.keyDistance(c.key, 0) <= 1)
        assertTrue("A minor read as ${a.key}", Analysis.keyDistance(a.key, 21) <= 1)
        assertTrue("F sharp read as ${fs.key}", Analysis.keyDistance(fs.key, 6) <= 1)
        assertTrue(Analysis.keyDistance(c.key, fs.key) >= 4)
    }

    @Test fun keysAreCloseWhenTheyShareTheirNotes() {
        assertEquals(0, Analysis.keyDistance(0, 21))   // C major and A minor
        assertEquals(1, Analysis.keyDistance(0, 7))    // C and G
        assertEquals(1, Analysis.keyDistance(0, 5))    // C and F
        assertEquals(6, Analysis.keyDistance(0, 6))    // C and F sharp
        assertEquals(1, Analysis.keyDistance(-1, 3))   // unknown counts as neither good nor bad
    }

    @Test fun silenceAroundASongIsMeasured() {
        val quiet = ShortArray(rate * 2)
        val f = study(quiet + song(120.0, 6.0) + quiet + quiet)
        assertEquals(1.0, f.silentHead, 0.15)
        assertEquals(2.0, f.silentTail, 0.15)
    }

    @Test fun aFadeOutIsRecognised() {
        val s = song(110.0, 14.0)
        // The last five seconds sink away.
        val from = 9 * rate * 2
        for (i in from until s.size) s[i] = (s[i] * (1.0 - (i - from).toDouble() / (s.size - from)).let { it * it * it }).toInt().toShort()
        val f = study(s)
        assertTrue("quiet close ${f.quietClose}", f.quietClose in 1.0..3.5)
        assertEquals(0.0, study(song(110.0, 14.0)).quietClose, 0.25)
    }

    @Test fun stretchingChangesTheSpeedButNotThePitch() {
        val tone = ShortArray(rate * 2 * 4) { (9000 * sin(2 * PI * 440 * (it / 2) / rate)).toInt().toShort() }
        val out = Stretch.run(tone, tone.size, 2, rate, 1.06)
        assertEquals(tone.size / 1.06, out.size.toDouble(), 2000.0)
        var crossings = 0
        for (i in 2 until out.size step 2) if (out[i - 2] < 0 && out[i] >= 0) crossings++
        assertEquals(440.0, crossings / (out.size / 2.0 / rate), 3.0)
        // No holes and no bursts: the loudness stays where it was.
        var low = Double.MAX_VALUE
        var high = 0.0
        for (w in 1 until out.size / 2 / 960 - 1) {
            var sum = 0.0
            for (i in w * 960 until (w + 1) * 960) sum += out[i * 2].toDouble() * out[i * 2]
            val rms = Math.sqrt(sum / 960)
            low = minOf(low, rms); high = maxOf(high, rms)
        }
        assertTrue("level between $low and $high", low > 5600 && high < 7200)

        val faster = study(Stretch.run(song(120.0, 10.0), rate * 2 * 10, 2, rate, 126.0 / 120.0))
        assertEquals(126.0, faster.bpm, 1.3)
    }

    private fun decide(tail: ShortArray, head: ShortArray, max: Double = 8.0, hint: VoiceHint? = null) =
        Mixing.decide(study(tail), study(head), tail.size / 2.0 / rate, Mixing.LOOK + 0.6, max, hint)

    @Test fun closeTemposAreBeatMatched() {
        val d = decide(song(120.0, 14.0), song(126.0, Mixing.LOOK))
        assertEquals(MixStyle.Beat, d.style)
        assertEquals(126.0 / 120.0, d.speed, 0.012)
        assertTrue("overlap ${d.overlap}", d.overlap in 5.0..8.6)
    }

    @Test fun aSongAtHalfTheCountStillMatches() {
        val d = decide(song(140.0, 14.0), song(70.0, Mixing.LOOK))
        assertEquals(MixStyle.Beat, d.style)
        assertEquals(1.0, d.speed, 0.012)
    }

    @Test fun farApartTemposGetAShortBlend() {
        val d = decide(song(120.0, 14.0), song(96.0, Mixing.LOOK))
        assertFalse(d.style == MixStyle.Beat)
        assertEquals(1.0, d.speed, 0.0)
        assertTrue("overlap ${d.overlap}", d.overlap <= 4.01)
    }

    @Test fun aFadingSongLetsTheNextOneInOverItsFade() {
        val s = song(120.0, 14.0)
        val from = 8 * rate * 2
        for (i in from until s.size) s[i] = (s[i] * (1.0 - (i - from).toDouble() / (s.size - from)).let { it * it * it }).toInt().toShort()
        val d = decide(s, song(93.0, Mixing.LOOK), max = 10.0)
        assertEquals(MixStyle.Smooth, d.style)
        assertTrue("overlap ${d.overlap}", d.overlap in 2.5..8.0)
    }

    @Test fun theBlendIsKeptOutOfTheSinging() {
        val tail = song(120.0, 14.0)
        val head = song(91.0, Mixing.LOOK)
        // The lyrics say: the old song is free of singing for its last 3 s, the new one sings from the start.
        val room = decide(tail, head, hint = VoiceHint(3.0, 0.0))
        assertEquals(3.0, room.overlap, 0.3)
        assertFalse(room.scoop)
        // Singing right up to the end and from the first second: no room, so it is short and the voices are thinned.
        val none = decide(tail, head, hint = VoiceHint(0.0, 0.0))
        assertTrue(none.scoop)
        assertEquals(MixStyle.Quick, none.style)
        assertTrue(none.overlap <= 3.01)
        // A long intro without singing leaves the full blend alone.
        val intro = decide(tail, head, hint = VoiceHint(0.0, 20.0))
        assertFalse(intro.scoop)
        assertEquals(4.0, intro.overlap, 0.1)
    }

    // ---- the whole thing ----

    private val now = Executor { it.run() }

    private class Sink {
        var data = ShortArray(0)
        var buffer = ShortArray(0)
        val room = { n: Int -> if (buffer.size < n) ShortArray(n).also { buffer = it } else buffer }
        fun took(n: Int) { data += buffer.copyOf(n) }
    }

    private fun feed(blend: Blend, sink: Sink, samples: ShortArray) {
        var at = 0
        while (at < samples.size) {
            val n = minOf(samples.size - at, 3840)
            sink.took(blend.push(samples.copyOfRange(at, at + n), n, sink.room))
            at += n
        }
    }

    /** The times, in seconds, at which a blip of [hz] starts in [samples]. */
    private fun blips(samples: ShortArray, hz: Double, from: Double, to: Double): List<Double> {
        val window = 240
        val times = ArrayList<Double>()
        var last = -1.0
        var w = (from * rate).toInt() / window
        var before = 0.0
        while ((w + 1) * window <= minOf(samples.size / 2, (to * rate).toInt())) {
            var re = 0.0
            var im = 0.0
            for (i in 0 until window) {
                val v = samples[(w * window + i) * 2].toDouble()
                val a = 2 * PI * hz * i / rate
                re += v * Math.cos(a); im += v * Math.sin(a)
            }
            val power = Math.sqrt(re * re + im * im) / window
            val t = w * window.toDouble() / rate
            if (power > 600 && power > before * 3 && t - last > 0.15) { times += t; last = t }
            before = power
            w++
        }
        return times
    }

    @Test fun twoSongsAreMixedOnTheBeat() {
        val blend = Blend(now).apply { configure(rate, 2); seconds = 8; smart = true }
        val sink = Sink()
        val a = song(120.0, 40.0, tick = 2000.0)
        val b = song(126.0, 30.0, tick = 3200.0, firstBeat = 0.13)
        feed(blend, sink, a)
        sink.took(blend.end(another = true, sink.room))
        assertTrue(blend.blending)
        feed(blend, sink, b)
        sink.took(blend.end(another = false, sink.room))
        val d = blend.lastDecision
        assertNotNull(d)
        assertEquals(MixStyle.Beat, d!!.style)
        assertEquals(1.05, d.speed, 0.012)
        // Nothing is lost: the two songs take their own time, less the stretch of the old one that the new one plays over.
        val expected = a.size / 2.0 / rate + b.size / 2.0 / rate - (d.end - d.start)
        assertEquals(expected, sink.data.size / 2.0 / rate, 0.1)
        // Inside the overlap the beats of the old song (now at the new tempo) fall on the beats of the new one.
        val newBeats = blips(sink.data, 3200.0, 0.0, sink.data.size / 2.0 / rate)
        assertTrue("new song's beats heard: ${newBeats.size}", newBeats.size > 20)
        val first = newBeats.first()
        val oldBeats = blips(sink.data, 2000.0, first, first + d.overlap * 0.6)
        val shared = newBeats.filter { it < first + d.overlap * 0.6 }
        assertTrue("old beats in the overlap: ${oldBeats.size}", oldBeats.size >= 4)
        for (t in oldBeats) {
            val gap = shared.minOf { abs(it - t) }
            assertTrue("old beat at $t is $gap s from the nearest new beat", gap < 0.035)
        }
        // And their spacing is that of the new tempo.
        val spacing = oldBeats.zipWithNext { x, y -> y - x }.sorted().let { it[it.size / 2] }
        assertEquals(60.0 / 126.0, spacing, 0.012)
        assertFalse(blend.blending)
    }

    @Test fun silenceBetweenSongsIsCutOut() {
        val blend = Blend(now).apply { configure(rate, 2); seconds = 6; smart = true }
        val sink = Sink()
        val gap = ShortArray(rate * 2 * 2)
        feed(blend, sink, song(100.0, 30.0) + gap)
        sink.took(blend.end(another = true, sink.room))
        feed(blend, sink, gap + song(133.0, 30.0))
        sink.took(blend.end(another = false, sink.room))
        // Four seconds of silence went in; none of it is heard.
        var quiet = 0
        var longest = 0
        for (w in 0 until sink.data.size / 2 / 480) {
            var peak = 0
            for (i in w * 480 until (w + 1) * 480) peak = maxOf(peak, abs(sink.data[i * 2].toInt()))
            quiet = if (peak < 60) quiet + 1 else 0
            longest = maxOf(longest, quiet)
        }
        assertTrue("longest silence ${longest / 100.0} s", longest < 45)
        val d = blend.lastDecision!!
        assertEquals(2.0, d.skip, 0.2)
        assertFalse(d.style == MixStyle.Beat)
    }

    @Test fun thePlayerIsToldHowFarTheSoundRunsBehind() {
        val blend = Blend(now).apply { configure(rate, 2); seconds = 6; smart = true }
        val sink = Sink()
        feed(blend, sink, song(120.0, 30.0))
        assertEquals(0L, blend.leadMs)
        val before = blend.epoch
        sink.took(blend.end(another = true, sink.room))
        assertEquals(before + 1, blend.epoch)
        feed(blend, sink, song(121.0, 30.0))
        // The new song was held back while the old one played on alone: between the look-ahead and that plus the slack.
        assertTrue("lead ${blend.leadMs}", blend.leadMs in (Mixing.LOOK * 1000).toLong()..((Mixing.LOOK + Mixing.SLACK + 0.7) * 1000).toLong())
        blend.flush(keepTail = false)
        assertEquals(0L, blend.leadMs)
    }

    @Test fun aSongTooShortToStudyIsSimplyFaded() {
        val blend = Blend(now).apply { configure(rate, 2); seconds = 6; smart = true }
        val sink = Sink()
        feed(blend, sink, song(120.0, 2.0))
        sink.took(blend.end(another = true, sink.room))
        feed(blend, sink, song(120.0, 20.0))
        sink.took(blend.end(another = false, sink.room))
        assertFalse(blend.blending)
        assertTrue(sink.data.size / 2.0 / rate in 19.0..22.0)
    }

    @Test fun aJumpDuringTheMixDropsTheOldSong() {
        val blend = Blend(now).apply { configure(rate, 2); seconds = 6; smart = true }
        val sink = Sink()
        feed(blend, sink, song(120.0, 30.0))
        sink.took(blend.end(another = true, sink.room))
        feed(blend, sink, song(120.0, 2.0))
        assertTrue(blend.blending)
        blend.flush(keepTail = false)
        assertFalse(blend.blending)
        sink.data = ShortArray(0)
        val plain = ShortArray(rate * 2) { 100 }
        feed(blend, sink, plain)
        assertTrue(sink.data.isNotEmpty() && sink.data.all { it == 100.toShort() })
    }

    @Test fun studyingASongsEndIsQuick() {
        val tail = song(124.0, 18.0)
        study(tail)
        val start = System.nanoTime()
        repeat(3) { study(tail) }
        val each = (System.nanoTime() - start) / 3e6
        assertTrue("one study took $each ms", each < 400)
    }
}
