package app.nocturne.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nocturne.playback.Preview
import app.nocturne.playback.Film
import app.nocturne.playback.findFilm
import app.nocturne.playback.VIDEO_AHEAD
import app.nocturne.playback.hasVideoRoom
import app.nocturne.playback.videoLimit
import app.nocturne.net.Streams
import androidx.compose.ui.draw.alpha
import app.nocturne.data.FeedMode
import app.nocturne.data.Discovery
import app.nocturne.data.Pick
import app.nocturne.data.Track
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.channels.Channel

@Composable
fun FlowScreen(env: RowEnv) {
    val account by env.model.account.state.collectAsStateWithLifecycle()
    val model = env.model
    val prefs by model.settings.state.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val was = remember { model.player.state.value }
    var startFull by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        if (was.playing || was.loading) model.player.pause()
        onDispose {
            if (!startFull && (was.playing || was.loading) && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                && model.player.state.value.current?.id == was.current?.id) model.player.resume()
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        var session by remember { mutableIntStateOf(0) }
        val s = LocalStrings.current
        val waiting = account.reading && account.history.isEmpty() && model.library.data.history.isEmpty()
        val guard = remember(session, prefs.feedMode) { PlaybackDeadline(android.os.SystemClock.elapsedRealtime()) }
        var blocked by remember(guard) { mutableStateOf(false) }
        // This timer must outlive the inner pager, account refreshes and rejected videos.
        LaunchedEffect(guard) {
            while (isActive) {
                delay(350)
                val now = android.os.SystemClock.elapsedRealtime()
                if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || model.dialog != null ||
                    model.showPlayer || model.showIdentify || model.showRecap) guard.progress(now)
                else if (guard.expired(now)) { blocked = true; break }
            }
        }
        if (blocked) {
            Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(s.feedError, color = Color.White)
                Spacer(Modifier.height(16.dp))
                Button(onClick = { session++ }) { Text(s.retry) }
                if (prefs.feedMode != FeedMode.Normal) TextButton(onClick = {
                    model.settings.update { it.copy(feedMode = FeedMode.Normal) }
                }) { Text(if (s.turkish) "Normal moda geç" else "Switch to audio", color = Color.White) }
            }
        } else key(prefs.feedMode, account.history, session) {
            if (waiting) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
            else PreviewFeed(env, account.history, prefs.feedMode, guard, { session++ }) { startFull = true }
        }
        FlowHeader(prefs.feedMode, { mode -> model.settings.update { it.copy(feedMode = mode) } }, { model.showFeed = false }) {
            model.showFeed = false
            model.open(Screen.FlowHistory)
        }
    }
}

