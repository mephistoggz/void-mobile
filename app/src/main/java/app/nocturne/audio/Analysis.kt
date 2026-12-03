package app.nocturne.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** An in-place fast Fourier transform for one fixed power-of-two size. */
class Fft(val size: Int) {
    private val cosT = FloatArray(size / 2) { cos(2.0 * PI * it / size).toFloat() }
    private val sinT = FloatArray(size / 2) { sin(2.0 * PI * it / size).toFloat() }
    private val reversed = IntArray(size).also { r ->
        var bits = 0
        while (1 shl bits < size) bits++
        for (i in 0 until size) {
            var x = i
            var y = 0
            repeat(bits) { y = (y shl 1) or (x and 1); x = x shr 1 }
            r[i] = y
        }
    }
    val window = FloatArray(size) { (0.5 - 0.5 * cos(2.0 * PI * it / size)).toFloat() }

    fun run(re: FloatArray, im: FloatArray) {
        for (i in 0 until size) {
            val j = reversed[i]
            if (j > i) {
                val a = re[i]; re[i] = re[j]; re[j] = a
                val b = im[i]; im[i] = im[j]; im[j] = b
            }
        }
        var len = 2
        while (len <= size) {
            val half = len / 2
            val step = size / len
            var start = 0
            while (start < size) {
                var k = 0
                for (j in start until start + half) {
                    val wr = cosT[k]
                    val wi = -sinT[k]
                    val xr = re[j + half] * wr - im[j + half] * wi
                    val xi = re[j + half] * wi + im[j + half] * wr
                    re[j + half] = re[j] - xr
                    im[j + half] = im[j] - xi
                    re[j] += xr
                    im[j] += xi
                    k += step
                }
                start += len
            }
            len *= 2
        }
    }
}

/**
 * What a few seconds of a song sound like, in the terms a transition is planned with. Times are
 * seconds from the start of the stretch of sound that was looked at.
 */
class Features(
    val seconds: Double,
    /** Silence before the first sound and after the last one. */
    val silentHead: Double,
    val silentTail: Double,
    /** The usual loudness of the loud parts, in decibels below full scale. */
    val level: Double,
    /** Loudness every [STEP] seconds, in decibels below full scale. */
    val loudness: FloatArray,
    /** How long the sound has already sunk well below [level] by the end: a fade-out or a quiet close. */
    val quietClose: Double,
    /** Seconds per beat, or 0 when no steady beat was found. */
    val beat: Double,
    /** The time of one beat. */
    val beatAt: Double,
    /** 0 to 1: how clearly the beat stands out. */
    val beatTrust: Double,
    /** 0 to 11 are the major keys from C upwards, 12 to 23 the minor ones; -1 when unknown. */
    val key: Int,
    val keyTrust: Double,
    /** For every [STEP] seconds, whether the middle of the sound, where voices live, leads it. */
    val voiced: BooleanArray,
    /** How much new sound starts in each instant, [fps] times a second: drum hits and notes stand out of it. */
    val onsets: FloatArray = FloatArray(0),
    val fps: Double = 0.0,
    /** How hard the hardest things in it start: drum hits score high, held notes and slow swells low. */
    val punch: Double = 0.0,
) {
    val bpm: Double get() = if (beat > 0) 60.0 / beat else 0.0

    private val usual: Double by lazy { if (onsets.isEmpty()) 0.0 else onsets.average() }

    /** How busy [from]..[to] is with things starting, against the stretch as a whole: about 1 is as usual, near 0 is still. */
    fun drive(from: Double, to: Double): Double {
        if (fps <= 0 || usual <= 1e-9) return 0.0
        val a = (from * fps).toInt().coerceIn(0, onsets.size)
        val b = (to * fps).toInt().coerceIn(a, onsets.size)
        if (b - a < 4) return 0.0
        var sum = 0.0
        for (i in a until b) sum += onsets[i]
        return sum / (b - a) / usual
    }

    /** The share of [from]..[to] in which a voice is likely to be heard. */
    fun voice(from: Double, to: Double): Double {
        val a = (from / STEP).toInt().coerceIn(0, voiced.size)
        val b = (to / STEP).toInt().coerceIn(a, voiced.size)
        if (b == a) return 0.0
        return (a until b).count { voiced[it] }.toDouble() / (b - a)
    }

    companion object {
        const val STEP = 0.1
    }
}

