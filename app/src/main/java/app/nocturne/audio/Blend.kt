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
import kotlin.math.roundToInt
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
    /**
     * Both songs have a beat and their tempos are close: the leaving song is eased to the new tempo,
     * the beats are laid on top of each other, the basses change hands on a beat and the old song is
     * swept away upwards.
     */
    Beat,
    /** The leaving song keeps its beat going while the arriving one opens without one; same moves, nothing to line up. */
    Blend,
    /** Two beats that will not go together: a short handover in which the old song is thinned out and leaves an echo. */
    Filter,
    /** A song that fades or ends without a beat: a long, even blend over its ending. */
    Smooth,
    /** Hardly any room: a short blend in which the leaving song is muffled quickly. */
    Quick,
}

/** A transition as decided from the two songs. Times are seconds of the leaving song's kept-back end unless said otherwise. */
class MixDecision(
    val style: MixStyle,
    /** From here on the leaving song is eased towards the new tempo. The same as [start] when the tempo stays. */
    val from: Double,
    /** Where the two songs start to sound together. */
    val start: Double,
    /** Where the leaving song is over; whatever it had after this is left out. */
    val end: Double,
    /** Silence to skip at the start of the arriving song. */
    val skip: Double,
    /** How much faster (above 1) or slower the leaving song runs during the overlap. */
    val speed: Double,
    /** Seconds into the overlap, as it is heard, at which the arriving song takes over. */
    val swap: Double,
    /** Seconds between the echoes the leaving song goes out with; 0 for none. */
    val echo: Double,
    /** Thin out the voice range of whichever song is in the background. */
    val scoop: Boolean,
    val tailBpm: Double,
    val headBpm: Double,
    /** How clearly the two beats fall together, in spreads above chance; 0 when they were not lined up. */
    val fit: Double,
    /** Seconds of sound at the end of the leaving song that are not played: its fade or last ring. */
    val cut: Double,
) {
    val overlap: Double get() = (end - start) / speed
}

/** Decides how one song should run into the next, from what [Analysis] heard in both. */
object Mixing {
    /** Seconds of the arriving song that are listened to before the transition is planned. */
    const val LOOK = 15.0
    /** How long before the overlap the leaving song starts to drift towards the new tempo. */
    const val GLIDE = 6.0
    /** The furthest two tempos may be apart and still be brought together. */
    const val REACH = 0.08

