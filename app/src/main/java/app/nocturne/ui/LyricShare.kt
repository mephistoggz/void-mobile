package app.nocturne.ui

import android.content.Intent
import android.graphics.*
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import app.nocturne.data.Track
import java.io.File
import kotlinx.coroutines.*

@Composable
internal fun LyricShare(env: RowEnv, lines: List<String>, active: Int?, close: () -> Unit) {
    val s = LocalStrings.current
    val tr = s.turkish
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val track = env.model.player.state.value.current
    val selected = remember { mutableStateListOf<Int>().apply {
        if (active != null && !lines.getOrNull(active).isNullOrBlank()) add(active)
    } }
    var busy by remember { mutableStateOf(false) }
    val title = if (tr) "Söz paylaş" else "Share lyrics"
    AlertDialog(onDismissRequest = close, title = { Text(title + "  ·  " + selected.size + "/4") }, text = {
        LazyColumn(Modifier.heightIn(max = 380.dp), state = rememberLazyListState((active ?: 0).minus(2).coerceAtLeast(0))) {
            itemsIndexed(lines) { index, line ->
                if (line.isNotBlank()) {
                    val checked = index in selected
                    val allowed = !busy && (checked || selected.size < 4)
                    Row(Modifier.fillMaxWidth().clickable(enabled = allowed) {
                        if (checked) selected.remove(index) else selected.add(index)
                    }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked, null, enabled = allowed)
                        Text(line, Modifier.padding(start = 12.dp), color = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }, confirmButton = {
        TextButton(enabled = !busy && selected.isNotEmpty(), onClick = {
            val quote = selected.sorted().joinToString("\n") { lines[it] }
            busy = true
            scope.launch {
                try {
                    val file = withContext(Dispatchers.IO) {
                        val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
                        dir.listFiles()?.filter { it.name.startsWith("lyrics-") && it.lastModified() < System.currentTimeMillis() - 86400000L }?.forEach { it.delete() }
                        File.createTempFile("lyrics-", ".png", dir).also { f ->
                            val image = lyricImage(track, quote)
                            try { f.outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) } }
                            finally { image.recycle() }
                        }
                    }
                    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".share", file)
                    val share = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    ctx.startActivity(Intent.createChooser(share, title))
                    close()
                } catch (e: CancellationException) { throw e }
                  catch (_: Exception) { env.model.say(s.shareFailed) }
                finally { busy = false }
            }
        }) { Text(if (tr) "Görseli paylaş" else "Share image") }
    }, dismissButton = { TextButton(onClick = close) { Text(s.close) } })
}

internal fun lyricImage(track: Track?, quote: String): Bitmap {
    val image = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(image)
    val ink = TextPaint(Paint.ANTI_ALIAS_FLAG)
    val lilac = Color.rgb(208,196,255)
    ink.shader = RadialGradient(865f, 310f, 1430f, intArrayOf(Color.rgb(97,75,168), Color.rgb(36,31,63), Color.rgb(13,13,19)), null, Shader.TileMode.CLAMP)
    canvas.drawPaint(ink)
    ink.shader = null
    ink.style = Paint.Style.STROKE
    ink.strokeWidth = 3f
    ink.color = 0x36e7dfff
    for (i in 0..6) canvas.drawCircle(920f, 130f, 206f + i * 39, ink)
    ink.style = Paint.Style.FILL
    ink.color = lilac
    ink.typeface = Typeface.DEFAULT_BOLD
    ink.textSize = 36f
    canvas.drawText("V  O  I  D", 88f, 146f, ink)
    ink.textSize = 196f
    canvas.drawText("“", 78f, 475f, ink)
    ink.color = Color.WHITE
    var size = 82f
    fun layout(): StaticLayout {
        ink.textSize = size
        return StaticLayout.Builder.obtain(quote, 0, quote.length, ink, 900)
            .setLineSpacing(10f, 1.04f).setIncludePad(false).build()
    }
    var text = layout()
    while (text.height > 946 && size > 16) { size -= 2f; text = layout() }
    canvas.save()
    canvas.translate(88f, 505f)
    if (text.height > 946) canvas.scale(946f / text.height, 946f / text.height)
    text.draw(canvas)
    canvas.restore()
    ink.color = lilac
    canvas.drawRect(88f, 1550f, 196f, 1559f, ink)
    ink.color = Color.WHITE
    ink.textSize = 54f
    canvas.drawText(TextUtils.ellipsize(track?.title ?: "Void Music", ink, 900f, TextUtils.TruncateAt.END).toString(), 88f, 1660f, ink)
    ink.typeface = Typeface.DEFAULT
    ink.color = lilac
    ink.textSize = 41f
    canvas.drawText(TextUtils.ellipsize(track?.artist.orEmpty(), ink, 900f, TextUtils.TruncateAt.END).toString(), 88f, 1732f, ink)
    return image
}
