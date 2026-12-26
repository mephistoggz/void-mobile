package app.nocturne.ui

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nocturne.data.Track
import app.nocturne.data.stamp
import app.nocturne.download.Downloads
import app.nocturne.net.Lyrics
import app.nocturne.playback.PlayerState
import coil.compose.AsyncImage
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import app.nocturne.playback.MixEvent
import app.nocturne.playback.MixMonitor

/** What is playing, in a rounded bar above the tabs on every page. The song's progress runs around its cover. */
@Composable
fun MiniPlayer(env: RowEnv) {
    val model = env.model
    val s = LocalStrings.current
    val palette = LocalPalette.current
    val state by model.player.state.collectAsStateWithLifecycle()
    val track = state.current ?: return
    val position by model.player.position.collectAsStateWithLifecycle()
    val cover = remember(track.id, track.cover, track.id in env.downloaded) { env.cover(track) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(MaterialTheme.shapes.large)
            .background(palette.card.copy(alpha = 0.96f))
            .border(1.dp, palette.ink.copy(alpha = 0.07f), MaterialTheme.shapes.large)
            .clickable { model.showPlayer = true }.padding(start = 8.dp, top = 7.dp, bottom = 7.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            val done = if (state.duration > 0) (position.toFloat() / state.duration).coerceIn(0f, 1f) else 0f
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 2.5.dp.toPx()
                val inset = Offset(stroke / 2, stroke / 2)
                val ring = Size(size.width - stroke, size.height - stroke)
                drawArc(palette.ink.copy(alpha = 0.12f), 0f, 360f, false, inset, ring, style = Stroke(stroke))
                drawArc(palette.accent, -90f, 360f * done, false, inset, ring, style = Stroke(stroke, cap = StrokeCap.Round))
            }
            Cover(cover, Modifier.size(38.dp), CircleShape)
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
            Text(
                track.artist, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        CompositionLocalProvider(LocalContentColor provides palette.ink) {
            IconButton(onClick = { model.player.toggle() }) {
                if (state.loading) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                else Icon(if (state.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (state.playing) s.pause else s.play)
            }
            IconButton(onClick = { model.player.next() }) { Icon(Icons.Rounded.SkipNext, s.next) }
        }
    }
}

private enum class Panel { Art, Lyrics, Queue }

/** The full-screen player: artwork, seek bar and controls, with lyrics and the queue one tap away. */
@Composable
fun NowPlaying(env: RowEnv) {
    val model = env.model
    val s = LocalStrings.current
    val palette = LocalPalette.current
    val state by model.player.state.collectAsStateWithLifecycle()
    val library by model.library.state.collectAsStateWithLifecycle()
    val sleep by model.app.sleep.state.collectAsStateWithLifecycle()
    val canvasPrefs by model.settings.state.collectAsStateWithLifecycle()
    val track = state.current
    var hidden by remember(track?.id) { mutableStateOf(false) }
    var panel by rememberSaveable { mutableStateOf(Panel.Art) }
    LaunchedEffect(model.widgetShare) { if (model.widgetShare) panel = Panel.Lyrics }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { model.widgetShare = false } }

    Box(
        Modifier.fillMaxSize()
            .pointerInput(track?.id, panel) {
                if (panel == Panel.Art && track != null) {
                    var drag = 0f
                    detectVerticalDragGestures(
                        onDragStart = { drag = 0f },
                        onDragCancel = { drag = 0f },
                        onDragEnd = {
                            when (swipeDirection(drag,density)) {
                                1 -> model.player.next()
                                -1 -> model.player.previousTrack()
                            }
                        }
                    ) { change, dy ->
                        change.consume()
                        drag += dy
                    }
                }
            }
            // Swallow touches so the page underneath cannot be tapped through the player.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
    ) {
        var ready by remember(track?.id) { mutableStateOf(false) }
        val enabled = canvasPrefs.canvas && track != null && !track.isLocal && model.showPlayer && !model.showFeed
        val video = enabled && ready && panel == Panel.Art
        Backdrop(state.playing && !video)
        if (enabled && track != null) {
            Box(Modifier.fillMaxSize().alpha(if (panel == Panel.Art) 1f else 0f)) {
                SongCanvas(model,track,state.playing && panel == Panel.Art) { ready = it }
            }
        }
        if (video && hidden) {
            Box(Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication=null) { hidden = false })
        } else {
        if (video) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                0f to Color.Black.copy(alpha=.47f),.20f to Color.Transparent,.43f to Color.Transparent,
                .69f to Color.Black.copy(alpha=.61f),1f to Color.Black.copy(alpha=.98f))))
        }
        val scheme = MaterialTheme.colorScheme
        MaterialTheme(colorScheme = if (!video) scheme else scheme.copy(
            onSurface=Color.White,onSurfaceVariant=Color.White.copy(alpha=.84f),
            primary=Color.White,onPrimary=Color.Black)) {
        // This page sits outside the scaffold, so it has to set its own text and icon colour.
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface,
            LocalPalette provides if (video) basePalette(true).copy(muted=Color.White.copy(alpha=.82f)) else palette) {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 20.dp)) {
            Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { model.showPlayer = false }) { Icon(Icons.Rounded.KeyboardArrowDown, s.close, Modifier.size(30.dp)) }
                Text(
                    when (panel) {
                        Panel.Art -> s.nowPlaying
                        Panel.Lyrics -> s.lyrics
                        Panel.Queue -> s.queue
                    },
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                if (track != null) {
                    IconButton(onClick = { model.menu = MenuTarget(track) }) { Icon(Icons.Rounded.MoreVert, s.more) }
                }
            }
            if (track == null) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(s.nothingPlaying, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                return@Column
            }
            Crossfade(panel, Modifier.weight(1f).fillMaxWidth(), label = "panel") { shown ->
                when (shown) {
                    Panel.Art -> BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        if (video) {
                            Box(Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication=null) { hidden = true })
                        } else {
                        val side = if (maxWidth < maxHeight) maxWidth else maxHeight
                        // The cover stands in front of its own light, the way the disc does in the icon.
                        Canvas(Modifier.size(side)) {
                            val c = Offset(size.width * 0.64f, size.height * 0.34f)
                            drawCircle(
                                Brush.radialGradient(
                                    0f to palette.glow.copy(alpha = 0.42f * (0.45f + 0.55f * palette.aura)),
                                    0.6f to palette.glow.copy(alpha = 0.12f * (0.45f + 0.55f * palette.aura)),
                                    1f to Color.Transparent, center = c, radius = size.width * 0.62f,
                                ),
                                size.width * 0.62f, c,
                            )
                        }
                        LargeCover(track, env, Modifier.size(side).padding(18.dp).clip(MaterialTheme.shapes.large))
                        }
                    }
                    Panel.Lyrics -> LyricsPane(track, state, env)
                    Panel.Queue -> QueuePane(state, env)
                }
            }
            MixBadge()
            Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(track.title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" • "),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                val favorite = library.isFavorite(track.id)
                IconButton(onClick = { model.toggleFavorite(track) }) {
                    Icon(
                        if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        if (favorite) s.unfavorite else s.favorite,
                        tint = if (favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            SeekBar(state, env)
            Row(
Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
            ) {
                Toggle(Icons.Rounded.Shuffle, s.shuffle, state.shuffle) { model.player.toggleShuffle() }
                IconButton(onClick = { model.player.previous() }, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Rounded.SkipPrevious, s.previous, Modifier.size(36.dp))
                }
                Box(contentAlignment = Alignment.Center) {
                    if (!video) Canvas(Modifier.size(116.dp)) {
                        drawCircle(
                            Brush.radialGradient(
                                0f to palette.glow.copy(alpha = 0.30f), 0.55f to palette.glow.copy(alpha = 0.10f), 1f to Color.Transparent,
                            )
                        )
                    }
                    Box(
                        Modifier.size(if (video) 60.dp else 72.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary)
                            .clickable { model.player.toggle() },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (state.loading) {
                            CircularProgressIndicator(Modifier.size(30.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 3.dp)
                        } else Icon(
                            if (state.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            if (state.playing) s.pause else s.play,
                            tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(40.dp),
                        )
                    }
                }
                IconButton(onClick = { model.player.next() }, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Rounded.SkipNext, s.next, Modifier.size(36.dp))
                }
                Toggle(if (state.repeat == 2) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, s.repeat, state.repeat != 0) {
                    model.player.cycleRepeat()
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically,
            ) {
                Toggle(Icons.Rounded.Lyrics, s.lyrics, panel == Panel.Lyrics) {
                    panel = if (panel == Panel.Lyrics) Panel.Art else Panel.Lyrics
                }
                Toggle(Icons.AutoMirrored.Rounded.QueueMusic, s.queue, panel == Panel.Queue) {
                    panel = if (panel == Panel.Queue) Panel.Art else Panel.Queue
                }
                Toggle(Icons.Rounded.Bedtime, s.sleepTimer, sleep != null) { model.sleepSheet = true }
                if (track.video != null) {
                    when (val download = env.active[track.id]) {
                        is Downloads.State.Running -> Box(Modifier.size(48.dp), Alignment.Center) {
                            CircularProgressIndicator(progress = { download.progress }, modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                        }
                        Downloads.State.Queued -> Box(Modifier.size(48.dp), Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                        }
                        else -> if (track.id in env.downloaded) {
                            Toggle(Icons.Rounded.DownloadDone, s.downloaded, true) { model.menu = MenuTarget(track) }
                        } else Toggle(Icons.Rounded.Download, s.download, false) { model.download(listOf(track)) }
                    }
                }
            }
        }
        }
        }
        }
    }
}