    fun decide(
        tail: Features, head: Features, tailSeconds: Double, earliest: Double, maxOverlap: Double, hint: VoiceHint?,
    ): MixDecision {
        var soundEnd = tailSeconds - tail.silentTail
        if (soundEnd < earliest + 0.3) soundEnd = tailSeconds
        val skip = min(head.silentHead, max(0.0, head.seconds - 0.2))
        val room = soundEnd - earliest

        fun sing(start: Double, end: Double, overlap: Double): Boolean {
            val leaving = if (hint != null && hint.quietEnd >= 0) tailSeconds - hint.quietEnd > start + 0.5 else tail.voice(start, end) >= 0.5
            val arriving = if (hint != null && hint.quietStart >= 0) hint.quietStart - skip < overlap - 0.5 else head.voice(skip, skip + overlap) >= 0.5
            return leaving && arriving
        }
        fun made(style: MixStyle, start: Double, end: Double, swap: Double, echo: Double = 0.0, scoop: Boolean = false) =
            MixDecision(style, start, start, end, skip, 1.0, swap, echo, scoop, tail.bpm, head.bpm, 0.0, max(0.0, soundEnd - end))

        if (room < 0.4) {
            val start = min(earliest, soundEnd)
            return made(MixStyle.Quick, start, soundEnd, (soundEnd - start) / 2)
        }

        // Where the song stops being itself and only fades or rings away. A blend over what comes after
        // that is a blend with next to nothing, so the handover is placed before it.
        val bodyEnd = if (tail.quietClose >= 1.5) max(earliest + min(room, 2.0), soundEnd - tail.quietClose) else soundEnd
        val space = bodyEnd - earliest

        val drums = tail.beat > 0 && tail.beatTrust >= 0.26 && tail.drive(bodyEnd - 6, bodyEnd) >= 0.5
        val opens = head.beat > 0 && head.beatTrust >= 0.2 && head.drive(skip, skip + 6) >= 0.5
        val clash = tail.keyTrust >= 0.45 && head.keyTrust >= 0.45 && Analysis.keyDistance(tail.key, head.key) >= 3

        if (drums && opens) {
            // Tempo: the same, or one counted at double the other. Dotted rhythms make a song read at
            // one and a half times its beat now and then; those are tried too, and kept only when the
            // two then fall together beyond doubt.
            var ratio = Double.MAX_VALUE
            var times = 1.0
            for (c in doubleArrayOf(1.0, 2.0, 0.5, 1.5, 2 / 3.0)) {
                val r = tail.beat / (c * head.beat)
                if (abs(r - 1) < abs(ratio - 1)) { ratio = r; times = c }
            }
            if (abs(ratio - 1) <= REACH) {
                // Differences too small to drift apart in a few seconds are left alone.
                val speed = if (abs(ratio - 1) < 0.004) 1.0 else ratio
                val hb = head.beat
                val shared = max(times, 1.0) * hb
                var beats = 32
                while (beats > 4 && beats * hb > maxOverlap * 1.05) beats /= 2
                if (clash) beats = min(beats, 8)
                while (beats >= 4) {
                    val length = beats * hb
                    // The overlap may slide back by up to four shared beats to find where the two fall together.
                    val slide = 4 * shared
                    val latest = bodyEnd - length * speed
                    if (latest - slide * speed >= earliest) {
                        val found = line(tail, head, latest, speed, skip, length, slide)
                        val sure = if (times == 1.5 || times == 2 / 3.0) 3.0 else 2.0
                        if (found != null && found.second >= sure) {
                            val start = latest - found.first * speed
                            val end = start + length * speed
                            val from = if (speed == 1.0) start else max(earliest, start - GLIDE)
                            // The basses change hands on the beat of the new song nearest the middle.
                            val first = ((head.beatAt - skip) % hb + hb) % hb
                            val swap = (first + ((length / 2 - first) / hb).roundToInt() * hb).coerceIn(length * 0.3, length * 0.7)
                            return MixDecision(
                                MixStyle.Beat, from, start, end, skip, speed, swap, 0.0, sing(start, end, length),
                                tail.bpm, head.bpm, found.second, max(0.0, soundEnd - end),
                            )
                        }
                        break
                    }
                    beats /= 2
                }
            }
        }
        if (drums && !opens && !clash && space >= 2.0) {
            // Nothing in the new song's opening to fall out of step with: the old beat carries on under it.
            val length = min(min(maxOverlap, 16 * tail.beat), space).coerceAtLeast(min(2.0, space))
            val start = bodyEnd - length
            return made(MixStyle.Blend, start, bodyEnd, length / 2, scoop = sing(start, bodyEnd, length))
        }
        if (drums && space >= 1.5) {
            val length = min(min(maxOverlap, 5.0), min(8 * tail.beat, space)).coerceAtLeast(min(2.0, space))
            var echo = tail.beat * 0.75
            while (echo > 0.6) echo /= 2
            while (echo < 0.2) echo *= 2
            return made(MixStyle.Filter, bodyEnd - length, bodyEnd, length / 2, echo)
        }
        // No beat to work with: the new song comes in over the old one's ending.
        var want = if (tail.quietClose >= 1.0) (tail.quietClose + 1.5).coerceIn(min(2.5, maxOverlap), maxOverlap) else min(maxOverlap, 4.0)
        want = min(want, room)
        val start = soundEnd - want
        return made(MixStyle.Smooth, start, soundEnd, want / 2, scoop = sing(start, soundEnd, want))
    }

