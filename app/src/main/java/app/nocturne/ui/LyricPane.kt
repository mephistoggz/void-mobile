package app.nocturne.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.nocturne.R
import app.nocturne.net.LyricTranslation
import app.nocturne.net.Lyrics
import kotlinx.coroutines.CancellationException
import java.text.Collator
import java.util.Locale

private fun languageName(code: String, locale: Locale) =
    Locale.forLanguageTag(code).getDisplayName(locale).replaceFirstChar { it.titlecase(locale) }

@Composable
internal fun SyncedLyrics(
    id: String, lines: List<Lyrics.Line>, active: Int?, env: RowEnv,
    translate: suspend (List<Lyrics.Line>, String?, String) -> Map<Int, String> = LyricTranslation::translate,
) {
    val s = LocalStrings.current
    val prefs = env.model.settings
    val locale = remember(s.turkish) { if (s.turkish) Locale.forLanguageTag("tr") else Locale.ENGLISH }
    var enabled by remember(id) { mutableStateOf(false) }
    var pronunciation by remember(id) { mutableStateOf(false) }
    var share by remember(id) { mutableStateOf(false) }
    LaunchedEffect(env.model.widgetShare) {
        if (env.model.widgetShare) { share = true; env.model.widgetShare = false }
    }
    var spoken by remember(id, lines, pronunciation) { mutableStateOf<Map<Int, String>?>(null) }
    val reading = if (s.turkish) "Okunuş" else "Turkish reading"
    val shareLabel = if (s.turkish) "Söz paylaş" else "Share lyrics"
    LaunchedEffect(id, lines, pronunciation) {
        if (pronunciation) {
            try {
                val output = app.nocturne.net.Pronunciation.read(env.model.app, lines)
                if (lines.all { it.text.equals(output[it.id], ignoreCase = true) }) {
                    env.model.say(if (s.turkish) "Bu dil için okunuş bulunamadı" else "Reading unavailable for this language")
                    pronunciation = false
                } else spoken = output
            } catch (e: CancellationException) { throw e }
              catch (_: Exception) { pronunciation = false; env.model.say(s.retry) }
        }
    }
    var choose by rememberSaveable(id) { mutableStateOf(false) }
    var source by rememberSaveable(id) { mutableStateOf<String?>(null) }
    var target by rememberSaveable { mutableStateOf(prefs.value.lyricTarget.ifBlank { locale.language }) }
    var attempt by remember { mutableIntStateOf(0) }
    var status by remember(id, lines, source, target, enabled, attempt) { mutableStateOf<String?>(null) }
    var translated by remember(id, lines, source, target, enabled, attempt) { mutableStateOf<Map<Int, String>?>(null) }
    var failed by remember(id, lines, source, target, enabled, attempt) { mutableStateOf(false) }
    val list = rememberLazyListState()
    LaunchedEffect(enabled, lines, source, target, attempt, id) {
        if (enabled) {
            status = s.translating
            try {
                val result = translate(lines, source, target)
                // Never show a mixture of source and target lyrics on an incomplete response.
                check(result.isNotEmpty() && lines.all { line ->
                    !line.text.any(Char::isLetter) || !result[line.id].isNullOrBlank()
                })
                translated = result
                status = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed = true
                status = when (e) {
                    is LyricTranslation.Limited -> s.translationLimited
                    is LyricTranslation.AlreadyInLanguage -> s.sameLanguage
                    else -> s.translationFailed
                }
            }
        }
    }
    val display = if (pronunciation) spoken else translated
    if (share) LyricShare(env, lines.map { display?.get(it.id) ?: it.text },
        lines.indexOfFirst { it.id == active }.takeIf { it >= 0 }) { share = false }
    LaunchedEffect(active, display, id) {
        if (active != null && !list.isScrollInProgress) list.animateScrollToItem((active - 2).coerceAtLeast(0))
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { choose = true }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.Translate, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (enabled) languageName(target, locale) else s.translate, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(Icons.Rounded.ArrowDropDown, null)
            }
            if (!enabled) TextButton(onClick = { pronunciation = !pronunciation }) {
                Text(if (pronunciation) s.originalLyrics else reading)
            }
            IconButton(onClick = { share = true }) { Icon(Icons.Rounded.Share, shareLabel) }
            if (enabled) {
                if (failed) IconButton(onClick = { attempt++ }) { Icon(Icons.Rounded.Refresh, s.retry) }
                TextButton(onClick = { enabled = false }) { Text(s.originalLyrics) }
            }
        }
        if (pronunciation && spoken == null) LinearProgressIndicator(Modifier.fillMaxWidth())
        status?.let { message ->
            if (!failed) LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(message, Modifier.padding(vertical = 6.dp), style = MaterialTheme.typography.bodySmall)
        }
        LazyColumn(state = list, contentPadding = PaddingValues(vertical = 14.dp), modifier = Modifier.weight(1f)) {
            items(lines, key = { it.id }) { line ->
                // Punctuation and musical cues are not sent to the translator.
                Text(
                    text = display?.get(line.id) ?: line.text,
                    modifier = Modifier.fillMaxWidth().clickable(enabled = line.time != null) {
                        line.time?.let { env.model.player.seek((it * 1000).toLong()) }
                    }.padding(vertical = 9.dp, horizontal = 4.dp),
                    style = if (line.time == null) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall,
                    color = when {
                        line.time == null -> MaterialTheme.colorScheme.onSurface
                        line.id == active -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = .44f)
                    },
                )
            }
        }
    }
    if (choose) LanguagePicker(source, target, locale, { choose = false }) { from, to ->
        source = from
        target = to
        prefs.update { it.copy(lyricTarget = to) }
        pronunciation = false
        enabled = true
        choose = false
        attempt++
    }
}