/** Shows, while one song is being mixed into the next, what the smart mix is doing. */
@Composable
private fun MixBadge() {
    val s = LocalStrings.current
    val palette = LocalPalette.current
    val event by MixMonitor.now.collectAsStateWithLifecycle()
    // The words stay up while the badge slides away.
    var last by remember { mutableStateOf<MixEvent?>(null) }
    event?.let { last = it }
    AnimatedVisibility(event != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
        val shown = last ?: return@AnimatedVisibility
        val pulse by rememberInfiniteTransition(label = "mix").animateFloat(
            0.35f, 1f, infiniteRepeatable(tween(520), RepeatMode.Reverse), label = "mix",
        )
        Row(
            Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.clip(CircleShape).background(palette.accent.copy(alpha = 0.14f)).padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(palette.accent.copy(alpha = pulse)))
                Text(
                    listOf(s.smartMix, s.mixStyle(shown.note.style), s.mixTempo(shown.note.tailBpm, shown.note.headBpm))
                        .filter { it.isNotEmpty() }.joinToString(" · "),
                    style = MaterialTheme.typography.labelLarge, color = palette.accent, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 9.dp),
                )
            }
        }
    }
}

@Composable
private fun Toggle(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    IconButton(onClick = onClick) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, label, tint = if (on) palette.accent else palette.muted)
            // Lit when the option is on, so it reads even where the accent is plain white.
            Box(Modifier.padding(top = 3.dp).size(4.dp).clip(CircleShape).background(if (on) palette.glow else Color.Transparent))
        }
    }
}

