package app.nocturne.ui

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
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nocturne.data.Recap
import app.nocturne.data.Span
import app.nocturne.data.TopSong
import app.nocturne.data.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class Slide { Intro, Minutes, Artist, Artists, Song, Songs, Hours, Numbers, End }

/** One colour per page; the light behind the story drifts from one to the next. */
private val Hues = listOf(
    Color(0xFF7B5CFF), Color(0xFFFF8A3D), Color(0xFFE0457B), Color(0xFF1FB8A6), Color(0xFF3D8BFF),
    Color(0xFFB36BFF), Color(0xFFFFC23D), Color(0xFF38C172), Color(0xFF7B5CFF),
)
private val Ink = Color(0xFFF7F7FA)
private val Dim = Color(0xFFB9B9C6)
private const val SLIDE_MS = 6500

/** 0 to 1 as an element arrives, [wait] milliseconds after its page opened. Still pictures get the end state. */
@Composable
private fun arrive(wait: Int = 0, time: Int = 750): Float {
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
    translationY = (1 - t) * 36.dp.toPx()
}

/** Seconds since the page opened, for things that keep moving. */
@Composable
private fun clock(): Float {
    var seconds by remember { mutableFloatStateOf(if (Ambient.motion) 0f else 2.4f) }
    LaunchedEffect(Unit) {
        if (!Ambient.motion) return@LaunchedEffect
        val start = withFrameNanos { it }
        while (true) seconds = (withFrameNanos { it } - start) / 1e9f
    }
    return seconds
}

/**
 * The listening summary: a short story told page by page, each with its own movement. Tap the
 * right side to go on, the left to go back, hold to pause.
 */
@Composable
fun RecapScreen(env: RowEnv) {
    val model = env.model
    val s = LocalStrings.current
    val stats by model.app.stats.state.collectAsStateWithLifecycle()
    val span = model.recapSpan
    val recap = remember(stats, span) { Recap.of(stats, span) }
    val slides = remember(recap) {
        if (recap == null) listOf(Slide.Intro) else buildList {
            add(Slide.Intro)
            add(Slide.Minutes)
            if (recap.topArtists.isNotEmpty()) add(Slide.Artist)
            if (recap.topArtists.size >= 3) add(Slide.Artists)
            if (recap.topSongs.isNotEmpty()) add(Slide.Song)
            if (recap.topSongs.size >= 3) add(Slide.Songs)
            add(Slide.Hours)
            add(Slide.Numbers)
            add(Slide.End)
        }
    }
    var page by remember(span) { mutableIntStateOf(0) }
    var held by remember { mutableStateOf(false) }
    val shown = page.coerceIn(0, slides.lastIndex)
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
    val hue by animateColorAsState(Hues[slides[shown].ordinal % Hues.size], tween(1100), label = "hue")

    Box(
        Modifier.fillMaxSize().background(Color(0xFF050506)).pointerInput(slides.size, shown) {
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
        Field(hue)
        AnimatedContent(
            shown, transitionSpec = { fadeIn(tween(420)) togetherWith fadeOut(tween(260)) }, label = "slide",
            modifier = Modifier.fillMaxSize(),
        ) { index ->
            val slide = slides[index.coerceIn(0, slides.lastIndex)]
            Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(top = 44.dp)) {
                key(span, slide) {
                    if (recap == null) Intro(null, model, hue) else when (slide) {
                        Slide.Intro -> Intro(recap, model, hue)
                        Slide.Minutes -> Minutes(recap, hue)
                        Slide.Artist -> ArtistPage(recap, env, hue)
                        Slide.Artists -> ArtistList(recap, hue)
                        Slide.Song -> SongPage(recap, env, hue)
                        Slide.Songs -> SongList(recap, env, hue)
                        Slide.Hours -> Hours(recap, hue)
                        Slide.Numbers -> Numbers(recap, hue)
                        Slide.End -> End(recap, env, hue)
                    }
                }
            }
        }
        // Where in the story this is, and the way out.
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(start = 14.dp, end = 4.dp, top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                slides.forEachIndexed { i, _ ->
                    val filled = when {
                        i < shown -> 1f
                        i == shown -> if (Ambient.motion && slides.size > 1) progress.value else 1f
                        else -> 0f
                    }
                    Box(Modifier.weight(1f).height(3.dp).clip(CircleShape).background(Ink.copy(alpha = 0.22f))) {
                        Box(Modifier.fillMaxWidth(filled).height(3.dp).background(Ink))
                    }
                }
            }
            IconButton(onClick = { model.showRecap = false }) { Icon(Icons.Rounded.Close, s.close, tint = Ink) }
        }
    }
}

