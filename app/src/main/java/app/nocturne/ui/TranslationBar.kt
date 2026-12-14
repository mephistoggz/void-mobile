package app.nocturne.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.semantics.Role
import app.nocturne.net.TranslationPlan
import com.google.mlkit.nl.translate.TranslateLanguage
import java.text.Collator
import java.util.Locale
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.nocturne.R
import app.nocturne.data.Track
import app.nocturne.net.Lyrics
import app.nocturne.net.LyricTranslations
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class Operation { Lookup, File, Translate, Clear, Hide }
private class Request(val op: Operation, val uri: Uri? = null, val manual: Boolean = false)

/** Scoped by the recording and the exact set of cues in LyricsPane. */
@Composable
internal fun TranslationBar(track: Track, lines: List<Lyrics.Line>): LyricTranslations.Result? {
    val s = LocalStrings.current
    val context = LocalContext.current.applicationContext
    val prefs = remember { context.getSharedPreferences("lyric_translations", 0) }
    val supported = remember { TranslateLanguage.getAllLanguages() }
    val locale = remember(s.turkish) { Locale.forLanguageTag(if (s.turkish) "tr" else "en") }
    var target by remember {
        mutableStateOf(TranslationPlan.targetLanguage(prefs.getString("target", null),
            TranslateLanguage.fromLanguageTag(Locale.getDefault().toLanguageTag()) ?: "", supported))
    }
    var selecting by remember { mutableStateOf(false) }
    val label = remember(target, locale) { languageLabel(target, locale) }
    if (selecting) {
        LanguagePicker(supported, locale, target, { selecting = false }) { selected ->
            prefs.edit().putString("target", selected).apply()
            target = selected
            selecting = false
        }
    }
    // Drop the previous result and cancel the old job before showing another language.
    return key(target) { TranslationControls(track, lines, target, label) { selecting = true } }
}

private fun languageLabel(code: String, locale: Locale): String =
    Locale.forLanguageTag(code).getDisplayLanguage(locale).ifBlank { code }
        .replaceFirstChar { it.titlecase(locale) }

@Composable
private fun LanguagePicker(
    supported: List<String>, locale: Locale, target: String,
    dismiss: () -> Unit, select: (String) -> Unit,
) {
    val s = LocalStrings.current
    var query by remember { mutableStateOf("") }
    val languages = remember(supported, locale) {
        val order = Collator.getInstance(locale)
        supported.map { code ->
            Triple(code, languageLabel(code, locale), languageLabel(code, Locale.forLanguageTag(code)))
        }.sortedWith { a, b -> order.compare(a.second, b.second) }
    }
    val matches = remember(query, languages) {
        val q = query.trim()
        languages.filter { (code, name, native) ->
            name.contains(q, true) || native.contains(q, true) || code.equals(q, true)
        }
    }
    AlertDialog(onDismissRequest = dismiss, title = { Text(s.targetLanguage) }, text = {
        Column {
            OutlinedTextField(query, { query = it }, singleLine = true,
                placeholder = { Text(s.findLanguage) }, modifier = Modifier.fillMaxWidth())
            if (matches.isEmpty()) Text(s.languageMissing, Modifier.padding(vertical = 16.dp))
            val state = rememberLazyListState()
            LaunchedEffect(query) { state.scrollToItem(0) }
            LazyColumn(Modifier.heightIn(max = 340.dp), state = state) {
                items(matches, key = { it.first }) { (code, name, native) ->
                    Row(Modifier.fillMaxWidth().clickable(role = Role.RadioButton) { select(code) }
                        .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                            Text(name, style = MaterialTheme.typography.bodyLarge)
                            if (name != native) Text(native, style = MaterialTheme.typography.bodySmall)
                        }
                        RadioButton(selected = code == target, onClick = null)
                    }
                }
            }
        }
    }, confirmButton = { TextButton(onClick = dismiss) { Text(s.close) } })
}

