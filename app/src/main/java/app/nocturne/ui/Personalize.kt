package app.nocturne.ui

import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Build
import android.widget.ImageView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.nocturne.IdentifyTile
import app.nocturne.R
import app.nocturne.data.*
import app.nocturne.playback.PlayerWidget
import kotlin.math.roundToInt

@Composable
internal fun SoundQuality(model: AppModel, prefs: Prefs) {
    val s = LocalStrings.current
    val names = if (s.turkish) listOf("Tasarruf", "Normal", "Yüksek", "Kayıpsız")
        else listOf("Data saver", "Normal", "High", "Lossless")
    var choose by remember { mutableStateOf<Boolean?>(null) }
    val wifi = if (s.turkish) "Wi-Fi ses kalitesi" else "Wi-Fi quality"
    val mobile = if (s.turkish) "Mobil veri kalitesi" else "Mobile quality"
    GoRow(wifi, names[prefs.wifiQuality.ordinal]) { choose = true }
    GoRow(mobile, names[prefs.mobileQuality.ordinal]) { choose = false }
    choose?.let { wireless ->
        AlertDialog(onDismissRequest = { choose = null }, title = { Text(if (wireless) wifi else mobile) },
            text = { Column {
                AudioQuality.entries.forEach { q ->
                    Row(Modifier.fillMaxWidth().clickable {
                        model.settings.update { if (wireless) it.copy(wifiQuality = q) else it.copy(mobileQuality = q) }
                        choose = null
                    }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(q == (if (wireless) prefs.wifiQuality else prefs.mobileQuality), null)
                        Text(names[q.ordinal], Modifier.padding(start = 14.dp))
                    }
                }
                Text(if (s.turkish) "Kayıpsız ses yalnızca kaynak destekliyorsa kullanılabilir. Aksi halde en yüksek kalite çalar. Yeni oynatmalara ve indirmelere uygulanır."
                     else "Lossless uses the highest available quality if the source has no lossless stream. Applies to new plays and downloads.",
                    style = MaterialTheme.typography.bodySmall)
            } }, confirmButton = { TextButton(onClick = { choose = null }) { Text(s.close) } })
    }
}

@Composable
internal fun Personalize(model: AppModel, prefs: Prefs) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val pm = context.packageManager
    val tr = LocalStrings.current.turkish
    val names = listOf("Classic", "Luna", "Pulse", "Orbit")
    val icons = listOf(R.mipmap.ic_launcher, R.mipmap.void_luna, R.mipmap.void_pulse, R.mipmap.void_orbit)
    val components = remember { names.map { ComponentName(context, context.packageName + ".Launcher" + it) } }
    var selected by remember { mutableIntStateOf(components.indexOfFirst {
        pm.getComponentEnabledSetting(it) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    }.coerceAtLeast(0)) }
    var transparent by remember(prefs.widgetOpacity) { mutableFloatStateOf(100f - prefs.widgetOpacity) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(if (tr) "Uygulama simgesi" else "App icon", style = MaterialTheme.typography.titleSmall)
        val labels = if (tr) listOf("Klasik", "Mor", "Turkuaz", "Mercan")
            else listOf("Classic", "Violet", "Aqua", "Coral")
        BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            val columns = if (maxWidth < 320.dp || androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.12f) 2 else 4
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                labels.indices.chunked(columns).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { i ->
                            val active = i == selected
                            val colors = MaterialTheme.colorScheme
                            val shape = MaterialTheme.shapes.large
                            Column(Modifier.weight(1f).clip(shape)
                                .background(if (active) colors.primary.copy(alpha = 0.11f) else colors.surfaceVariant.copy(alpha = 0.32f))
                                .border(if (active) 2.dp else 1.dp, if (active) colors.primary else colors.outline.copy(alpha = 0.24f), shape)
                                .selectable(active, role = Role.RadioButton, onClick = {
                                    if (selected != i) {
                                        val states = components.indices.associateWith {
                                            if (i == it) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                                        }
                                        if (Build.VERSION.SDK_INT >= 33) {
                                            pm.setComponentEnabledSettings(states.map { (idx, state) ->
                                                PackageManager.ComponentEnabledSetting(components[idx], state, PackageManager.DONT_KILL_APP)
                                            })
                                        } else {
                                            for (idx in states.keys.sortedBy { it != i }) pm.setComponentEnabledSetting(
                                                components[idx], states.getValue(idx), PackageManager.DONT_KILL_APP)
                                        }
                                        selected = i
                                    }
                                }).padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                AndroidView(factory = { ImageView(it) }, update = { it.setImageResource(icons[i]) },
                                    modifier = Modifier.size(48.dp))
                                Text(labels[i], Modifier.padding(top = 7.dp), color = if (active) colors.primary else colors.onSurface,
                                    style = MaterialTheme.typography.labelMedium)
                                Box(Modifier.padding(top = 6.dp).size(6.dp).clip(androidx.compose.foundation.shape.CircleShape)
                                    .background(if (active) colors.primary else colors.outline.copy(alpha = 0.3f)))
                            }
                        }
                    }
                }
            }
        }
        WidgetPicker(tr,prefs.widgetOpacity)
        Text((if (tr) "Widget şeffaflığı  ·  %" else "Widget transparency  ·  ") + transparent.roundToInt() + if (tr) "" else "%",
            style = MaterialTheme.typography.titleSmall)
        Slider(transparent, { transparent = it }, valueRange = 0f..100f, onValueChangeFinished = {
            model.settings.update { it.copy(widgetOpacity = 100 - transparent.roundToInt()) }
            PlayerWidget.show(model.app, PlayerWidget.now)
        })
        Text(if (tr) "Dalgaya dokunarak sözler, sıra, paylaşım ve Mood Mix arasında geçiş yap. Mix çizgilerine dokunarak önerileri ayarla."
             else "Tap the wave to switch between lyrics, queue, sharing and Mood Mix. Tap the bars to adjust suggestions.", style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = { requestEcho(context, tr) }) {
            Text(if (tr) "Void Echo’yu denetim merkezine ekle" else "Add Void Echo to Quick Settings")
        }
    }
}