/** The dark field with lights in the page's colour wandering over it. */
@Composable
private fun Field(hue: Color) {
    val t = clock()
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        fun light(x: Float, y: Float, radius: Float, strength: Float, color: Color) {
            val c = Offset(x, y)
            drawCircle(Brush.radialGradient(0f to color.copy(alpha = strength), 1f to Color.Transparent, center = c, radius = radius), radius, c)
        }
        light(w * (0.78f + 0.16f * cos(t * 0.31f)), h * (0.16f + 0.08f * sin(t * 0.27f)), w * 0.95f, 0.50f, hue)
        light(w * (0.12f + 0.14f * sin(t * 0.23f)), h * (0.82f + 0.07f * cos(t * 0.19f)), w * 0.9f, 0.34f, hue)
        light(w * (0.5f + 0.3f * sin(t * 0.17f + 2f)), h * (0.5f + 0.2f * cos(t * 0.21f + 1f)), w * 0.6f, 0.12f, Color.White)
    }
}

@Composable
private fun Kicker(text: String, t: Float, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(), color = Dim, fontSize = 13.sp, letterSpacing = 2.2.sp, fontWeight = FontWeight.Medium,
        modifier = modifier.rise(t),
    )
}

@Composable
private fun Intro(recap: Recap?, model: AppModel, hue: Color) {
    val s = LocalStrings.current
    val grow = arrive(0, 1400)
    val t = clock()
    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.weight(0.7f))
        // The mark of the app, coming out from behind itself.
        Canvas(Modifier.size(210.dp).graphicsLayer { scaleX = 0.55f + 0.45f * grow; scaleY = 0.55f + 0.45f * grow; alpha = grow }) {
            val c = Offset(size.width / 2, size.height / 2)
            val r = size.minDimension * 0.28f
            val breath = 0.9f + 0.1f * sin(t * 1.6f)
            eclipse(c, r, hue, Color(0xFF050506), strength = breath)
            repeat(3) { i ->
                val ring = r * (1.5f + 0.42f * i + 0.1f * sin(t * 0.9f + i))
                drawCircle(Ink.copy(alpha = 0.10f - 0.025f * i), ring, c, style = Stroke(1.5.dp.toPx()))
            }
        }
        Text(
            if (recap == null) s.recap else s.recapTitle(recap.span, recap.year, recap.month),
            color = Ink, fontSize = 38.sp, lineHeight = 42.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 18.dp).rise(arrive(350)),
        )
        Text(
            if (recap != null) s.recapIntro else if (model.app.stats.data.days.isEmpty()) s.recapEmpty else s.recapEmptySpan,
            color = Dim, fontSize = 17.sp, lineHeight = 24.sp, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 12.dp).rise(arrive(650)),
        )
        Row(Modifier.padding(top = 26.dp).rise(arrive(900)), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((span, label) in listOf(Span.Month to s.thisMonth, Span.Year to s.thisYear, Span.All to s.allTime)) {
                val on = model.recapSpan == span
                Text(
                    label, color = if (on) Color(0xFF050506) else Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.clip(CircleShape).background(if (on) Ink else Ink.copy(alpha = 0.12f))
                        .clickable(role = Role.Tab) { model.recapSpan = span }.padding(horizontal = 16.dp, vertical = 9.dp),
                )
            }
        }
        Spacer(Modifier.weight(1f))
        if (recap != null) {
            Text(s.tapToContinue, color = Dim, fontSize = 13.sp, modifier = Modifier.padding(bottom = 26.dp).rise(arrive(1500)))
        }
    }
}