/**
 * Listens to a stretch of sound the way a DJ would before mixing: where the silence is, how fast
 * the beat runs and where it falls, which key the notes sit in, and where a voice is likely.
 * Everything here is arithmetic on samples; nothing is sent anywhere.
 */
object Analysis {
    private const val FLUX_SIZE = 512
    private const val FLUX_HOP = 128
    private const val TONE_SIZE = 4096
    private const val SILENCE_DB = -52.0
    // How much each note of the scale belongs to a major and to a minor key (Krumhansl and Kessler).
    private val MAJOR = doubleArrayOf(6.35, 2.23, 3.48, 2.33, 4.38, 4.09, 2.52, 5.19, 2.39, 3.66, 2.29, 2.88)
    private val MINOR = doubleArrayOf(6.33, 2.68, 3.52, 5.38, 2.60, 3.53, 2.54, 4.75, 3.98, 2.69, 3.34, 3.17)

    /** The rate the sound is thinned to before it is studied: roughly 12 kHz. */
    fun factor(rate: Int): Int = max(1, (rate / 12000.0).roundToInt())

    /** One channel at a lower rate, from interleaved 16-bit samples. */
    fun mono(samples: ShortArray, offset: Int, count: Int, channels: Int, factor: Int): FloatArray {
        val group = channels * factor
        val out = FloatArray(count / group)
        var at = offset
        val scale = 1f / (32768f * group)
        for (i in out.indices) {
            var sum = 0
            for (j in 0 until group) sum += samples[at + j]
            at += group
            out[i] = sum * scale
        }
        return out
    }

    /** Half the difference between left and right at the lower rate: what is not in the middle of the stereo picture. */
    fun side(samples: ShortArray, offset: Int, count: Int, channels: Int, factor: Int): FloatArray? {
        if (channels != 2) return null
        val group = 2 * factor
        val out = FloatArray(count / group)
        var at = offset
        val scale = 1f / (32768f * group)
        for (i in out.indices) {
            var sum = 0
            for (j in 0 until factor) sum += samples[at + 2 * j] - samples[at + 2 * j + 1]
            at += group
            out[i] = sum * scale
        }
        return out
    }

    /** Both in one go, from interleaved samples as the player hands them over. */
    fun study(samples: ShortArray, count: Int, channels: Int, rate: Int, wantBeat: Boolean = true): Features {
        val thin = factor(rate)
        val whole = count - count % (channels * thin)
        return study(mono(samples, 0, whole, channels, thin), rate / thin, wantBeat, side = side(samples, 0, whole, channels, thin))
    }

