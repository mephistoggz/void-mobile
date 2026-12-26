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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.flow.first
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import app.nocturne.audio.Blend
import app.nocturne.playback.MixEvent
import app.nocturne.playback.MixMonitor
import app.nocturne.data.Appearance
import kotlin.math.roundToInt

enum class SettingsSection { Account, Appearance, Personalize, Player, Sound, Storage, About }

@Composable
fun SettingsScreen(env: RowEnv, section: SettingsSection? = null) {
    val model = env.model
    val s = LocalStrings.current
    val context = LocalContext.current
    val prefs by model.settings.state.collectAsStateWithLifecycle()
    val library by model.library.state.collectAsStateWithLifecycle()
    val account by model.account.state.collectAsStateWithLifecycle()
    val tr = s.turkish
    val groups = listOf(
        Triple(s.account, if (account.signedIn) prefs.accountName.ifBlank { "YouTube Music" } else s.signIn, Icons.Rounded.AccountCircle),
        Triple(s.appearance, s.theme + "  ·  " + s.language, Icons.Rounded.Palette),
        Triple(if (tr) "Kişiselleştirme" else "Personalization", if (tr) "Simge, widget ve Void Echo" else "App icon, widgets and Void Echo", Icons.Rounded.Widgets),
        Triple(s.playback, if (tr) "Canvas, öneriler ve uyku zamanlayıcısı" else "Canvas, suggestions and sleep timer", Icons.Rounded.PlayCircle),
        Triple(s.sound, if (tr) "Kalite, ekolayzır ve geçişler" else "Quality, equalizer and transitions", Icons.Rounded.GraphicEq),
        Triple(s.storage, if (tr) "İndirilenler ve yerel geçmiş" else "Downloads and local history", Icons.Rounded.Storage),
        Triple(if (tr) "Uygulama bilgisi" else "App info", s.updates + "  ·  " + s.about, Icons.Rounded.Info)
    )
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(section?.let { groups[it.ordinal].first } ?: s.settings, onBack = { model.back() })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            when (section) {
                null -> Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsSection.entries.forEach { item ->
                        val (title, description, icon) = groups[item.ordinal]
                        val colors = MaterialTheme.colorScheme
                        Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
                            .background(colors.surfaceVariant.copy(alpha = 0.38f))
                            .clickable { model.open(Screen.SettingsDetail(item)) }
                            .padding(horizontal = 14.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(40.dp).clip(CircleShape).background(colors.primary.copy(alpha = 0.1f)),
                                contentAlignment = Alignment.Center) { Icon(icon, null, tint = colors.primary) }
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(title, style = MaterialTheme.typography.titleMedium)
                                Text(description, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = colors.onSurfaceVariant)
                        }
                    }
                }
                SettingsSection.Personalize -> Personalize(model, prefs)
                SettingsSection.Appearance -> {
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
                }
                SettingsSection.Player -> {
                    SwitchRow(s.autoplay, s.autoplayNote, prefs.autoplay) { on -> model.settings.update { it.copy(autoplay = on) } }
                    SwitchRow("Canvas", if (s.turkish) "Oynatıcıda kısa, sessiz klipler göster. Mobil veri kullanabilir."
                        else "Show short, silent clips in the player. May use mobile data.", prefs.canvas) { enabled ->
                        model.settings.update { it.copy(canvas = enabled) }
                    }
                    SwitchRow(s.suggestions, s.suggestionsNote, prefs.suggestions) { on -> model.settings.update { it.copy(suggestions = on) } }

                    GoRow(s.sleepTimer, sleepSummary(model)) { model.sleepSheet = true }
                }
                SettingsSection.Sound -> {
                    SoundQuality(model, prefs)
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
                    if (prefs.smartMix && prefs.crossfade > 0) {
                        val mixes by MixMonitor.log.collectAsStateWithLifecycle()
                        var showMixes by remember { mutableStateOf(false) }
                        GoRow(s.recentMixes, s.mixCount(mixes.size)) { showMixes = true }
                        if (showMixes) RecentMixes(mixes, env) { showMixes = false }
                    }
                }
                SettingsSection.Account -> {
                    if (account.signedIn) {
                        SwitchRow(s.readHistory, s.readNote, prefs.readHistory, model.account::readHistory)
                        if (prefs.readHistory) {
                            SwitchRow(s.sendHistory, s.sendNote, prefs.sendHistory, model.account::sharePlays)
                            Column(Modifier.padding(horizontal = 16.dp)) {
                                when {
                                    account.reading -> Text(s.readingHistory)
                                    account.readFailed -> Text(s.historyProblem, color = MaterialTheme.colorScheme.error)
                                    else -> TextButton(onClick = { model.open(Screen.History) }) {
                                        Text(s.readHistory + " · " + s.trackCount(account.history.size))
                                    }
                                }
                                if (account.sendFailed) Text(s.sendProblem, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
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
                            TextButton(enabled = !account.asking, onClick = { model.account.askIdentities() }) { Text(s.switchAccount) }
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
                }
                SettingsSection.Storage -> {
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
                }
                SettingsSection.About -> {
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
    }
}

/** What the smart mix did lately, song by song: the place to look when a transition did not sound as promised. */
@Composable
private fun RecentMixes(mixes: List<MixEvent>, env: RowEnv, onClose: () -> Unit) {
    val s = LocalStrings.current
    val clipboard = LocalClipboardManager.current
    val clock = remember { java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()) }
    fun line(e: MixEvent) = s.mixLine(e.note.style, e.note.tailBpm, e.note.headBpm, e.note.speed, e.note.overlap, e.note.cut, e.note.silence)
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(s.recentMixes) },
        text = {
            if (mixes.isEmpty()) Text(s.recentMixesNone, color = MaterialTheme.colorScheme.onSurfaceVariant)
            else Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                for (e in mixes) {
                    Column(Modifier.padding(vertical = 7.dp)) {
                        Text(
                            clock.format(java.util.Date(e.at)) + "  " + e.from + " → " + e.to,
                            fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                        Text(line(e), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(s.close) } },
        dismissButton = {
            if (mixes.isNotEmpty()) TextButton(onClick = {
                clipboard.setText(AnnotatedString(mixes.joinToString("\n") { clock.format(java.util.Date(it.at)) + " " + it.from + " → " + it.to + ": " + line(it) }))
                env.model.say(s.copied)
            }) { Text(s.copy) }
        },
    )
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
internal fun GoRow(title: String, value: String, onClick: () -> Unit) {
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
    var adopted by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { view?.destroy() } }
    // The page stays open under the account question, the way YouTube puts it right after sign-in,
    // and closes once that is answered or was not needed.
    LaunchedEffect(adopted) {
        if (adopted) {
            model.account.state.first { !it.questioning }
            onDone()
        }
    }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(s.signIn, onBack = onBack)
        if (progress) LinearProgressIndicator(Modifier.fillMaxWidth())
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                WebView(context).apply {
                    // A web view that takes its height from the page gives pages that fill the window no height.
                    layoutParams = android.view.ViewGroup.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    )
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
                            if (adopted || url == null || android.net.Uri.parse(url).host != "music.youtube.com") return
                            val cookie = CookieManager.getInstance().getCookie("https://music.youtube.com")
                            if (model.account.adopt(cookie)) {
                                CookieManager.getInstance().flush()
                                adopted = true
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
 * Asks which YouTube Music account to sync with, laid out like the "Accounts" panel YouTube itself
 * shows after sign-in: the Google account's name and address on top, then each channel with its
 * picture, @name and subscriber line, and a tick on the one in use.
 */
@Composable
fun AccountChooser(env: RowEnv) {
    val model = env.model
    val s = LocalStrings.current
    val palette = LocalPalette.current
    val account by model.account.state.collectAsStateWithLifecycle()
    LaunchedEffect(account.onlyOne) {
        if (account.onlyOne) {
            model.say(s.onlyOneAccount)
            model.account.clearOnlyOne()
        }
    }
    if (!account.questioning) return
    val clipboard = LocalClipboardManager.current
    Dialog(
        onDismissRequest = { if (!account.asking) model.account.choose(null) },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            Modifier.padding(horizontal = 20.dp).widthIn(max = 460.dp).fillMaxWidth()
                .clip(RoundedCornerShape(22.dp)).background(palette.card)
                .border(1.dp, palette.ink.copy(alpha = 0.08f), RoundedCornerShape(22.dp)),
        ) {
            Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { model.account.choose(null) }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, s.back, tint = palette.ink) }
                Text(s.accounts, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = palette.ink)
            }
            HorizontalDivider(color = palette.ink.copy(alpha = 0.12f))
            val choices = account.choices
            when {
                choices != null -> Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                    var owner: String? = null
                    for (identity in choices) {
                        val head = identity.owner + "\n" + identity.email
                        if (head != owner && head.isNotBlank()) {
                            if (owner != null) HorizontalDivider(Modifier.padding(horizontal = 22.dp), color = palette.ink.copy(alpha = 0.12f))
                            Column(Modifier.padding(start = 22.dp, end = 22.dp, top = 18.dp, bottom = 14.dp)) {
                                if (identity.owner.isNotBlank()) Text(identity.owner, color = palette.ink, style = MaterialTheme.typography.bodyLarge)
                                if (identity.email.isNotBlank()) {
                                    Text(identity.email, color = palette.muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 2.dp))
                                }
                            }
                            HorizontalDivider(Modifier.padding(horizontal = 22.dp), color = palette.ink.copy(alpha = 0.12f))
                            owner = head
                        }
                        val marked = model.account.marked(identity)
                        Row(
                            Modifier.fillMaxWidth().clickable { model.account.choose(identity) }
                                .padding(horizontal = 22.dp, vertical = 11.dp).semantics(mergeDescendants = true) {},
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier.size(62.dp).then(
                                    if (marked) Modifier.border(2.dp, palette.accent, CircleShape) else Modifier
                                ).padding(4.dp),
                            ) { Cover(identity.photo, Modifier.fillMaxSize(), CircleShape) }
                            Column(Modifier.weight(1f).padding(start = 14.dp, end = 10.dp)) {
                                Text(
                                    identity.name, color = palette.ink, style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                                val second = identity.handle.ifBlank { if (identity.page == null) s.ownChannel else s.brandAccount }
                                Text(second, color = palette.muted, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (identity.note.isNotBlank()) {
                                    Text(identity.note, color = palette.muted, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            if (marked) Icon(Icons.Rounded.Check, s.inUse, tint = palette.ink, modifier = Modifier.size(26.dp))
                        }
                    }
                    Text(
                        s.accountsNote, color = palette.muted, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 10.dp, bottom = 18.dp),
                    )
                }
                account.askFailed != null -> Column(Modifier.padding(horizontal = 22.dp, vertical = 18.dp)) {
                    Text(s.accountsFailed, color = palette.ink, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        account.askFailed.orEmpty(), color = palette.muted, style = MaterialTheme.typography.bodySmall,
                        maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp),
                    )
                    FilledTonalButton(onClick = { model.account.askAgain() }, modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) { Text(s.retry) }
                    OutlinedButton(onClick = { model.account.choose(null) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Text(s.accountsContinue)
                    }
                    TextButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(account.askFailed.orEmpty()))
                            model.say(s.copied)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(s.accountsDetail) }
                }
                else -> Row(
                    Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 30.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 2.5.dp, color = palette.ink)
                    Text(s.accountsLoading, color = palette.ink, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}