@Composable
private fun Minutes(recap: Recap, hue: Color) {
    val s = LocalStrings.current
    val count = arrive(350, 1900)
    val t = clock()
    Box(Modifier.fillMaxSize()) {
        // Rings going out from the number, like sound.
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2, size.height * 0.42f)
            repeat(5) { i ->
                val phase = ((t * 0.22f + i / 5f) % 1f)
                drawCircle(hue.copy(alpha = (1 - phase) * 0.35f), size.width * (0.18f + 0.75f * phase), c, style = Stroke(2.dp.toPx()))
            }
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(0.8f))
            Kicker(s.youListened, arrive(0))
            Text(
                s.grouped((recap.minutes * count).roundToInt()),
                color = Ink, fontSize = if (recap.minutes >= 100_000) 76.sp else 96.sp, fontWeight = FontWeight.Bold, letterSpacing = (-2).sp,
                modifier = Modifier.padding(top = 6.dp).graphicsLayer { val z = 0.86f + 0.14f * count; scaleX = z; scaleY = z },
            )
            Text(s.minutesWord, color = hue, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.rise(arrive(500)))
            Text(s.minutesTail, color = Ink, fontSize = 20.sp, modifier = Modifier.padding(top = 4.dp).rise(arrive(700)))
            Spacer(Modifier.height(34.dp))
            val hours = recap.minutes / 60
            if (hours >= 2) Text(s.hoursOf(hours), color = Dim, fontSize = 17.sp, modifier = Modifier.rise(arrive(2300)))
            if (hours >= 24) {
                val days = "%.1f".format(recap.minutes / 1440.0).replace('.', if (s.turkish) ',' else '.')
                Text(s.daysNonStop(days), color = Dim, fontSize = 17.sp, modifier = Modifier.padding(top = 4.dp).rise(arrive(2900)))
            }
            Spacer(Modifier.weight(1f))
        }
    }
}

private fun art(env: RowEnv, id: String?, cover: String?): Any? {
    if (id != null && id in env.downloaded) env.model.downloads.coverFor(id)?.let { return it }
    return cover ?: id?.takeIf { !it.startsWith("local:") && it.length == 11 }?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
}

