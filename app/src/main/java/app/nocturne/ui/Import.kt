package app.nocturne.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import android.webkit.CookieManager
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.remember
import app.nocturne.net.SpotifyPage
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nocturne.data.stamp
import app.nocturne.net.ForeignList
import app.nocturne.net.ForeignSong
import app.nocturne.net.Issue
import app.nocturne.net.Spotify

/** Brings a playlist over from Spotify: by its link, or from a file for long and private lists. */
@Composable
fun ImportScreen(env: RowEnv) {
    val model = env.model
    val s = LocalStrings.current
    val account by model.account.state.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { model.importFile(it) }
    var toAccount by rememberSaveable { mutableStateOf(true) }
    val state = model.importState

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(s.importTitle, onBack = { model.back() })
        when (state) {
            ImportState.Idle, ImportState.Loading, is ImportState.Failed -> Column(
                Modifier.padding(horizontal = 16.dp).verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
            ) {
                // The main way in: the user's own Spotify account, with every list it has.
                val signedIn = remember { SpotifyPage.signedIn(runCatching { CookieManager.getInstance().getCookie(SpotifyPage.HOME) }.getOrNull()) }
                Text(s.spotifySignInNote, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(
                    onClick = { model.open(Screen.Spotify) }, contentPadding = PaddingValues(vertical = 14.dp),
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                ) { Text(if (signedIn || model.spotifyLists.isNotEmpty()) s.spotifyMine else s.spotifySignIn, fontWeight = FontWeight.SemiBold) }
                Text(s.spotifyOther, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 30.dp, bottom = 6.dp))
                Text(s.importNote, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = model.importLink, onValueChange = { model.importLink = it.take(400) }, singleLine = true,
                    label = { Text(s.importHint) },
                    trailingIcon = {
                        if (model.importLink.isEmpty()) {
                            IconButton(onClick = { clipboard.getText()?.text?.let { model.importLink = it.trim().take(400) } }) {
                                Icon(Icons.Rounded.ContentPaste, null)
                            }
                        } else IconButton(onClick = { model.importLink = "" }) { Icon(Icons.Rounded.Close, s.clear) }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { model.fetchImport() }),
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                )
                FilledTonalButton(
                    enabled = state != ImportState.Loading && Spotify.mentions(model.importLink),
                    onClick = { model.fetchImport() }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                ) { Text(s.importFetch) }
                if (state == ImportState.Loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
                if (state is ImportState.Failed) {
                    Text(
                        when {
                            state.empty -> s.importEmptyFile
                            state.kind == Issue.Kind.Offline -> s.issue(Issue.Kind.Offline)
                            else -> s.importFailed
                        },
                        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
                Text(
                    s.importFileNote, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 28.dp),
                )
                OutlinedButton(
                    enabled = state != ImportState.Loading,
                    onClick = { picker.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel", "application/octet-stream")) },
                    modifier = Modifier.padding(top = 10.dp),
                ) { Text(s.importFile) }
            }

            is ImportState.Found -> FoundList(state.list, env, account.signedIn, toAccount, { toAccount = it })

            is ImportState.Matching -> Column(Modifier.padding(horizontal = 16.dp)) {
                ListHead(state.list, env)
                val total = state.list.songs.size
                LinearProgressIndicator(
                    progress = { if (total == 0) 0f else state.done.toFloat() / total },
                    modifier = Modifier.fillMaxWidth().padding(top = 22.dp),
                )
                Text(
                    if (state.done >= total) s.working else s.importProgress(state.done, total),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp),
                )
                TextButton(onClick = { model.resetImport() }, modifier = Modifier.padding(top = 6.dp)) { Text(s.stop) }
            }

            is ImportState.Done -> LazyColumn(contentPadding = ListBottomPadding, modifier = Modifier.fillMaxSize()) {
                item {
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        Text(state.name, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (state.found == 0) s.importNothing else s.importDone(state.found, state.total),
                            style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 8.dp),
                        )
                        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            state.open?.let { made ->
                                Button(onClick = {
                                    model.back()
                                    model.resetImport()
                                    model.select(Tab.Library)
                                    model.open(made)
                                }) { Text(s.openList) }
                            }
                            OutlinedButton(onClick = { model.resetImport() }) { Text(s.importAnother) }
                        }
                        if (state.missed.isNotEmpty()) {
                            Text(s.importMissed, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 26.dp, bottom = 4.dp))
                        }
                    }
                }
                itemsIndexed(state.missed) { _, song -> SongLine(song) }
            }
        }
    }
}

@Composable
private fun ListHead(list: ForeignList, env: RowEnv) {
    val s = LocalStrings.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Cover(list.cover, Modifier.size(84.dp), MaterialTheme.shapes.medium)
        Column(Modifier.padding(start = 14.dp)) {
            Text(list.name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOf(list.owner, s.songCount(list.songs.size)).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun FoundList(list: ForeignList, env: RowEnv, signedIn: Boolean, toAccount: Boolean, setToAccount: (Boolean) -> Unit) {
    val model = env.model
    val s = LocalStrings.current
    LazyColumn(contentPadding = ListBottomPadding, modifier = Modifier.fillMaxSize()) {
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                ListHead(list, env)
                if (list.cut) {
                    Text(
                        s.importCut(Spotify.PAGE_LIMIT), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 14.dp),
                    )
                }
                if (signedIn) {
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(s.importToYouTube, modifier = Modifier.weight(1f).padding(end = 12.dp))
                        Switch(checked = toAccount, onCheckedChange = setToAccount)
                    }
                }
                Row(Modifier.padding(top = 12.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { model.runImport(list, toAccount && signedIn) }) { Text(s.importStart) }
                    OutlinedButton(onClick = { model.resetImport() }) { Text(s.cancel) }
                }
            }
        }
        itemsIndexed(list.songs) { _, song -> SongLine(song) }
    }
}

@Composable
private fun SongLine(song: ForeignSong) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
            if (song.artists.isNotBlank()) {
                Text(
                    song.artists, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (song.duration > 0) {
            Text(
                stamp(song.duration), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 12.dp),
            )
        }
    }
}