@Composable
private fun TranslationInfo() {
    val s = LocalStrings.current
    var info by remember { mutableStateOf(false) }
    IconButton(onClick = { info = true }) { Icon(Icons.Rounded.Info, s.about) }
    if (info) AlertDialog(onDismissRequest = { info = false },
        title = {
            Image(painterResource(R.drawable.google_translate_attribution), "Powered by Google Translate",
                Modifier.background(Color.White, RoundedCornerShape(4.dp))
                    .padding(horizontal = 6.dp, vertical = 4.dp).width(176.dp).height(16.dp))
        },
        text = { Text(s.translationNotice + "\n\n" + androidx.compose.ui.res.stringResource(R.string.translation_disclaimer)) },
        confirmButton = { TextButton(onClick = { info = false }) { Text(s.close) } })
}

@Composable
private fun LanguagePicker(
    source: String?, target: String, locale: Locale, dismiss: () -> Unit, apply: (String?, String) -> Unit,
) {
    val s = LocalStrings.current
    var editingSource by rememberSaveable { mutableStateOf(false) }
    var from by rememberSaveable { mutableStateOf(source) }
    var to by rememberSaveable { mutableStateOf(target) }
    var query by rememberSaveable { mutableStateOf("") }
    val languages = remember(locale) {
        val collator = Collator.getInstance(locale)
        LyricTranslation.languages.associateWith { languageName(it, locale) }
            .entries.sortedWith { a, b -> collator.compare(a.value, b.value) }
    }
    val visible = languages.filter { it.value.contains(query.trim(), true) || it.key.equals(query.trim(), true) }
    AlertDialog(onDismissRequest = dismiss, title = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(s.translate, Modifier.weight(1f))
            TranslationInfo()
        }
    }, text = {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                FilterChip(selected = editingSource, onClick = { editingSource = true; query = "" },
                    label = { Text(from?.let { languageName(it, locale) } ?: s.autoDetect, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    modifier = Modifier.weight(1f))
                Text("→")
                FilterChip(selected = !editingSource, onClick = { editingSource = false; query = "" },
                    label = { Text(languageName(to, locale), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    modifier = Modifier.weight(1f))
            }
            OutlinedTextField(query, { query = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(if (editingSource) s.sourceLanguage else s.targetLanguage) },
                leadingIcon = { Icon(Icons.Rounded.Search, null) })
            key(editingSource, query) {
                LazyColumn(Modifier.heightIn(max = 244.dp).weight(1f, fill = false)) {
                    if (editingSource) item {
                        TextButton(onClick = { from = null; editingSource = false; query = "" }) { Text(s.autoDetect) }
                    }
                    items(visible, key = { it.key }) { (code, label) ->
                        Row(Modifier.fillMaxWidth().clickable {
                            if (editingSource) { from = code; editingSource = false } else to = code
                            query = ""
                        }.heightIn(min = 46.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(label, Modifier.weight(1f))
                            if (code == (if (editingSource) from else to)) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            Text(if (from == to) s.sameLanguage else s.translationNotice, Modifier.padding(top = 10.dp),
                style = MaterialTheme.typography.bodySmall)
        }
    }, dismissButton = { TextButton(onClick = dismiss) { Text(s.cancel) } },
        confirmButton = { TextButton(enabled = from != to, onClick = { apply(from, to) }) { Text(s.googleTranslate) } })
}