@Composable
private fun ArtistPage(recap: Recap, env: RowEnv, hue: Color) {
    val s = LocalStrings.current
    val artist = recap.topArtists.first()
    val grow = arrive(150, 1100)
    val t = clock()
    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.weight(0.6f))
        Kicker(s.topArtist, arrive(0))
        Box(Modifier.padding(top = 26.dp).size(250.dp), contentAlignment = Alignment.Center) {
            // Arcs circling the picture, each at its own pace.
            Canvas(Modifier.fillMaxSize()) {
                repeat(3) { i ->
                    val inset = (8 + 13 * i).dp.toPx()
                    drawArc(
                        hue.copy(alpha = 0.9f - 0.25f * i), startAngle = t * (40f + 22f * i) * (if (i % 2 == 0) 1 else -1) + 120f * i,
                        sweepAngle = (220f - 50f * i) * grow, useCenter = false,
                        topLeft = Offset(inset, inset), size = Size(size.width - 2 * inset, size.height - 2 * inset),
                        style = Stroke(3.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
            }
            Cover(
                art(env, artist.coverId, artist.cover),
                Modifier.size(162.dp).graphicsLayer { scaleX = 0.5f + 0.5f * grow; scaleY = 0.5f + 0.5f * grow; alpha = grow }, CircleShape, hue,
            )
        }
        Text(
            artist.name, color = Ink, fontSize = if (artist.name.length > 18) 34.sp else 46.sp, lineHeight = 50.sp,
            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 22.dp).rise(arrive(700)),
        )
        Text(
            s.minutesTogether(artist.seconds / 60), color = hue, fontSize = 19.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(top = 8.dp).rise(arrive(1200)),
        )
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun ArtistList(recap: Recap, hue: Color) {
    val s = LocalStrings.current
    val most = recap.topArtists.maxOf { it.seconds }.coerceAtLeast(1)
    Column(Modifier.fillMaxSize().padding(horizontal = 26.dp)) {
        Spacer(Modifier.weight(0.5f))
        Text(
            s.topArtists, color = Ink, fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(bottom = 26.dp).rise(arrive(0)),
        )
        recap.topArtists.forEachIndexed { i, artist ->
            val t = arrive(350 + 260 * i, 900)
            Column(Modifier.padding(vertical = 9.dp).graphicsLayer { alpha = t; translationX = (1 - t) * 60.dp.toPx() }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", color = hue, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(30.dp))
                    Text(
                        artist.name, color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    Text("${artist.seconds / 60} ${s.minutesShort}", color = Dim, fontSize = 15.sp, modifier = Modifier.padding(start = 10.dp))
                }
                // How this artist compares with the first, drawn out as the row arrives.
                Box(
                    Modifier.padding(start = 30.dp, top = 7.dp).fillMaxWidth().height(5.dp).clip(CircleShape).background(Ink.copy(alpha = 0.10f))
                ) {
                    Box(
                        Modifier.fillMaxWidth((artist.seconds.toFloat() / most).coerceIn(0.03f, 1f) * t).height(5.dp)
                            .clip(CircleShape).background(hue)
                    )
                }
            }
        }
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun SongPage(recap: Recap, env: RowEnv, hue: Color) {
    val s = LocalStrings.current
    val top = recap.topSongs.first()
    val grow = arrive(150, 1200)
    val t = clock()
    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.weight(0.6f))
        Kicker(s.topSong, arrive(0))
        Box(Modifier.padding(top = 30.dp).size(244.dp), contentAlignment = Alignment.Center) {
            // A glow that beats behind the cover.
            Canvas(Modifier.fillMaxSize()) {
                val pulse = 0.5f + 0.5f * sin(t * 2.6f)
                val c = Offset(size.width / 2, size.height / 2)
                drawCircle(
                    Brush.radialGradient(0f to hue.copy(alpha = 0.55f + 0.25f * pulse), 1f to Color.Transparent, center = c, radius = size.width * (0.56f + 0.05f * pulse)),
                    size.width * 0.62f, c,
                )
            }
            Cover(
                art(env, top.id, top.song.cover),
                Modifier.size(196.dp).graphicsLayer {
                    val z = 0.4f + 0.6f * grow
                    scaleX = z; scaleY = z; alpha = grow
                    rotationZ = (1 - grow) * -24f
                },
                RoundedCornerShape(22.dp), hue,
            )
        }
        Text(
            top.song.title, color = Ink, fontSize = if (top.song.title.length > 22) 28.sp else 36.sp, lineHeight = 40.sp,
            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 24.dp).rise(arrive(700)),
        )
        Text(
            top.song.artist, color = Dim, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp).rise(arrive(900)),
        )
        Text(
            if (top.plays > 0) s.playedTimes(top.plays) else "${top.seconds / 60} ${s.minutesWord}",
            color = hue, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp).rise(arrive(1300)),
        )
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun SongRow(index: Int, song: TopSong, env: RowEnv, hue: Color, t: Float, note: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp).graphicsLayer { alpha = t; translationX = (1 - t) * 70.dp.toPx() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("${index + 1}", color = hue, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(30.dp))
        Cover(art(env, song.id, song.song.cover), Modifier.size(54.dp), RoundedCornerShape(10.dp), hue)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(song.song.title, color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song.song.artist, color = Dim, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(note, color = Dim, fontSize = 14.sp)
    }
}

@Composable
private fun SongList(recap: Recap, env: RowEnv, hue: Color) {
    val s = LocalStrings.current
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        Spacer(Modifier.weight(0.5f))
        Text(
            s.topSongs, color = Ink, fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(bottom = 20.dp).rise(arrive(0)),
        )
        recap.topSongs.forEachIndexed { i, song ->
            SongRow(i, song, env, hue, arrive(300 + 240 * i, 850), if (song.plays > 0) "${song.plays}×" else "${song.seconds / 60} ${s.minutesShort}")
        }
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun Hours(recap: Recap, hue: Color) {
    val s = LocalStrings.current
    val grow = arrive(250, 1700)
    val most = recap.hours.max().coerceAtLeast(1)
    val part = recap.dayPart
    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.weight(0.5f))
        Kicker(s.whenYouListen, arrive(0))
        // A day as a clock face: midnight at the top, one ray per hour, as long as that hour was full of music.
        Box(Modifier.padding(top = 20.dp).fillMaxWidth(0.86f).aspectRatio(1f), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val c = Offset(size.width / 2, size.height / 2)
                val inner = size.width * 0.27f
                val reach = size.width * 0.21f
                drawCircle(Ink.copy(alpha = 0.08f), inner - 6.dp.toPx(), c, style = Stroke(1.dp.toPx()))
                for (h in 0 until 24) {
                    val share = recap.hours[h].toFloat() / most
                    // Each ray starts a little after the one before it, so the day sweeps round.
                    val local = ((grow * 1.6f) - h / 24f * 0.6f).coerceIn(0f, 1f)
                    val angle = (h / 24f) * 2f * PI.toFloat() - PI.toFloat() / 2
                    val dir = Offset(cos(angle), sin(angle))
                    val length = 4.dp.toPx() + reach * share * local
                    drawLine(
                        if (share > 0.66f) hue else hue.copy(alpha = 0.35f + 0.5f * share),
                        c + dir * inner, c + dir * (inner + length), strokeWidth = 7.dp.toPx(), cap = StrokeCap.Round,
                    )
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.rise(arrive(1100))) {
                Text("%02d:00".format(recap.peakHour), color = Ink, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            }
        }
        Text(
            s.dayPart(part), color = Ink, fontSize = 40.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 18.dp).rise(arrive(1500)),
        )
        Text(
            s.dayPartNote(part), color = Dim, fontSize = 17.sp, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp).rise(arrive(1900)),
        )
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun Figure(value: Int, label: String, hue: Color, wait: Int, modifier: Modifier) {
    val t = arrive(wait, 1300)
    Column(
        modifier.clip(RoundedCornerShape(22.dp)).background(Ink.copy(alpha = 0.07f)).border(1.dp, Ink.copy(alpha = 0.08f), RoundedCornerShape(22.dp))
            .graphicsLayer { alpha = t; val z = 0.9f + 0.1f * t; scaleX = z; scaleY = z }.padding(horizontal = 18.dp, vertical = 20.dp),
    ) {
        Text("${(value * t).roundToInt()}", color = hue, fontSize = 44.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp)
        Text(label, color = Ink, fontSize = 16.sp, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun Numbers(recap: Recap, hue: Color) {
    val s = LocalStrings.current
    Column(Modifier.fillMaxSize().padding(horizontal = 22.dp)) {
        Spacer(Modifier.weight(0.5f))
        Text(s.inNumbers, color = Ink, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp, bottom = 20.dp).rise(arrive(0)))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Figure(recap.songCount, s.differentSongs, hue, 250, Modifier.weight(1f))
            Figure(recap.artistCount, s.differentArtists, hue, 500, Modifier.weight(1f))
        }
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Figure(recap.activeDays, s.daysWithMusic, hue, 750, Modifier.weight(1f))
            Figure(recap.longestStreak, s.longestStreak, hue, 1000, Modifier.weight(1f))
        }
        recap.bestDay?.let { day ->
            Text(
                s.bestDay(day.dayOfMonth, day.monthValue, recap.bestDaySeconds / 60), color = Dim, fontSize = 16.sp, lineHeight = 22.sp,
                modifier = Modifier.padding(start = 4.dp, top = 22.dp).rise(arrive(1700)),
            )
        }
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun End(recap: Recap, env: RowEnv, hue: Color) {
    val model = env.model
    val s = LocalStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val layer = rememberGraphicsLayer()
    val title = s.recapTitle(recap.span, recap.year, recap.month)
    val tracks = remember(recap) {
        val known = model.library.data.tracks
        recap.topSongs.mapNotNull { top ->
            known[top.id] ?: top.takeIf { !it.id.startsWith("local:") }?.let { Track(it.id, it.song.title, it.song.artist, cover = it.song.cover) }
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.weight(0.4f))
        // The card that is shared: everything on one picture.
        val t = arrive(100, 1000)
        Column(
            Modifier.fillMaxWidth().graphicsLayer { alpha = t; val z = 0.92f + 0.08f * t; scaleX = z; scaleY = z }
                .drawWithContent {
                    layer.record { this@drawWithContent.drawContent() }
                    drawLayer(layer)
                }
                .clip(RoundedCornerShape(28.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF0E0E12), Color(0xFF16161C))))
                .border(1.dp, Ink.copy(alpha = 0.10f), RoundedCornerShape(28.dp)),
        ) {
            Box(Modifier.fillMaxWidth().height(126.dp)) {
                Canvas(Modifier.fillMaxSize()) {
                    drawRect(Brush.linearGradient(listOf(hue.copy(alpha = 0.55f), Color.Transparent), start = Offset(size.width, 0f), end = Offset(0f, size.height * 1.3f)))
                    eclipse(Offset(size.width - 70.dp.toPx(), 62.dp.toPx()), 30.dp.toPx(), hue, Color(0xFF0E0E12))
                }
                Column(Modifier.padding(start = 22.dp, top = 22.dp)) {
                    Text("VOID", color = Dim, fontSize = 12.sp, letterSpacing = 5.sp, fontWeight = FontWeight.Medium)
                    Text(title, color = Ink, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
                    Text(
                        s.grouped(recap.minutes) + " " + s.minutesWord, color = hue, fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            Column(Modifier.padding(start = 22.dp, end = 22.dp, bottom = 20.dp)) {
                recap.topArtists.firstOrNull()?.let { artist ->
                    Text(s.topArtistShort.uppercase(), color = Dim, fontSize = 11.sp, letterSpacing = 1.6.sp)
                    Text(artist.name, color = Ink, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(s.topSongs.uppercase(), color = Dim, fontSize = 11.sp, letterSpacing = 1.6.sp, modifier = Modifier.padding(top = 14.dp, bottom = 2.dp))
                recap.topSongs.take(5).forEachIndexed { i, song ->
                    Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${i + 1}", color = hue, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(22.dp))
                        Column(Modifier.weight(1f)) {
                            Text(song.song.title, color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(song.song.artist, color = Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        Row(Modifier.padding(top = 20.dp).rise(arrive(900)), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Action(Icons.Rounded.PlayArrow, s.playTop, hue, filled = true) {
                model.play(tracks)
                model.showRecap = false
            }
            Action(Icons.Rounded.PlaylistAdd, s.saveTop, hue) { model.saveTop(s.topOf(title), tracks) }
            Action(Icons.Rounded.Share, s.shareRecap, hue) {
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

@Composable
private fun Action(icon: ImageVector, label: String, hue: Color, filled: Boolean = false, onClick: () -> Unit) {
    Column(
        Modifier.width(104.dp).clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(54.dp).clip(CircleShape).background(if (filled) hue else Ink.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = if (filled) Color(0xFF050506) else Ink) }
        Text(label, color = Ink, fontSize = 12.sp, lineHeight = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 7.dp))
    }
}