internal suspend fun radio(model: AppModel, seed: Track): Pair<Track, List<Track>> {
    val api = model.app.innertube
    val id = if (seed.isLocal || seed.id.startsWith("local:")) {
        api.searchSongs(seed.artist + " " + seed.title).firstOrNull()?.video
    } else seed.video
    return seed to if (id == null) emptyList() else api.related(id)
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun BoxScope.PreviewFeed(env: RowEnv, remote: List<Track>, mode: FeedMode, guard: PlaybackDeadline, restart: () -> Unit, onFull: () -> Unit) {
    val model = env.model
    val s = LocalStrings.current
    val library by model.library.state.collectAsStateWithLifecycle()
    val seeds = remember { Discovery.seeds(library, model.app.stats.data, remote) }
    val picks = remember { mutableStateListOf<Pick>() }
    var cursor by remember { mutableIntStateOf(0) }
    var failure by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    val films = remember { mutableMapOf<String, Film>() }
    val attempted = remember { mutableListOf<Track>() }
    var finished by remember { mutableStateOf(false) }
    // Picks are session-local. Never restore a page index from a discarded feed.
    val pager = remember { PagerState { picks.size + 1 } }
    val page = pager.settledPage
    DisposableEffect(guard, mode) {
        val ids = seeds.map { it.id }
        val saved = model.upcoming
        model.upcoming = null
        if (saved != null && saved.reusable(mode, ids, remote, android.os.SystemClock.elapsedRealtime())) {
            val data = model.library.data
            for ((pick, film) in saved.entries) {
                val id = pick.track.id
                if (id in data.previewIds || id in data.interests || id in data.favorites || id in data.history) continue
                if (film != null) films[id] = film
                attempted.add(pick.track)
                picks.add(pick)
            }
        }
        onDispose {
            val next = picks.drop(pager.settledPage + 1).take(8).map { it to films[it.track.id] }
            if (next.isNotEmpty() && !model.showFeed)
                model.upcoming = UpcomingFeed(mode, ids, remote, android.os.SystemClock.elapsedRealtime(), next)
        }
    }
    var foreground by remember { mutableStateOf(false) }
    // Fetch a small group of radios ahead of the last card. Never substitute unrelated charts.
    LaunchedEffect(retry) {
        finished = false
        val queue = Channel<Pick>(3)
        val workers = if (mode == FeedMode.Normal) emptyList() else List(3) {
            launch {
                for (pick in queue) {
                    snapshotFlow { foreground && hasVideoRoom(pager.settledPage, picks.size) }.first { it }
                    val film = withTimeoutOrNull(12000) { findFilm(model.app, pick.track, mode) } ?: continue
                    snapshotFlow { foreground && hasVideoRoom(pager.settledPage, picks.size) }.first { it }
                    if (films.values.none { it.candidate.id == film.candidate.id }) {
                        films[pick.track.id] = film
                        picks.add(pick)
                    }
                }
            }
        }
        val firstCursor = cursor
        while (cursor < seeds.size && !failure) {
            snapshotFlow { foreground && (if (mode == FeedMode.Normal) pager.settledPage >= picks.size - 4
                else hasVideoRoom(pager.settledPage, picks.size)) }.first { it }
            val batch = seeds.drop(cursor).take(3)
            // Use the first usable radio immediately. Fill the rest of the batch in parallel.
            val ready = Channel<Pair<Track, List<Track>>?>(batch.size)
            batch.forEach { seed ->
                launch(Dispatchers.IO) {
                    ready.send(try { withTimeoutOrNull(9000) { radio(model, seed) } }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { null })
                }
            }
            var succeeded = false
            val remaining = mutableListOf<Pair<Track, List<Track>>>()
            suspend fun append(radios: List<Pair<Track, List<Track>>>, limit: Int = Int.MAX_VALUE) {
                val existing = attempted.toList()
                val fresh = withContext(Dispatchers.Default) {
                    Discovery.mix(model.library.data, model.app.stats.data, remote, radios, existing)
                }
                for (pick in fresh.take(minOf(limit, 24))) {
                    attempted.add(pick.track)
                    if (mode == FeedMode.Normal) picks.add(pick) else queue.send(pick)
                }
            }
            repeat(batch.size) {
                val result = ready.receive() ?: return@repeat
                succeeded = true
                if (picks.isEmpty()) append(listOf(result), 2)
                remaining += result
            }
            if (!succeeded) { failure = true; break }
            append(remaining)
            cursor += batch.size
            if (mode != FeedMode.Normal && cursor - firstCursor >= 6 && picks.isEmpty()) break
        }
        queue.close()
        workers.joinAll()
        finished = true
    }

    var consecutiveFailures by remember { mutableIntStateOf(0) }
    var attempt by remember { mutableIntStateOf(0) }
    var menuOpen by remember(page, picks.getOrNull(page)?.track?.id) { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        foreground = true
        onPauseOrDispose { foreground = false }
    }

    // Keep the next composition when it becomes current. A prefetched card must never
    // play, request focus, write history or affect ranking until the page settles.
    val visible = foreground && !menuOpen && !model.showIdentify && model.dialog == null && !model.showPlayer && !model.showRecap
    // The next card already buffers via ExoPlayer. Warm only the starts of the remaining cards.
    if (visible && mode != FeedMode.Normal) {
        val bytes = remember { if (model.app.videoLimit() == 720) 512L * 1024 else 256L * 1024 }
        for (index in page + 2..minOf(page + VIDEO_AHEAD, picks.lastIndex)) {
            val track = picks[index].track
            val film = films[track.id] ?: continue
            key(film.candidate.id) {
                LaunchedEffect(film) {
                    model.app.flowCache.warm(film.video.url, bytes)
                    // Resolve audio only for accepted songs, never for rejected candidates.
                    runInterruptible(Dispatchers.IO) {
                        if (index <= page + 3 && model.app.downloads.fileFor(track.id) == null)
                            try { Streams.resolve(track.id, quality = model.app.audioQuality()) }
                            catch (_: Exception) { /* retry on playback */ }
                    }
                }
            }
        }
    }
    val slots = mutableMapOf<Int, Preview>()
    for (index in page..page + 1) {
        val pick = picks.getOrNull(index) ?: break
        val here = index == page
        if (!here && !foreground) break
        key(pick.track.id, mode, attempt) {
            val slot = remember { Preview(model.app, pick.track, mode) }
            slots[index] = slot
            DisposableEffect(slot) { onDispose { slot.player.release() } }
            LaunchedEffect(slot) { slot.prepare(films[pick.track.id]) }
            val playable = slot.canStart
            LaunchedEffect(slot, here, playable, visible) {
                if (here && visible && !playable && mode != FeedMode.Normal) {
                    delay(7000)
                    snapshotFlow { pager.isScrollInProgress }.first { !it }
                    if (!slot.canStart && !slot.ended) picks.remove(pick)
                }
            }
            LaunchedEffect(slot, slot.unavailable, slot.broken) {
                if (mode != FeedMode.Normal && (slot.unavailable || slot.broken)) {
                    snapshotFlow { pager.isScrollInProgress }.first { !it }
                    picks.remove(pick)
                }
            }
            LaunchedEffect(slot, slot.buffering, slot.stage, visible, slot.paused) {
                if (slot.buffering && visible && !slot.paused) {
                    delay(slot.stage.timeoutMs)
                    if (slot.buffering) slot.recover()
                }
            }
            LaunchedEffect(here, visible, slot.paused, slot.broken, playable) {
                if (here && playable && visible && !slot.paused && !slot.broken) {
                    slot.player.play()
                } else slot.player.pause()
            }
            if (here) {
                LaunchedEffect(slot, visible, slot.paused) { if (!visible || slot.paused) slot.speed(false) }
                LaunchedEffect(slot, slot.broken, visible) {
                    if (slot.broken && visible && consecutiveFailures < 2) {
                        delay(1400)
                        if (!pager.isScrollInProgress && index < picks.lastIndex) {
                            consecutiveFailures++
                            pager.animateScrollToPage(index + 1)
                        }
                    }
                }
                DisposableEffect(slot, index) {
                    onDispose {
                        if (pager.settledPage != index && !slot.broken && slot.progress in 0.001f..0.14995f)
                            model.library.feedback(pick, (slot.progress * 20000).toLong())
                    }
                }
                LaunchedEffect(slot) {
                    var lastPosition = 0L
                    var counted = false
                    var rewarded = false
                    while (isActive) {
                        val pos = slot.player.currentPosition
                        if (pos > 0 && slot.player.isPlaying) {
                            if (pos > lastPosition && slot.canStart && !slot.buffering)
                                guard.progress(android.os.SystemClock.elapsedRealtime())
                            lastPosition = pos
                            if (!counted) {
                                counted = true
                                consecutiveFailures = 0
                                model.library.previewed(pick.track)
                            }
                            if (!rewarded && pos >= 18000) {
                                rewarded = true
                                model.library.feedback(pick, pos)
                            }
                            slot.progress = (pos / 20000f).coerceIn(0f, 1f)
                        }
                        delay(100)
                    }
                }
                LaunchedEffect(slot.ended, visible, slot.paused) {
                    if (slot.ended && visible && !slot.paused) {
                        snapshotFlow { pager.isScrollInProgress }.first { !it }
                        if (pager.settledPage == index && index < picks.size) pager.animateScrollToPage(index + 1)
                    }
                }
            }
        }
    }
    val active = slots[page]
    val suspended = seeds.isEmpty() || (finished && active == null) || menuOpen ||
        (active?.paused == true && active.canStart) || (active?.broken == true && mode == FeedMode.Normal)
    LaunchedEffect(guard, suspended) {
        guard.suspended = suspended
        guard.touchIfSuspended(android.os.SystemClock.elapsedRealtime())
    }
    DisposableEffect(guard) { onDispose { guard.suspended = false } }
    VerticalPager(state = pager, beyondViewportPageCount = 1, modifier = Modifier.fillMaxSize()) { index ->
        val pick = picks.getOrNull(index)
        if (pick == null) {
            Column(Modifier.fillMaxSize().padding(36.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                val message = when {
                    seeds.isEmpty() -> s.noSeeds
                    !finished -> null
                    failure -> s.feedError
                    mode != FeedMode.Normal -> if (s.turkish) "Şu an başka uygun video bulunamadı." else "No more matching videos available."
                    finished -> s.noMore
                    else -> null
                }
                if (message == null) CircularProgressIndicator(color = Color.White) else {
                    Text(message, color = Color.White, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(18.dp))
                    Button(colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black), onClick = {
                        if (failure) restart()
                        else if (mode != FeedMode.Normal && seeds.isNotEmpty()) {
                            if (cursor >= seeds.size) { cursor = 0; attempted.clear() }
                            failure = false
                            retry++
                        }
                        else { model.showFeed = false; model.select(Tab.Search) }
                    }) { Text(if (failure || (mode != FeedMode.Normal && seeds.isNotEmpty())) s.retry else s.searchMusic) }
                }
            }
        } else {
            val track = pick.track
            val slot = slots[index]
            var frame by remember(slot) { mutableStateOf<android.graphics.Bitmap?>(null) }
            val movie = slot?.visual
            val film = slot?.rendered == true
            FlowCard(env, pick, if (film) frame ?: env.cover(track) else env.cover(track),
                progress = slot?.progress ?: 0f,
                paused = slot?.paused == true, buffering = slot?.buffering == true || slot?.canStart == false,
                broken = slot?.broken == true, fallback = false,
                toggle = {
                    if (slot != null) {
                        if (slot.broken) { consecutiveFailures = 0; attempt++ } else slot.paused = !slot.paused
                    }
                },
                full = {
                    onFull()
                    slot?.player?.pause()
                    model.showFeed = false
                    model.play(listOf(track))
                    model.showPlayer = true
                },
                speed = { if (index == page) slot?.speed(it) },
                menu = { menuOpen = it },
                interest = { positive ->
                    model.library.interest(track, positive)
                    if (!positive) {
                        slot?.player?.pause()
                        picks.remove(pick)
                    } else model.say(if (s.turkish) "Benzer şarkılar daha sık önerilecek" else "More like this")
                },
                showCover = mode == FeedMode.Normal,
                video = if (slot != null && movie != null) ({
                    key(movie) { ClipSurface(slot, movie) { frame = it } }
                }) else null
            )
            if (mode != FeedMode.Normal && !film) Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Color.White)
            }
        }
    }

}

