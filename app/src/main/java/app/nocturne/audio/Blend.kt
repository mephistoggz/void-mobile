package app.nocturne.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** A growing first-in, first-out store of samples. */
class ShortQueue {
    private var data = ShortArray(1 shl 14)
    private var head = 0
    var size = 0; private set

    fun add(src: ShortArray, offset: Int, count: Int) {
        if (size + count > data.size) grow(size + count)
        var tail = (head + size) % data.size
        var left = count
        var from = offset
        while (left > 0) {
            val n = minOf(left, data.size - tail)
            System.arraycopy(src, from, data, tail, n)
            tail = (tail + n) % data.size
            from += n
            left -= n
        }
        size += count
    }

    /** Moves the oldest [count] samples into [dst] at [offset]. */
    fun take(dst: ShortArray, offset: Int, count: Int) {
        var left = count
        var to = offset
        while (left > 0) {
            val n = minOf(left, data.size - head)
            System.arraycopy(data, head, dst, to, n)
            head = (head + n) % data.size
            to += n
            left -= n
        }
        size -= count
    }

    fun clear() {
        head = 0
        size = 0
    }

    private fun grow(need: Int) {
        var cap = data.size
        while (cap < need) cap *= 2
        val next = ShortArray(cap)
        val n = size
        take(next, 0, n)
        data = next
        head = 0
        size = n
    }
}

/**
 * Lets the end of one song run into the start of the next. It always keeps the last few seconds
 * back; when a song ends and another follows, that tail is played over the head of the new one,
 * the old fading out as the new fades in. Works on interleaved 16-bit samples.
 */
class Blend {
    private var rate = 48000
    private var channels = 2
    private val hold = ShortQueue()
    private var tail = ShortArray(0)
    private var tailSize = 0
    private var tailAt = 0

    /** Length of the blend in seconds; 0 passes sound straight through. */
    @Volatile var seconds = 0

    /** True while the end of the song before is still being mixed in. */
    val blending: Boolean get() = tailAt < tailSize

    fun configure(sampleRate: Int, channelCount: Int) {
        if (sampleRate != rate || channelCount != channels) {
            hold.clear()
            tailSize = 0
            tailAt = 0
        }
        rate = sampleRate
        channels = channelCount
    }

    private fun capacity() = seconds.coerceIn(0, MAX_SECONDS) * rate * channels

    /**
     * Takes [count] samples of [input] (which it may change) and returns how many samples to play
     * now, after making sure [out] can hold them. They are written from the start of the array
     * that [out] returns.
     */
    fun push(input: ShortArray, count: Int, out: (Int) -> ShortArray): Int {
        if (blending) mix(input, count)
        val cap = capacity()
        if (cap == 0 && hold.size == 0) {
            System.arraycopy(input, 0, out(count), 0, count)
            return count
        }
        hold.add(input, 0, count)
        // While the store is still filling, half of what comes in goes out, so sound starts at once.
        val half = count / channels / 2 * channels
        val give = maxOf(hold.size - cap, half).coerceAtMost(hold.size)
        hold.take(out(give), 0, give)
        return give
    }

    private fun mix(input: ShortArray, count: Int) {
        val frames = minOf(count, tailSize - tailAt) / channels
        val total = tailSize / channels
        var i = 0
        var at = tailAt
        for (f in 0 until frames) {
            val angle = (at / channels + 0.5) / total * (PI / 2)
            val leaving = cos(angle).toFloat()
            val arriving = sin(angle).toFloat()
            for (ch in 0 until channels) {
                val v = tail[at] * leaving + input[i] * arriving
                input[i] = (limit(v / 32768f) * 32767f).toInt().toShort()
                i++
                at++
            }
        }
        tailAt = at
    }

    /**
     * The song is over. With [another] true the samples kept back are saved to be mixed into the
     * next song and nothing is returned; otherwise they are all returned to be played out.
     */
    fun end(another: Boolean, out: (Int) -> ShortArray): Int {
        val n = hold.size
        if (another && capacity() > 0 && n > 0) {
            if (tail.size < n) tail = ShortArray(n)
            hold.take(tail, 0, n)
            tailSize = n
            tailAt = 0
            return 0
        }
        if (n > 0) hold.take(out(n), 0, n)
        return n
    }

    /** Drops what is kept back, after a jump to another place. [keepTail] spares a tail saved by [end]. */
    fun flush(keepTail: Boolean) {
        hold.clear()
        if (!keepTail) {
            tailSize = 0
            tailAt = 0
        }
    }

    companion object {
        const val MAX_SECONDS = 12
    }
}
