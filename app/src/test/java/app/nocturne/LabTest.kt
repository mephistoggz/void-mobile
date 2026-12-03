package app.nocturne

import app.nocturne.audio.Analysis
import app.nocturne.audio.Blend
import app.nocturne.audio.MixNote
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Tries the transition engine on real songs and writes what comes out, to be listened to. Only runs when asked for. */
class LabTest {
    private val dir = System.getProperty("nocturne.lab").orEmpty()
    private val rate = 44100

    private fun load(file: File): ShortArray {
        val bytes = file.readBytes()
        val out = ShortArray(bytes.size / 2)
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(out)
        return out.copyOf(out.size / 2 * 2)
    }

    private fun wav(file: File, x: ShortArray, from: Int, to: Int) {
        val a = from.coerceIn(0, x.size) / 2 * 2
        val b = to.coerceIn(a, x.size) / 2 * 2
        val data = ByteBuffer.allocate(44 + (b - a) * 2).order(ByteOrder.LITTLE_ENDIAN)
        data.put("RIFF".toByteArray()).putInt(36 + (b - a) * 2).put("WAVEfmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(2).putInt(rate).putInt(rate * 4).putShort(4).putShort(16)
            .put("data".toByteArray()).putInt((b - a) * 2)
        for (i in a until b) data.putShort(x[i])
        file.writeBytes(data.array())
    }

    private class Run(val out: ShortArray, val mixAt: Int, val note: MixNote?)

    /** Plays the end of [a] into the start of [b] through the engine, as the player would. */
    private fun play(a: ShortArray, b: ShortArray, seconds: Int, solo: Int = 0): Run {
        val blend = Blend({ it.run() }, { 0L }).apply { configure(rate, 2); this.seconds = seconds; smart = true; this.solo = solo }
        var buffer = ShortArray(0)
        val room = { n: Int -> if (buffer.size < n) ShortArray(n).also { buffer = it } else buffer }
        val out = java.io.ByteArrayOutputStream()
        val bytes = ByteBuffer.allocate(1 shl 20).order(ByteOrder.LITTLE_ENDIAN)
        var total = 0
        var mixAt = -1
        var note: MixNote? = null
        blend.onMix = { note = it; mixAt = total }
        fun took(n: Int) {
            var at = 0
            while (at < n) {
                val k = minOf(n - at, bytes.capacity() / 2)
                bytes.clear(); bytes.asShortBuffer().put(buffer, at, k)
                out.write(bytes.array(), 0, k * 2)
                at += k
            }
            total += n
        }
        fun feed(x: ShortArray) {
            var at = 0
            while (at < x.size) {
                val n = minOf(x.size - at, 3840)
                took(blend.push(x.copyOfRange(at, at + n), n, room))
                at += n
            }
        }
        feed(a)
        took(blend.end(true, room))
        feed(b)
        took(blend.end(false, room))
        val all = ShortArray(total)
        ByteBuffer.wrap(out.toByteArray()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(all)
        return Run(all, mixAt, note)
    }

    /** How far, in milliseconds, what starts in [x] runs behind what starts in [y], and how sharply the two agree. */
    private fun apart(x: ShortArray, y: ShortArray): Pair<Double, Double> {
        val fx = Analysis.study(x, x.size, 2, rate, wantBeat = false)
        val fy = Analysis.study(y, y.size, 2, rate, wantBeat = false)
        val n = minOf(fx.onsets.size, fy.onsets.size)
        val reach = (fx.fps * 0.25).toInt()
        var best = 0
        var top = -1.0
        val all = ArrayList<Double>()
        for (lag in -reach..reach) {
            var s = 0.0
            for (i in reach until n - reach) s += fx.onsets[i + lag] * fy.onsets[i]
            all += s
            if (s > top) { top = s; best = lag }
        }
        val mean = all.average()
        val spread = Math.sqrt(all.sumOf { (it - mean) * (it - mean) } / all.size)
        return best * 1000.0 / fx.fps to if (spread > 0) (top - mean) / spread else 0.0
    }

    @Test fun punchOfSongs() {
        assumeTrue(dir.isNotEmpty())
        val sb = StringBuilder()
        for (f in File(dir).listFiles { f -> f.name.endsWith(".pcm") }!!.sortedBy { it.name }) {
            val x = load(f)
            val part = if (f.name.contains("tail")) x.copyOfRange(x.size - 30 * rate * 2, x.size) else x.copyOf(15 * rate * 2)
            val a = Analysis.study(part, part.size, 2, rate)
            sb.append("%s %.1f/%.2f  ".format(f.name.removeSuffix(".pcm"), a.punch, a.beatTrust))
        }
        val r = 48000
        val pad = ShortArray(30 * r * 2) { val t = (it / 2).toDouble() / r; ((Math.sin(2 * Math.PI * 220 * t) + Math.sin(2 * Math.PI * 277.18 * t) + Math.sin(2 * Math.PI * 329.63 * t)) * 3000 * minOf(1.0, t / 2)).toInt().toShort() }
        val a = Analysis.study(pad, pad.size, 2, r)
        println(sb); println("pad %.2f trust %.2f bpm %.1f".format(a.punch, a.beatTrust, a.bpm))
    }

    @Test fun transitionsBetweenRealSongs() {
        assumeTrue(dir.isNotEmpty())
        val outDir = File(File(dir).parentFile, "out").apply { mkdirs() }
        val pairs = (System.getProperty("nocturne.pairs").orEmpty().ifEmpty {
            "Werq>Raving_Energy,Raving_Energy>Voxel_Revolution,Voxel_Revolution>Electrodoodle,Electrodoodle>Stringed_Disco," +
                "Vivacity>Club_Diver,Club_Diver>Shiny_Tech,Funkorama>Life_of_Riley,Life_of_Riley>Chill_Wave,Chill_Wave>Carefree," +
                "Werq>Funkorama,Protofunk>Vivacity,Neon_Laser_Horizon>Take_a_Chance,Stringed_Disco>Werq,Shiny_Tech>Vivacity,Carefree>Protofunk"
        }).split(",")
        for (pair in pairs) {
            val (an, bn) = pair.split(">")
            val a = load(File(dir, "$an.tail.pcm"))
            val b = load(File(dir, "$bn.head.pcm"))
            val t0 = System.nanoTime()
            val run = play(a, b, 8)
            val ms = (System.nanoTime() - t0) / 1_000_000
            val note = run.note
            val line = StringBuilder("%-36s".format(pair))
            if (note == null) line.append(" plain fallback") else {
                line.append(" %-6s %5.1f>%5.1f bpm x%.3f overlap %4.1fs cut %4.1fs silence %3.1fs fit %4.1f".format(
                    note.style, note.tailBpm, note.headBpm, note.speed, note.overlap, note.cut, note.silence, note.fit))
                val from = run.mixAt
                val to = from + (note.overlap * rate).toInt() * 2
                val old = play(a, b, 8, solo = 1).out
                val new = play(a, b, 8, solo = 2).out
                if (to <= old.size && to <= new.size && to - from > rate * 4) {
                    val (lag, sharp) = apart(old.copyOfRange(from, to), new.copyOfRange(from, to))
                    line.append("  beats apart %4.0f ms (%.1f)".format(lag, sharp))
                }
                line.append("  mix at %.1fs of %.1fs, %d ms".format(from / 2.0 / rate, run.out.size / 2.0 / rate, ms))
                wav(File(outDir, "$an-$bn.wav"), run.out, from - 14 * rate * 2, to + 10 * rate * 2)
            }
            println(line)
        }
    }
}
