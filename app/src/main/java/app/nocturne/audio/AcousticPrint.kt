package app.nocturne.audio

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln

/**
 * Mono 16 kHz PCM to spectral landmarks. Adapted from ShazamIO / SongRec (see NOTICE).
 * The FFT, audio and circular buffers stay on the device. Only the encoded landmarks leave it.
 */
object AcousticPrint {
    private const val N = 2048
    private const val HOP = 128
    private val window = FloatArray(N) { (0.5 - 0.5 * cos(2 * PI * (it + 1) / (N + 1))).toFloat() }
    private val fft = Fft(N)
    private val around = intArrayOf(-10, -7, -4, -3, 1, 2, 5, 8)
    private val times = intArrayOf(-53, -45, -91, -84, -77, -70, -63, -56, -42, -35, -28, -21, -14, -7)
    private data class Peak(val frame: Int, val level: Int, val bin: Int)

    fun encode(samples: ShortArray, checkActive: () -> Unit = {}): ByteArray? {
        require(samples.size % HOP == 0 && samples.size <= 16000 * 12)
        val bands = List(4) { ArrayList<Peak>() }
        val re = FloatArray(N)
        val im = FloatArray(N)
        val power = Array(64) { FloatArray(1025) }
        val spread = Array(128) { FloatArray(1025) }
        for (frame in 0 until samples.size / HOP) {
            if (frame % 16 == 0) checkActive()
            val end = (frame + 1) * HOP
            for (i in re.indices) {
                val j = end - N + i
                re[i] = if (j < 0) 0f else samples[j] * window[i]
            }
            im.fill(0f)
            fft.run(re, im)
            val raw = power[frame and 63]
            for (i in raw.indices) raw[i] = (re[i] * re[i] + im[i] * im[i]) / 131072f
            val current = spread[frame and 127]
            val prev1 = spread[(frame - 1) and 127]
            val prev3 = spread[(frame - 3) and 127]
            val prev6 = spread[(frame - 6) and 127]
            for (i in 0..1022) {
                current[i] = maxOf(raw[i], raw[i + 1], raw[i + 2])
                prev1[i] = maxOf(current[i], prev1[i])
                prev3[i] = maxOf(prev1[i], prev3[i])
                prev6[i] = maxOf(prev3[i], prev6[i])
            }
            val at = frame - 45
            if (at < 0) continue
            val p = power[at and 63]
            val local = spread[(at - 3) and 127]
            for (i in 31..705) {
                val v = p[i]
                if (v < 1f / 64 || v < local[i - 1]) continue
                if (around.any { v <= local[i + it] }) continue
                if (times.any { v <= spread[(frame + 1 + it) and 127][i - 1] }) continue
                val m = level(v)
                val left = level(p[i - 1])
                val right = level(p[i + 1])
                val curve = m * 2 - left - right
                if (curve <= 0) continue
                val bin = i * 64 + (right - left) * 32 / curve
                val band = when (bin * 16000 / (N * 64)) {
                    in 250.0..<520.0 -> 0
                    in 520.0..<1450.0 -> 1
                    in 1450.0..<3500.0 -> 2
                    in 3500.0..5500.0 -> 3
                    else -> continue
                }
                bands[band].add(Peak(at, m.toInt(), bin.toInt()))
            }
        }
        val count = bands.sumOf { it.size }
        if (count < 8) return null
        val out = ByteBuffer.allocate(104 + count * 10).order(ByteOrder.LITTLE_ENDIAN)
        out.putInt(0xcafe2580.toInt()).putInt(0).putInt(0).putInt(0x94119c00.toInt())
        out.position(28)
        out.putInt(3 shl 27).putLong(0L).putInt(samples.size + 3840).putInt(0x7c0000)
        out.putInt(0x40000000).putInt(0)
        bands.forEachIndexed { index, peaks ->
            if (peaks.isEmpty()) return@forEachIndexed
            out.putInt(0x60030040 + index).putInt(0)
            val start = out.position()
            var previous = 0
            for (peak in peaks) {
                if (peak.frame - previous >= 255) {
                    out.put(0xff.toByte()).putInt(peak.frame)
                    previous = peak.frame
                }
                out.put((peak.frame - previous).toByte()).putShort(peak.level.toShort()).putShort(peak.bin.toShort())
                previous = peak.frame
            }
            out.putInt(start - 4, out.position() - start)
            while (out.position() % 4 != 0) out.put(0.toByte())
        }
        val length = out.position()
        out.putInt(8, length - 48).putInt(52, length - 48)
        out.putInt(4, CRC32().apply { update(out.array(), 8, length - 8) }.value.toInt())
        return out.array().copyOf(length)
    }

    private fun level(v: Float) = ln(maxOf(v.toDouble(), 1.0 / 64)) * 1477.3 + 6144
}
