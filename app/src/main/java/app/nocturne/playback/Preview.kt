package app.nocturne.playback

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.runtime.*
import androidx.media3.common.*
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ClippingMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import app.nocturne.NocturneApp
import app.nocturne.data.FeedMode
import app.nocturne.data.Track
import app.nocturne.net.ClipMatch
import app.nocturne.net.Streams
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.math.abs

private val lookups = Semaphore(3)

internal fun NocturneApp.videoLimit(): Int {
    val network = getSystemService(ConnectivityManager::class.java) ?: return 480
    val caps = network.getNetworkCapabilities(network.activeNetwork)
    return if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true && !network.isActiveNetworkMetered) 720 else 480
}

internal fun previewStart(duration: Double): Long =
    if (duration > 40) minOf((duration * 1000 / 3).toLong(), 75000L) else 0L

/** Audio is always the recommended track. A late or unavailable video never replaces it. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class Preview(private val app: NocturneApp, private val track: Track, private val mode: FeedMode) {
    private val factory = DefaultMediaSourceFactory(app).setDataSourceFactory(streamSource(app))
    private fun builder() = ExoPlayer.Builder(app)
        .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(1500, 3500, 550, 1200)
            .setPrioritizeTimeOverSizeThresholds(true).build())

    val player = builder()
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
        .setHandleAudioBecomingNoisy(true).build()
    var paused by mutableStateOf(false)
    var stage by mutableStateOf(PreviewStage.Audio)
        private set
    val broken get() = stage == PreviewStage.Failed
    var buffering by mutableStateOf(true)
    var ended by mutableStateOf(false)
    var visual by mutableStateOf<ExoPlayer?>(null)
        private set
    var rendered by mutableStateOf(false)
        private set
    var searching by mutableStateOf(mode != FeedMode.Normal)
        private set
    var onScreen by mutableStateOf(false)
    var ratio by mutableFloatStateOf(16f / 9f)
    var progress by mutableFloatStateOf(0f)
    var preload by mutableStateOf(false)

    init {
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                ended = state == Player.STATE_ENDED
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                visual?.playWhenReady = isPlaying
            }
            override fun onPlayerError(error: PlaybackException) = recover()
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!playWhenReady && (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY ||
                    reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS)) paused = true
            }
        })
    }

    fun recover() {
        val next = stage.next()
        if (next == PreviewStage.Failed) {
            stage = next
            player.stop()
            buffering = false
            return
        }
        if (next == PreviewStage.Refresh) Streams.invalidate(track.id)
        audio(next)
    }

    private fun audio(next: PreviewStage) {
        stage = next
        val item = if (next == PreviewStage.Segmented) track.toMediaItem().buildUpon()
            .setUri("$SCHEME://hls/${track.id}").setMimeType(MimeTypes.APPLICATION_M3U8).build()
            else track.toMediaItem()
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true).build()
        val start = previewStart(track.duration) * 1000
        buffering = true
        ended = false
        player.setMediaSource(ClippingMediaSource(factory.createMediaSource(item), start, start + 20000000L))
        player.prepare()
        if (progress > 0f) player.seekTo((progress * 20000).toLong())
    }

    suspend fun prepare() {
        audio(PreviewStage.Audio)
        if (mode == FeedMode.Normal) return
        try {
            val tried = mutableSetOf<String>()
            for (query in ClipMatch.queries(track, mode)) {
                val results = try { app.innertube.youtubeSearch(query, preview = true) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { continue }
                for (candidate in ClipMatch.ranked(track, mode, results)) {
                    if (broken || ended || progress > .82f || tried.size >= 3) return
                    if (!tried.add(candidate.id)) continue
                    val video = try {
                        withContext(Dispatchers.IO) {
                            lookups.withPermit { Streams.picture(candidate.id, app.videoLimit()) }
                        }
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { null } ?: continue
                    // Prefetch the next address, but only allocate a decoder for the visible card.
                    snapshotFlow { onScreen || broken }.first { it }
                    if (broken || ended || progress > .82f) return
                    if (video.quality > app.videoLimit()) continue
                    try { show(candidate, video) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { /* A bad stream does not invalidate the other matches. */ }
                }
            }
        } finally {
            searching = false
        }
    }

    private suspend fun show(candidate: Track, picture: Streams.Video) {
        val movie = builder().build()
        val ready = CompletableDeferred<Boolean>()
        val failed = CompletableDeferred<Unit>()
        try {
            movie.volume = 0f
            movie.trackSelectionParameters = movie.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build()
            movie.addListener(object : Player.Listener {
                override fun onVideoSizeChanged(size: VideoSize) {
                    if (size.width > 0 && size.height > 0) ratio = size.width * size.pixelWidthHeightRatio / size.height
                }
                override fun onRenderedFirstFrame() {
                    if (visual === movie) rendered = true
                }
                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_READY) ready.complete(true)
                    if (state == Player.STATE_ENDED) { ready.complete(false); failed.complete(Unit) }
                }
                override fun onPlayerError(error: PlaybackException) {
                    ready.complete(false)
                    failed.complete(Unit)
                }
            })
            val media = MediaItem.Builder().setUri(picture.url).setMimeType(picture.mime).setMediaId(candidate.id).build()
            val start = previewStart(candidate.duration) * 1000
            visual = movie
            movie.setMediaSource(ClippingMediaSource(factory.createMediaSource(media), start, start + 20000000L))
            movie.seekTo(player.currentPosition.coerceAtLeast(0L))
            movie.prepare()
            if (withTimeoutOrNull(5500) { ready.await() } != true) return
            movie.playWhenReady = player.isPlaying
            // Correct for late joins and independent buffering without restarting the song.
            while (currentCoroutineContext().isActive && !broken && !ended) {
                if (player.isPlaying && movie.playbackState == Player.STATE_READY &&
                    abs(movie.currentPosition - player.currentPosition) > 650) movie.seekTo(player.currentPosition)
                if (withTimeoutOrNull(850) { failed.await() } != null) break
            }
        } finally {
            visual = null
            rendered = false
            movie.release()
        }
    }
}
