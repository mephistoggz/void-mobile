package app.nocturne.ui

import android.annotation.SuppressLint
import android.text.format.DateUtils
import android.text.format.Formatter
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.nocturne.audio.Blend
import app.nocturne.data.Appearance
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(env: RowEnv) {
    val model = env.model
    val s = LocalStrings.current
    val context = LocalContext.current
    val prefs by model.settings.state.collectAsStateWithLifecycle()
    val library by model.library.state.collectAsStateWithLifecycle()
    val account by model.account.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(s.settings, onBack = { model.back() })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            Label(s.theme)
            ThemeChoice(prefs.theme, Modifier.padding(horizontal = 16.dp)) { choice -> model.settings.update { it.copy(theme = choice) } }

            Label(s.appearance)
            Choice(
                listOf(Appearance.System to s.system, Appearance.Light to s.light, Appearance.Dark to s.dark), prefs.appearance,
            ) { choice -> model.settings.update { it.copy(appearance = choice) } }

            Label(s.language)
            Choice(listOf("system" to s.system, "tr" to "Türkçe", "en" to "English"), prefs.language) { choice ->
                model.settings.update { it.copy(language = choice) }
            }

            Label(s.playback)
            SwitchRow(s.autoplay, s.autoplayNote, prefs.autoplay) { on -> model.settings.update { it.copy(autoplay = on) } }
            SwitchRow(s.suggestions, s.suggestionsNote, prefs.suggestions) { on -> model.settings.update { it.copy(suggestions = on) } }

            Label(s.sound)
            GoRow(s.equalizer, equalizerSummary(prefs, s)) { model.open(Screen.Equalizer) }
            SwitchRow(s.normalize, s.normalizeNote, prefs.normalize) { on -> model.settings.update { it.copy(normalize = on) } }
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(s.crossfade, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    Text(
                        if (prefs.crossfade == 0) s.off else s.seconds(prefs.crossfade),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Text(s.crossfadeNote, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FineSlider(
                    value = prefs.crossfade.toFloat(),
                    onValueChange = { moved -> model.settings.update { it.copy(crossfade = moved.roundToInt()) } },
                    valueRange = 0f..Blend.MAX_SECONDS.toFloat(),
                    modifier = Modifier.semantics { contentDescription = s.crossfade },
                )
            }
            // Without a transition length there is nothing to mix, so switching this on sets one.
            SwitchRow(s.smartMix, s.smartMixNote, prefs.smartMix && prefs.crossfade > 0) { on ->
                model.settings.update { it.copy(smartMix = on, crossfade = if (on && it.crossfade == 0) 8 else it.crossfade) }
            }
            GoRow(s.sleepTimer, sleepSummary(model)) { model.sleepSheet = true }

            Label(s.account)
            Column(Modifier.padding(horizontal = 16.dp)) {
                if (account.signedIn) {
                    Text(s.signedInNote, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (prefs.accountName.isNotEmpty()) {
                        Text(s.syncedWith(prefs.accountName), fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 8.dp))
                    }
                    library.accountSync?.let {
                        Text(
                            s.lastSynced + ": " + DateUtils.getRelativeTimeSpanString(it).toString(),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilledTonalButton(enabled = !account.busy, onClick = { model.account.sync() }) { Text(s.syncNow) }
                        OutlinedButton(onClick = { model.account.signOut() }) { Text(s.signOut) }
                        if (account.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    }
                    // One address can hold several YouTube Music libraries; this picks another of them.
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TextButton(enabled = !account.asking, onClick = { model.account.askIdentities() }) { Text(s.switchAccount) }
                        if (account.asking) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    }
                } else {
                    Text(s.signInNote, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FilledTonalButton(onClick = { model.open(Screen.SignIn) }, modifier = Modifier.padding(top = 10.dp)) { Text(s.signIn) }
                }
                account.problem?.let {
                    Text(
                        s.issue(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }

            Label(s.storage)
            Column(Modifier.padding(horizontal = 16.dp)) {
                val bytes = remember(library.downloads) { library.downloads.values.sumOf { it.bytes } }
                Text(
                    s.downloadsSize(library.downloads.size, Formatter.formatShortFileSize(context, bytes)),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(enabled = library.downloads.isNotEmpty(), onClick = { model.dialog = Dialog.DeleteDownloads }) {
                        Text(s.deleteAllDownloads)
                    }
                    OutlinedButton(enabled = library.history.isNotEmpty(), onClick = { model.dialog = Dialog.ClearHistory }) {
                        Text(s.clearHistory)
                    }
                }
            }

            Label(s.updates)
            SwitchRow(s.autoUpdate, s.autoUpdateNote, prefs.autoUpdate) { on -> model.settings.update { it.copy(autoUpdate = on) } }
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(enabled = model.updateState != UpdateState.Checking, onClick = { model.checkUpdate(asked = true) }) {
                    Text(s.checkNow)
                }
                when (model.updateState) {
                    UpdateState.Checking -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    UpdateState.UpToDate -> Text(s.upToDate, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    UpdateState.Failed -> Text(s.updateFailed, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    UpdateState.Idle -> {}
                }
            }

            Label(s.about)
            Text(
                s.aboutText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            val version = remember {
                runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: ""
            }
            Text(
                s.version + " " + version, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(
        text, style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 26.dp, bottom = 10.dp),
    )
}

@Composable
private fun <T> Choice(options: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        options.forEachIndexed { i, (value, label) ->
            SegmentedButton(
                selected = value == selected,
                onClick = { onPick(value) },
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
            ) { Text(label, maxLines = 1) }
        }
    }
}

/** A row that leads somewhere, with what is chosen there shown on the right. */
@Composable
private fun GoRow(title: String, value: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Text(
            value, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SwitchRow(title: String, note: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontWeight = FontWeight.Medium)
            Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = on, onCheckedChange = onChange)
    }
}

/**
 * Google's own sign-in page in an in-app web view. Once it lands on music.youtube.com the session
 * cookie is copied for library requests; the password never passes through the app.
 */
@Composable
fun SignInScreen(env: RowEnv) {
    val model = env.model
    SignInPane(env, onBack = { model.back() }, onDone = { if (model.screen == Screen.SignIn) model.back() })
}

/** The sign-in page itself, used from Settings and from the first-run questions. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SignInPane(env: RowEnv, onBack: () -> Unit, onDone: () -> Unit) {
    val model = env.model
    val s = LocalStrings.current
    var progress by remember { mutableStateOf(true) }
    var view by remember { mutableStateOf<WebView?>(null) }
    DisposableEffect(Unit) { onDispose { view?.destroy() } }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(s.signIn, onBack = onBack)
        if (progress) LinearProgressIndicator(Modifier.fillMaxWidth())
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    // Google refuses sign-in from pages that announce themselves as an embedded view.
                    settings.userAgentString = settings.userAgentString.replace("; wv", "")
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(v: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                            progress = true
                        }

                        override fun onPageFinished(v: WebView?, url: String?) {
                            progress = false
                            if (url == null || android.net.Uri.parse(url).host != "music.youtube.com") return
                            val cookie = CookieManager.getInstance().getCookie("https://music.youtube.com")
                            if (model.account.adopt(cookie)) {
                                CookieManager.getInstance().flush()
                                onDone()
                            }
                        }
                    }
                    loadUrl("https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Fmusic.youtube.com%2F")
                    view = this
                }
            },
        )
    }
}

/**
 * Asks which YouTube Music library to sync with, when the sign-in holds more than one: the
 * Google account's own and the brand accounts tied to the same address.
 */
@Composable
fun AccountChooser(env: RowEnv) {
    val model = env.model
    val s = LocalStrings.current
    val account by model.account.state.collectAsStateWithLifecycle()
    LaunchedEffect(account.onlyOne) {
        if (account.onlyOne) {
            model.say(s.onlyOneAccount)
            model.account.clearOnlyOne()
        }
    }
    val choices = account.choices ?: return
    AlertDialog(
        onDismissRequest = { model.account.choose(null) },
        title = { Text(s.chooseAccount) },
        text = {
            Column {
                Text(s.chooseAccountNote, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Column(Modifier.padding(top = 10.dp).heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
                    for (identity in choices) {
                        val current = model.account.isCurrent(identity)
                        Row(
                            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { model.account.choose(identity) }
                                .padding(vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Cover(identity.photo, Modifier.size(46.dp), CircleShape)
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(identity.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    identity.note.ifBlank { if (identity.page == null) s.ownChannel else s.brandAccount },
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (current) Icon(Icons.Rounded.CheckCircle, s.inUse, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = { model.account.choose(null) }) { Text(s.cancel) } },
    )
}