    /**
     * Finds how far back from [latest] the overlap has to start so that what begins in the leaving
     * song (drum hits, notes) begins together with what begins in the arriving one. Gives the shift in
     * seconds as heard and how far the best place stands out from the rest, or null without sound.
     */
    fun line(tail: Features, head: Features, latest: Double, speed: Double, skip: Double, length: Double, slide: Double): Pair<Double, Double>? {
        val fps = head.fps
        if (fps <= 0 || tail.fps <= 0) return null
        val base = (skip * fps).toInt()
        val n = min((length * fps).toInt(), head.onsets.size - base)
        if (n < fps) return null
        fun old(seconds: Double): Float {
            val pos = seconds * tail.fps
            val i = floor(pos).toInt()
            if (i < 0 || i + 1 >= tail.onsets.size) return 0f
            val f = (pos - i).toFloat()
            return tail.onsets[i] * (1 - f) + tail.onsets[i + 1] * f
        }
        val steps = (slide * fps * 2).toInt().coerceAtLeast(2)
        val scores = DoubleArray(steps)
        for (k in 0 until steps) {
            val start = latest - k / (fps * 2) * speed
            var sum = 0.0
            for (i in 0 until n) sum += old(start + speed * i / fps) * head.onsets[base + i]
            scores[k] = sum
        }
        val mean = scores.average()
        var spread = 0.0
        for (v in scores) spread += (v - mean) * (v - mean)
        spread = sqrt(spread / steps)
        if (spread < 1e-9) return null
        val best = scores.indices.maxByOrNull { scores[it] } ?: return null
        // Of places that fit about as well, the one that costs the leaving song least of its ending.
        val good = mean + 0.92 * (scores[best] - mean)
        var pick = best
        for (k in 0 until best) {
            val peak = (k == 0 || scores[k] >= scores[k - 1]) && scores[k] >= scores[k + 1]
            if (peak && scores[k] >= good) { pick = k; break }
        }
        return pick / (fps * 2) to (scores[pick] - mean) / spread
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

    fun highPass(hz: Double, rate: Int, q: Double = 0.707) {
        val w = 2 * PI * hz.coerceIn(10.0, rate * 0.45) / rate
        val alpha = sin(w) / (2 * q)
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
 * Turns the position an audio output counts into the one that is heard, across songs whose ends
 * were kept back by [Blend]. Times are microseconds of the player's own clock.
 *
 * The output starts counting a new song the moment its first sound is handed over. By then the old
 * song still has all of what was kept back to play, so the position stays with it until the new
 * song takes over in the mix, and from there runs in the new song from as far in as it then is.
 */
class Heard {
    private class Edge(val timeUs: Long, val turn: Blend.Turnover)

    private val edges = ArrayDeque<Edge>()

    /** The song that [turn] was kept from ends, for the output, at [timeUs]. */
    fun edge(timeUs: Long, turn: Blend.Turnover) {
        edges.addLast(Edge(timeUs, turn))
    }

    fun clear() = edges.clear()

    private fun us(frames: Long, rate: Int) = frames * 1_000_000L / rate

    fun place(raw: Long): Long {
        while (edges.size > 1 && raw >= edges[1].timeUs) edges.removeFirst()
        val edge = edges.firstOrNull() ?: return raw
        if (raw < edge.timeUs) return raw
        val since = raw - edge.timeUs
        val turn = edge.turn
        val switch = turn.switchFrames
        // Still the old song: it had this much left when the new one was handed over.
        if (switch < 0 || since < us(switch, turn.rate)) {
            return (edge.timeUs - us(turn.tailFrames, turn.rate) + since).coerceIn(0, (edge.timeUs - 1).coerceAtLeast(0))
        }
        return edge.timeUs + since - us(switch, turn.rate) + us(turn.headFrames, turn.rate)
    }

    /** How many frames had been heard, of all handed on since the last jump, when the output stood at [raw]. */
    fun played(raw: Long, startUs: Long, rate: Int): Long {
        val edge = edges.lastOrNull { it.timeUs <= raw }
        return if (edge != null) edge.turn.emittedBefore / edge.turn.channels + (raw - edge.timeUs) * rate / 1_000_000L
        else (raw - startUs).coerceAtLeast(0) * rate / 1_000_000L
    }
}

/** What can be said about a transition at the moment it starts. */
class MixNote(
    val style: MixStyle,
    val tailBpm: Double,
    val headBpm: Double,
    val speed: Double,
    /** Seconds the two songs sound together. */
    val overlap: Double,
    /** Seconds of fade or last ring left out at the end of the leaving song. */
    val cut: Double,
    /** Seconds of silence dropped between the two. */
    val silence: Double,
    val fit: Double,
)

/**
 * Lets the end of one song run into the start of the next. It always keeps the last seconds back;
 * when a song ends and another follows, that tail is played over the head of the new one.
 *
 * Plain mode fades one out as the other fades in. Smart mode works the way a DJ does: it keeps half
 * a minute back, listens to both songs, drops the silence between them and places the handover
 * before the old song's fade. When the tempos are close it eases the old song to the new tempo,
 * lays beat on beat, lets the basses change hands and sweeps the old song away; when they are not,
 * it thins the old song out and lets it leave on an echo. Works on interleaved 16-bit samples.
 */
class Blend(private val worker: Executor = background, private val clock: () -> Long = System::nanoTime) {
    private enum class Phase { Play, Plain, Look, Glide, Mix }

    /**
     * Where the sound stands after a song has ended and its tail was kept, for whoever reports the
     * position: counted in frames played since that moment, the old song is still the one heard
     * until [switchFrames], and from there the new one is, [headFrames] into it. [emittedBefore] is
     * how many samples had been handed on, since the last jump, when the song ended.
     */
    class Turnover(val tailFrames: Long, val rate: Int, val channels: Int, val emittedBefore: Long) {
        @Volatile var switchFrames = -1L; private set
        @Volatile var headFrames = 0L; private set
        fun set(switch: Long, head: Long) { headFrames = head; switchFrames = switch }
    }

    /** A transition ready to be carried out, in interleaved samples. */
    class Plan(
        val headSkip: Int,
        /** The place in the kept-back tail from which [body] is played instead of it. */
        val from: Int,
        /** The leaving song from there on, as it is to be heard: eased to the new tempo, or the tail itself. */
        val body: ShortArray,
        val bodyFrom: Int,
        /** The place in [body] where the two songs start to sound together, and where it is over. */
        val mixAt: Int,
        val bodyEnd: Int,
        /** Samples of the tail that [body] covers before the overlap, when it is not the tail itself; else 0. */
        val glide: Int,
        /** Samples into the overlap at which the arriving song takes over. */
        val swap: Int,
        /** Frames between echoes; 0 for none. */
        val echo: Int,
        /** Frames in one beat of the arriving song; 0 when not known. */
        val beat: Int,
        val style: MixStyle,
        val scoop: Boolean,
        val decision: MixDecision?,
        val note: MixNote?,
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
    private var bodyAt = 0
    private var mixLen = 0
    private var mixDone = 0
    private var ring = 0
    private var outSince = 0L
    private var lookSince = 0L
    private var hintAtEnd: VoiceHint? = null
    private var scratch = ShortArray(0)
    private var cut = Biquad(2)
    private var dip = Biquad(2)
    private var shelf = Biquad(2)
    private var rise = Biquad(2)
    private var line: FloatArray? = null
    private var lineAt = 0
    private var lineLow = FloatArray(2)
    private var gainOld = 1f
    private var gainNew = 0f
    private var send = 0f

    // Leaving a song in the middle.
    private var recent = ShortArray(0)
    private var recentAt = 0
    private var recentSize = 0
    @Volatile private var armedUntil = 0L
    private var fadeLeft = 0
    private var fadeTotal = 0

    /** Length of the blend in seconds; 0 passes sound straight through. In smart mode the longest it may be. */
    @Volatile var seconds = 0
    /** Listen to both songs and mix them instead of only fading. */
    @Volatile var smart = false
    /** What the lyrics say about the song that is playing and the one after it. */
    @Volatile var hint: VoiceHint? = null
    /** False lets the next song end on its own, with nothing mixed into it: the music is to stop there. */
    @Volatile var mixNext = true
    /** Told, on the audio thread, when a smart transition starts. */
    @Volatile var onMix: ((MixNote) -> Unit)? = null
    /** The last song end that kept a tail back; see [Turnover]. */
    @Volatile var turnover: Turnover? = null; private set
    /** Samples handed on since the last jump. */
    @Volatile var emitted = 0L; private set
    /** For listening tests: 1 lets only the leaving song through a transition, 2 only the arriving one. */
    @Volatile var solo = 0
    /** The last transition that was decided, for tests and for curiosity. */
    @Volatile var lastDecision: MixDecision? = null; private set

    /** True while the end of the song before is still being played or mixed in. */
    val blending: Boolean get() = phase != Phase.Play

    val sampleRate: Int get() = rate
    val channelCount: Int get() = channels

    fun configure(sampleRate: Int, channelCount: Int) {
        if (sampleRate != rate || channelCount != channels || recent.isEmpty()) {
            if (sampleRate != rate || channelCount != channels) {
                hold.clear()
                dropTail()
            }
            cut = Biquad(channelCount); dip = Biquad(channelCount); shelf = Biquad(channelCount); rise = Biquad(channelCount)
            lineLow = FloatArray(channelCount)
            recent = ShortArray(sampleRate * channelCount)
            recentAt = 0
            recentSize = 0
        }
        rate = sampleRate
        channels = channelCount
    }

    private fun samples(seconds: Double) = (seconds * rate).toInt() * channels

    private fun capacity(): Int {
        val s = seconds.coerceIn(0, MAX_SECONDS)
        return if (s == 0) 0 else if (smart) samples(SMART_SECONDS) else s * rate * channels
    }

    private fun dropTail() {
        // Whoever follows the position must not wait for a handover that will not come.
        turnover?.let { if (it.switchFrames < 0) it.set(outSince / channels, 0) }
        tailSize = 0
        tailAt = 0
        phase = Phase.Play
        plan = null
        answer = null
        asked = false
        line = null
        turn++
    }

    /**
     * Takes [count] samples of [input] (which it may change) and returns how many samples to play
     * now, after making sure [out] can hold them. They are written from the start of the array
     * that [out] returns.
     */
    fun push(input: ShortArray, count: Int, out: (Int) -> ShortArray): Int {
        val n = take(input, count, out)
        if (n > 0) passOn(out(n), n)
        return n
    }

    private fun take(input: ShortArray, count: Int, out: (Int) -> ShortArray): Int {
        if (phase == Phase.Look || phase == Phase.Glide || phase == Phase.Mix) return mixed(input, count, out)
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

    /** Everything that leaves passes here: counted, kept for a moment, and faded in after a jump away from another song. */
    private fun passOn(buffer: ShortArray, n: Int) {
        if (fadeLeft > 0) {
            var i = 0
            while (i < n && fadeLeft > 0) {
                val g = 1f - fadeLeft.toFloat() / fadeTotal
                for (ch in 0 until channels) { if (i < n) buffer[i] = (buffer[i] * g).toInt().toShort(); i++ }
                fadeLeft -= channels
            }
        }
        emitted += n
        if (recent.isEmpty()) return
        var from = if (n > recent.size) n - recent.size else 0
        var left = n - from
        while (left > 0) {
            val k = minOf(left, recent.size - recentAt)
            System.arraycopy(buffer, from, recent, recentAt, k)
            recentAt = (recentAt + k) % recent.size
            from += k
            left -= k
        }
        recentSize = minOf(recent.size, recentSize + n)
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

    /**
     * The leaving song plays on from what was kept of it while the arriving one is taken in, far
     * faster than it is played, and studied; then the two are mixed as planned.
     */
    private fun mixed(input: ShortArray, count: Int, out: (Int) -> ShortArray): Int {
        hold.add(input, 0, count)
        var want = count
        if (phase == Phase.Look && plan == null) {
            if (!asked) {
                val left = tailSize - tailAt
                val enough = hold.size >= samples(Mixing.LOOK) || (left <= samples(seconds + 2.5) && hold.size >= samples(3.0))
                if (enough) ask() else want = pace(count)
            }
            val got = answer
            if (got != null && got.turn == turn) adopt(got.plan ?: simple())
            if (plan == null && tailAt >= tailSize - samples(1.0)) adopt(simple())
        }
        val buffer = out(want)
        var written = 0
        if (phase == Phase.Look) {
            val p = plan
            val until = p?.from ?: (tailSize - samples(1.0))
            val n = min(want - written, max(0, until - tailAt))
            if (n > 0) {
                System.arraycopy(tail, tailAt, buffer, written, n)
                tailAt += n
                written += n
                outSince += n
            }
            if (p != null && tailAt >= p.from) phase = Phase.Glide
        }
        if (phase == Phase.Glide) {
            val p = plan ?: return written
            val n = min(want - written, max(0, p.mixAt - bodyAt))
            if (n > 0) {
                System.arraycopy(p.body, bodyAt, buffer, written, n)
                bodyAt += n
                written += n
                outSince += n
            }
            if (bodyAt >= p.mixAt) begin(p)
        }
        if (phase == Phase.Mix) {
            val n = min(min(want - written, mixLen + ring - mixDone), hold.size) / channels * channels
            if (n > 0) {
                if (scratch.size < n) scratch = ShortArray(n)
                hold.take(scratch, 0, n)
                render(scratch, n, buffer, written)
                written += n
            }
            if (mixLen + ring - mixDone < channels) dropTail()
        }
        return written
    }

    /**
     * How much of the leaving song to hand on while the arriving one is being taken in: an eighth of
     * what comes in, so a quarter of a minute is in hand within two seconds, but never less than the
     * clock has used up, so the output cannot run dry when sound arrives slowly.
     */
    private fun pace(count: Int): Int {
        val owed = ((clock() - lookSince) / 1e9 * rate).toLong() * channels - outSince
        return max(count / channels / 8 * channels, min(owed, count.toLong()).toInt().coerceAtLeast(0) / channels * channels)
    }

    private fun simple(): Plan {
        val at = tailAt
        return Plan(0, at, tail, at, at, tailSize, 0, (tailSize - at) / channels / 2 * channels, 0, 0, MixStyle.Smooth, false, null, null)
    }

    private fun ask() {
        asked = true
        val mine = turn
        val head = ShortArray(min(hold.size, samples(Mixing.LOOK + 1.0)) / channels * channels)
        hold.peek(head, head.size)
        // The answer takes a moment; nothing may be planned for before it can be there.
        val earliest = min(tailSize, tailAt + samples(2.0))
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
                val seconds = size.toDouble() / (r * ch)
                val d = Mixing.decide(known, arriving, seconds, earliest.toDouble() / (r * ch), longest, voices)
                fun at(s: Double) = ((s * r).toInt() * ch).coerceIn(0, size)
                val from = max(earliest, at(d.from))
                val start = max(from, at(d.start))
                val end = max(start, at(d.end))
                val swap = (d.swap * r).toInt() * ch
                val note = MixNote(
                    d.style, d.tailBpm, d.headBpm, d.speed, d.overlap, d.cut,
                    known.silentTail + d.skip, d.fit,
                )
                val beat = (arriving.beat * r).toInt()
                val echo = (d.echo * r).toInt()
                lastDecision = d
                if (d.speed != 1.0 && end - start > ch * r / 2) {
                    val glide = (start - from) / ch
                    val body = Stretch.glide(ref.copyOfRange(from, end), end - from, ch, r, d.speed, glide)
                    val mixAt = min(Stretch.glided(glide, d.speed) * ch, body.size)
                    Plan(at(d.skip), from, body, 0, mixAt, body.size, start - from, min(swap, body.size - mixAt), echo, beat, d.style, d.scoop, d, note)
                } else {
                    Plan(at(d.skip), start, ref, start, start, end, 0, min(swap, end - start), echo, beat, d.style, d.scoop, d, note)
                }
            }.getOrNull())
        }
    }

    /** Takes a plan over. One that arrives after its starting point has passed joins in where the song is by now, if it still can. */
    private fun adopt(p: Plan) {
        if (p.glide > 0) {
            val late = tailAt - p.from
            when {
                late <= 0 -> { plan = p; bodyAt = p.bodyFrom }
                late < p.glide - samples(0.05) -> {
                    plan = p
                    bodyAt = (late.toLong() * p.mixAt / p.glide).toInt() / channels * channels
                }
                else -> { plan = simple(); bodyAt = tailAt }
            }
            return
        }
        val at = max(tailAt, p.from)
        if (p.body !== tail || at >= p.bodyEnd - samples(0.3)) {
            if (p.body !== tail && tailAt <= p.from) { plan = p; bodyAt = p.bodyFrom } else { plan = simple(); bodyAt = tailAt }
            return
        }
        val mixAt = max(p.mixAt, at)
        val swap = (p.swap - (mixAt - p.mixAt)).coerceIn(0, p.bodyEnd - mixAt)
        plan = Plan(p.headSkip, at, tail, at, mixAt, p.bodyEnd, 0, swap, p.echo, p.beat, p.style, p.scoop, p.decision, p.note)
        bodyAt = at
    }

    private fun begin(p: Plan) {
        val skip = min(p.headSkip, max(0, hold.size - channels)) / channels * channels
        hold.drop(skip)
        mixLen = (p.bodyEnd - p.mixAt).coerceAtLeast(0)
        mixDone = 0
        ring = if (p.echo > 0) samples(RING) else 0
        turnover?.set((outSince + p.swap) / channels, ((skip + p.swap) / channels).toLong())
        cut.forget(); dip.forget(); shelf.forget(); rise.forget()
        cut.through(); dip.through(); shelf.through(); rise.through()
        line = if (p.echo > 0) FloatArray(p.echo * channels) else null
        lineAt = 0
        lineLow.fill(0f)
        phase = Phase.Mix
        p.note?.let { note -> onMix?.let { tell -> runCatching { tell(note) } } }
    }

    /** Mixes [count] samples of the arriving song in [head] with the leaving one, into [buffer] from [offset]. */
    private fun render(head: ShortArray, count: Int, buffer: ShortArray, offset: Int) {
        val p = plan ?: return
        val total = max(1, mixLen / channels)
        val share = if (mixLen > 0) (p.swap.toDouble() / mixLen).coerceIn(0.05, 0.95) else 0.5
        val frames = count / channels
        val echoes = line
        var i = 0
        for (f in 0 until frames) {
            val done = mixDone / channels
            if (f == 0 || done % 32 == 0) shape(p, done.toDouble() / total, share, total)
            for (ch in 0 until channels) {
                val a = if (bodyAt < p.bodyEnd) p.body[bodyAt++] / 32768f else 0f
                val old = dip.run(cut.run(a, ch), ch)
                var wet = 0f
                if (echoes != null) {
                    val at = lineAt * channels + ch
                    wet = echoes[at]
                    // Each echo comes back a little duller and at half the strength.
                    lineLow[ch] += 0.45f * (wet - lineLow[ch])
                    echoes[at] = old * send + lineLow[ch] * 0.5f
                }
                val new = rise.run(shelf.run(head[i] / 32768f, ch), ch)
                val leaving = if (solo == 2) 0f else old * gainOld + wet * 0.8f
                val arriving = if (solo == 1) 0f else new * gainNew
                buffer[offset + i] = (limit(leaving + arriving) * 32767f).toInt().toShort()
                i++
            }
            if (echoes != null) lineAt = (lineAt + 1) % p.echo
            mixDone += channels
        }
    }

    /** Sets levels and filters for the point [x] of the way through the overlap; above 1 only echoes are left of the old song. */
    private fun shape(p: Plan, x: Double, swap: Double, total: Int) {
        fun ramp(from: Double, to: Double) = if (to <= from) (if (x >= to) 1.0 else 0.0) else ((x - from) / (to - from)).coerceIn(0.0, 1.0)
        if (x >= 1.0) {
            gainOld = 0f; gainNew = 1f; send = 0f
            cut.through(); dip.through(); shelf.through(); rise.through()
            return
        }
        send = 0f
        when (p.style) {
            MixStyle.Beat, MixStyle.Blend -> {
                // The new song comes up early but without its bass. Half a beat before the swap the
                // basses change hands; from there the old song is swept upwards and out.
                val edge = if (p.beat > 0) (p.beat * 0.5 / total).coerceIn(0.01, 0.1) else 0.04
                val inBy = if (p.style == MixStyle.Beat && p.beat > 0) min(0.25, 2.0 * p.beat / total) else if (p.style == MixStyle.Beat) 0.25 else 0.4
                val handed = ramp(swap - edge, swap)
                gainNew = (sin(PI / 2 * ramp(0.0, inBy)) * (0.85 + 0.15 * handed)).toFloat()
                val low = -20 * (1 - handed)
                if (low > -0.1) shelf.through() else shelf.lowShelf(220.0, low, rate)
                when {
                    x < swap - edge -> cut.through()
                    x < swap -> cut.highPass(30 * (220.0 / 30).pow(handed), rate)
                    else -> cut.highPass(220 * (3000.0 / 220).pow(ramp(swap, 1.0)), rate, 0.9)
                }
                gainOld = cos(PI / 2 * ramp(swap, 1.0)).toFloat()
            }
            MixStyle.Filter -> {
                // The old song thins out from below, then leaves on its echoes while the new one opens up.
                cut.highPass(30 * (1800.0 / 30).pow(x), rate, 1.1)
                gainOld = cos(PI / 2 * ramp(0.6, 1.0)).toFloat()
                send = ramp(0.4, 0.6).toFloat()
                gainNew = sin(PI / 2 * ramp(0.0, 0.6)).toFloat()
                val low = -12 * (1 - ramp(0.35, 0.65))
                if (low > -0.1) shelf.through() else shelf.lowShelf(200.0, low, rate)
            }
            MixStyle.Smooth -> {
                gainOld = cos(x * PI / 2).toFloat()
                gainNew = sin(x * PI / 2).toFloat()
                val up = ramp(0.5, 1.0)
                if (up <= 0) cut.through() else cut.highPass(25 * 20.0.pow(up), rate)
                shelf.through()
            }
            MixStyle.Quick -> {
                // The leaving song sinks behind a curtain, voice first.
                gainOld = cos(x * PI / 2).toFloat()
                gainNew = sin(x * PI / 2).toFloat()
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

    // region Leaving a song in the middle

    /** Says that the listener is about to jump to another song. What is playing then gets a short way out instead of a cut. */
    fun arm() {
        armedUntil = clock() + 1_500_000_000L
    }

    /**
     * Called at a jump, before what is kept back is dropped. After [arm] it gives the sound the song
     * would have gone on with, fading and closing like a door, to be played out on the side while the
     * next song starts. [pending] is how many of the samples handed on last had not been heard yet.
     */
    fun leave(pending: Long): ShortArray? {
        val armed = armedUntil
        armedUntil = 0
        if (armed == 0L || clock() > armed || seconds == 0 || phase != Phase.Play) return null
        val before = (min(pending.coerceAtLeast(0), recentSize.toLong()).toInt()) / channels * channels
        val after = min(hold.size, max(0, samples(LEAVE) - before)) / channels * channels
        val n = before + after
        if (n < samples(0.4)) return null
        val x = ShortArray(n)
        var from = ((recentAt - before) % recent.size + recent.size) % recent.size
        var to = 0
        while (to < before) {
            val k = minOf(before - to, recent.size - from)
            System.arraycopy(recent, from, x, to, k)
            from = (from + k) % recent.size
            to += k
        }
        if (after > 0) {
            val next = ShortArray(after)
            hold.peek(next, after)
            System.arraycopy(next, 0, x, before, after)
        }
        val door = Biquad(channels)
        val frames = n / channels
        val soft = (rate * 0.008).toInt().coerceAtLeast(1)
        var g = 1f
        for (f in 0 until frames) {
            if (f % 32 == 0) {
                val t = f.toDouble() / frames
                door.lowPass(16000 * (350.0 / 16000).pow(t), rate)
                val c = cos(PI / 2 * t)
                g = (c * c).toFloat() * min(1f, f.toFloat() / soft)
            }
            for (ch in 0 until channels) {
                val i = f * channels + ch
                x[i] = (limit(door.run(x[i] / 32768f, ch) * g) * 32767f).toInt().toShort()
            }
        }
        fadeTotal = samples(0.3).coerceAtLeast(channels)
        fadeLeft = fadeTotal
        return x
    }

    // endregion

    /**
     * The song is over. With [another] true the samples kept back are saved to be mixed into the
     * next song and nothing is returned; otherwise they are all returned to be played out.
     */
    fun end(another: Boolean, out: (Int) -> ShortArray): Int {
        val n = finish(another, out)
        if (n > 0) passOn(out(n), n)
        return n
    }

    private fun finish(another: Boolean, out: (Int) -> ShortArray): Int {
        val n = hold.size
        // The player also ends the empty stream between two songs; that must leave a saved tail alone.
        if (n == 0) return 0
        if (another && mixNext && capacity() > 0) {
            // A song that ends before the one before it was through takes over; the older tail is let go.
            if (phase != Phase.Play) dropTail()
            val clever = smart && n >= samples(3.0)
            // A plain fade is as long as asked for, however much happens to be kept back.
            val keep = if (clever) n else min(n, seconds.coerceIn(1, MAX_SECONDS) * rate * channels)
            val first = n - keep
            if (first > 0) hold.take(out(first), 0, first)
            if (tail.size < keep) tail = ShortArray(keep)
            hold.take(tail, 0, keep)
            tailSize = keep
            tailAt = 0
            outSince = 0
            val t = Turnover((n / channels).toLong(), rate, channels, emitted + first)
            turnover = t
            if (clever) {
                phase = Phase.Look
                lookSince = clock()
                hintAtEnd = hint
                val mine = turn
                val ref = tail
                val r = rate
                val ch = channels
                worker.execute {
                    if (mine != turn) return@execute
                    runCatching { studied = Studied(mine, Analysis.study(ref, keep, ch, r)) }
                }
            } else {
                phase = Phase.Plain
                t.set(((first + keep / 2) / channels).toLong(), (keep / 2 / channels).toLong())
            }
            return first
        }
        hold.take(out(n), 0, n)
        return n
    }

    /** Drops what is kept back, after a jump to another place. [keepTail] spares a tail saved by [end]. */
    fun flush(keepTail: Boolean, keepHeld: Boolean = false) {
        if (!keepHeld) hold.clear()
        if (!keepTail) {
            dropTail()
            turnover = null
            emitted = 0
            recentSize = 0
        }
    }

    companion object {
        const val MAX_SECONDS = 12
        /** How much of a song smart mode keeps back: room to place the handover before a fade and to ease the tempo. */
        const val SMART_SECONDS = 30.0
        /** How long the echoes of a song that left on them go on. */
        const val RING = 2.0
        /** How long a song takes to go when the listener jumps away from it. */
        const val LEAVE = 1.6
        private val background: Executor = Executors.newSingleThreadExecutor { Thread(it, "mix").apply { isDaemon = true } }
    }
}