    fun study(x: FloatArray, rate: Int, wantBeat: Boolean = true, wantKey: Boolean = true, side: FloatArray? = null): Features {
        val seconds = x.size.toDouble() / rate
        val step = (rate * Features.STEP).toInt().coerceAtLeast(1)
        val loud = FloatArray(x.size / step) { i ->
            var sum = 0.0
            for (j in i * step until (i + 1) * step) sum += x[j] * x[j]
            (10 * log10(sum / step + 1e-12)).toFloat()
        }
        val firstSound = loud.indexOfFirst { it > SILENCE_DB }
        if (firstSound < 0) {
            return Features(seconds, seconds, seconds, -120.0, loud, 0.0, 0.0, 0.0, 0.0, -1, 0.0, BooleanArray(loud.size))
        }
        val lastSound = loud.indexOfLast { it > SILENCE_DB }
        val sounding = loud.slice(firstSound..lastSound).sorted()
        val level = sounding[(sounding.size * 0.7).toInt().coerceAtMost(sounding.size - 1)].toDouble()
        // From the end backwards: how long has it been clearly quieter than the song usually is?
        // The gaps between drum hits are not a fade, so each moment counts as loud as its loudest neighbour.
        fun near(i: Int): Float {
            var top = loud[i]
            for (j in max(firstSound, i - 4)..min(lastSound, i + 4)) top = max(top, loud[j])
            return top
        }
        var quiet = lastSound
        while (quiet >= firstSound && near(quiet) < level - 8) quiet--
        val quietClose = (lastSound - quiet) * Features.STEP

        val spectrum = spectrum(x, rate, side)
        // A voice sits in the middle of the stereo picture, in the middle of the spectrum, and it is loud.
        val usual = spectrum.centre.filter { it > 0f }.sorted().let { if (it.isEmpty()) 0f else it[it.size / 2] }
        val voiced = BooleanArray(loud.size) { i ->
            val frame = ((i + 0.5) * step / FLUX_HOP).toInt()
            spectrum.stereo && frame < spectrum.centre.size && loud[i] > level - 10 &&
                spectrum.centreShare[frame] > 0.6f && spectrum.centre[frame] > usual * 0.5f
        }
        val fps = rate.toDouble() / FLUX_HOP
        val onsets = rise(spectrum.flux, fps)
        val tempo = if (wantBeat && seconds >= 2.5) tempo(onsets, fps) else null
        val key = if (wantKey && seconds >= 2.0) key(x, rate) else null
        return Features(
            seconds = seconds,
            silentHead = (firstSound * Features.STEP - 0.05).coerceAtLeast(0.0),
            silentTail = ((loud.size - 1 - lastSound) * Features.STEP - 0.05).coerceAtLeast(0.0) + (seconds - loud.size * Features.STEP),
            level = level, loudness = loud, quietClose = quietClose,
            beat = tempo?.period ?: 0.0, beatAt = tempo?.phase ?: 0.0, beatTrust = tempo?.trust ?: 0.0,
            key = key?.first ?: -1, keyTrust = key?.second ?: 0.0, voiced = voiced, onsets = onsets, fps = fps,
            punch = spectrum.punch.toDouble(),
        )
    }

    private class Spectrum(
        val flux: FloatArray,
        /** Voice-range power that sits in the middle of the stereo picture, per frame. */
        val centre: FloatArray,
        /** That power as a share of all voice-range power. */
        val centreShare: FloatArray,
        /** False for sound with no stereo width at all, where the middle says nothing. */
        val stereo: Boolean,
        val punch: Float,
    )

    /** How much new sound arrives in each instant (which is where beats show), and how much voice-range sound sits in the middle. */
    private fun spectrum(x: FloatArray, rate: Int, side: FloatArray?): Spectrum {
        val fft = Fft(FLUX_SIZE)
        val frames = if (x.size < FLUX_SIZE) 0 else (x.size - FLUX_SIZE) / FLUX_HOP + 1
        val all = FloatArray(frames)
        val deep = FloatArray(frames)
        val centre = FloatArray(frames)
        val share = FloatArray(frames)
        val re = FloatArray(FLUX_SIZE)
        val im = FloatArray(FLUX_SIZE)
        val bins = FLUX_SIZE / 2
        val last = FloatArray(bins)
        val hz = rate.toDouble() / FLUX_SIZE
        val low = (60 / hz).toInt().coerceAtLeast(1)
        val bass = (220 / hz).toInt()
        val voiceFrom = (300 / hz).toInt()
        val voiceTo = min(bins - 1, (3400 / hz).toInt())
        var width = 0.0
        var whole = 0.0
        for (f in 0 until frames) {
            val at = f * FLUX_HOP
            for (i in 0 until FLUX_SIZE) {
                re[i] = x[at + i] * fft.window[i]
                im[i] = 0f
            }
            fft.run(re, im)
            var rise = 0f
            var riseDeep = 0f
            var mid = 0f
            for (k in low until bins) {
                val power = re[k] * re[k] + im[k] * im[k]
                val mag = ln(1f + 40f * sqrt(power))
                val d = mag - last[k]
                if (d > 0) { if (k <= bass) riseDeep += d else rise += d }
                last[k] = mag
                if (k in voiceFrom..voiceTo) mid += power
            }
            all[f] = if (f == 0) 0f else rise
            deep[f] = if (f == 0) 0f else riseDeep
            var wide = 0f
            if (side != null) {
                for (i in 0 until FLUX_SIZE) {
                    re[i] = side[at + i] * fft.window[i]
                    im[i] = 0f
                }
                fft.run(re, im)
                for (k in voiceFrom..voiceTo) wide += re[k] * re[k] + im[k] * im[k]
            }
            centre[f] = max(0f, mid - wide)
            share[f] = centre[f] / (mid + 1e-9f)
            width += wide
            whole += mid
        }
        // Beats are read from two curves, each on its own scale: everything that rises, and what rises in
        // the bass. Drums down there carry the beat, however much brighter the cymbals between them are.
        val flux = FloatArray(frames)
        val meanAll = all.average().toFloat()
        val meanDeep = deep.average().toFloat()
        val strongDeep = deep.sorted().let { if (it.isEmpty()) 0f else it[(it.size * 0.97).toInt().coerceAtMost(it.size - 1)] }
        for (f in 0 until frames) {
            var v = if (meanAll > 1e-6f) all[f] / meanAll else 0f
            if (strongDeep >= 1.5f && meanDeep > 1e-6f) v += 2f * deep[f] / meanDeep
            flux[f] = v
        }
        val strong = all.sorted().let { if (it.isEmpty()) 0f else it[(it.size * 0.97).toInt().coerceAtMost(it.size - 1)] }
        // Sound in which nothing ever starts has no beat, however regular its ripples are.
        // (Real drums reach far above a hundred here; ripples in held chords stay in single figures.)
        if (max(strong, strongDeep) < 12f) flux.fill(0f)
        return Spectrum(flux, centre, share, side != null && width > whole * 0.01, max(strong, strongDeep))
    }

