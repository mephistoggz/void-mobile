package app.nocturne.playback

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import app.nocturne.NocturneApp
import app.nocturne.data.Track
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * How loud the sound is as it goes by, for pictures that move with the music: the whole of it and
 * its low end, where the drum and the bass are. Each is 0 to 1 against what the song itself reaches,
 * so a quiet song moves the picture as much as a loud one.
 */
class Loudness {
    private class Mark(val due: Long, val all: Float, val low: Float)

    private val marks = ConcurrentLinkedQueue<Mark>()
    private var top = 0.05f
    private var lowTop = 0.03f
    private var held = 0f
    private var rate = 44100
    private var channels = 2

    @Volatile var all = 0f
        private set
    @Volatile var low = 0f
        private set

    fun configure(rate: Int, channels: Int) {
        this.rate = rate.coerceAtLeast(8000)
        this.channels = channels.coerceAtLeast(1)
    }

    fun clear() {
        marks.clear()
        all = 0f
        low = 0f
    }

    /** Takes in [frames] of 16-bit sound that will be heard about [ahead] nanoseconds after [now]. */
    fun hear(samples: java.nio.ShortBuffer, frames: Int, now: Long, ahead: Long = 220_000_000L) {
        if (frames <= 0) return
        // One pole at about 150 Hz keeps what is under it.
        val k = (2 * Math.PI * 150 / rate).toFloat().coerceAtMost(1f)
        var sum = 0.0
        var lowSum = 0.0
        var lp = held
        for (i in 0 until frames) {
            var x = 0f
            for (c in 0 until channels) x += samples.get(i * channels + c) / 32768f
            x /= channels
            lp += k * (x - lp)
            sum += x * x
            lowSum += lp * lp
        }
        held = lp
        val rms = sqrt(sum / frames).toFloat()
        val lowRms = sqrt(lowSum / frames).toFloat()
        // The ceilings sink slowly, so a quiet passage after a loud one comes up again.
        val sink = 1f - min(0.2f, frames.toFloat() / rate / 6f)
        top = max(top * sink, max(rms, 0.02f))
        lowTop = max(lowTop * sink, max(lowRms, 0.012f))
        marks += Mark(now + ahead, (rms / top).coerceIn(0f, 1f), (lowRms / lowTop).coerceIn(0f, 1f))
        while (marks.size > 400) marks.poll()
    }

    /** Moves on to what is being heard at [now]. Called once a frame by whoever draws. */
    fun step(now: Long) {
        var last: Mark? = null
        while (true) {
            val next = marks.peek() ?: break
            if (next.due > now) break
            last = marks.poll()
        }
        if (last != null) {
            // Up at once, down gently: a beat is a jump followed by a fall.
            all = max(last.all, all * 0.9f)
            low = max(last.low, low * 0.86f)
        } else if (marks.isEmpty()) {
            all *= 0.94f
            low *= 0.9f
        }
    }
}

/** Lets the sound through untouched and tells [Loudness] about it. */
@OptIn(UnstableApi::class)
private class LevelTap(private val loudness: Loudness) : BaseAudioProcessor() {
    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) return AudioFormat.NOT_SET
        loudness.configure(inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
        return inputAudioFormat
    }

    override fun onFlush() = loudness.clear()

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytes = inputBuffer.remaining()
        if (bytes == 0) return
        val channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        runCatching { loudness.hear(inputBuffer.asShortBuffer(), bytes / 2 / channels, System.nanoTime()) }
        replaceOutputBuffer(bytes).put(inputBuffer).flip()
    }
}

/**
 * The music under the listening summary. Each page names a song; it is played from its middle,
 * faded in, and faded out again when the next page names another. This is a player of its own, so
 * the queue and what was playing before stay as they were.
 */
@OptIn(UnstableApi::class)
class RecapSound(context: Context) {
    private val app = context.applicationContext as NocturneApp
    private val handler = Handler(Looper.getMainLooper())
    val loudness = Loudness()
    private val player: ExoPlayer
    private var wanted: Track? = null
    private var playing: String? = null
    private var placed = false
    private var gain = 0f
    private var target = 0f
    private var paused = false
    private var released = false
    private var failures = 0
    /** Where in the song the player is, in milliseconds. */
    val position: Long get() = if (released) 0 else player.currentPosition

    /** Called with the song that is sounding, or null while none is. */
    var onSong: ((Track?) -> Unit)? = null
    var muted = false
        set(value) {
            field = value
            aim()
        }

    init {
        val renderers = object : DefaultRenderersFactory(app) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
                DefaultAudioSink.Builder(context).setEnableFloatOutput(false)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf(LevelTap(loudness))).build()
        }
        player = ExoPlayer.Builder(app, renderers)
            .setMediaSourceFactory(DefaultMediaSourceFactory(app).setDataSourceFactory(streamSource(app)))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        player.volume = 0f
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                when (state) {
                    Player.STATE_READY -> {
                        if (!placed) {
                            // Only now is the length known: go to the middle, and let the sound in from there.
                            placed = true
                            val length = player.duration
                            if (length != C.TIME_UNSET && length > 40_000) player.seekTo(middle(length))
                            onSong?.invoke(wanted)
                        }
                        aim()
                    }
                    Player.STATE_ENDED -> {
                        // A page that stays open longer than the rest of the song hears its middle again.
                        val length = player.duration
                        player.seekTo(if (length != C.TIME_UNSET) middle(length) else 0)
                        player.play()
                    }
                    else -> {}
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                // A song that will not play leaves its page silent; the next page tries its own.
                failures++
                playing = null
                onSong?.invoke(null)
            }
        })
    }

    /** The song for the page that is on screen now. The same song as before simply plays on. */
    fun show(track: Track?) {
        if (released) return
        wanted = track
        if (track?.id == playing) {
            aim()
            return
        }
        // The old one goes down first; the new one is put on when it is quiet.
        target = 0f
        ramp()
    }

    fun pause() {
        paused = true
        if (!released) player.pause()
    }

    fun resume() {
        paused = false
        if (!released && playing != null) player.play()
    }

    fun release() {
        if (released) return
        released = true
        handler.removeCallbacksAndMessages(null)
        player.release()
        loudness.clear()
    }

    private fun aim() {
        // The sound only comes up once the song is really sounding, so the fade is heard and not spent on waiting.
        target = if (muted || !placed || wanted?.id != playing || player.playbackState != Player.STATE_READY) 0f else 1f
        ramp()
    }

    private val tick = object : Runnable {
        override fun run() {
            if (released) return
            val step = if (target > gain) 0.05f else 0.09f
            gain = if (target > gain) min(target, gain + step) else max(target, gain - step)
            player.volume = gain * gain
            when {
                gain != target -> handler.postDelayed(this, 16)
                gain == 0f && wanted?.id != playing -> start()
            }
        }
    }

    private fun ramp() {
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    private fun start() {
        val track = wanted
        playing = track?.id
        placed = false
        loudness.clear()
        if (track == null || failures >= 4) {
            player.stop()
            onSong?.invoke(null)
            return
        }
        val item = track.toMediaItem()
        // With the length known beforehand the song can open in its middle straight away.
        val known = (track.duration * 1000).toLong()
        if (known > 40_000) {
            placed = true
            player.setMediaItem(item, middle(known))
            onSong?.invoke(track)
        } else player.setMediaItem(item)
        player.prepare()
        if (!paused) player.play()
        aim()
    }

    companion object {
        /** Where a song of [length] milliseconds is opened: its middle, which is usually in the thick of it. */
        fun middle(length: Long): Long = (length / 2).coerceAtMost((length - 30_000).coerceAtLeast(0))
    }
}
