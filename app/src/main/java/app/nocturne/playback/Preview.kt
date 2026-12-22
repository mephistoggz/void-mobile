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
import kotlin.math.abs

internal data class Film(val candidate: Track, val video: Streams.Video)

// Resolve a real video before publishing a card. The bounded workers race independent songs.
internal suspend fun findFilm(app: NocturneApp, track: Track, mode: FeedMode): Film? {
    val tried = hashSetOf<String>()
    for (query in ClipMatch.queries(track, mode)) {
        currentCoroutineContext().ensureActive()
        val results = try { app.innertube.youtubeSearch(query, preview = true) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { continue }
        for (candidate in ClipMatch.ranked(track, mode, results)) {
            if (tried.size >= 3) return null
            if (!tried.add(candidate.id)) continue
            val stream = try {
                coroutineScope {
                    // Warm audio while the video URL is being resolved, before switching the pager.
                    launch(Dispatchers.IO) {
                        if (app.downloads.fileFor(track.id) == null)
                            try { Streams.resolve(track.id, quality = app.audioQuality()) }
                            catch (e: CancellationException) { throw e }
                            catch (_: Exception) { /* ExoPlayer can still retry or use segmented audio. */ }
                    }
                    withContext(Dispatchers.IO) { Streams.picture(candidate.id, app.videoLimit()) }
                }
            }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { null }
            if (stream != null) return Film(candidate, stream)
        }
    }
    return null
}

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
    var unavailable by mutableStateOf(false)
        private set
    var videoReady by mutableStateOf(mode == FeedMode.Normal)
        private set
    val canStart get() = mode == FeedMode.Normal || (videoReady && rendered && !unavailable)
    var ratio by mutableFloatStateOf(16f / 9f)
    var progress by mutableFloatStateOf(0f)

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

    fun speed(fast: Boolean) {
        val value = if (fast) 2f else 1f
        if (!player.isReleased) player.setPlaybackSpeed(value)
        visual?.takeUnless { it.isReleased }?.setPlaybackSpeed(value)
    }

    suspend fun prepare(film: Film?) {
        try {
            audio(PreviewStage.Audio)
            if (mode == FeedMode.Normal) return
            if (film != null) show(film.candidate, film.video)
        } catch (e: CancellationException) { throw e }
          catch (_: Exception) { unavailable = true }
        if (!ended && !broken) unavailable = true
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
                    videoReady = state == Player.STATE_READY
                    if (videoReady) ready.complete(true)
                    if (state == Player.STATE_ENDED) {
                        ended = true
                        ready.complete(false)
                        failed.complete(Unit)
                    }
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
            if (withTimeoutOrNull(6500) { ready.await() } != true) return
            movie.playWhenReady = player.isPlaying
            // Correct for late joins and independent buffering without restarting the song.
            while (currentCoroutineContext().isActive && !broken && !ended) {
                if (player.isPlaying && movie.playbackState == Player.STATE_READY &&
                    abs(movie.currentPosition - player.currentPosition) > 650) movie.seekTo(player.currentPosition)
                if (withTimeoutOrNull(850) { failed.await() } != null) break
            }
        } finally {
            videoReady = false
            visual = null
            rendered = false
            movie.release()
        }
    }
}
