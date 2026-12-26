package app.nocturne.ui

import androidx.compose.material3.TextButton
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nocturne.data.Recap
import app.nocturne.data.Span
import app.nocturne.data.TopSong
import app.nocturne.data.Track
import app.nocturne.playback.RecapSound
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class Slide { Intro, Minutes, First, Artist, Artists, Song, Journey, Songs, Hours, Numbers, End }

/** The colours of one page: a flat ground, the ink written on it, and two colours that shout. */
private class Look(val ground: Color, val ink: Color, val pop: Color, val second: Color) {
    val soft: Color get() = ink.copy(alpha = 0.72f)
}

private val Night = Color(0xFF0D0D10)
private val Paper = Color(0xFFFFFFFF)
private val Lime = Color(0xFFC6FF3D)
private val Pink = Color(0xFFFF4FD8)
private val Violet = Color(0xFF1B0B45)
private val Blaze = Color(0xFFFF4B1F)
private val Sun = Color(0xFFFFE94A)
private val Electric = Color(0xFF2B2BFF)
private val Pine = Color(0xFF0B3B2E)
private val Mint = Color(0xFF7CFFCB)
private val Rose = Color(0xFFFF8AD8)

private fun look(slide: Slide) = when (slide) {
    Slide.Intro -> Look(Violet, Paper, Lime, Pink)
    Slide.Minutes -> Look(Blaze, Night, Sun, Paper)
    Slide.First -> Look(Lime, Night, Violet, Pink)
    Slide.Artist -> Look(Electric, Paper, Lime, Rose)
    Slide.Artists -> Look(Night, Paper, Pink, Lime)
    Slide.Song -> Look(Pink, Night, Sun, Violet)
    Slide.Journey -> Look(Pine, Paper, Mint, Sun)
    Slide.Songs -> Look(Sun, Night, Electric, Blaze)
    Slide.Hours -> Look(Violet, Paper, Rose, Lime)
    Slide.Numbers -> Look(Mint, Night, Violet, Blaze)
    Slide.End -> Look(Night, Paper, Lime, Pink)
}

private const val SLIDE_MS = 8500

/** What the pictures move to: the time, and how loud the music under the summary is right now. */
private class Pulse {
    var seconds by mutableFloatStateOf(2.4f)
    /** 0 to 1: the whole sound, and its low end where the beat is. */
    var all by mutableFloatStateOf(0.4f)
    var low by mutableFloatStateOf(0.3f)
}

private val LocalPulse = compositionLocalOf { Pulse() }
private val LocalWide = compositionLocalOf { 360.dp }

/** 0 to 1 as an element arrives, [wait] milliseconds after its page opened. Still pictures get the end state. */
@Composable
private fun arrive(wait: Int = 0, time: Int = 700): Float {
    if (!Ambient.motion) return 1f
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(wait.toLong())
        a.animateTo(1f, tween(time, easing = FastOutSlowInEasing))
    }
    return a.value
}

private fun Modifier.rise(t: Float) = graphicsLayer {
    alpha = t
    translationY = (1 - t) * 48.dp.toPx()
}

/** Comes in from the side with a slight turn, the way a word is thrown onto the page. */
private fun Modifier.thrown(t: Float, from: Float = -1f) = graphicsLayer {
    alpha = t.coerceIn(0f, 1f)
    translationX = (1 - t) * from * 90.dp.toPx()
    rotationZ = (1 - t) * from * 5f
}

/** The largest size, in sp, at which the longest word of [text] still fits across the page. */
@Composable
private fun fit(text: String, most: Int, least: Int = 26, side: Dp = 26.dp): Int {
    val room = (LocalWide.current - side * 2).value
    val longest = text.split(' ', '\n').maxOfOrNull { it.length }?.coerceAtLeast(1) ?: 1
    return (room / (longest * 0.66f)).toInt().coerceIn(least, most)
}

/** The loud line of a page: heavy capitals, set tight. */
@Composable
private fun Shout(
    text: String, color: Color, size: Int, modifier: Modifier = Modifier, lines: Int = 3, align: TextAlign = TextAlign.Start,
) {
    Text(
        LocalStrings.current.upper(text), color = color, fontSize = size.sp, lineHeight = (size * 0.96f).sp,
        fontWeight = FontWeight.Black, letterSpacing = (-0.035).em, textAlign = align, maxLines = lines,
        overflow = TextOverflow.Ellipsis, modifier = modifier,
    )
}

@Composable
private fun Kicker(text: String, color: Color, t: Float, modifier: Modifier = Modifier) {
    Text(
        LocalStrings.current.upper(text), color = color, fontSize = 14.sp, letterSpacing = 0.16.em, fontWeight = FontWeight.Bold,
        modifier = modifier.rise(t),
    )
}

// region Pictures