internal fun requestEcho(context: android.content.Context, tr: Boolean) {
    fun manual() {
        val note = if (tr) "Denetim merkezini aç, Düzenle’ye dokun ve Void Echo’yu ekle."
            else "Open Quick Settings, tap Edit and add Void Echo."
        android.widget.Toast.makeText(context, note, android.widget.Toast.LENGTH_LONG).show()
    }
    if (Build.VERSION.SDK_INT < 33) return manual()
    val bar = context.getSystemService(android.app.StatusBarManager::class.java) ?: return manual()
    try {
        bar.requestAddTileService(
            ComponentName(context, IdentifyTile::class.java), context.getString(R.string.tile_title),
            android.graphics.drawable.Icon.createWithResource(context, R.drawable.ic_tile), context.mainExecutor
        ) { result ->
            if (result >= 1000) manual()
        }
    } catch (_: RuntimeException) { manual() }
}

@Composable
private fun WidgetPicker(tr: Boolean, opacity: Int) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val manager = remember(ctx) { android.appwidget.AppWidgetManager.getInstance(ctx) }
    val prefs = remember { ctx.getSharedPreferences("widget-picker",0) }
    var index by remember { mutableIntStateOf(prefs.getInt("preset",4).coerceIn(0,10)) }
    val labels = if (tr) listOf("Tekli","Mini","Şerit","Kapak","Yatay","Kare","Dikey","Kare","Dikey","Yatay","Plak")
        else listOf("Dot","Mini","Strip","Cover","Wide","Square","Portrait","Square","Portrait","Wide","Vinyl")
    val grid = listOf("1×1","2×1","4×1","2×2","4×2","4×4","3×4","3×3","2×4","4×2","3×3")
    fun select(i:Int) { index=i; prefs.edit().putInt("preset",i).apply() }
    Text(if (tr) "Ana ekran widget’ları" else "Home screen widgets",style=MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        FilterChip(index < 7,{ select(4) },{ Text("Void") })
        FilterChip(index >= 7,{ select(9) },{ Text("Aura") })
    }
    val (w,h) = PlayerWidget.measures[index]
    val preview = remember(index,opacity) { PlayerWidget.views(ctx,PlayerWidget.presets[index],0,w,h) }
    BoxWithConstraints(Modifier.fillMaxWidth().height(238.dp).clip(MaterialTheme.shapes.extraLarge)
        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha=.48f)),contentAlignment=Alignment.Center) {
        val scale = minOf((maxWidth.value-20)/w,216f/h,1f)
        key(index,opacity) {
            AndroidView(factory={ c ->
                android.widget.FrameLayout(c).also { box ->
                    box.addView(preview.apply(c,box))
                    box.descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
                    box.addView(android.view.View(c).apply { isClickable=true })
                }
            },modifier=Modifier.requiredSize(w.dp,h.dp).then(Modifier.scale(scale)))
        }
    }
    val options = if (index<7) listOf(4,5,6,3,2,1,0) else listOf(9,7,8,10)
    options.chunked(3).forEach { row ->
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            row.forEach { i ->
                FilterChip(index==i,{ select(i) },{ Text(labels[i]+" "+grid[i],style=MaterialTheme.typography.labelSmall) },modifier=Modifier.weight(1f))
            }
        }
    }
    Button(onClick={
        val accepted = runCatching {
            manager.isRequestPinAppWidgetSupported && manager.requestPinAppWidget(ComponentName(ctx,PlayerWidget.types[index]),
                android.os.Bundle().apply { putParcelable(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_PREVIEW,preview) },null)
        }.getOrDefault(false)
        if (!accepted) android.widget.Toast.makeText(ctx,if(tr) "Ana ekrana basılı tutup Widget’lar → Void Music bölümünü aç." else "Long press the home screen, then choose Widgets → Void Music.",android.widget.Toast.LENGTH_LONG).show()
    },modifier=Modifier.fillMaxWidth()) { Text(if (tr) "Ana ekrana ekle" else "Add to home screen") }
    Spacer(Modifier.height(12.dp))
}