    class Tempo(val period: Double, val phase: Double, val trust: Double)

    /** Keeps of [flux] only what stands out from the moments around it, so sound that is merely held does not count. */
    fun rise(flux: FloatArray, fps: Double): FloatArray {
        val n = flux.size
        val env = FloatArray(n)
        val reach = (fps * 0.35).toInt().coerceAtLeast(2)
        var sum = 0.0
        var from = 0
        var to = 0
        for (i in 0 until n) {
            while (to < min(n, i + reach + 1)) sum += flux[to++]
            while (from < i - reach) sum -= flux[from++]
            env[i] = max(0f, flux[i] - (sum / (to - from)).toFloat())
        }
        return env
    }

    /**
     * Finds the beat in a curve of onsets (see [rise]) sampled [fps] times a second. Null when there
     * is none to speak of.
     *
     * A beat is taken to be a pulse the music also repeats at two, four and eight times its length:
     * the bar and the phrase. That is what tells it from the dotted rhythms and echoes that real
     * songs are full of, which repeat just as strongly on their own but do not add up to bars.
     */
    fun tempo(onsets: FloatArray, fps: Double): Tempo? {
        val n = onsets.size
        if (n < fps * 2.5) return null
        val env = FloatArray(n)
        val mean = onsets.average().toFloat()
        var energy = 0.0
        for (i in 0 until n) { env[i] = onsets[i] - mean; energy += env[i] * env[i] }
        if (energy < 1e-9) return null

        val minLag = (fps * 60 / 190).toInt().coerceAtLeast(2)
        val maxLag = min((fps * 60 / 60).toInt(), n / 2)
        if (maxLag <= minLag) return null
        val reach = min(maxLag * 8 + 2, n - 5)
        val same = DoubleArray(max(reach, maxLag) + 2)
        for (lag in 1..reach) {
            var s = 0.0
            for (i in 0 until n - lag) s += env[i] * env[i + lag]
            same[lag] = s / energy * n / (n - lag)
        }
        fun at(lag: Int) = if (lag in 1..reach) same[lag] else 0.0
        // The best agreement close to a lag: a multiple of a whole number of frames is never exact.
        fun near(lag: Int): Double {
            val w = max(1, (lag * 0.02).roundToInt())
            var top = 0.0
            for (l in max(1, lag - w)..min(reach, lag + w)) top = max(top, same[l])
            return top
        }
        // Half a beat counts a little as well: a true beat is usually filled in between, a mistaken one is not.
        fun score(lag: Int) = at(lag) + near(lag * 2) + near(lag * 4) + 0.5 * near(lag * 8) + 0.5 * max(at(lag / 2), at((lag + 1) / 2))
        val scores = DoubleArray(maxLag + 2)
        for (lag in minLag..maxLag) scores[lag] = score(lag)
        var best = -1
        var top = 0.0
        for (lag in minLag..maxLag) {
            val s = scores[lag]
            if (s <= 0 || s < scores[lag - 1] || s < scores[lag + 1]) continue
            // People tap along somewhere near 120; much faster or slower readings are usually a multiple.
            val octaves = ln(fps * 60 / lag / 120.0) / ln(2.0)
            val liked = s * exp(-0.5 * octaves * octaves)
            if (liked > top) { top = liked; best = lag }
        }
        if (best < 0) return null
        val trust = (scores[best] / 3.5).coerceIn(0.0, 1.0)
        if (trust < 0.1) return null

        // The lag is a whole number of frames; slide a comb of teeth over the curve to pin the period down finely.
        fun value(pos: Double): Double {
            val i = floor(pos).toInt()
            if (i < 0 || i + 1 >= n) return 0.0
            val f = pos - i
            return env[i] * (1 - f) + env[i + 1] * f
        }
        var period = best.toDouble()
        var phase = 0.0
        var comb = -1e9
        var p = best * 0.97
        while (p <= best * 1.03) {
            var ph = 0.0
            while (ph < p) {
                var s = 0.0
                var count = 0
                var t = ph
                while (t < n - 1) { s += value(t); count++; t += p }
                val score = if (count > 0) s / count else 0.0
                if (score > comb) { comb = score; period = p; phase = ph }
                ph += 1.0
            }
            p += best * 0.001
        }
        // Onsets are found half a window after the sound that causes them begins.
        val lag = FLUX_SIZE / 2.0 / FLUX_HOP
        return Tempo(period / fps, (phase + lag) / fps, trust)
    }

