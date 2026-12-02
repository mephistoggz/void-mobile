package app.nocturne.audio

import java.util.concurrent.Executor
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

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

    /** Copies the oldest [count] samples into [dst] without removing them. */
    fun peek(dst: ShortArray, count: Int) {
        var from = head
        var left = count
        var to = 0
        while (left > 0) {
            val n = minOf(left, data.size - from)
            System.arraycopy(data, from, dst, to, n)
            from = (from + n) % data.size
            to += n
            left -= n
        }
    }

    /** Throws the oldest [count] samples away. */
    fun drop(count: Int) {
        val n = count.coerceIn(0, size)
        head = (head + n) % data.size
        size -= n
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
 * What the lyrics say about where the singing is, for the two songs around a transition. A value
 * below zero means "not known".
 */
class VoiceHint(
    /** Seconds at the very end of the leaving song in which nobody sings. */
    val quietEnd: Double,
    /** Seconds at the start of the arriving song before the singing begins. */
    val quietStart: Double,
)

/** How a transition is carried out. */
enum class MixStyle {
    /** Tempos agree: the leaving song is brought to the new tempo, beats are lined up and the basses swap. */
    Beat,
    /** A long, even blend, for a song that fades away or two that sit well together. */
    Smooth,
    /** A short blend in which the leaving song is muffled quickly, for songs that would fight. */
    Quick,
}

/** A transition as decided from the two songs, in seconds of the leaving song's kept-back end. */
class MixDecision(
    val start: Double,
    val end: Double,
    /** Silence to skip at the start of the arriving song. */
    val skip: Double,
    /** How much faster (above 1) or slower the leaving song runs during the overlap. */
    val speed: Double,
    /** Seconds of the leaving song between two places where beats line up; 0 without beat matching. */
    val grid: Double,
    val style: MixStyle,
    /** Thin out the voice range of whichever song is in the background. */
    val scoop: Boolean,
    val tailBpm: Double,
    val headBpm: Double,
) {
    val overlap: Double get() = (end - start) / speed
}

/** Decides how one song should run into the next, from what [Analysis] heard in both. */
object Mixing {
    /** Seconds of the arriving song that are listened to before the blend starts. */
    const val LOOK = 4.5
    /** Room for the decision to arrive and for waiting on the next beat. */
    const val SLACK = 1.5

    fun decide(
        tail: Features, head: Features, tailSeconds: Double, earliest: Double, maxOverlap: Double, hint: VoiceHint?,
    ): MixDecision {
        var end = tailSeconds - tail.silentTail
        if (end < earliest + 0.3) end = tailSeconds
        val skip = min(head.silentHead, max(0.0, head.seconds - 0.2))
        val room = end - earliest
        if (room < 0.4) return MixDecision(min(earliest, end), end, skip, 1.0, 0.0, MixStyle.Quick, false, tail.bpm, head.bpm)

        // Tempo: the same, or one running at double the other's count.
        var match = false
        var speed = 1.0
        var unit = 0.0
        if (tail.beat > 0 && head.beat > 0 && tail.beatTrust >= 0.15 && head.beatTrust >= 0.12) {
            var best = Double.MAX_VALUE
            var times = 1.0
            for (c in doubleArrayOf(1.0, 2.0, 0.5)) {
                val r = tail.beat / (c * head.beat)
                if (abs(r - 1) < abs(best - 1)) { best = r; times = c }
            }
            if (abs(best - 1) <= 0.08) {
                match = true
                // Differences too small to drift apart in a few seconds are left alone.
                speed = if (abs(best - 1) < 0.004) 1.0 else best
                unit = min(times, 1.0) * head.beat
            }
        }
        val clash = tail.keyTrust >= 0.45 && head.keyTrust >= 0.45 && Analysis.keyDistance(tail.key, head.key) >= 3

        var style: MixStyle
        var want: Double
        if (match) {
            style = MixStyle.Beat
            val beats = floor(maxOverlap / head.beat).toInt()
            val whole = if (beats >= 8) beats - beats % 4 else beats
            want = if (whole >= 2) whole * head.beat else maxOverlap
        } else if (tail.quietClose >= 1.0) {
            style = MixStyle.Smooth
            want = (tail.quietClose + 1.5).coerceIn(min(2.5, maxOverlap), maxOverlap)
        } else {
            style = MixStyle.Smooth
            want = min(maxOverlap, 4.0)
        }
        want = min(want, room / speed)

        // Voices: how long each side is free of singing. Lyrics with times know it; without them the
        // ear can only guess from where a voice would sit in the sound.
        val shortestRest = 0.5
        val sureTail = hint != null && hint.quietEnd >= 0
        val sureHead = hint != null && hint.quietStart >= 0
        var freeTail = 0.0
        if (sureTail) freeTail = max(0.0, hint!!.quietEnd - tail.silentTail)
        else {
            var t = end
            while (t - Features.STEP >= earliest && tail.voice(t - Features.STEP, t) < 0.5) t -= Features.STEP
            freeTail = end - t
        }
        var freeHead = 0.0
        if (sureHead) freeHead = max(0.0, hint!!.quietStart - skip)
        else {
            var t = skip
            while (t + Features.STEP <= head.seconds && head.voice(t, t + Features.STEP) < 0.5) t += Features.STEP
            // What comes after the part that was heard is not known; a quiet opening may well go on.
            freeHead = if (t + Features.STEP > head.seconds) maxOverlap else t - skip
        }
        var scoop = false
        if (want > freeTail + shortestRest && want > freeHead + shortestRest) {
            // Both would sing at once.
            val free = max(if (sureTail) freeTail else 0.0, if (sureHead) freeHead else 0.0)
            if (free >= 2.0) {
                // The lyrics show room where one of them is silent: the blend moves into it.
                want = if (match) max(2 * head.beat, floor(free / head.beat) * head.beat).coerceAtMost(want) else min(want, free)
            } else if (sureTail && sureHead) {
                // No such room: keep it short and thin out the voice in the background.
                scoop = true
                if (!match) {
                    style = MixStyle.Quick
                    want = min(want, 3.0)
                }
            } else {
                // Only a guess that two voices meet: thinning them costs little if the guess is wrong.
                scoop = true
            }
        }
        if (clash) {
            if (match) want = min(want, 8 * head.beat) else {
                style = MixStyle.Quick
                want = min(want, 3.0)
            }
        }

        var start = end - want * speed
        var grid = 0.0
        if (match) {
            grid = speed * unit
            // A beat of the leaving song has to land on a beat of the arriving one once the blend runs.
            val lead = ((head.beatAt - skip) % unit + unit) % unit
            val base = tail.beatAt - speed * lead
            val from = max(earliest, start - grid / 2)
            val aligned = base + ceil((from - base) / grid) * grid
            if (aligned <= end - 0.5) start = aligned else {
                match = false
                style = MixStyle.Smooth
                speed = 1.0
                grid = 0.0
                start = max(earliest, end - want)
            }
        }
        start = start.coerceIn(min(earliest, end), end)
        return MixDecision(start, end, skip, speed, grid, style, scoop, tail.bpm, head.bpm)
    }
}

/** One second-order filter, the same for every channel, each with its own memory. */
private class Biquad(channels: Int) {
    private var b0 = 1f; private var b1 = 0f; private var b2 = 0f; private var a1 = 0f; private var a2 = 0f
    private val z1 = FloatArray(channels)
    private val z2 = FloatArray(channels)

    fun through() { b0 = 1f; b1 = 0f; b2 = 0f; a1 = 0f; a2 = 0f }

    private fun set(nb0: Double, nb1: Double, nb2: Double, a0: Double, na1: Double, na2: Double) {
        b0 = (nb0 / a0).toFloat(); b1 = (nb1 / a0).toFloat(); b2 = (nb2 / a0).toFloat()
        a1 = (na1 / a0).toFloat(); a2 = (na2 / a0).toFloat()
    }

    fun highPass(hz: Double, rate: Int) {
        val w = 2 * PI * hz.coerceIn(10.0, rate * 0.45) / rate
        val alpha = sin(w) / (2 * 0.707)
        val c = cos(w)
        set((1 + c) / 2, -(1 + c), (1 + c) / 2, 1 + alpha, -2 * c, 1 - alpha)
    }

    fun lowPass(hz: Double, rate: Int) {
        val w = 2 * PI * hz.coerceIn(10.0, rate * 0.45) / rate
        val alpha = sin(w) / (2 * 0.707)
        val c = cos(w)
        set((1 - c) / 2, 1 - c, (1 - c) / 2, 1 + alpha, -2 * c, 1 - alpha)
    }

    fun bell(hz: Double, db: Double, q: Double, rate: Int) {
        val a = 10.0.pow(db / 40)
        val w = 2 * PI * hz.coerceIn(10.0, rate * 0.45) / rate
        val alpha = sin(w) / (2 * q)
        val c = cos(w)
        set(1 + alpha * a, -2 * c, 1 - alpha * a, 1 + alpha / a, -2 * c, 1 - alpha / a)
    }

    fun lowShelf(hz: Double, db: Double, rate: Int) {
        val a = 10.0.pow(db / 40)
        val w = 2 * PI * hz.coerceIn(10.0, rate * 0.45) / rate
        val c = cos(w)
        val alpha = sin(w) / 2 * sqrt(2.0)
        val root = 2 * sqrt(a) * alpha
        set(
            a * ((a + 1) - (a - 1) * c + root), 2 * a * ((a - 1) - (a + 1) * c), a * ((a + 1) - (a - 1) * c - root),
            (a + 1) + (a - 1) * c + root, -2 * ((a - 1) + (a + 1) * c), (a + 1) + (a - 1) * c - root,
        )
    }

    fun run(x: Float, ch: Int): Float {
        val y = b0 * x + z1[ch]
        z1[ch] = b1 * x - a1 * y + z2[ch]
        z2[ch] = b2 * x - a2 * y
        return y
    }

    fun forget() { z1.fill(0f); z2.fill(0f) }
}

/**
 * Lets the end of one song run into the start of the next. It always keeps the last seconds back;
 * when a song ends and another follows, that tail is played over the head of the new one.
 *
 * Plain mode fades one out as the other fades in. Smart mode first listens to both: it drops the
 * silence between them, matches the tempo and lines up the beats when the two are close, swaps the
 * basses instead of piling them up, and keeps two voices from singing over each other where it
 * can. Works on interleaved 16-bit samples.
 */
class Blend(private val worker: Executor = background) {
    private enum class Phase { Play, Plain, Look, Mix }

    /** A transition ready to be carried out, in interleaved samples of the kept-back tail. */
    class Plan(
        val headSkip: Int,
        val tailStart: Int,
        val tailEnd: Int,
        /** The overlap part of the tail at its new tempo, or null when the tail is used as it is. */
        val stretched: ShortArray?,
        val grid: Int,
        val speed: Double,
        val style: MixStyle,
        val scoop: Boolean,
        val decision: MixDecision?,
    )

    private class Answer(val turn: Int, val plan: Plan?)
    private class Studied(val turn: Int, val features: Features)

    private var rate = 48000
    private var channels = 2
    private val hold = ShortQueue()
    private var tail = ShortArray(0)
    private var tailSize = 0
    private var tailAt = 0
    private var phase = Phase.Play

    // Smart transitions.
    @Volatile private var turn = 0
    @Volatile private var answer: Answer? = null
    @Volatile private var studied: Studied? = null
    private var asked = false
    private var plan: Plan? = null
    private var source = ShortArray(0)
    private var sourceAt = 0
    private var sourceFrom = 0
    private var sourceEnd = 0
    private var pure = 0L
    private var hintAtEnd: VoiceHint? = null
    private var scratch = ShortArray(0)
    private var cut = Biquad(2)
    private var dip = Biquad(2)
    private var shelf = Biquad(2)
    private var rise = Biquad(2)

    /** Length of the blend in seconds; 0 passes sound straight through. In smart mode the longest it may be. */
    @Volatile var seconds = 0
    /** Listen to both songs and mix them instead of only fading. */
    @Volatile var smart = false
    /** What the lyrics say about the song that is playing and the one after it. */
    @Volatile var hint: VoiceHint? = null

    /**
     * How far, in milliseconds, the sound of the current song runs behind the position the player
     * reports for it. [epoch] goes up each time a song ends; until the player has moved on to the
     * new song the value for the old one is [priorLeadMs].
     */
    @Volatile var leadMs = 0L; private set
    @Volatile var priorLeadMs = 0L; private set
    @Volatile var epoch = 0; private set
    /** The last transition that was decided, for tests and for curiosity. */
    @Volatile var lastDecision: MixDecision? = null; private set

    /** True while the end of the song before is still being played or mixed in. */
    val blending: Boolean get() = phase != Phase.Play

    fun configure(sampleRate: Int, channelCount: Int) {
        if (sampleRate != rate || channelCount != channels) {
            hold.clear()
            dropTail()
            cut = Biquad(channelCount); dip = Biquad(channelCount); shelf = Biquad(channelCount); rise = Biquad(channelCount)
        }
        rate = sampleRate
        channels = channelCount
    }

    private fun samples(seconds: Double) = (seconds * rate).toInt() * channels

    private fun capacity(): Int {
        val s = seconds.coerceIn(0, MAX_SECONDS)
        return if (s == 0) 0 else if (smart) samples(s + Mixing.LOOK + Mixing.SLACK) else s * rate * channels
    }

    private fun dropTail() {
        tailSize = 0
        tailAt = 0
        phase = Phase.Play
        plan = null
        answer = null
        asked = false
        turn++
    }

    /**
     * Takes [count] samples of [input] (which it may change) and returns how many samples to play
     * now, after making sure [out] can hold them. They are written from the start of the array
     * that [out] returns.
     */
    fun push(input: ShortArray, count: Int, out: (Int) -> ShortArray): Int {
        if (phase == Phase.Look || phase == Phase.Mix) return mixed(input, count, out)
        if (phase == Phase.Plain) fade(input, count)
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

    private fun fade(input: ShortArray, count: Int) {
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
        if (tailAt >= tailSize) dropTail()
    }

    // region Smart

    /** The arriving song is collected while the leaving one plays out; then the two are mixed as planned. */
    private fun mixed(input: ShortArray, count: Int, out: (Int) -> ShortArray): Int {
        hold.add(input, 0, count)
        val buffer = out(count)
        var written = 0
        if (phase == Phase.Look) {
            val got = answer
            if (plan == null && got != null && got.turn == turn) adopt(got.plan ?: simple())
            // Ask once enough of the new song is here, or sooner when the old one is running out.
            val askAt = max(0, tailSize - samples(2.0 + Mixing.SLACK))
            if (plan == null && !asked && (hold.size >= samples(Mixing.LOOK) || tailAt >= askAt)) ask()
            val got2 = answer
            if (plan == null && got2 != null && got2.turn == turn) adopt(got2.plan ?: simple())
            if (plan == null && tailAt >= tailSize - samples(1.0)) adopt(simple())
            val until = plan?.tailStart ?: (tailSize - samples(1.0))
            val n = min(count - written, max(0, until - tailAt))
            if (n > 0) {
                System.arraycopy(tail, tailAt, buffer, written, n)
                tailAt += n
                written += n
                pure += n
                leadMs = pure / channels * 1000 / rate
            }
            val ready = plan
            if (ready != null && tailAt >= ready.tailStart) begin(ready)
        }
        if (phase == Phase.Mix) {
            val n = min(min(count - written, sourceEnd - sourceAt), hold.size) / channels * channels
            if (n > 0) {
                if (scratch.size < n) scratch = ShortArray(n)
                hold.take(scratch, 0, n)
                render(scratch, n, buffer, written)
                sourceAt += n
                written += n
            }
            if (sourceEnd - sourceAt < channels) dropTail()
        }
        return written
    }

    private fun simple() = Plan(0, tailAt, tailSize, null, 0, 1.0, MixStyle.Smooth, false, null)

    private fun ask() {
        asked = true
        val mine = turn
        val head = ShortArray(hold.size / channels * channels)
        hold.peek(head, head.size)
        val earliest = min(tailSize, tailAt + samples(0.6))
        val ref = tail
        val size = tailSize
        val r = rate
        val ch = channels
        val longest = seconds.coerceIn(1, MAX_SECONDS).toDouble()
        val voices = hintAtEnd
        worker.execute {
            if (mine != turn) return@execute
            answer = Answer(mine, runCatching {
                val known = studied?.takeIf { it.turn == mine }?.features ?: Analysis.study(ref, size, ch, r)
                val arriving = Analysis.study(head, head.size, ch, r, wantBeat = head.size.toDouble() / (r * ch) >= 3.0)
                val d = Mixing.decide(known, arriving, size.toDouble() / (r * ch), earliest.toDouble() / (r * ch), longest, voices)
                fun at(seconds: Double) = ((seconds * r).toInt() * ch).coerceIn(0, size)
                val from = max(earliest, at(d.start))
                val to = max(from, at(d.end))
                val stretched = if (d.speed != 1.0 && to - from > ch * r / 2) {
                    Stretch.run(ref.copyOfRange(from, to), to - from, ch, r, d.speed)
                } else null
                lastDecision = d
                Plan(at(d.skip), from, to, stretched, at(d.grid), d.speed, d.style, d.scoop, d)
            }.getOrNull())
        }
    }

    /** Takes a plan over. One that arrives after its starting point has passed moves on to a later beat. */
    private fun adopt(p: Plan) {
        var start = p.tailStart
        var skipped = 0
        if (start < tailAt) {
            if (p.grid > 0) {
                val beats = (tailAt - start + p.grid - 1) / p.grid
                start += beats * p.grid
                skipped = ((beats * p.grid / channels) / p.speed).toInt() * channels
            } else {
                skipped = tailAt - start
                start = tailAt
            }
        }
        if (start >= p.tailEnd - samples(0.3)) {
            // Too little is left to do it properly: blend what remains.
            plan = Plan(p.headSkip, tailAt, max(tailAt, p.tailEnd), null, 0, 1.0, MixStyle.Smooth, false, p.decision)
            source = tail
            sourceAt = tailAt
            sourceEnd = max(tailAt, p.tailEnd)
        } else {
            plan = Plan(p.headSkip, start, p.tailEnd, p.stretched, p.grid, p.speed, p.style, p.scoop, p.decision)
            if (p.stretched != null) {
                source = p.stretched
                sourceAt = min(skipped, p.stretched.size)
                sourceEnd = p.stretched.size
            } else {
                source = tail
                sourceAt = start
                sourceEnd = p.tailEnd
            }
        }
        sourceFrom = sourceAt
    }

    private fun begin(p: Plan) {
        val skip = min(p.headSkip, max(0, hold.size - channels)) / channels * channels
        hold.drop(skip)
        leadMs = max(0L, pure - skip) / channels * 1000 / rate
        cut.forget(); dip.forget(); shelf.forget(); rise.forget()
        cut.through(); dip.through(); shelf.through(); rise.through()
        phase = Phase.Mix
    }

    /** Mixes [count] samples of the arriving song in [head] with the leaving one, into [buffer] from [offset]. */
    private fun render(head: ShortArray, count: Int, buffer: ShortArray, offset: Int) {
        val p = plan ?: return
        val total = max(1, (sourceEnd - sourceFrom) / channels)
        val frames = count / channels
        var leaving = 1f
        var arriving = 0f
        var i = 0
        var at = sourceAt
        for (f in 0 until frames) {
            val done = (at - sourceFrom) / channels
            if (f == 0 || done % 32 == 0) {
                val x = ((done + 0.5) / total).coerceIn(0.0, 1.0)
                leaving = cos(x * PI / 2).toFloat()
                arriving = sin(x * PI / 2).toFloat()
                shape(p, x)
            }
            for (ch in 0 until channels) {
                val old = dip.run(cut.run(source[at] / 32768f, ch), ch)
                val new = rise.run(shelf.run(head[i] / 32768f, ch), ch)
                buffer[offset + i] = (limit(old * leaving + new * arriving) * 32767f).toInt().toShort()
                i++
                at++
            }
        }
    }

    /** Sets the filters for the point [x] of the way through the overlap, 0 to 1. */
    private fun shape(p: Plan, x: Double) {
        fun ramp(from: Double, to: Double) = ((x - from) / (to - from)).coerceIn(0.0, 1.0)
        when (p.style) {
            MixStyle.Beat -> {
                // The basses swap around the middle instead of both booming at once.
                val up = ramp(0.3, 1.0)
                if (up <= 0) cut.through() else cut.highPass(25 * 48.0.pow(up), rate)
                val low = -15 * (1 - ramp(0.0, 0.5))
                if (low > -0.1) shelf.through() else shelf.lowShelf(200.0, low, rate)
            }
            MixStyle.Smooth -> {
                val up = ramp(0.5, 1.0)
                if (up <= 0) cut.through() else cut.highPass(25 * 20.0.pow(up), rate)
                shelf.through()
            }
            MixStyle.Quick -> {
                // The leaving song sinks behind a curtain, voice first.
                cut.lowPass(16000 * (600.0 / 16000).pow(x), rate)
                shelf.through()
            }
        }
        if (p.scoop) {
            dip.bell(1800.0, -10 * ramp(0.0, 0.5), 0.9, rate)
            val held = -7 * (1 - ramp(0.0, 0.6))
            if (held > -0.1) rise.through() else rise.bell(1800.0, held, 0.9, rate)
        } else {
            dip.through()
            rise.through()
        }
    }

    // endregion

    /**
     * The song is over. With [another] true the samples kept back are saved to be mixed into the
     * next song and nothing is returned; otherwise they are all returned to be played out.
     */
    fun end(another: Boolean, out: (Int) -> ShortArray): Int {
        val n = hold.size
        // The player also ends the empty stream between two songs; that must leave a saved tail alone.
        if (n == 0) return 0
        priorLeadMs = leadMs
        leadMs = 0
        pure = 0
        epoch++
        if (another && capacity() > 0) {
            // A song that ends before the one before it was through takes over; the older tail is let go.
            if (phase != Phase.Play) dropTail()
            if (tail.size < n) tail = ShortArray(n)
            hold.take(tail, 0, n)
            tailSize = n
            tailAt = 0
            if (smart && n >= samples(3.0)) {
                phase = Phase.Look
                hintAtEnd = hint
                val mine = turn
                val ref = tail
                val r = rate
                val ch = channels
                worker.execute {
                    if (mine != turn) return@execute
                    runCatching { studied = Studied(mine, Analysis.study(ref, n, ch, r)) }
                }
            } else phase = Phase.Plain
            return 0
        }
        hold.take(out(n), 0, n)
        return n
    }

    /** Drops what is kept back, after a jump to another place. [keepTail] spares a tail saved by [end]. */
    fun flush(keepTail: Boolean) {
        hold.clear()
        if (!keepTail) {
            dropTail()
            leadMs = 0
            priorLeadMs = 0
        }
    }

    companion object {
        const val MAX_SECONDS = 12
        private val background: Executor = Executors.newSingleThreadExecutor { Thread(it, "mix").apply { isDaemon = true } }
    }
}
