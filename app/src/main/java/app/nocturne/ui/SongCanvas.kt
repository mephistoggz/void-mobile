package app.nocturne.ui

import android.view.TextureView
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ClippingMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import app.nocturne.NocturneApp
import app.nocturne.data.FeedMode
import app.nocturne.data.Track
import app.nocturne.playback.findFilm
import app.nocturne.playback.Film
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull


internal class CanvasMemory(val id: String, val clip: Film, val created: Long) {
    var still: android.graphics.Bitmap? = null
    fun valid(song: String, time: Long) = id == song && time - created in 0L..300_000L
}

internal fun swipeDirection(dy: Float, density: Float): Int = when {
    dy <= -64f*density -> 1
    dy >= 64f*density -> -1
    else -> 0
}

internal fun cropFactors(viewRatio: Float, videoRatio: Float) =
    maxOf(1f, videoRatio/viewRatio) to maxOf(1f, viewRatio/videoRatio)

/** Video follows the song identity, never the seek position or the temporary buffering state. */
@Composable
internal fun SongCanvas(model: AppModel, track: Track, playing: Boolean, rendered: (Boolean) -> Unit) {
    var resumed by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        resumed = true
        onPauseOrDispose { resumed = false }
    }
    key(track.id) {
        var memory by remember {
            mutableStateOf(model.lastCanvas?.takeIf { it.valid(track.id,android.os.SystemClock.elapsedRealtime()) })
        }
        var attempted by remember { mutableStateOf(false) }
        LaunchedEffect(playing,resumed) {
            if (!playing || !resumed || memory != null || attempted) return@LaunchedEffect
            // Wait for uninterrupted audio first. Never block the initial song request.
            delay(1800)
            val clip = withTimeoutOrNull(12000) { findFilm(model.app,track,FeedMode.Clip) }
            attempted = true
            if (clip != null) {
                memory = CanvasMemory(track.id,clip,android.os.SystemClock.elapsedRealtime())
                model.lastCanvas = memory
            }
        }
        memory?.let { data ->
            var keep by remember { mutableStateOf(true) }
            LaunchedEffect(resumed) {
                if (resumed) keep = true else { delay(30000); keep = false }
            }
            if (keep) CanvasLoop(model,data,playing,resumed,rendered)
        }
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun CanvasLoop(model: AppModel, data: CanvasMemory, playing: Boolean, resumed: Boolean, rendered: (Boolean) -> Unit) {
    val app = model.app
    val clip = data.clip
    val context = LocalContext.current
    val surface = remember { TextureView(context).apply { isOpaque = false } }
    var visible by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var freeze by remember { mutableStateOf(data.still) }
    var player by remember { mutableStateOf<ExoPlayer?>(null) }
    if (failed) return
    LaunchedEffect(playing, resumed, player) { player?.playWhenReady = playing && resumed }
    fun snapshot() {
        if (visible && surface.isAvailable && surface.height > 0) {
            runCatching { surface.getBitmap(360, (360L * surface.height / surface.width).toInt().coerceIn(1,900)) }
                .getOrNull()?.let { data.still = it; freeze = it }
        }
    }
    LifecycleResumeEffect(surface) {
        onPauseOrDispose { snapshot(); player?.pause() }
    }
    DisposableEffect(surface) {
        val movie = runCatching { ExoPlayer.Builder(app).build() }.getOrNull()
        if (movie != null) try {
            movie.volume = 0f
            movie.trackSelectionParameters = movie.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO,true).build()
            movie.repeatMode = Player.REPEAT_MODE_ONE
            movie.addListener(object : Player.Listener {
                override fun onRenderedFirstFrame() { visible = true; rendered(true) }
                override fun onPlayerError(error: PlaybackException) {
                    if (model.lastCanvas === data) model.lastCanvas = null
                    failed = true
                }
            })
            movie.setVideoTextureView(surface)
            val media = MediaItem.Builder().setUri(clip.video.url).setMimeType(clip.video.mime).build()
            val source = DefaultMediaSourceFactory(app).setDataSourceFactory(app.flowCache.factory)
            movie.setMediaSource(ClippingMediaSource(source.createMediaSource(media),6_000_000L,14_000_000L))
            movie.prepare()
            player = movie
            if (freeze != null) rendered(true)
        } catch (_: RuntimeException) { failed = true }
        onDispose { rendered(false); movie?.release() }
    }
    val opacity by animateFloatAsState(if (visible) 1f else 0f, label="canvas")
    freeze?.let {
        androidx.compose.foundation.Image(it.asImageBitmap(),null,Modifier.fillMaxSize(),contentScale=androidx.compose.ui.layout.ContentScale.Crop)
    }
    AndroidView(factory = {
        surface.apply {
            addOnLayoutChangeListener { v,l,t,r,b,_,_,_,_ ->
                if (r > l && b > t) {
                    val (sx,sy) = cropFactors((r-l).toFloat()/(b-t),clip.video.width.toFloat()/clip.video.height)
                    setTransform(android.graphics.Matrix().apply { setScale(sx,sy,v.width*.5f,v.height*.5f) })
                }
            }
        }
    },modifier=Modifier.fillMaxSize().alpha(opacity))
}