    /** The key the notes fit best and how much better it fits than keys in general. */
    fun key(x: FloatArray, rate: Int): Pair<Int, Double>? {
        if (x.size < TONE_SIZE) return null
        val fft = Fft(TONE_SIZE)
        val re = FloatArray(TONE_SIZE)
        val im = FloatArray(TONE_SIZE)
        val chroma = DoubleArray(12)
        val hz = rate.toDouble() / TONE_SIZE
        val low = (65 / hz).toInt().coerceAtLeast(1)
        val high = min(TONE_SIZE / 2 - 1, (2000 / hz).toInt())
        val note = IntArray(high + 1) { k ->
            if (k < low) 0 else (((12 * ln(k * hz / 440.0) / ln(2.0)).roundToInt() + 69) % 12 + 12) % 12
        }
        var at = 0
        while (at + TONE_SIZE <= x.size) {
            for (i in 0 until TONE_SIZE) {
                re[i] = x[at + i] * fft.window[i]
                im[i] = 0f
            }
            fft.run(re, im)
            for (k in low..high) {
                // Only peaks count: they are notes, the rest is noise and drums.
                val power = re[k] * re[k] + im[k] * im[k]
                val before = re[k - 1] * re[k - 1] + im[k - 1] * im[k - 1]
                val after = re[k + 1] * re[k + 1] + im[k + 1] * im[k + 1]
                if (power > before && power >= after) chroma[note[k]] += sqrt(power.toDouble())
            }
            at += TONE_SIZE / 2
        }
        val total = chroma.sum()
        if (total < 1e-6) return null
        val scores = DoubleArray(24) { k ->
            val profile = if (k < 12) MAJOR else MINOR
            pearson(DoubleArray(12) { chroma[(it + k) % 12] }, profile)
        }
        val best = scores.indices.maxByOrNull { scores[it] } ?: return null
        val spread = scores.sorted()
        return best to (scores[best] - spread[12]).coerceIn(0.0, 1.0)
    }

    private fun pearson(a: DoubleArray, b: DoubleArray): Double {
        val ma = a.average()
        val mb = b.average()
        var ab = 0.0
        var aa = 0.0
        var bb = 0.0
        for (i in a.indices) {
            ab += (a[i] - ma) * (b[i] - mb)
            aa += (a[i] - ma) * (a[i] - ma)
            bb += (b[i] - mb) * (b[i] - mb)
        }
        return if (aa <= 0 || bb <= 0) 0.0 else ab / sqrt(aa * bb)
    }