/** Contour lines as on a map of hills: rings that are never quite round, drifting outward, swelling with the beat. */
private fun DrawScope.contours(center: Offset, color: Color, t: Float, swell: Float, lines: Int = 12, reach: Float = size.maxDimension * 0.95f) {
    val path = Path()
    val drift = (t * 0.07f) % 1f
    val stroke = Stroke(1.7.dp.toPx())
    for (i in 0 until lines) {
        val share = (i + drift) / lines
        val base = reach * (0.06f + 0.94f * share) * (1f + 0.06f * swell)
        path.reset()
        val steps = 64
        for (k in 0..steps) {
            val a = k / steps.toFloat() * 2f * PI.toFloat()
            val wobble = 1f + 0.10f * sin(3 * a + i * 0.6f + t * 0.45f) + 0.06f * sin(5 * a - i * 0.9f - t * 0.3f) +
                0.05f * swell * sin(2 * a + t * 1.7f + i)
            val x = center.x + cos(a) * base * wobble
            val y = center.y + sin(a) * base * wobble * 0.84f
            if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        // Rings fade in at the middle and out at the rim, so the drift never shows a seam.
        val alpha = (sin(share * PI.toFloat()) * 0.55f).coerceIn(0f, 1f)
        drawPath(path, color.copy(alpha = alpha), style = stroke)
    }
}

/** A globe of lines, turning on a tilted axis. */
private fun DrawScope.globe(center: Offset, radius: Float, color: Color, t: Float, swell: Float) {
    val r = radius * (1f + 0.035f * swell)
    val line = Stroke(1.8.dp.toPx())
    rotate(-18f, center) {
        drawCircle(color, r, center, style = Stroke(2.6.dp.toPx()))
        // Meridians: each is an ellipse that narrows and widens as the globe turns.
        val count = 7
        for (j in 0 until count) {
            val wide = abs(sin(j * PI.toFloat() / count + t * 0.32f)) * r
            drawOval(color.copy(alpha = 0.85f), Offset(center.x - wide, center.y - r), Size(wide * 2, r * 2), style = line)
        }
        // Parallels, seen a little from above.
        for (j in -3..3) {
            val lat = j * 0.4f
            val wide = cos(lat) * r
            val y = center.y - sin(lat) * r
            drawOval(color.copy(alpha = 0.7f), Offset(center.x - wide, y - wide * 0.16f), Size(wide * 2, wide * 0.32f), style = line)
        }
    }
}

/** A ring of bars round a centre, standing up with the music like the lights of a sound desk. */
private fun DrawScope.bars(center: Offset, inner: Float, reach: Float, color: Color, t: Float, all: Float, low: Float, count: Int = 56) {
    val width = (2f * PI.toFloat() * inner / count * 0.52f).coerceAtLeast(2f)
    for (i in 0 until count) {
        val a = i / count.toFloat() * 2f * PI.toFloat() - PI.toFloat() / 2
        // Every bar has its own restlessness; together they follow the loudness, and all jump on the beat.
        val own = 0.5f + 0.5f * sin(i * 2.4f + t * (2.2f + (i % 5) * 0.5f))
        val length = reach * (0.10f + 0.55f * all * own + 0.35f * low * (0.6f + 0.4f * sin(i * 0.7f)))
        val dir = Offset(cos(a), sin(a))
        drawLine(color, center + dir * inner, center + dir * (inner + length), strokeWidth = width, cap = StrokeCap.Round)
    }
}

/** A soft-edged shape with no name, breathing with the beat. */
private fun DrawScope.blob(center: Offset, radius: Float, color: Color, t: Float, swell: Float, seed: Float) {
    val path = Path()
    val steps = 48
    for (k in 0..steps) {
        val a = k / steps.toFloat() * 2f * PI.toFloat()
        val r = radius * (1f + 0.07f * swell) *
            (1f + 0.16f * sin(2 * a + seed + t * 0.5f) + 0.09f * sin(3 * a - seed * 2 - t * 0.37f) + 0.05f * sin(5 * a + t * 0.8f))
        val x = center.x + cos(a) * r
        val y = center.y + sin(a) * r
        if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, color)
}

/** One word written over and over across the page in outline, sliding sideways. */
@Composable
private fun Band(text: String, color: Color, points: Int, speed: Float, modifier: Modifier = Modifier, filled: Boolean = false) {
    val measurer = rememberTextMeasurer()
    val s = LocalStrings.current
    val style = TextStyle(fontSize = points.sp, fontWeight = FontWeight.Black, letterSpacing = (-0.03).em)
    val word = remember(text, points) { measurer.measure(s.upper(text) + "  •  ", style, maxLines = 1, softWrap = false) }
    val t = LocalPulse.current.seconds
    Canvas(modifier.fillMaxWidth().height((points * 1.25f).dp).clipToBounds()) {
        val w = word.size.width.toFloat().coerceAtLeast(1f)
        var x = -(((t * speed * 40.dp.toPx()) % w) + w) % w
        if (speed < 0) x -= w
        while (x < size.width) {
            drawText(word, color = color, topLeft = Offset(x, 0f), drawStyle = if (filled) null else Stroke(1.6.dp.toPx()))
            x += w
        }
    }
}

// endregion

private fun art(env: RowEnv, id: String?, cover: String?): Any? {
    if (id != null && id in env.downloaded) env.model.downloads.coverFor(id)?.let { return it }
    return cover ?: id?.takeIf { !it.startsWith("local:") && it.length == 11 }?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
}

/**
 * The listening summary: a story told page by page in loud colours, each page with a picture that
 * moves to the music playing under it, which is one of the songs the page is about, from its
 * middle. Tap the right side to go on, the left to go back, hold to pause.
 */
@Composable
fun RecapScreen(env: RowEnv) {
    val model = env.model
    val s = LocalStrings.current
    val context = LocalContext.current
    val stats by model.app.stats.state.collectAsStateWithLifecycle()
    val span = model.recapSpan
    val account by model.account.state.collectAsStateWithLifecycle()
    LaunchedEffect(span, account.history) {
        if (span == Span.All && account.history.isNotEmpty()) model.account.extendHistory()
    }
    val combined = remember(stats, span, account.history, account.older) {
        if (span == Span.All && account.history.isNotEmpty())
            app.nocturne.data.historySummary(stats, account.history + account.older.orEmpty()) else null
    }
    val recap = remember(stats, span, combined) {
        Recap.of(stats, span)?.let { if (combined == null) it else it.copy(songCount = combined.songs, artistCount = combined.artists) }
    }
    val slides = remember(recap, combined) {
        if (recap == null) listOf(if (combined != null) Slide.Numbers else Slide.Intro) else buildList {
            add(Slide.Intro)
            add(Slide.Minutes)
            if (recap.first != null) add(Slide.First)
            if (recap.topArtists.isNotEmpty()) add(Slide.Artist)
            if (recap.topArtists.size >= 3) add(Slide.Artists)
            if (recap.topSongs.isNotEmpty()) add(Slide.Song)
            if (recap.journey.count { it > 0 } >= 2) add(Slide.Journey)
            if (recap.topSongs.size >= 3) add(Slide.Songs)
            add(Slide.Hours)
            add(Slide.Numbers)
            add(Slide.End)
        }
    }
    var page by remember(span) { mutableIntStateOf(0) }
    var held by remember { mutableStateOf(false) }
    val shown = page.coerceIn(0, slides.lastIndex)
    val slide = slides[shown]
    val progress = remember(span) { Animatable(0f) }
    LaunchedEffect(shown, held, slides.size) {
        if (!Ambient.motion || held || slides.size < 2) return@LaunchedEffect
        progress.animateTo(1f, tween(((1 - progress.value) * SLIDE_MS).toInt().coerceAtLeast(1), easing = LinearEasing))
        if (shown < slides.lastIndex) {
            progress.snapTo(0f)
            page = shown + 1
        }
    }
    val scope = rememberCoroutineScope()
    val go: (Int) -> Unit = { to ->
        val next = to.coerceIn(0, slides.lastIndex)
        if (next != shown) {
            scope.launch { progress.snapTo(0f) }
            page = next
        }
    }

    // The music under the pages. It is a player of its own; what was playing before waits and comes back.
    val sound = remember { if (Ambient.motion) runCatching { RecapSound(context) }.getOrNull() else null }
    var sounding by remember { mutableStateOf<Track?>(null) }
    var muted by remember { mutableStateOf(false) }
    DisposableEffect(sound) {
        val was = sound != null && model.player.state.value.playing
        if (was) model.player.pause()
        sound?.onSong = { sounding = it }
        onDispose {
            sound?.release()
            if (was) model.player.resume()
        }
    }
    LifecycleStartEffect(sound) {
        sound?.resume()
        onStopOrDispose { sound?.pause() }
    }
    val songs = remember(recap) {
        val known = model.library.data.tracks
        fun track(id: String?, title: String, artist: String, cover: String?): Track? = when {
            id == null -> null
            known[id] != null -> known[id]
            id.startsWith("local:") -> null
            else -> Track(id, title, artist, cover = cover)
        }
        fun top(i: Int) = recap?.topSongs?.let { it.getOrNull(i) ?: it.firstOrNull() }?.let { track(it.id, it.song.title, it.song.artist, it.song.cover) }
        fun artist(i: Int) = recap?.topArtists?.let { it.getOrNull(i) ?: it.firstOrNull() }?.let { a ->
            track(a.coverId, stats.songs[a.coverId]?.title.orEmpty(), a.name, a.cover)
        }
        mapOf(
            Slide.Intro to top(4), Slide.Minutes to top(4),
            Slide.First to recap?.first?.let { track(it.id, it.song.title, it.song.artist, it.song.cover) },
            Slide.Artist to artist(0), Slide.Artists to artist(1),
            Slide.Song to top(0), Slide.Journey to top(0), Slide.Songs to top(1),
            Slide.Hours to top(2), Slide.Numbers to top(3), Slide.End to top(0),
        )
    }
    LaunchedEffect(slide, sound, songs) { sound?.show(songs[slide]) }
    LaunchedEffect(muted, sound) { sound?.muted = muted }

    // One clock for every picture, and the loudness of the music with it. Without sound the pictures keep a calm beat of their own.
    val pulse = remember { Pulse() }
    LaunchedEffect(sound) {
        if (!Ambient.motion) return@LaunchedEffect
        val start = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val t = (now - start) / 1e9f
            pulse.seconds = t
            val heard = sound != null && sounding != null && !muted
            if (heard) {
                sound!!.loudness.step(System.nanoTime())
                pulse.all = sound.loudness.all
                pulse.low = sound.loudness.low
            } else {
                val beat = (t * 1.9f) % 1f
                pulse.low = (1f - beat) * (1f - beat) * 0.7f
                pulse.all = 0.4f + 0.2f * sin(t * 1.3f)
            }
        }
    }

    val now = look(slide)
    val ground by animateColorAsState(now.ground, tween(520), label = "ground")
    val ink by animateColorAsState(now.ink, tween(520), label = "ink")

    BoxWithConstraints(
        Modifier.fillMaxSize().background(ground).pointerInput(slides.size, shown) {
            detectTapGestures(
                onPress = {
                    held = true
                    tryAwaitRelease()
                    held = false
                },
                onLongPress = {},
                onTap = { at -> go(if (at.x < size.width * 0.28f) shown - 1 else shown + 1) },
            )
        },
    ) {
        CompositionLocalProvider(LocalPulse provides pulse, LocalWide provides maxWidth) {
            AnimatedContent(
                shown,
                transitionSpec = {
                    val way = if (targetState >= initialState) 1 else -1
                    (slideInVertically(tween(520, easing = FastOutSlowInEasing)) { way * it / 6 } + fadeIn(tween(360))) togetherWith
                        (slideOutVertically(tween(380)) { -way * it / 8 } + fadeOut(tween(240)))
                },
                label = "slide", modifier = Modifier.fillMaxSize(),
            ) { index ->
                val at = slides[index.coerceIn(0, slides.lastIndex)]
                val l = look(at)
                Box(Modifier.fillMaxSize()) {
                    key(span, at) {
                        if (recap == null && at == Slide.Numbers && combined != null) {
                            Numbers(null, l, combined.songs, combined.artists)
                            Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 18.dp)) {
                                TextButton(onClick = { model.recapSpan = Span.Year }) { Text(s.thisYear, color = l.ink) }
                            }
                        } else if (recap == null) Intro(null, model, l) else when (at) {
                            Slide.Intro -> Intro(recap, model, l)
                            Slide.Minutes -> Minutes(recap, l)
                            Slide.First -> First(recap, env, l)
                            Slide.Artist -> ArtistPage(recap, env, l)
                            Slide.Artists -> ArtistList(recap, l)
                            Slide.Song -> SongPage(recap, env, l)
                            Slide.Journey -> Journey(recap, env, l)
                            Slide.Songs -> SongList(recap, env, l)
                            Slide.Hours -> Hours(recap, l)
                            Slide.Numbers -> Numbers(recap, l, recap.songCount, recap.artistCount)
                            Slide.End -> End(recap, env, l)
                        }
                    }
                }
            }
        }
        // Where in the story this is, what is playing under it, and the way out.
        Column(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 14.dp, end = 4.dp, top = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    slides.forEachIndexed { i, _ ->
                        val filled = when {
                            i < shown -> 1f
                            i == shown -> if (Ambient.motion && slides.size > 1) progress.value else 1f
                            else -> 0f
                        }
                        Box(Modifier.weight(1f).height(3.dp).clip(CircleShape).background(ink.copy(alpha = 0.25f))) {
                            Box(Modifier.fillMaxWidth(filled).height(3.dp).background(ink))
                        }
                    }
                }
                if (sound != null) IconButton(onClick = { muted = !muted }) {
                    Icon(
                        if (muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                        if (muted) s.soundOn else s.soundOff, tint = ink,
                    )
                }
                IconButton(onClick = { model.showRecap = false }) { Icon(Icons.Rounded.Close, s.close, tint = ink) }
            }
            val playing = if (Ambient.motion) sounding?.takeIf { !muted } else songs[slide]
            if (playing != null && playing.title.isNotBlank()) Row(
                Modifier.padding(end = 10.dp).clip(CircleShape).background(ink.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Three small bars that dance while the song sounds.
                Canvas(Modifier.size(width = 14.dp, height = 12.dp)) {
                    for (i in 0..2) {
                        val h = size.height * (0.3f + 0.7f * (0.5f + 0.5f * sin(pulse.seconds * (5f + i * 1.7f) + i)) * (0.4f + 0.6f * pulse.all))
                        drawLine(ink, Offset(size.width * (0.17f + 0.33f * i), size.height), Offset(size.width * (0.17f + 0.33f * i), size.height - h), 2.5.dp.toPx(), StrokeCap.Round)
                    }
                }
                Text(
                    listOf(playing.title, playing.artist).filter { it.isNotBlank() }.joinToString(" · "), color = ink, fontSize = 12.sp,
                    fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 7.dp),
                )
            }
        }
    }
}

