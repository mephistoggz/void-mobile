package app.nocturne.ui

import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Build
import android.widget.ImageView
import androidx.compose.foundation.clickable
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
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            names.forEachIndexed { i, name ->
                Column(Modifier.weight(1f).clickable {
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
                }.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    AndroidView(factory = { ImageView(it).apply { setImageResource(icons[i]) } }, modifier = Modifier.size(48.dp))
                    Text((if (i == selected) "✓ " else "") + name, Modifier.padding(top = 6.dp),
                        color = if (i == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        Text((if (tr) "Widget şeffaflığı  ·  %" else "Widget transparency  ·  ") + transparent.roundToInt() + if (tr) "" else "%",
            style = MaterialTheme.typography.titleSmall)
        Slider(transparent, { transparent = it }, valueRange = 0f..100f, onValueChangeFinished = {
            model.settings.update { it.copy(widgetOpacity = 100 - transparent.roundToInt()) }
            PlayerWidget.show(model.app, PlayerWidget.now)
        })
        Text(if (tr) "Ana ekranın widget menüsünden Mini, Klasik veya Kapak ekleyebilirsin."
             else "Add Mini, Classic or Cover from the home screen widget picker.", style = MaterialTheme.typography.bodySmall)
        if (Build.VERSION.SDK_INT >= 33) {
            TextButton(onClick = {
                context.getSystemService(android.app.StatusBarManager::class.java)?.requestAddTileService(
                    ComponentName(context, IdentifyTile::class.java), context.getString(R.string.tile_title),
                    android.graphics.drawable.Icon.createWithResource(context, R.drawable.ic_tile), context.mainExecutor) {}
            }) { Text(if (tr) "Şarkı tanımayı Hızlı Ayarlar’a ekle" else "Add song recognition to Quick Settings") }
        }
    }
}
