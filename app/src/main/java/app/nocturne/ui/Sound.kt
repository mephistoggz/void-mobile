package app.nocturne.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TimerOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nocturne.audio.Equalizer
import app.nocturne.data.Prefs
import app.nocturne.data.stamp
import app.nocturne.playback.SleepTimer
import kotlinx.coroutines.delay
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/** The sleep timer: pick a time, see what is left, or turn it off. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SleepSheet(env: RowEnv) {
    val model = env.model
    val s = LocalStrings.current
    val timer = model.app.sleep
    val sleep by timer.state.collectAsStateWithLifecycle()
    val close = { model.sleepSheet = false }
    ModalBottomSheet(onDismissRequest = close) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 8.dp)) {
            Text(s.sleepTimer, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp))
            val active = sleep
            var left by remember(active) { mutableLongStateOf(active?.let(timer::remaining) ?: 0L) }
            LaunchedEffect(active) {
                if (active == null || active.endOfSong) return@LaunchedEffect
                while (Ambient.motion) {
                    left = timer.remaining(active)
                    delay(1000)
                }
            }
            Text(
                when {
                    active == null -> s.sleepNote
                    active.endOfSong -> s.sleepAfterSong
                    else -> s.sleepLeft(stamp(left / 1000.0))
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (active == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 6.dp, bottom = 14.dp),
            )
            HorizontalDivider()
            SleepTimer.MINUTES.forEach { minutes ->
                MenuRow(Icons.Rounded.Timer, s.minutes(minutes)) {
                    timer.start(minutes)
                    close()
                    model.say(s.sleepSet(minutes))
                }
            }
            MenuRow(Icons.Rounded.MusicNote, s.endOfSong) {
                timer.endOfSong()
                close()
                model.say(s.sleepAfterSong)
            }
            if (active != null) {
                MenuRow(Icons.Rounded.TimerOff, s.sleepOff, tint = MaterialTheme.colorScheme.error) {
                    timer.cancel()
                    close()
                }
            }
        }
    }
}

/** What the sleep timer row in Settings says under its title. */
@Composable
fun sleepSummary(model: AppModel): String {
    val s = LocalStrings.current
    val sleep by model.app.sleep.state.collectAsStateWithLifecycle()
    val active = sleep
    return when {
        active == null -> s.off
        active.endOfSong -> s.endOfSong
        else -> s.sleepLeft(stamp(model.app.sleep.remaining(active) / 1000.0))
    }
}

fun equalizerSummary(prefs: Prefs, s: Strings): String = if (prefs.equalizer) s.presetName(prefs.eqPreset) else s.off

@Composable
fun EqualizerScreen(env: RowEnv) {
    val model = env.model
    val s = LocalStrings.current
    val prefs by model.settings.state.collectAsStateWithLifecycle()
    val gains = prefs.eqGains
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(s.equalizer, onBack = { model.back() }) {
            Switch(
                checked = prefs.equalizer, onCheckedChange = { on -> model.settings.update { it.copy(equalizer = on) } },
                modifier = Modifier.padding(end = 12.dp).semantics { contentDescription = s.equalizer },
            )
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            Curve(gains, prefs.equalizer, Modifier.fillMaxWidth().height(168.dp).padding(horizontal = 16.dp, vertical = 8.dp))
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val keys = Equalizer.PRESETS.map { it.first } + if (prefs.eqPreset == "custom") listOf("custom") else emptyList()
                keys.forEach { key ->
                    FilterChip(
                        selected = prefs.eqPreset == key,
                        onClick = {
                            val curve = Equalizer.PRESETS.firstOrNull { it.first == key }?.second ?: return@FilterChip
                            model.settings.update { it.copy(eqPreset = key, eqGains = curve.toList(), equalizer = true) }
                        },
                        label = { Text(s.presetName(key)) },
                    )
                }
            }
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp)) {
                Equalizer.BANDS.forEachIndexed { band, hz ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(s.bandName(hz), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(62.dp))
                        FineSlider(
                            value = gains[band],
                            onValueChange = { moved ->
                                val next = gains.toMutableList().also { it[band] = moved.roundToInt().toFloat() }
                                if (next != gains) model.settings.update { it.copy(eqGains = next, eqPreset = "custom", equalizer = true) }
                            },
                            valueRange = -Equalizer.RANGE..Equalizer.RANGE,
                            origin = 0f, lit = prefs.equalizer,
                            modifier = Modifier.weight(1f).semantics { contentDescription = s.bandName(hz) },
                        )
                        Text(
                            s.decibels(gains[band]), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(58.dp),
                        )
                    }
                }
            }
            Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = {
                    model.settings.update { it.copy(eqPreset = "flat", eqGains = listOf(0f, 0f, 0f, 0f, 0f)) }
                }) { Text(s.reset) }
            }
            Text(
                s.equalizerNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }
}

/**
 * A fine line with a small bead, in place of the stock slider, which is too heavy for these pages.
 * The line is lit between [origin] and the bead, so a slider with zero in its middle shows at a
 * glance which way it was moved.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FineSlider(
    value: Float, onValueChange: (Float) -> Unit, valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier, origin: Float = valueRange.start, lit: Boolean = true,
) {
    val palette = LocalPalette.current
    val colour = if (lit) palette.accent else palette.muted
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    Slider(
        value = value, onValueChange = onValueChange, valueRange = valueRange, modifier = modifier,
        thumb = {
            Box(Modifier.size(width = 14.dp, height = 36.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(14.dp).clip(CircleShape).background(colour))
            }
        },
        track = { slider ->
            Canvas(Modifier.fillMaxWidth().height(4.dp)) {
                val round = CornerRadius(size.height / 2)
                drawRoundRect(palette.ink.copy(alpha = 0.16f), cornerRadius = round)
                val a = ((origin - valueRange.start) / span).coerceIn(0f, 1f) * size.width
                val b = ((slider.value - valueRange.start) / span).coerceIn(0f, 1f) * size.width
                drawRoundRect(colour, topLeft = Offset(minOf(a, b), 0f), size = Size(kotlin.math.abs(b - a), size.height), cornerRadius = round)
            }
        },
    )
}

/** The equalizer as a line of light: left is bass, right is treble, the middle height changes nothing. */
@Composable
private fun Curve(gains: List<Float>, on: Boolean, modifier: Modifier) {
    val palette = LocalPalette.current
    val filter = remember(gains) { Equalizer().apply { configure(48000, 2); set(gains.toFloatArray()) } }
    val points = remember(gains) {
        // From 30 Hz to 18 kHz, evenly spaced as the ear hears it.
        List(72) { i -> filter.response(30.0 * (18000.0 / 30.0).pow(i / 71.0), headroom = false).toFloat() }
    }
    val line = if (on) palette.glow else palette.muted
    Canvas(modifier) {
        val middle = size.height / 2
        val perDb = size.height / 2 / 15f
        drawLine(palette.ink.copy(alpha = 0.10f), Offset(0f, middle), Offset(size.width, middle), 1.dp.toPx())
        Equalizer.BANDS.forEach { hz ->
            val x = (ln(hz / 30.0) / ln(18000.0 / 30.0)).toFloat() * size.width
            drawLine(palette.ink.copy(alpha = 0.06f), Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
        }
        val path = Path()
        points.forEachIndexed { i, db ->
            val x = size.width * i / (points.size - 1)
            val y = middle - db.coerceIn(-15f, 15f) * perDb
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        // A soft halo under a thin bright line, like the rim of the eclipse.
        if (on) drawPath(path, line.copy(alpha = 0.18f), style = Stroke(9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(path, line.copy(alpha = if (on) 1f else 0.5f), style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