/** The frame every page sits in: clear of the bars at the top, with room at the sides. */
@Composable
private fun Page(side: Dp = 26.dp, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(top = 86.dp, bottom = 18.dp, start = side, end = side)) { content() }
}

@Composable
private fun Intro(recap: Recap?, model: AppModel, l: Look) {
    val s = LocalStrings.current
    val pulse = LocalPulse.current
    val grow = arrive(0, 1300)
    Canvas(Modifier.fillMaxSize()) {
        contours(Offset(size.width * 0.5f, size.height * 0.34f), l.second.copy(alpha = 0.55f), pulse.seconds, pulse.low)
        globe(Offset(size.width * 0.5f, size.height * 0.34f), size.width * 0.33f * (0.6f + 0.4f * grow), l.pop, pulse.seconds, pulse.low)
    }
    Page {
        Column(Modifier.fillMaxSize()) {
            Spacer(Modifier.weight(1.25f))
            Text(
                "VOID MUSIC", color = l.pop, fontSize = 14.sp, letterSpacing = 0.22.em, fontWeight = FontWeight.Bold,
                modifier = Modifier.rise(arrive(250)),
            )
            if (recap == null) {
                Shout(s.recap, l.ink, fit(s.recap, 54), Modifier.padding(top = 6.dp).thrown(arrive(350, 800)))
                Text(
                    if (model.app.stats.data.days.isEmpty()) s.recapEmpty else s.recapEmptySpan, color = l.soft, fontSize = 17.sp, lineHeight = 24.sp,
                    modifier = Modifier.padding(top = 12.dp).rise(arrive(700)),
                )
            } else {
                val (big, small) = s.recapParts(recap.span, recap.year, recap.month)
                Shout(big, l.ink, fit(big, 112, 44), Modifier.padding(top = 2.dp).thrown(arrive(350, 800)), lines = 2)
                Shout(small, l.pop, fit(small, 64, 34), Modifier.thrown(arrive(600, 800), 1f), lines = 1)
            }
            Row(Modifier.padding(top = 24.dp).rise(arrive(950)), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((span, label) in listOf(Span.Month to s.thisMonth, Span.Year to s.thisYear, Span.All to s.allTime)) {
                    val on = model.recapSpan == span
                    Text(
                        label, color = if (on) l.ground else l.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(CircleShape).background(if (on) l.ink else l.ink.copy(alpha = 0.14f))
                            .clickable(role = Role.Tab) { model.recapSpan = span }.padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                }
            }
            Spacer(Modifier.weight(0.35f))
            if (recap != null) Text(s.tapToContinue, color = l.soft, fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp).rise(arrive(1500)))
        }
    }
}