@Composable
private fun TranslationControls(
    track: Track, lines: List<Lyrics.Line>, target: String, label: String, choose: () -> Unit,
): LyricTranslations.Result? {
    val s = LocalStrings.current
    val context = LocalContext.current.applicationContext
    val prefs = remember { context.getSharedPreferences("lyric_translations", 0) }
    val engine = remember { LyricTranslations(context, track, lines, target) }
    var folder by remember { mutableStateOf(prefs.getString("folder", null)?.let(Uri::parse)) }
    var request by remember { mutableStateOf(Request(Operation.Lookup)) }
    var open by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<LyricTranslations.Result?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) request = Request(Operation.File, uri)
    }
    fun changeFolder(uri: Uri?) {
        val old = folder
        val read = Intent.FLAG_GRANT_READ_URI_PERMISSION
        try {
            if (uri != null) context.contentResolver.takePersistableUriPermission(uri, read)
            prefs.edit().putString("folder", uri?.toString()).apply()
            folder = uri
            if (old != null && old != uri) runCatching {
                context.contentResolver.releasePersistableUriPermission(old, read)
            }
            request = Request(Operation.Lookup)
        } catch (_: SecurityException) {
            message = s.fileError
        }
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) {
        if (it != null) changeFolder(it)
    }
    val action = request
    LaunchedEffect(action) {
        busy = true
        message = null
        try {
            val tree = folder
            result = withContext(Dispatchers.IO) {
                when (action.op) {
                    Operation.Lookup -> engine.lookup(tree)
                    Operation.File -> engine.importFile(requireNotNull(action.uri))
                    Operation.Translate -> engine.translate()
                    Operation.Clear -> { engine.forget(); null }
                    Operation.Hide -> null
                }
            }
            if (action.op == Operation.Lookup && result == null && (tree != null || action.manual)) message = s.noTranslation
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            message = when (e) {
                is LyricTranslations.SameLanguage -> s.sameLyricLanguage
                is LyricTranslations.Unsupported -> s.unsupportedLyrics
                is LyricTranslations.Mismatch -> s.lyricsMismatch
                is LyricTranslations.DownloadFailed -> s.modelUnavailable
                else -> if (action.op == Operation.Translate) s.translationError else s.fileError
            }
        } finally {
            busy = false
        }
    }
    val shown = result
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (shown?.automatic == true) TranslateBadge()
        Text(
            message ?: when {
                busy -> s.translationWorking
                shown == null -> "${s.translationMenu} · $label"
                shown.automatic -> label
                else -> "${s.readyTranslation} · $label"
            },
            modifier = Modifier.weight(1f).clickable { choose() }.padding(horizontal = 6.dp, vertical = 10.dp),
            style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
            color = if (message != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
        Box {
            IconButton(onClick = { open = true }) {
                Icon(Icons.Rounded.Translate, s.translationMenu,
                    tint = if (shown == null) LocalContentColor.current else MaterialTheme.colorScheme.primary)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.width(288.dp)) {
                @Composable fun option(label: String, run: () -> Unit) {
                    DropdownMenuItem(text = { Text(label) }, onClick = { open = false; run() })
                }
                option("${s.targetLanguage} · $label", choose)
                if (busy || shown != null) option(if (busy) s.cancel else s.hideTranslation) {
                    request = Request(Operation.Hide)
                }
                if (!busy) {
                    option(s.searchTranslation) { request = Request(Operation.Lookup, manual = true) }
                    option(s.fileTranslation) { picker.launch(arrayOf("*/*")) }
                    option(s.folderTranslation) { folderPicker.launch(null) }
                    if (folder != null) option(s.unlinkTranslation) { changeFolder(null) }
                    if (shown == null) option(s.autoTranslation) { request = Request(Operation.Translate) }
                    if (shown != null) option(s.forgetTranslation) { request = Request(Operation.Clear) }
                    HorizontalDivider()
                    Text(s.translationHelp(target), Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
    return shown
}

@Composable
private fun TranslateBadge() {
    Row(Modifier.background(Color.White, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text("Powered by ", color = Color.DarkGray, style = MaterialTheme.typography.labelSmall)
        Image(painterResource(R.drawable.translation_google), "Google", Modifier.width(46.dp).height(15.dp))
        Text(" Translate", color = Color.DarkGray, style = MaterialTheme.typography.labelSmall)
    }
}
