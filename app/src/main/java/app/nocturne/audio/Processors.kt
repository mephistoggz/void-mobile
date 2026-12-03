package app.nocturne.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer

/** Runs the equalizer and the leveler over the sound on its way to the speaker. */
@OptIn(UnstableApi::class)
class ToneProcessor(val equalizer: Equalizer, val leveler: Leveler) : BaseAudioProcessor() {
    private var work = FloatArray(0)
    private var channels = 2

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) return AudioFormat.NOT_SET
        return inputAudioFormat
    }

    override fun onFlush() {
        channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        val rate = inputAudioFormat.sampleRate.takeIf { it > 0 } ?: 48000
        equalizer.configure(rate, channels)
        leveler.configure(rate, channels)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytes = inputBuffer.remaining()
        if (bytes == 0) return
        val out = replaceOutputBuffer(bytes)
        if (equalizer.flat && leveler.idle) {
            out.put(inputBuffer).flip()
            return
        }
        val samples = bytes / 2
        if (work.size < samples) work = FloatArray(samples)
        val source = inputBuffer.asShortBuffer()
        for (i in 0 until samples) work[i] = source.get(i) / 32768f
        inputBuffer.position(inputBuffer.position() + samples * 2)
        val frames = samples / channels
        equalizer.process(work, frames)
        leveler.process(work, frames)
        val target = out.asShortBuffer()
        for (i in 0 until samples) target.put(i, (limit(work[i]) * 32767f).toInt().toShort())
        out.position(0).limit(samples * 2)
    }
}

/** Puts [Blend] into the player: the end of a song is held back and laid over the start of the next. */
@OptIn(UnstableApi::class)
class BlendProcessor(val blend: Blend) : BaseAudioProcessor() {
    private var input = ShortArray(0)
    private var output = ShortArray(0)
    private var next: AudioFormat? = null
    private var ended = false
    // A tail was saved for the next song and none of that song has arrived yet.
    private var fresh = false
    // Samples of the new song that have arrived since a tail was saved.
    private var since = 0L
    // The output was only set up again just after a song change: what is in hand stays.
    private var again = false
    /** Set when the player says that nothing follows: the end that comes then is a real one, however early. */
    @Volatile var last = false

    private val room = { n: Int -> if (output.size < n) ShortArray(n).also { output = it } else output }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            next = null
            return AudioFormat.NOT_SET
        }
        // While a song is playing this is the format of the one that follows it.
        next = inputAudioFormat
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytes = inputBuffer.remaining()
        if (bytes == 0) return
        val samples = bytes / 2
        if (input.size < samples) input = ShortArray(samples)
        inputBuffer.asShortBuffer().get(input, 0, samples)
        inputBuffer.position(inputBuffer.position() + samples * 2)
        fresh = false
        since += samples
        emit(blend.push(input, samples, room))
    }

    override fun onQueueEndOfStream() {
        if (ended) return
        ended = true
        val coming = next
        // Some phones (seen on Android 16) set the output up a second time just after the new song's
        // first sound. That is not a song ending: the saved tail and what has arrived both stay.
        if (!last && blend.blending && since < inputAudioFormat.sampleRate.toLong() * inputAudioFormat.channelCount) {
            fresh = true
            again = true
            return
        }
        val another = coming != null && coming.sampleRate == inputAudioFormat.sampleRate &&
            coming.channelCount == inputAudioFormat.channelCount
        val left = blend.end(another, room)
        if (another && blend.blending) {
            fresh = true
            since = 0
        }
        emit(left)
    }

    private fun emit(samples: Int) {
        if (samples <= 0) return
        val out = replaceOutputBuffer(samples * 2)
        out.asShortBuffer().put(output, 0, samples)
        out.position(0).limit(samples * 2)
    }

    override fun onFlush() {
        // The player flushes once or twice between two songs, before the new one arrives: the saved
        // tail lives through those. A flush after sound has arrived is a jump, and drops it.
        blend.configure(inputAudioFormat.sampleRate.takeIf { it > 0 } ?: 48000, inputAudioFormat.channelCount.coerceAtLeast(1))
        blend.flush(keepTail = fresh, keepHeld = again && fresh)
        again = false
        ended = false
        next = null
    }

    override fun onReset() {
        fresh = false
        again = false
        last = false
        blend.flush(keepTail = false)
        next = null
    }

    /** A real jump is coming: whatever was saved for the next song goes with it. */
    fun drop() {
        fresh = false
        again = false
        last = false
    }
}

/**
 * The player's audio output with [Blend] in it, telling the player where the music really is.
 *
 * The blend keeps the end of every song back, so the player has long handed over the next song
 * while the old one is still heard. Left alone, the output would count the new song from the
 * moment its first sound was handed over, and the title would change many seconds early. Here the
 * position stays with the old song until the new one takes over in the mix.
 *
 * It is also where a jump to another song is noticed: the old one is given a short way out.
 */
@OptIn(UnstableApi::class)
class MixSink(
    sink: AudioSink,
    private val processor: BlendProcessor,
    /** Plays a short piece of sound on the side: samples, rate, channels. */
    private val aside: (ShortArray, Int, Int) -> Unit,
) : ForwardingAudioSink(sink) {
    private val blend = processor.blend
    private val heard = Heard()
    private var seen: Blend.Turnover? = null
    private var startUs = C.TIME_UNSET

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        if (startUs == C.TIME_UNSET) startUs = presentationTimeUs.coerceAtLeast(0)
        val done = super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        // A tail that was kept while this sound was handed over belongs to the song that ends where this one starts.
        val turn = blend.turnover
        if (turn != null && turn !== seen) {
            seen = turn
            heard.edge(presentationTimeUs.coerceAtLeast(0), turn)
        }
        return done
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val raw = super.getCurrentPositionUs(sourceEnded)
        return if (raw == AudioSink.CURRENT_POSITION_NOT_SET) raw else heard.place(raw)
    }

    /** How many samples were handed on but not heard yet. */
    private fun pending(): Long {
        val raw = runCatching { super.getCurrentPositionUs(false) }.getOrDefault(AudioSink.CURRENT_POSITION_NOT_SET)
        if (raw == AudioSink.CURRENT_POSITION_NOT_SET || startUs == C.TIME_UNSET) return 0
        val rate = blend.sampleRate
        val channels = blend.channelCount
        val out = heard.played(raw, startUs, rate) * channels
        return (blend.emitted - out).coerceIn(0, rate.toLong() * channels)
    }

    override fun playToEndOfStream() {
        processor.last = true
        super.playToEndOfStream()
    }

    override fun flush() {
        val out = runCatching { blend.leave(pending()) }.getOrNull()
        forget()
        super.flush()
        if (out != null) runCatching { aside(out, blend.sampleRate, blend.channelCount) }
    }

    override fun reset() {
        forget()
        super.reset()
    }

    private fun forget() {
        processor.drop()
        heard.clear()
        seen = null
        startUs = C.TIME_UNSET
    }
}