@Composable
private fun Minutes(recap: Recap, l: Look) {
    val s = LocalStrings.current
    val pulse = LocalPulse.current
    val count = arrive(300, 2000)
    Canvas(Modifier.fillMaxSize()) {
        contours(Offset(size.width * 0.82f, size.height * 0.2f), l.ink.copy(alpha = 0.32f), pulse.seconds, pulse.low)
        blob(Offset(size.width * 0.1f, size.height * 0.9f), size.width * 0.34f, l.pop, pulse.seconds, pulse.low, 1.3f)
    }
    Page {
        Column(Modifier.fillMaxSize()) {
            Spacer(Modifier.weight(0.7f))
            Kicker(s.youListened, l.ink, arrive(0))
            val number = s.grouped((recap.minutes * count).roundToInt())
            Shout(
                number, l.second, fit(s.grouped(recap.minutes), 136, 60),
                Modifier.padding(top = 4.dp).graphicsLayer {
                    val z = 0.82f + 0.18f * count + 0.02f * pulse.low
                    scaleX = z; scaleY = z
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                },
                lines = 1,
            )
            Shout(s.minutesWord, l.ink, 58, Modifier.thrown(arrive(450, 800), 1f), lines = 1)
            Text(
                s.minutesTail, color = l.ink, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp).rise(arrive(700)),
            )
            Spacer(Modifier.height(28.dp))
            val hours = recap.minutes / 60
            if (hours >= 2) Text(s.hoursOf(hours), color = l.ink, fontSize = 18.sp, fontWeight = FontWeight.Medium, modifier = Modifier.rise(arrive(2300)))
            if (hours >= 24) {
                val days = "%.1f".format(recap.minutes / 1440.0).replace('.', if (s.turkish) ',' else '.')
                Text(
                    s.daysNonStop(days), color = l.ink, fontSize = 18.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(top = 4.dp).rise(arrive(2900)),
                )
            }
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun First(recap: Recap, env: RowEnv, l: Look) {
    val s = LocalStrings.current
    val pulse = LocalPulse.current
    val song = recap.first ?: return
    val grow = arrive(150, 1000)
    Canvas(Modifier.fillMaxSize()) {
        blob(Offset(size.width * 0.72f, size.height * 0.33f), size.width * 0.5f, l.second, pulse.seconds, pulse.low, 0.4f)
        contours(Offset(size.width * 0.2f, size.height * 0.95f), l.pop.copy(alpha = 0.6f), pulse.seconds, pulse.low, lines = 9)
    }
    Page {
        Column(Modifier.fillMaxSize()) {
            Spacer(Modifier.weight(0.35f))
            Kicker(s.firstSong(recap.span), l.ink, arrive(0))
            Cover(
                art(env, song.id, song.song.cover),
                Modifier.padding(top = 26.dp).align(Alignment.CenterHorizontally).fillMaxWidth(0.72f).aspectRatio(1f).graphicsLayer {
                    val z = (0.5f + 0.5f * grow) * (1f + 0.025f * pulse.low)
                    scaleX = z; scaleY = z; alpha = grow
                    rotationZ = -6f + (1 - grow) * -18f
                },
                RoundedCornerShape(10.dp), l.pop,
            )
            Shout(song.song.title, l.ink, fit(song.song.title, 54, 30), Modifier.padding(top = 30.dp).thrown(arrive(600, 800)), lines = 2)
            Text(
                song.song.artist, color = l.ink, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp).rise(arrive(850)),
            )
            recap.firstDay?.let { day ->
                Text(
                    s.dayOf(day.dayOfMonth, day.monthValue) + if (recap.span == Span.All) " ${day.year}" else "",
                    color = l.ground, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 14.dp).rise(arrive(1200)).clip(CircleShape).background(l.ink).padding(horizontal = 14.dp, vertical = 7.dp),
                )
            }
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun ArtistPage(recap: Recap, env: RowEnv, l: Look) {
    val s = LocalStrings.current
    val pulse = LocalPulse.current
    val artist = recap.topArtists.first()
    val grow = arrive(150, 1100)
    Page {
        Column(Modifier.fillMaxSize()) {
            Spacer(Modifier.weight(0.3f))
            Kicker(s.topArtist, l.pop, arrive(0))
            Box(Modifier.padding(top = 8.dp).fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val c = Offset(size.width / 2, size.height / 2)
                    bars(c, size.width * 0.27f * grow, size.width * 0.21f, l.pop, pulse.seconds, pulse.all * grow, pulse.low * grow)
                    drawCircle(l.second, size.width * 0.245f * grow, c, style = Stroke(3.dp.toPx()))
                }
                Cover(
                    art(env, artist.coverId, artist.cover),
                    Modifier.fillMaxWidth(0.44f).aspectRatio(1f).graphicsLayer {
                        val z = (0.4f + 0.6f * grow) * (1f + 0.03f * pulse.low)
                        scaleX = z; scaleY = z; alpha = grow
                    },
                    CircleShape, l.pop,
                )
            }
            Shout(artist.name, l.ink, fit(artist.name, 76, 32), Modifier.padding(top = 6.dp).thrown(arrive(650, 850)), lines = 2)
            Text(
                s.minutesTogether(artist.seconds / 60), color = l.pop, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 10.dp).rise(arrive(1150)),
            )
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun ArtistList(recap: Recap, l: Look) {
    val s = LocalStrings.current
    val pulse = LocalPulse.current
    val most = recap.topArtists.maxOf { it.seconds }.coerceAtLeast(1)
    Canvas(Modifier.fillMaxSize()) {
        contours(Offset(size.width * 0.95f, size.height * 0.08f), l.second.copy(alpha = 0.45f), pulse.seconds, pulse.low, lines = 10, reach = size.width * 1.1f)
    }
    Page(side = 22.dp) {
        Column(Modifier.fillMaxSize()) {
            Spacer(Modifier.weight(0.4f))
            Shout(s.topArtists, l.ink, 34, Modifier.padding(bottom = 22.dp).rise(arrive(0)))
            recap.topArtists.forEachIndexed { i, artist ->
                val t = arrive(300 + 220 * i, 800)
                Row(Modifier.padding(vertical = 8.dp).thrown(t, if (i % 2 == 0) -1f else 1f), verticalAlignment = Alignment.CenterVertically) {
                    Shout("${i + 1}", if (i == 0) l.second else l.pop, 50, Modifier.width(46.dp), lines = 1)
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                artist.name, color = l.ink, fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                            )
                            Text("${artist.seconds / 60} ${s.minutesShort}", color = l.soft, fontSize = 14.sp, modifier = Modifier.padding(start = 10.dp))
                        }
                        // How this artist compares with the first, drawn out as the row arrives.
                        Box(Modifier.padding(top = 7.dp).fillMaxWidth().height(8.dp)) {
                            Box(
                                Modifier.fillMaxWidth((artist.seconds.toFloat() / most).coerceIn(0.04f, 1f) * t).fillMaxHeight()
                                    .background(if (i == 0) l.second else l.pop)
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun SongPage(recap: Recap, env: RowEnv, l: Look) {
    val s = LocalStrings.current
    val pulse = LocalPulse.current
    val top = recap.topSongs.first()
    val grow = arrive(150, 1100)
    // The name of the song running across the page behind everything, line after line.
    Column(Modifier.fillMaxSize().graphicsLayer { rotationZ = -8f; scaleX = 1.25f; scaleY = 1.25f; alpha = 0.9f }, verticalArrangement = Arrangement.Center) {
        for (i in 0 until 6) Band(top.song.title, if (i % 3 == 1) l.pop else l.ink.copy(alpha = 0.55f), 64, if (i % 2 == 0) 1f else -0.8f, filled = i % 3 == 1)
    }
    Page {
        Column(Modifier.fillMaxSize()) {
            Spacer(Modifier.weight(0.35f))
            Text(
                s.upper(s.topSong), color = l.pop, fontSize = 14.sp, letterSpacing = 0.16.em, fontWeight = FontWeight.Bold,
                modifier = Modifier.rise(arrive(0)).clip(CircleShape).background(l.ink).padding(horizontal = 14.dp, vertical = 7.dp),
            )
            Cover(
                art(env, top.id, top.song.cover),
                Modifier.padding(top = 22.dp).align(Alignment.CenterHorizontally).fillMaxWidth(0.74f).aspectRatio(1f).graphicsLayer {
                    val z = (0.4f + 0.6f * grow) * (1f + 0.035f * pulse.low)
                    scaleX = z; scaleY = z; alpha = grow
                    rotationZ = 4f + (1 - grow) * 22f
                    shadowElevation = 28.dp.toPx()
                },
                RoundedCornerShape(10.dp), l.second,
            )
            Column(Modifier.padding(top = 24.dp).thrown(arrive(650, 850)).background(l.ink).padding(horizontal = 14.dp, vertical = 10.dp)) {
                Shout(top.song.title, l.ground, fit(top.song.title, if (top.song.title.length > 18) 32 else 44, 24, 40.dp), lines = 3)
                Text(top.song.artist, color = l.pop, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(
                if (top.plays > 0) s.playedTimes(top.plays) else "${top.seconds / 60} ${s.minutesWord}",
                color = l.ink, fontSize = 20.sp, fontWeight = FontWeight.Black,
                modifier = Modifier.padding(top = 12.dp).rise(arrive(1250)).background(l.pop).padding(horizontal = 12.dp, vertical = 6.dp),
            )
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun Journey(recap: Recap, env: RowEnv, l: Look) {
    val s = LocalStrings.current
    val pulse = LocalPulse.current
    val top = recap.topSongs.first()
    val grow = arrive(350, 1800)
    val most = recap.journey.max().coerceAtLeast(1)
    val peak = recap.journeyPeak
    val byDay = recap.span == Span.Month
    Canvas(Modifier.fillMaxSize()) {
        globe(Offset(size.width * 0.9f, size.height * 0.9f), size.width * 0.34f, l.pop.copy(alpha = 0.4f), pulse.seconds, pulse.low)
    }
    Page(side = 22.dp) {
        Column(Modifier.fillMaxSize()) {
            Spacer(Modifier.weight(0.4f))
            Kicker(s.journey, l.pop, arrive(0))
            Row(Modifier.padding(top = 16.dp).rise(arrive(150)), verticalAlignment = Alignment.CenterVertically) {
                Cover(art(env, top.id, top.song.cover), Modifier.size(64.dp), RoundedCornerShape(8.dp), l.pop)
                Column(Modifier.padding(start = 14.dp)) {
                    Text(top.song.title, color = l.ink, fontSize = 20.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(top.song.artist, color = l.soft, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            // One column per month (or day): how much of the song each one held. The fullest stands out and nods to the beat.
            Canvas(Modifier.padding(top = 30.dp).fillMaxWidth().height(230.dp)) {
                val n = recap.journey.size.coerceAtLeast(1)
                val slot = size.width / n
                val bar = (slot * 0.62f).coerceAtMost(26.dp.toPx())
                val floor = size.height - 2.dp.toPx()
                drawLine(l.ink.copy(alpha = 0.3f), Offset(0f, floor), Offset(size.width, floor), 2.dp.toPx())
                for (i in 0 until n) {
                    val share = recap.journey[i].toFloat() / most
                    val local = ((grow * 1.5f) - i / n.toFloat() * 0.5f).coerceIn(0f, 1f)
                    val lift = if (i == peak) 1f + 0.04f * pulse.low else 1f
                    val h = (4.dp.toPx() + (size.height - 30.dp.toPx()) * share * local * lift).coerceAtMost(size.height)
                    val x = slot * i + (slot - bar) / 2
                    drawRect(if (i == peak) l.second else l.pop, Offset(x, floor - h), Size(bar, h))
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp).rise(arrive(700))) {
                val labels = recap.journeyLabels
                val every = if (labels.size > 16) 5 else 1
                labels.forEachIndexed { i, label ->
                    Text(
                        if (byDay) (if (label == 1 || label % every == 0) "$label" else "") else s.monthName(label).take(1),
                        color = if (i == peak) l.second else l.soft, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center, maxLines = 1, softWrap = false, modifier = Modifier.weight(1f),
                    )
                }
            }
            if (peak >= 0) {
                val label = recap.journeyLabels[peak]
                val note = if (byDay) s.journeyPeakDay(label, recap.month) else s.journeyPeakMonth(label)
                Shout(note, l.ink, 34, Modifier.padding(top = 24.dp).thrown(arrive(1900, 800)))
            }
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun SongList(recap: Recap, env: RowEnv, l: Look) {
    val s = LocalStrings.current
    val pulse = LocalPulse.current
    Canvas(Modifier.fillMaxSize()) {
        blob(Offset(size.width * 0.95f, size.height * 0.1f), size.width * 0.36f, l.second, pulse.seconds, pulse.low, 2.1f)
        blob(Offset(size.width * 0.02f, size.height * 0.97f), size.width * 0.3f, l.pop, pulse.seconds, pulse.low, 0.2f)
    }
    Page(side = 20.dp) {
        Column(Modifier.fillMaxSize()) {
            Spacer(Modifier.weight(0.4f))
            Shout(s.topSongs, l.ink, 34, Modifier.padding(bottom = 16.dp).rise(arrive(0)))
            recap.topSongs.forEachIndexed { i, song ->
                val t = arrive(280 + 200 * i, 800)
                Row(Modifier.fillMaxWidth().padding(vertical = 7.dp).thrown(t, if (i % 2 == 0) -1f else 1f), verticalAlignment = Alignment.CenterVertically) {
                    Shout("${i + 1}", l.pop, 44, Modifier.width(40.dp), lines = 1)
                    Cover(art(env, song.id, song.song.cover), Modifier.size(58.dp), RoundedCornerShape(6.dp), l.pop)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(song.song.title, color = l.ink, fontSize = 18.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(song.song.artist, color = l.soft, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(
                        if (song.plays > 0) "${song.plays}×" else "${song.seconds / 60} ${s.minutesShort}",
                        color = l.ground, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(CircleShape).background(l.ink).padding(horizontal = 9.dp, vertical = 4.dp),
                    )
                }
            }
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun Hours(recap: Recap, l: Look) {
    val s = LocalStrings.current
    val pulse = LocalPulse.current
    val grow = arrive(250, 1700)
    val most = recap.hours.max().coerceAtLeast(1)
    val part = recap.dayPart
    Page {
        Column(Modifier.fillMaxSize()) {
            Spacer(Modifier.weight(0.3f))
            Kicker(s.whenYouListen, l.pop, arrive(0))
            // A day as a clock face: midnight at the top, one ray per hour, as long as that hour was full of music.
            Box(Modifier.padding(top = 10.dp).fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val c = Offset(size.width / 2, size.height / 2)
                    val inner = size.width * 0.24f
                    val reach = size.width * 0.23f
                    contours(c, l.second.copy(alpha = 0.35f), pulse.seconds, pulse.low, lines = 7, reach = size.width * 0.75f)
                    drawCircle(l.ground, inner, c)
                    for (h in 0 until 24) {
                        val share = recap.hours[h].toFloat() / most
                        // Each ray starts a little after the one before it, so the day sweeps round.
                        val local = ((grow * 1.6f) - h / 24f * 0.6f).coerceIn(0f, 1f)
                        val angle = (h / 24f) * 2f * PI.toFloat() - PI.toFloat() / 2
                        val dir = Offset(cos(angle), sin(angle))
                        val length = 5.dp.toPx() + reach * share * local * (1f + 0.08f * pulse.low * share)
                        drawLine(
                            if (h == recap.peakHour) l.second else l.pop, c + dir * inner, c + dir * (inner + length),
                            strokeWidth = 9.dp.toPx(), cap = StrokeCap.Butt,
                        )
                    }
                }
                Shout("%02d:00".format(recap.peakHour), l.ink, 34, Modifier.rise(arrive(1100)), lines = 1)
            }
            Shout(s.dayPart(part), l.ink, fit(s.dayPart(part), 70, 34), Modifier.padding(top = 4.dp).thrown(arrive(1400, 850)), lines = 2)
            Text(
                s.dayPartNote(part), color = l.pop, fontSize = 18.sp, fontWeight = FontWeight.Bold, lineHeight = 24.sp,
                modifier = Modifier.padding(top = 8.dp).rise(arrive(1800)),
            )
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun Figure(value: Int, label: String, color: Color, ink: Color, wait: Int, modifier: Modifier) {
    val t = arrive(wait, 1300)
    Column(modifier.thrown(t, if (wait % 500 == 0) 1f else -1f)) {
        Shout("${(value * t).roundToInt()}", color, if (value >= 1000) 62 else 84, lines = 1)
        Text(label, color = ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Numbers(recap: Recap?, l: Look, songs: Int, artists: Int) {
    val s = LocalStrings.current
    val pulse = LocalPulse.current
    Canvas(Modifier.fillMaxSize()) {
        contours(Offset(size.width * 0.5f, size.height * 1.02f), l.pop.copy(alpha = 0.5f), pulse.seconds, pulse.low, lines = 11)
        blob(Offset(size.width * 0.98f, size.height * 0.12f), size.width * 0.3f, l.second, pulse.seconds, pulse.low, 3.3f)
    }
    Page {
        Column(Modifier.fillMaxSize()) {
            Spacer(Modifier.weight(0.4f))
            Kicker(if (recap == null) s.allTime else s.inNumbers, l.ink, arrive(0), Modifier.padding(bottom = 14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Figure(songs, s.differentSongs, l.pop, l.ink, 250, Modifier.weight(1f))
                Figure(artists, s.differentArtists, l.second, l.ink, 500, Modifier.weight(1f))
            }
            if (recap != null) Row(Modifier.padding(top = 22.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Figure(recap.activeDays, s.daysWithMusic, l.second, l.ink, 750, Modifier.weight(1f))
                Figure(recap.longestStreak, s.longestStreak, l.pop, l.ink, 1000, Modifier.weight(1f))
            }
            recap?.bestDay?.let { day ->
                Text(
                    s.bestDay(day.dayOfMonth, day.monthValue, recap.bestDaySeconds / 60), color = l.ground, fontSize = 16.sp, lineHeight = 22.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 28.dp).rise(arrive(1700)).background(l.ink).padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun End(recap: Recap, env: RowEnv, l: Look) {
    val model = env.model
    val s = LocalStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val layer = rememberGraphicsLayer()
    val pulse = LocalPulse.current
    val title = s.recapTitle(recap.span, recap.year, recap.month)
    val (big, small) = s.recapParts(recap.span, recap.year, recap.month)
    val tracks = remember(recap) {
        val known = model.library.data.tracks
        recap.topSongs.mapNotNull { top ->
            known[top.id] ?: top.takeIf { !it.id.startsWith("local:") }?.let { Track(it.id, it.song.title, it.song.artist, cover = it.song.cover) }
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        contours(Offset(size.width * 0.5f, size.height * 0.4f), l.second.copy(alpha = 0.4f), pulse.seconds, pulse.low)
    }
    Page(side = 20.dp) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(0.3f))
            // The card that is shared: everything on one picture.
            val t = arrive(100, 1000)
            Column(
                Modifier.fillMaxWidth().graphicsLayer { alpha = t; val z = 0.9f + 0.1f * t; scaleX = z; scaleY = z; rotationZ = (1 - t) * -4f }
                    .drawWithContent {
                        layer.record { this@drawWithContent.drawContent() }
                        drawLayer(layer)
                    }
                    .clip(RoundedCornerShape(14.dp)).background(Violet),
            ) {
                Box(Modifier.fillMaxWidth().height(150.dp).background(Lime).clipToBounds()) {
                    Canvas(Modifier.fillMaxSize()) {
                        globe(Offset(size.width - 62.dp.toPx(), 70.dp.toPx()), 78.dp.toPx(), Violet, 2.4f, 0f)
                    }
                    Column(Modifier.padding(start = 20.dp, top = 18.dp)) {
                        Text("VOID MUSIC", color = Violet, fontSize = 12.sp, letterSpacing = 0.22.em, fontWeight = FontWeight.Bold)
                        Shout(big, Night, if (big.length > 6) 34 else 60, Modifier.padding(top = 4.dp), lines = 1)
                        Shout(small, Violet, 24, lines = 1)
                    }
                }
                Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 18.dp)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Shout(s.grouped(recap.minutes), Lime, 40, lines = 1)
                        Text(s.minutesWord, color = Paper, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp, bottom = 5.dp))
                    }
                    recap.topArtists.firstOrNull()?.let { artist ->
                        Text(s.upper(s.topArtistShort), color = Rose, fontSize = 11.sp, letterSpacing = 0.14.em, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
                        Text(artist.name, color = Paper, fontSize = 22.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(
                        s.upper(s.topSongs), color = Rose, fontSize = 11.sp, letterSpacing = 0.14.em, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 12.dp, bottom = 2.dp),
                    )
                    recap.topSongs.take(5).forEachIndexed { i, song ->
                        Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${i + 1}", color = Lime, fontSize = 17.sp, fontWeight = FontWeight.Black, modifier = Modifier.width(22.dp))
                            Column(Modifier.weight(1f)) {
                                Text(song.song.title, color = Paper, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(song.song.artist, color = Paper.copy(alpha = 0.7f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            Row(Modifier.padding(top = 18.dp).rise(arrive(900)), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Action(Icons.Rounded.PlayArrow, s.playTop, l, filled = true) {
                    model.play(tracks)
                    model.showRecap = false
                }
                Action(Icons.Rounded.PlaylistAdd, s.saveTop, l) { model.saveTop(s.topOf(title), tracks) }
                Action(Icons.Rounded.Share, s.shareRecap, l) {
                    scope.launch {
                        val shared = runCatching {
                            val picture = layer.toImageBitmap().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
                            val file = withContext(Dispatchers.IO) {
                                File(context.cacheDir, "share").apply { mkdirs() }.resolve("void-ozet.png").also { f ->
                                    f.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
                                }
                            }
                            val uri = FileProvider.getUriForFile(context, context.packageName + ".share", file)
                            context.startActivity(
                                Intent.createChooser(
                                    Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
                                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                                    null,
                                )
                            )
                        }
                        if (shared.isFailure) model.say(s.shareFailed)
                    }
                }
            }
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun Action(icon: ImageVector, label: String, l: Look, filled: Boolean = false, onClick: () -> Unit) {
    Column(
        Modifier.width(104.dp).clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(54.dp).clip(CircleShape).background(if (filled) l.pop else l.ink.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = if (filled) Night else l.ink) }
        Text(
            label, color = l.ink, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 7.dp),
        )
    }
}