/** Sharp artwork when YouTube has it, falling back to the small still every video has. */
@Composable
private fun LargeCover(track: Track, env: RowEnv, modifier: Modifier) {
    val small = remember(track.id, track.cover, track.id in env.downloaded) { env.cover(track) }
    var failed by remember(track.id) { mutableStateOf(false) }
    val large: Any? = when {
        track.cover != null || track.video == null || small !is String -> small
        failed -> small
        else -> "https://i.ytimg.com/vi/${track.id}/hq720.jpg"
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        Cover(small, Modifier.fillMaxSize(), shape = MaterialTheme.shapes.large)
        if (large != null && large != small) {
            AsyncImage(
                model = large, contentDescription = null, contentScale = ContentScale.Crop,
                onError = { failed = true }, modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SeekBar(state: PlayerState, env: RowEnv) {
    val model = env.model
    val position by model.player.position.collectAsStateWithLifecycle()
    var dragging by remember { mutableStateOf<Float?>(null) }
    val length = state.duration.coerceAtLeast(1)
    val fraction = dragging ?: (position.toFloat() / length).coerceIn(0f, 1f)
    val palette = LocalPalette.current
    Slider(
        value = fraction,
        onValueChange = { dragging = it },
        onValueChangeFinished = {
            dragging?.let { model.player.seek((it * length).toLong()) }
            dragging = null
        },
        enabled = state.duration > 0,
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        // A fine line and a small bead instead of the stock slider, which is too heavy for this page.
        thumb = {
            Box(Modifier.size(width = 14.dp, height = 36.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(14.dp).clip(CircleShape).background(palette.accent))
            }
        },
        track = { slider ->
            Canvas(Modifier.fillMaxWidth().height(4.dp)) {
                val round = CornerRadius(size.height / 2)
                drawRoundRect(palette.ink.copy(alpha = 0.16f), cornerRadius = round)
                drawRoundRect(palette.accent, size = Size(size.width * slider.value.coerceIn(0f, 1f), size.height), cornerRadius = round)
            }
        },
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        val shown = if (dragging != null) (fraction * length).toLong() else position
        Text(stamp(shown / 1000.0), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            if (state.duration > 0) stamp(state.duration / 1000.0) else "--:--",
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LyricsPane(track: Track, state: PlayerState, env: RowEnv) {
    val model = env.model
    val s = LocalStrings.current
    var lines by remember(track.id) { mutableStateOf<List<Lyrics.Line>?>(null) }
    // Fetch again once the player reports the length, which picks the best-timed recording.
    val seconds = state.duration / 1000.0
    LaunchedEffect(track.id, seconds > 0) {
        lines = Lyrics.fetch(if (seconds > 0) track.copy(duration = seconds) else track, model.app.http)
    }
    val position by model.player.position.collectAsStateWithLifecycle()
    val found = lines
    when {
        found == null -> Loading()
        found.isEmpty() -> EmptyNote(s.noLyrics)
        else -> SyncedLyrics(track.id, found, Lyrics.current(found, position / 1000.0), env)
    }
}

@Composable
private fun QueuePane(state: PlayerState, env: RowEnv) {
    val model = env.model
    val s = LocalStrings.current
    if (state.queue.isEmpty()) {
        EmptyNote(s.queueEmpty)
        return
    }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (state.index - 1).coerceAtLeast(0))
    LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
        itemsIndexed(state.queue, key = { i, t -> "$i/${t.id}" }) { i, track ->
            val current = i == state.index
            val cover = remember(track.id, track.cover) { env.cover(track) }
            Row(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                    .background(if (current) LocalPalette.current.ink.copy(alpha = 0.09f) else Color.Transparent)
                    .clickable { model.player.jump(i) }.padding(start = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Cover(cover, Modifier.size(44.dp))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(
                        track.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
                        color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        track.artist, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (!current) {
                    IconButton(onClick = { model.player.remove(i) }) {
                        Icon(Icons.Rounded.Close, s.removeFromQueue, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else Spacer(Modifier.width(48.dp))
            }
        }
    }
}

