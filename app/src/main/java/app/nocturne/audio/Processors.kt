package app.nocturne.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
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
        emit(blend.push(input, samples, room))
    }

    override fun onQueueEndOfStream() {
        if (ended) return
        ended = true
        val coming = next
        val another = coming != null && coming.sampleRate == inputAudioFormat.sampleRate &&
            coming.channelCount == inputAudioFormat.channelCount
        val left = blend.end(another, room)
        if (another && left == 0 && blend.blending) fresh = true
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
        blend.flush(keepTail = fresh)
        ended = false
        next = null
    }

    override fun onReset() {
        fresh = false
        blend.flush(keepTail = false)
        next = null
    }
}