@Composable
private fun ClipSurface(slot: Preview, movie: androidx.media3.exoplayer.ExoPlayer, frame: (android.graphics.Bitmap) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val texture = remember(slot) { android.view.TextureView(context) }
    DisposableEffect(texture) {
        movie.setVideoTextureView(texture)
        onDispose { if (!movie.isReleased) movie.clearVideoTextureView(texture) }
    }
    // Reuse the active decoder. A tiny colour sample supplies the blurred margins.
    LaunchedEffect(texture) {
        while (isActive) {
            if (texture.isAvailable && movie.isPlaying && slot.rendered)
                runCatching { texture.getBitmap(48, 48) }.getOrNull()?.let(frame)
            delay(900)
        }
    }
    ClipWindow(slot.ratio) {
        androidx.compose.ui.viewinterop.AndroidView(factory = { texture }, modifier = it.alpha(if (slot.rendered) 1f else 0f))
    }
}

@Composable
internal fun ClipWindow(ratio: Float, content: @Composable (Modifier) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val width = maxOf(maxWidth, maxHeight * ratio)
        content(Modifier.requiredSize(width, width / ratio))
    }
}


// In memory only. Never restore a player, a pager offset, or the card that stalled.
internal class UpcomingFeed(
    val mode: FeedMode, val seeds: List<String>, val remote: List<Track>, val savedAt: Long,
    val entries: List<Pair<Pick, Film?>>
) {
    fun reusable(current: FeedMode, ids: List<String>, history: List<Track>, now: Long) =
        current == mode && seeds == ids && remote === history && now - savedAt in 0L..180_000L
}

internal class PlaybackDeadline(private var last: Long) {
    var suspended = false
    fun progress(now: Long) { last = now }
    fun touchIfSuspended(now: Long) { if (suspended) progress(now) }
    fun expired(now: Long): Boolean {
        touchIfSuspended(now)
        return now - last >= 12_000L
    }
}
