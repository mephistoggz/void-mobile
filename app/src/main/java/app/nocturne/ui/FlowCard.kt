package app.nocturne.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nocturne.data.FeedMode
import app.nocturne.data.Pick
import coil.compose.AsyncImage
import kotlinx.coroutines.delay

// The image supplies the colour. White controls stay readable over either a dark
// cover or a bright frame, independently of the theme used by the library.
private val loved = Color(0xffff486b)

@Composable
internal fun FlowHeader(mode: FeedMode, onMode: (FeedMode) -> Unit, close: () -> Unit, history: () -> Unit = {}) {
    val s = LocalStrings.current
    Box(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 6.dp, vertical = 6.dp)) {
        IconButton(onClick = close, modifier = Modifier.align(Alignment.CenterStart)) {
            Icon(Icons.Rounded.Close, s.close, tint = Color.White)
        }
        IconButton(onClick = history, modifier = Modifier.align(Alignment.CenterEnd)) {
            Icon(Icons.Rounded.History, s.flowHistory, tint = Color.White)
        }
        Row(Modifier.align(Alignment.Center).fillMaxWidth(.70f).widthIn(max = 296.dp),
            horizontalArrangement = Arrangement.Center) {
            FeedMode.entries.forEach { option ->
                val active = mode == option
                val label = when (option) {
                    FeedMode.Normal -> "Normal"
                    FeedMode.Clip -> s.clipMode
                    FeedMode.Amv -> "AMV"
                }
                Column(Modifier.weight(if (option == FeedMode.Normal) 1.22f else 1f)
                    .clip(RoundedCornerShape(12.dp))
                    .selectable(active, role = Role.Tab) { onMode(option) }
                    .heightIn(min = 50.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center) {
                    Text(label, color = Color.White.copy(alpha = if (active) 1f else .72f),
                        fontSize = 16.sp, lineHeight = 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                    Spacer(Modifier.height(7.dp))
                    Box(Modifier.size(23.dp, 3.dp).background(if (active) Color.White else Color.Transparent, CircleShape))
                }
            }
        }
    }
}

@Composable
private fun ReelAction(action: () -> Unit, content: @Composable () -> Unit) {
    Box(Modifier.size(50.dp).clip(CircleShape).background(Color.Black.copy(.33f))
        .border(1.dp, Color.White.copy(.18f), CircleShape).clickable(role = Role.Button, onClick = action),
        contentAlignment = Alignment.Center) { content() }
}

@Composable
internal fun FlowCard(
    env: RowEnv, pick: Pick, backdrop: Any?, progress: Float, paused: Boolean, buffering: Boolean,
    broken: Boolean, fallback: Boolean, toggle: () -> Unit, full: () -> Unit,
    showCover: Boolean = false,
    speed: (Boolean) -> Unit = {},
    interest: (Boolean) -> Unit = {},
    menu: (Boolean) -> Unit = {},
    video: (@Composable () -> Unit)? = null,
) {
    val model = env.model
    val s = LocalStrings.current
    val track = pick.track
    val library by model.library.state.collectAsState()
    val liked = library.isFavorite(track.id)
    var fast by remember(track.id) { mutableStateOf(false) }
    var more by remember(track.id) { mutableStateOf(false) }
    val changeSpeed by rememberUpdatedState(speed)
    val canSpeed by rememberUpdatedState(!paused && !broken && !buffering)
    val currentTap by rememberUpdatedState(toggle)
    var flash by remember(track.id) { mutableIntStateOf(0) }
    LaunchedEffect(flash) { if (flash > 0) { delay(650); flash = 0 } }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).semantics {
        onClick(label = if (broken) s.retry else if (paused) s.play else s.pause) { currentTap(); true }
    }.pointerInput(track.id) {
        detectTapGestures(onPress = {
            try { tryAwaitRelease() } finally { if (fast) { fast = false; changeSpeed(false) } }
        }, onLongPress = { if (canSpeed) { fast = true; changeSpeed(true) } }, onTap = { currentTap() }, onDoubleTap = {
            if (!model.library.data.isFavorite(track.id)) model.toggleFavorite(track)
            flash++
        })
    }) {
        val compact = maxHeight < 560.dp
        AsyncImage(backdrop, null, Modifier.fillMaxSize().blur(30.dp), contentScale = ContentScale.Crop, alpha = .83f)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(.40f), Color.Transparent, Color.Black.copy(.45f)))))
        if (showCover || (video == null && !buffering)) {
            val zoom = if (Ambient.motion && !paused && !buffering && !broken)
                rememberInfiniteTransition(label = "cover").animateFloat(1f, 1.055f,
                    infiniteRepeatable(tween(5600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "zoom") else null
            Box(Modifier.fillMaxSize().systemBarsPadding().padding(top = 74.dp, bottom = if (compact) 112.dp else 218.dp),
                contentAlignment = Alignment.Center) {
                Cover(env.cover(track), Modifier.fillMaxWidth(.80f).aspectRatio(1f).graphicsLayer {
                    scaleX = zoom?.value ?: 1f
                    scaleY = scaleX
                }, shape = RoundedCornerShape(18.dp))
            }
        }
        video?.invoke()
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to Color.Black.copy(.78f), .19f to Color.Transparent, .55f to Color.Transparent,
            .82f to Color.Black.copy(.62f), 1f to Color.Black.copy(.94f))))
        Box(Modifier.align(Alignment.Center).offset(y = if (compact) (-24).dp else (-38).dp)) {
            when {
                flash > 0 -> Icon(Icons.Rounded.Favorite, null, Modifier.size(94.dp), tint = loved)
                buffering -> CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp)
                paused || broken -> Icon(if (broken) Icons.Rounded.Refresh else Icons.Rounded.Pause,
                    null, Modifier.size(46.dp), tint = Color.White.copy(.88f))
            }
        }
        if (fast) Text("▶▶  2×", color = Color.White, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 78.dp)
                .background(Color.Black.copy(.58f), CircleShape).padding(horizontal = 16.dp, vertical = 7.dp))
        Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
            .padding(start = 20.dp, end = 16.dp, bottom = if (compact) 8.dp else 22.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    if (!compact || broken) Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.GraphicEq, null, Modifier.size(16.dp), tint = Color.White.copy(.78f))
                        Text(if (broken) s.playbackFailed else (if (fallback) s.coverOnly + "  ·  " else "") + s.reason(pick.because),
                            Modifier.padding(start = 6.dp), fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White.copy(.78f))
                    }
                    Text(track.title, Modifier.padding(top = if (compact) 0.dp else 8.dp),
                        fontWeight = FontWeight.Bold, fontSize = if (compact) 22.sp else 30.sp,
                        letterSpacing = (-.8).sp, lineHeight = if (compact) 26.sp else 34.sp,
                        maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis, color = Color.White)
                    Text(track.artist, Modifier.padding(top = 2.dp), fontSize = 17.sp, lineHeight = 22.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White.copy(.85f))
                    Spacer(Modifier.height(if (compact) 4.dp else 16.dp))
                    Row(Modifier.heightIn(min = 48.dp).clip(CircleShape).background(Color.White)
                        .clickable(role = Role.Button, onClick = full).padding(start = 14.dp, end = 19.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.PlayArrow, null, Modifier.size(22.dp), tint = Color.Black)
                        Text(s.fullSong, Modifier.padding(start = 5.dp), fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.Black)
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (compact) 9.dp else 16.dp)) {
                    Box {
                        ReelAction({ more = true; menu(true) }) {
                            Icon(Icons.Rounded.MoreHoriz, if (s.turkish) "Öneri tercihleri" else "Tune recommendations", tint = Color.White)
                        }
                        DropdownMenu(expanded = more, onDismissRequest = { more = false; menu(false) }) {
                            listOf(true, false).forEach { positive ->
                                val title = if (s.turkish) { if (positive) "İlgileniyorum" else "İlgilenmiyorum" }
                                    else if (positive) "Interested" else "Not interested"
                                DropdownMenuItem(text = { Text(title) }, leadingIcon = {
                                    Icon(if (positive) Icons.Rounded.ThumbUp else Icons.Rounded.ThumbDown, null)
                                }, trailingIcon = { if (library.interests[track.id] == positive) Icon(Icons.Rounded.Check, null) },
                                    onClick = { more = false; menu(false); interest(positive) })
                            }
                        }
                    }
                    ReelAction({ model.toggleFavorite(track) }) {
                        Icon(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            if (liked) s.unfavorite else s.favorite, Modifier.size(27.dp), tint = if (liked) loved else Color.White)
                    }
                    ReelAction({ model.dialog = Dialog.AddTo(listOf(track)) }) {
                        Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, s.saveSong, Modifier.size(29.dp), tint = Color.White)
                    }
                }
            }
            Row(Modifier.padding(top = if (compact) 5.dp else 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).height(3.dp).clip(CircleShape).background(Color.White.copy(.25f))) {
                    Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().background(Color.White, CircleShape))
                }
                Text("0:" + (progress * 20).toInt().toString().padStart(2, '0') + " / 0:20",
                    Modifier.padding(start = 12.dp), color = Color.White.copy(.76f), fontSize = 11.sp,
                    lineHeight = 14.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}
