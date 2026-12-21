package app.nocturne.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import app.nocturne.data.Discovery
import app.nocturne.data.Pick
import app.nocturne.data.Track
import app.nocturne.playback.streamSource
import app.nocturne.playback.toMediaItem
import coil.compose.AsyncImage
import kotlinx.coroutines.*

@Composable
fun FlowScreen(env: RowEnv) {
    val account by env.model.account.state.collectAsStateWithLifecycle()
    val s = LocalStrings.current
    val model = env.model
    Box(Modifier.fillMaxSize().background(Color(0xff100f18))) {
        // An account change invalidates every queued suggestion, including the current preview.
        key(account.history, account.reading && account.history.isEmpty()) {
            if (account.reading && account.history.isEmpty()) CircularProgressIndicator(Modifier.align(Alignment.Center))
            else PreviewFeed(env, account.history)
        }
        Row(Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { model.showFeed = false }) { Icon(Icons.Rounded.Close, s.close, tint = Color.White) }
            Text(s.flowTitle, color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text("VOID", letterSpacing = 5.sp, color = Color.White.copy(alpha = .75f), fontSize = 12.sp)
        }
    }
}

private suspend fun radio(model: AppModel, seed: Track): Pair<Track, List<Track>> {
    val api = model.app.innertube
    val id = if (seed.isLocal || seed.id.startsWith("local:")) {
        api.searchSongs(seed.artist + " " + seed.title).firstOrNull()?.video
    } else seed.video
    return seed to if (id == null) emptyList() else api.related(id)
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun PreviewFeed(env: RowEnv, remote: List<Track>) {
    val model = env.model
    val s = LocalStrings.current
    val library by model.library.state.collectAsStateWithLifecycle()
    val seeds = remember { Discovery.seeds(library, model.app.stats.data, remote) }
    val picks = remember { mutableStateListOf<Pick>() }
    var cursor by remember { mutableIntStateOf(0) }
    var failure by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    val pager = rememberPagerState { picks.size + 1 }
    val page = pager.settledPage
    val nearEnd = page >= picks.size - 4
    // Fetch a small group of radios ahead of the last card. Never substitute unrelated charts.
    LaunchedEffect(nearEnd, retry) {
        if (!nearEnd || failure) return@LaunchedEffect
        while (cursor < seeds.size && pager.settledPage >= picks.size - 4) {
            val batch = seeds.drop(cursor).take(3)
            val radios = coroutineScope {
                batch.map { seed -> async(Dispatchers.IO) {
                    try { radio(model, seed) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { null }
                } }.awaitAll().filterNotNull()
            }
            if (radios.isEmpty()) {
                failure = true
                break
            }
            val existing = picks.map { it.track }
            val fresh = withContext(Dispatchers.Default) {
                Discovery.mix(model.library.data, model.app.stats.data, remote, radios, existing)
            }
            cursor += batch.size
            picks.addAll(fresh)
        }
    }

    val player = remember {
        ExoPlayer.Builder(model.app)
            .setMediaSourceFactory(DefaultMediaSourceFactory(model.app).setDataSourceFactory(streamSource(model.app)))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .build()
    }
    var foreground by remember { mutableStateOf(false) }
    var startFull by remember { mutableStateOf(false) }
    var paused by remember { mutableStateOf(false) }
    var broken by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(false) }
    var ended by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var attempt by remember { mutableIntStateOf(0) }
    val selected = picks.getOrNull(page)?.track
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val was = remember { model.player.state.value }
    DisposableEffect(player) {
        if (was.playing || was.loading) model.player.pause()
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                ended = state == Player.STATE_ENDED
            }
            override fun onPlayerError(error: PlaybackException) { broken = true; buffering = false }
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!playWhenReady && (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY ||
                    reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS)) paused = true
            }
        })
        onDispose {
            player.release()
            if (!startFull && (was.playing || was.loading) && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && model.player.state.value.current?.id == was.current?.id) model.player.resume()
        }
    }
    LifecycleResumeEffect(player) {
        foreground = true
        onPauseOrDispose {
            foreground = false
            if (!player.isReleased) player.pause()
        }
    }
    LaunchedEffect(selected?.id, attempt) {
        player.stop()
        player.clearMediaItems()
        ended = false
        broken = false
        paused = false
        progress = 0f
        if (selected == null) return@LaunchedEffect
        val length = (selected.duration * 1000).toLong()
        val start = if (length > 40_000) minOf(length / 3, 75_000L) else 0L
        val clip = MediaItem.ClippingConfiguration.Builder().setStartPositionMs(start).setEndPositionMs(start + 20_000L).build()
        player.setMediaItem(selected.toMediaItem().buildUpon().setClippingConfiguration(clip).build())
        player.prepare()
        player.playWhenReady = foreground && !paused
        var counted = false
        while (isActive) {
            val pos = player.currentPosition
            if (!counted && pos > 0 && player.isPlaying) {
                counted = true
                model.library.previewed(selected)
            }
            progress = (pos / 20_000f).coerceIn(0f, 1f)
            delay(100)
        }
    }
    LaunchedEffect(foreground, paused) { player.playWhenReady = foreground && !paused }
    LaunchedEffect(ended, foreground, pager.isScrollInProgress) {
        if (ended && foreground && !pager.isScrollInProgress && page < picks.size) pager.animateScrollToPage(page + 1)
    }

    VerticalPager(state = pager, modifier = Modifier.fillMaxSize()) { index ->
        val pick = picks.getOrNull(index)
        if (pick == null) {
            Column(Modifier.fillMaxSize().padding(36.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                val message = when {
                    seeds.isEmpty() -> s.noSeeds
                    failure -> s.feedError
                    cursor >= seeds.size -> s.noMore
                    else -> null
                }
                if (message == null) CircularProgressIndicator() else {
                    Text(message, color = Color.White, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(18.dp))
                    Button(onClick = {
                        if (failure) { failure = false; retry++ }
                        else { model.showFeed = false; model.select(Tab.Search) }
                    }) { Text(if (failure) s.retry else s.searchMusic) }
                }
            }
        } else {
            val track = pick.track
            val liked = library.isFavorite(track.id)
            val here = page == index
            val art = env.cover(track)
            Box(Modifier.fillMaxSize()) {
                AsyncImage(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.35f)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(
                    Color(0xbb0d0b16), Color(0x441e1436), Color(0xff0a0911)
                ))))
                Column(
                    Modifier.fillMaxSize().systemBarsPadding().padding(start = 26.dp, end = 26.dp, top = 62.dp, bottom = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                        Cover(art, Modifier.aspectRatio(1f).clickable {
                            if (here) { if (broken) attempt++ else paused = !paused }
                        }, shape = MaterialTheme.shapes.extraLarge)
                        if (here && buffering) CircularProgressIndicator(color = Color.White)
                        else if (here && (paused || broken)) {
                            Icon(if (broken) Icons.Rounded.Refresh else Icons.Rounded.PlayArrow,
                                if (broken) s.retry else s.play, Modifier.size(64.dp).background(Color.Black.copy(.6f), CircleShape).padding(12.dp), tint = Color.White)
                        }
                    }
                    Text(if (here && broken) s.playbackFailed else s.reason(pick.because), color = Color(0xffd3baff),
                        maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                    Text(track.title, Modifier.padding(top = 8.dp), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, color = Color.White)
                    Text(track.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White.copy(.78f))
                    LinearProgressIndicator(progress = { if (here) progress else 0f }, modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                        color = Color(0xffdcc6ff), trackColor = Color.White.copy(.17f))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
                        IconButton(onClick = { if (here) { if (broken) attempt++ else paused = !paused } }) {
                            Icon(if (broken && here) Icons.Rounded.Refresh else if (paused && here) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                if (broken) s.retry else if (paused) s.play else s.pause, tint = Color.White)
                        }
                        Button(onClick = {
                            startFull = true
                            player.pause()
                            model.showFeed = false
                            model.play(listOf(track))
                            model.showPlayer = true
                        }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xffe4d6ff), contentColor = Color(0xff201531))) {
                            Text(s.fullSong, maxLines = 1)
                        }
                        IconButton(onClick = { model.toggleFavorite(track) }) {
                            Icon(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                if (liked) s.unfavorite else s.favorite, tint = if (liked) Color(0xffff8aa8) else Color.White)
                        }
                    }
                    Text(s.swipeHint, Modifier.padding(top = 14.dp), color = Color.White.copy(.65f), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