    /**
     * How far apart two keys are for the ear: 0 the same or relatives (C major and A minor), 1 close
     * neighbours that mix well, 2 and more keys that grate against each other.
     */
    fun keyDistance(a: Int, b: Int): Int {
        if (a < 0 || b < 0) return 1
        // Fold minor keys onto their relative major, then count steps round the circle of fifths.
        fun home(k: Int) = if (k < 12) k else (k - 12 + 3) % 12
        fun place(k: Int) = (home(k) * 7) % 12
        val d = abs(place(a) - place(b))
        return min(d, 12 - d)
    }
}

/**
 * Changes how fast sound runs without changing its pitch, by overlapping short pieces at the places
 * where they fit each other best.
 */
object Stretch {
    /** [speed] above 1 makes [input] shorter and faster. Interleaved 16-bit samples in and out. */
    fun run(input: ShortArray, count: Int, channels: Int, rate: Int, speed: Double): ShortArray =
        glide(input, count, channels, rate, speed, 0)

    /** How many frames come out of the first [glide] frames when the speed moves evenly from 1 to [speed] over them. */
    fun glided(glide: Int, speed: Double): Int = (glide / ((1 + speed) / 2)).toInt()

    /**
     * Like [run], but the speed moves evenly from 1 to [speed] while the first [glide] frames of
     * [input] go by, and stays there: a tempo that drifts to its new value instead of jumping.
     */
    fun glide(input: ShortArray, count: Int, channels: Int, rate: Int, speed: Double, glide: Int): ShortArray {
        val frames = count / channels
        val hop = (rate * 0.02).toInt()
        val size = hop * 2
        val reach = (rate * 0.01).toInt()
        val eased = glide.coerceIn(0, frames)
        val ramp = glided(eased, speed)
        val outFrames = ramp + ((frames - eased) / speed).toInt()
        if (frames < size * 2 || outFrames < size) return input.copyOf(outFrames.coerceAtLeast(0) * channels)
        /** The frame of the input that belongs at frame [u] of the output. */
        fun place(u: Int): Int =
            if (u < ramp) (u + (speed - 1) * u.toDouble() * u / (2.0 * ramp)).toInt() else eased + ((u - ramp) * speed).toInt()
        // Pieces are matched on a thinned single channel, which is all the ear's sense of phase needs.
        val thin = 4
        val guide = Analysis.mono(input, 0, frames * channels, channels, thin)
        val window = FloatArray(size) { (0.5 - 0.5 * cos(2.0 * PI * (it + 0.5) / size)).toFloat() }
        val out = FloatArray(outFrames * channels + size * channels)
        var previous = 0
        var k = 0
        while (k * hop + size <= outFrames + hop) {
            val ideal = place(k * hop)
            var pick = ideal.coerceIn(0, frames - size)
            if (k > 0) {
                // The piece that would follow the last one seamlessly; look near the ideal place for one like it.
                val natural = (previous + hop).coerceAtMost(frames - size)
                val a = natural / thin
                var bestScore = -Float.MAX_VALUE
                val span = hop / thin
                var d = -reach
                while (d <= reach) {
                    val candidate = ideal + d
                    if (candidate >= 0 && candidate <= frames - size) {
                        val b = candidate / thin
                        var s = 0f
                        if (a + span <= guide.size && b + span <= guide.size) {
                            for (i in 0 until span) s += guide[a + i] * guide[b + i]
                            if (s > bestScore) { bestScore = s; pick = candidate }
                        }
                    }
                    d += thin
                }
            }
            val to = k * hop * channels
            val from = pick * channels
            for (i in 0 until size) {
                // The very first piece has nothing before it to lean on, so it starts at full strength.
                val w = if (k == 0 && i < hop) 1f else window[i]
                for (ch in 0 until channels) out[to + i * channels + ch] += input[from + i * channels + ch] * w
            }
            previous = pick
            k++
        }
        return ShortArray(outFrames * channels) { out[it].roundToInt().coerceIn(-32768, 32767).toShort() }
    }
}
