package app.nocturne.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/** Keeps a sample inside full scale: untouched up to 0.8, then bent smoothly towards 1. */
fun limit(x: Float): Float {
    val a = abs(x)
    if (a <= 0.8f) return x
    val y = 0.8f + 0.2f * tanh((a - 0.8f) / 0.2f)
    return if (x < 0) -y else y
}

/**
 * A five-band tone control: a low shelf, three bells and a high shelf, at the points the system
 * equalizer uses. Samples are floats between -1 and 1, channels interleaved.
 */
class Equalizer {
    @Volatile private var gains = FloatArray(BANDS.size)
    @Volatile private var dirty = true
    private var rate = 48000
    private var channels = 2
    // Per band: b0, b1, b2, a1, a2.
    private val coef = Array(BANDS.size) { DoubleArray(5) }
    private val live = BooleanArray(BANDS.size)
    // Per band and channel: the two memories of the filter.
    private var memory = DoubleArray(0)
    private var pre = 1f

    /** Gains in decibels, one per band. Safe to call from another thread while audio runs. */
    fun set(values: FloatArray) {
        gains = FloatArray(BANDS.size) { values.getOrElse(it) { 0f }.coerceIn(-RANGE, RANGE) }
        dirty = true
    }

    val flat: Boolean get() = gains.all { abs(it) < 0.05f }

    fun configure(sampleRate: Int, channelCount: Int) {
        rate = sampleRate
        channels = channelCount
        memory = DoubleArray(BANDS.size * channelCount * 2)
        dirty = true
    }

    fun reset() = memory.fill(0.0)

    private fun design() {
        dirty = false
        val g = gains
        for (band in BANDS.indices) {
            live[band] = abs(g[band]) >= 0.05f
            if (!live[band]) continue
            val a = 10.0.pow(g[band] / 40.0)
            val w = 2 * PI * CORNERS[band].coerceAtMost(rate * 0.45f) / rate
            val cs = cos(w)
            val sn = sin(w)
            val c = coef[band]
            val b0: Double; val b1: Double; val b2: Double; val a0: Double; val a1: Double; val a2: Double
            when (band) {
                0 -> {
                    val k = 2 * sqrt(a) * (sn / 2 * sqrt(2.0))
                    b0 = a * ((a + 1) - (a - 1) * cs + k); b1 = 2 * a * ((a - 1) - (a + 1) * cs); b2 = a * ((a + 1) - (a - 1) * cs - k)
                    a0 = (a + 1) + (a - 1) * cs + k; a1 = -2 * ((a - 1) + (a + 1) * cs); a2 = (a + 1) + (a - 1) * cs - k
                }
                BANDS.lastIndex -> {
                    val k = 2 * sqrt(a) * (sn / 2 * sqrt(2.0))
                    b0 = a * ((a + 1) + (a - 1) * cs + k); b1 = -2 * a * ((a - 1) + (a + 1) * cs); b2 = a * ((a + 1) + (a - 1) * cs - k)
                    a0 = (a + 1) - (a - 1) * cs + k; a1 = 2 * ((a - 1) - (a + 1) * cs); a2 = (a + 1) - (a - 1) * cs - k
                }
                else -> {
                    val alpha = sn / (2 * WIDTH)
                    b0 = 1 + alpha * a; b1 = -2 * cs; b2 = 1 - alpha * a
                    a0 = 1 + alpha / a; a1 = -2 * cs; a2 = 1 - alpha / a
                }
            }
            c[0] = b0 / a0; c[1] = b1 / a0; c[2] = b2 / a0; c[3] = a1 / a0; c[4] = a2 / a0
        }
        // Raising a band makes the whole song louder; pull the level back so it does not distort.
        val boost = g.max().coerceAtLeast(0f)
        pre = 10.0.pow(-0.7 * boost / 20.0).toFloat()
    }

    /** Filters [frames] frames of [x] in place. */
    fun process(x: FloatArray, frames: Int) {
        if (dirty) design()
        if (memory.size != BANDS.size * channels * 2) return
        var any = false
        for (band in BANDS.indices) {
            if (!live[band]) continue
            any = true
            val c = coef[band]
            val b0 = c[0]; val b1 = c[1]; val b2 = c[2]; val a1 = c[3]; val a2 = c[4]
            for (ch in 0 until channels) {
                val at = (band * channels + ch) * 2
                var z1 = memory[at]
                var z2 = memory[at + 1]
                var i = ch
                val end = frames * channels
                while (i < end) {
                    val input = x[i].toDouble()
                    val out = b0 * input + z1
                    z1 = b1 * input - a1 * out + z2
                    z2 = b2 * input - a2 * out
                    x[i] = out.toFloat()
                    i += channels
                }
                // Values this small only slow the processor down.
                memory[at] = if (abs(z1) < 1e-20) 0.0 else z1
                memory[at + 1] = if (abs(z2) < 1e-20) 0.0 else z2
            }
        }
        if (any && pre != 1f) for (i in 0 until frames * channels) x[i] *= pre
    }

    /**
     * How loud a steady tone of [hz] comes out, in decibels. Without [headroom] it is the shape of
     * the curve alone, as drawn on screen.
     */
    fun response(hz: Double, headroom: Boolean = true): Double {
        if (dirty) design()
        var db = if (headroom && live.any { it }) 20 * kotlin.math.log10(pre.toDouble()) else 0.0
        val w = 2 * PI * hz / rate
        for (band in BANDS.indices) {
            if (!live[band]) continue
            val c = coef[band]
            val nr = c[0] + c[1] * cos(w) + c[2] * cos(2 * w)
            val ni = -(c[1] * sin(w) + c[2] * sin(2 * w))
            val dr = 1 + c[3] * cos(w) + c[4] * cos(2 * w)
            val di = -(c[3] * sin(w) + c[4] * sin(2 * w))
            db += 10 * kotlin.math.log10((nr * nr + ni * ni) / (dr * dr + di * di))
        }
        return db
    }

    companion object {
        /** The names of the bands, in hertz. */
        val BANDS = floatArrayOf(60f, 230f, 910f, 3600f, 14000f)
        // Where the filters really sit: the two shelves turn a little inside their names so they are heard.
        private val CORNERS = floatArrayOf(110f, 230f, 910f, 3600f, 8000f)
        private const val WIDTH = 0.9
        const val RANGE = 12f

        /** Ready-made curves, by key. "flat" changes nothing. */
        val PRESETS: List<Pair<String, FloatArray>> = listOf(
            "flat" to floatArrayOf(0f, 0f, 0f, 0f, 0f),
            "bass" to floatArrayOf(6f, 3f, 0f, 0f, 0f),
            "treble" to floatArrayOf(0f, 0f, 0f, 3f, 6f),
            "vocal" to floatArrayOf(-2f, 0f, 4f, 3f, 0f),
            "rock" to floatArrayOf(5f, 2f, -1f, 2f, 4f),
            "pop" to floatArrayOf(-1f, 2f, 4f, 2f, -1f),
            "electronic" to floatArrayOf(5f, 2f, 0f, 1f, 4f),
            "acoustic" to floatArrayOf(3f, 1f, 1f, 2f, 3f),
        )
    }
}
