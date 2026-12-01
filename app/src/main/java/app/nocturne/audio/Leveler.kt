package app.nocturne.audio

import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Evens out how loud songs are. It measures the song as it plays and settles on one gain for it:
 * loud masters are turned down, quiet ones up a little. The gain moves slowly, so the dynamics
 * inside a song stay as they were recorded.
 */
class Leveler {
    private var channels = 2
    private var blockFrames = 4800
    private var step = 0f

    private var filled = 0
    private var sum = 0.0
    private var energy = 0.0
    private var blocks = 0.0
    private var gain = 1f
    private var target = 1f

    @Volatile var enabled = false

    /** The gain in use right now, in decibels. */
    val gainDb: Double get() = 20 * log10(gain.toDouble())

    fun configure(sampleRate: Int, channelCount: Int) {
        channels = channelCount
        blockFrames = sampleRate / 10
        step = (1 - exp(-1.0 / (GLIDE_SECONDS * sampleRate))).toFloat()
        startSong()
    }

    /** Forgets the measurement of the song before; the gain glides on from where it is. */
    fun startSong() {
        filled = 0
        sum = 0.0
        energy = 0.0
        blocks = 0.0
    }

    /** True when there is nothing to do: switched off and back at the song's own level. */
    val idle: Boolean get() = !enabled && gain > 0.999f && gain < 1.001f

    fun process(x: FloatArray, frames: Int) {
        val on = enabled
        if (!on) target = 1f
        var i = 0
        for (frame in 0 until frames) {
            if (on) {
                for (ch in 0 until channels) {
                    val v = x[i + ch]
                    sum += v * v
                }
                if (++filled >= blockFrames) measure()
            }
            gain += (target - gain) * step
            for (ch in 0 until channels) x[i + ch] = limit(x[i + ch] * gain)
            i += channels
        }
    }

    private fun measure() {
        val power = sum / (filled * channels)
        filled = 0
        sum = 0.0
        // Silence and fade-outs say nothing about how loud the song is.
        if (power < GATE) return
        energy += power
        blocks += 1.0
        // Until enough of the song has been heard, lean towards leaving it alone.
        val heard = (energy + PRIOR_BLOCKS * AIM) / (blocks + PRIOR_BLOCKS)
        target = sqrt(AIM / heard).toFloat().coerceIn(LOWEST, HIGHEST)
    }

    companion object {
        /** The level songs are brought to: -14 dB, as mean power against full scale. */
        const val AIM = 0.0398107
        private const val GATE = 1e-5
        private const val PRIOR_BLOCKS = 20.0
        private const val GLIDE_SECONDS = 1.2
        private const val LOWEST = 0.25f
        private const val HIGHEST = 2f
    }
}
