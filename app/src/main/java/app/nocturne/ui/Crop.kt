package app.nocturne.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Where a picture of [width] by [height] pixels sits behind a square frame [frame] wide. At
 * scale 1 the picture just covers the frame; the offset is how far its middle has been dragged
 * from the middle of the frame. Plain numbers, so it can be checked without a screen.
 */
class CropMath(val width: Int, val height: Int, val frame: Float) {
    /** Screen pixels per picture pixel at scale 1. */
    val base: Float = frame / minOf(width, height)

    fun scale(wanted: Float): Float = wanted.coerceIn(1f, MAX_SCALE)

    /** The nearest offset that leaves no part of the frame empty. */
    fun offset(x: Float, y: Float, scale: Float): Offset {
        val roomX = ((width * base * scale - frame) / 2).coerceAtLeast(0f)
        val roomY = ((height * base * scale - frame) / 2).coerceAtLeast(0f)
        return Offset(x.coerceIn(-roomX, roomX), y.coerceIn(-roomY, roomY))
    }

    /** The square of the picture that shows in the frame: left, top and side, in picture pixels. */
    fun source(scale: Float, offset: Offset): Triple<Int, Int, Int> {
        val k = base * scale
        val side = (frame / k).roundToInt().coerceIn(1, minOf(width, height))
        val left = (-((frame - width * k) / 2 + offset.x) / k).roundToInt().coerceIn(0, width - side)
        val top = (-((frame - height * k) / 2 + offset.y) / k).roundToInt().coerceIn(0, height - side)
        return Triple(left, top, side)
    }

    companion object {
        const val MAX_SCALE = 5f
    }
}

/** Choosing which square of a picture becomes a playlist's cover: drag to move it, pinch to zoom. */
@Composable
fun CropScreen(request: CropRequest, env: RowEnv) {
    val model = env.model
    val s = LocalStrings.current
    val image = remember(request) { request.picture.asImageBitmap() }
    var scale by remember(request) { mutableFloatStateOf(1f) }
    var offset by remember(request) { mutableStateOf(Offset.Zero) }
    BackHandler { model.crop = null }
    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding()) {
            val frame = with(LocalDensity.current) { minOf(maxWidth - 40.dp, maxHeight - 230.dp).toPx() }.coerceAtLeast(64f)
            val math = remember(image, frame) { CropMath(image.width, image.height, frame) }
            Canvas(
                Modifier.fillMaxSize().semantics { contentDescription = s.cropTitle }
                    .pointerInput(math) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val next = math.scale(scale * zoom)
                            val moved = offset * (next / scale) + pan
                            scale = next
                            offset = math.offset(moved.x, moved.y, next)
                        }
                    }
            ) {
                val k = math.base * scale
                val w = image.width * k
                val h = image.height * k
                val centre = Offset(size.width / 2, size.height / 2)
                drawImage(
                    image,
                    dstOffset = IntOffset((centre.x - w / 2 + offset.x).roundToInt(), (centre.y - h / 2 + offset.y).roundToInt()),
                    dstSize = IntSize(w.roundToInt(), h.roundToInt()),
                    filterQuality = FilterQuality.Medium,
                )
                val hole = Path().apply {
                    addRoundRect(
                        RoundRect(Rect(centre - Offset(frame / 2, frame / 2), Size(frame, frame)), CornerRadius(frame * 0.12f))
                    )
                }
                // Everything outside the cover is dimmed, so the cover is what the eye sees.
                clipPath(hole, clipOp = ClipOp.Difference) { drawRect(Color.Black.copy(alpha = 0.74f)) }
                drawPath(hole, Color.White.copy(alpha = 0.85f), style = Stroke(1.5.dp.toPx()))
            }
            Column(Modifier.align(Alignment.TopStart).padding(horizontal = 24.dp, vertical = 18.dp)) {
                Text(s.cropTitle, style = MaterialTheme.typography.titleLarge, color = Color.White)
                Text(
                    s.cropNote, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 24.dp, vertical = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = { model.crop = null }, contentPadding = PaddingValues(vertical = 14.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White), modifier = Modifier.weight(1f),
                ) { Text(s.cancel) }
                Button(
                    onClick = {
                        val (left, top, side) = math.source(scale, offset)
                        model.finishCrop(request, left, top, side)
                    },
                    contentPadding = PaddingValues(vertical = 14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                    modifier = Modifier.weight(1f),
                ) { Text(s.use, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}
