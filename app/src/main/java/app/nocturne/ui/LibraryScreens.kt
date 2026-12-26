package app.nocturne.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.HideImage
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nocturne.data.AccountList
import app.nocturne.data.Playlist
import app.nocturne.data.RecentList
import app.nocturne.data.Shelf
import app.nocturne.data.Track
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@Composable
fun LibraryScreen(env: RowEnv) {
    val model = env.model
    val s = LocalStrings.current
    val library by model.library.state.collectAsStateWithLifecycle()
    val account by model.account.state.collectAsStateWithLifecycle()
    val historySize = remember(library.history, library.tracks, account.history, account.older) {
        library.listeningHistory(account.history, account.older.orEmpty()).size
    }
    val shelves = remember(library.lists, library.accountLists, library.listOrder, account.signedIn) {
        library.shelves(account.signedIn)
    }
    // Playlists from the phone and from the account live in one list, in the order the user drags them into.
    val order = rememberDragOrder(shelves) { it.id }
    val list = rememberLazyListState()
    val reorder = rememberReorderableLazyListState(list) { from, to -> order.move(from.key, to.key) }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(s.library, onBack = null) {
            IconButton(onClick = { model.open(Screen.Settings) }) { Icon(Icons.Rounded.Settings, s.settings) }
        }
        LazyColumn(state = list, contentPadding = ListBottomPadding, modifier = Modifier.fillMaxSize()) {
            item(key = "tiles") {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Shortcut(Icons.Rounded.Favorite, s.favorites, s.trackCount(library.favorites.size), Modifier.weight(1f)) {
                            model.open(Screen.Favorites)
                        }
                        Shortcut(Icons.Rounded.Download, s.downloads, s.trackCount(library.downloads.size), Modifier.weight(1f)) {
                            model.open(Screen.Downloads)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Shortcut(Icons.Rounded.History, s.history, s.trackCount(historySize), Modifier.weight(1f)) {
                            model.open(Screen.History)
                        }
                        Shortcut(Icons.Rounded.AudioFile, s.localFiles, s.trackCount(library.localFiles.size), Modifier.weight(1f)) {
                            model.open(Screen.LocalFiles)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Shortcut(Icons.Rounded.AutoAwesome, s.recapShort, s.recapTile, Modifier.weight(1f)) { model.showRecap = true }
                        Shortcut(Icons.Rounded.SwapHoriz, "Spotify", s.importTile, Modifier.weight(1f)) { model.openImport() }
                    }
                }
            }
            item(key = "lists") {
                SectionTitle(s.playlists) {
                    if (account.signedIn) {
                        if (account.busy || model.creating) CircularProgressIndicator(Modifier.padding(12.dp).size(20.dp), strokeWidth = 2.dp)
                        else IconButton(onClick = { model.account.sync() }) { Icon(Icons.Rounded.Sync, s.syncNow) }
                    }
                    IconButton(onClick = { model.dialog = Dialog.NewPlaylist() }) { Icon(Icons.Rounded.Add, s.newPlaylist) }
                }
                account.problem?.let {
                    Text(
                        s.issue(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                    )
                }
            }
            items(order.items, key = { it.id }) { shelf ->
                ReorderableItem(reorder, key = shelf.id) { dragging ->
                    val (cover, tint) = shelfArt(shelf, env)
                    val local = shelf.local
                    val count = s.trackCount(shelf.count)
                    ListRow(
                        cover, tint, if (local?.starter != null) s.mixName(shelf.name) else shelf.name,
                        // Where a list lives only matters once there are two places it could be.
                        if (!account.signedIn) count else count + " · " + if (local != null) s.onThisPhone else s.youtubeMusic,
                        dragging,
                        grip = {
                            if (order.items.size > 1) Grip(picked = {}, dropped = {
                                val shown = order.items.map { it.id }
                                model.library.reorderLists(shown + model.library.data.listOrder.filter { it !in shown })
                            })
                        },
                    ) { model.open(if (local != null) Screen.LocalList(shelf.id) else Screen.AccountPlaylist(shelf.id)) }
                }
            }
            if (!account.signedIn) {
                item(key = "signin") {
                    val palette = LocalPalette.current
                    Column(
                        Modifier.padding(horizontal = 16.dp, vertical = 14.dp).fillMaxWidth().clip(MaterialTheme.shapes.medium)
                            .background(palette.card.copy(alpha = 0.72f))
                            .border(1.dp, palette.ink.copy(alpha = 0.06f), MaterialTheme.shapes.medium).padding(16.dp)
                    ) {
                        Text(s.youtubeMusic, fontWeight = FontWeight.SemiBold)
                        Text(
                            s.signInNote, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        FilledTonalButton(onClick = { model.open(Screen.SignIn) }, modifier = Modifier.padding(top = 12.dp)) {
                            Text(s.signIn)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ListRow(
    cover: Any?, tint: Color?, title: String, subtitle: String, lifted: Boolean,
    grip: @Composable () -> Unit, onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val back by animateColorAsState(if (lifted) palette.card else Color.Transparent, label = "lift")
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(MaterialTheme.shapes.medium).background(back)
            .clickable(onClick = onClick).padding(start = 8.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(cover, Modifier.size(56.dp), tint = tint)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        grip()
    }
}

/** Play, shuffle and download for a whole page of songs. */
@Composable
internal fun PlayRow(tracks: List<Track>, env: RowEnv, canDownload: Boolean, from: RecentList? = null, centered: Boolean = false) {
    val model = env.model
    val s = LocalStrings.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp, if (centered) Alignment.CenterHorizontally else Alignment.Start),
    ) {
        if (centered && canDownload && tracks.any { it.video != null }) {
            FilledTonalIconButton(onClick = { model.download(tracks) }) { Icon(Icons.Rounded.Download, s.downloadAll) }
        }
        Button(onClick = { model.play(tracks, 0, shuffle = false, from = from) }, contentPadding = PaddingValues(horizontal = 24.dp, vertical = 11.dp)) {
            Icon(Icons.Rounded.PlayArrow, null)
            Text(s.play, Modifier.padding(start = 6.dp))
        }
        FilledTonalIconButton(onClick = { model.shufflePlay(tracks, from) }) { Icon(Icons.Rounded.Shuffle, s.shuffle) }
        if (!centered) {
            if (canDownload && tracks.any { it.video != null }) {
                FilledTonalIconButton(onClick = { model.download(tracks) }) { Icon(Icons.Rounded.Download, s.downloadAll) }
            }
            Text(
                s.trackCount(tracks.size), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f).padding(start = 4.dp),
            )
        }
    }
}

/** Favorites, history, downloads and phone files share this page. */
@Composable
private fun TrackListPage(
    title: String,
    tracks: List<Track>,
    env: RowEnv,
    empty: String,
    prefix: String,
    target: (Int, Track) -> MenuTarget = { _, t -> MenuTarget(t) },
    canDownload: Boolean = true,
    actions: @Composable () -> Unit = {},
    footer: (@Composable () -> Unit)? = null,
) {
    val model = env.model
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title, onBack = { model.back() }) { actions() }
        LazyColumn(state = rememberLazyListState(), contentPadding = ListBottomPadding, modifier = Modifier.fillMaxSize()) {
            if (tracks.isNotEmpty()) {
                item(key = "actions") { PlayRow(tracks, env, canDownload) }
                trackItems(tracks, env, prefix, target)
            } else item(key = "empty") { EmptyNote(empty) }
            if (footer != null) item(key = "footer") { footer() }
        }
    }
}

@Composable
fun FavoritesScreen(env: RowEnv) {
    val s = LocalStrings.current
    val library by env.model.library.state.collectAsStateWithLifecycle()
    val tracks = remember(library.favorites, library.tracks) { library.resolve(library.favorites) }
    TrackListPage(s.favorites, tracks, env, s.nothingHere, "fav")
}

@Composable
fun HistoryScreen(env: RowEnv) {
    val s = LocalStrings.current
    val model = env.model
    val library by model.library.state.collectAsStateWithLifecycle()
    val account by model.account.state.collectAsStateWithLifecycle()
    val prefs by model.settings.state.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(account.history) {
        if (account.history.isNotEmpty()) model.account.extendHistory()
    }
    val tracks = remember(library.history, library.tracks, account.history, account.older) {
        library.listeningHistory(account.history, account.older.orEmpty())
    }
    val empty = when {
        account.reading -> s.readingHistory
        account.readFailed -> s.historyProblem
        else -> s.nothingHere
    }
    TrackListPage(s.history, tracks, env, empty, "hist", actions = {
        IconButton(onClick = { model.open(Screen.FlowHistory) }) { Icon(Icons.Rounded.History, s.flowHistory) }
        if (account.signedIn && prefs.readHistory && !account.reading) {
            IconButton(onClick = { model.account.sync() }) { Icon(Icons.Rounded.Sync, s.syncNow) }
        }
        if (library.history.isNotEmpty()) {
            IconButton(onClick = { model.dialog = Dialog.ClearHistory }) { Icon(Icons.Rounded.DeleteSweep, s.clearHistory) }
        }
    })
}

@Composable
fun DownloadsScreen(env: RowEnv) {
    val s = LocalStrings.current
    val model = env.model
    val library by model.library.state.collectAsStateWithLifecycle()
    // What is still coming down is listed first, then finished songs with the newest on top.
    val tracks = remember(library.downloads, library.tracks, env.active.keys) {
        val pending = env.active.keys.filter { it !in library.downloads }
        val done = library.downloads.values.sortedByDescending { it.at }.map { it.id }
        library.resolve(pending + done)
    }
    TrackListPage(s.downloads, tracks, env, s.downloadsEmpty, "dl", canDownload = false, actions = {
        if (library.downloads.isNotEmpty()) {
            IconButton(onClick = { model.dialog = Dialog.DeleteDownloads }) { Icon(Icons.Rounded.DeleteSweep, s.deleteAllDownloads) }
        }
    })
}

@Composable
fun LocalFilesScreen(env: RowEnv) {
    val s = LocalStrings.current
    val model = env.model
    val library by model.library.state.collectAsStateWithLifecycle()
    val tracks = remember(library.localFiles, library.tracks) { library.resolve(library.localFiles) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { model.importFiles(it) }
    TrackListPage(
        s.localFiles, tracks, env, s.nothingHere, "file", canDownload = false,
        target = { _, t -> MenuTarget(t, removable = true) },
        actions = { IconButton(onClick = { picker.launch(arrayOf("audio/*")) }) { Icon(Icons.Rounded.Add, s.addFiles) } },
        footer = {
            FilledTonalButton(onClick = { picker.launch(arrayOf("audio/*")) }, modifier = Modifier.padding(16.dp)) {
                Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                Text(s.addFiles, Modifier.padding(start = 8.dp))
            }
        },
    )
}

/** One song of a playlist, with a key that stays the same while the song is dragged about. */
private class Entry(val key: String, val track: Track)

private fun entries(tracks: List<Track>): List<Entry> {
    // A YouTube playlist may hold the same song twice, so the song's id alone is not enough.
    val seen = HashMap<String, Int>()
    return tracks.map { t ->
        val base = t.setId ?: t.id
        val n = (seen[base] ?: 0) + 1
        seen[base] = n
        Entry(if (n == 1) "t:$base" else "t:$base#$n", t)
    }
}

/**
 * A playlist's own page, the same for lists kept on the phone and lists in the account: its cover,
 * which the user can replace with a picture of their own, and its songs, which can be dragged into
 * a new order.
 */
@Composable
private fun PlaylistPage(
    shelf: Shelf,
    tracks: List<Track>,
    env: RowEnv,
    canReorder: Boolean,
    canDelete: Boolean,
    target: (Track) -> MenuTarget,
    onReorder: (from: Int, to: Int, order: List<Track>) -> Unit,
) {
    val model = env.model
    val s = LocalStrings.current
    val palette = LocalPalette.current
    val library by model.library.state.collectAsStateWithLifecycle()
    val account by model.account.state.collectAsStateWithLifecycle()
    val local = shelf.local
    val name = if (local?.starter != null) s.mixName(shelf.name) else shelf.name
    val ownCover = library.listCovers[shelf.id] != null
    val (cover, tint) = shelfArt(shelf, env)
    val from = RecentList(if (local != null) "local" else "account", shelf.id, name)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { model.chooseCover(shelf.id, it) }
    val pick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }

    val source = remember(tracks) { entries(tracks) }
    val order = rememberDragOrder(source) { it.key }
    val list = rememberLazyListState()
    val reorder = rememberReorderableLazyListState(list) { a, b -> order.move(a.key, b.key) }
    val playable = order.items.map { it.track }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("", onBack = { model.back() }) {
            var open by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { open = true }) { Icon(Icons.Rounded.MoreVert, s.more) }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    DropdownMenuItem(
                        text = { Text(s.chooseCover) }, leadingIcon = { Icon(Icons.Rounded.Image, null) },
                        onClick = { open = false; pick() },
                    )
                    if (ownCover) {
                        DropdownMenuItem(
                            text = { Text(s.removeCover) }, leadingIcon = { Icon(Icons.Rounded.HideImage, null) },
                            onClick = { open = false; model.clearCover(shelf.id) },
                        )
                    }
                    if (local != null) {
                        DropdownMenuItem(
                            text = { Text(s.rename) }, leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                            onClick = { open = false; model.dialog = Dialog.Rename(local) },
                        )
                    }
                    if (canDelete) {
                        DropdownMenuItem(
                            text = { Text(s.delete) }, leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                            onClick = {
                                open = false
                                model.dialog = if (local != null) Dialog.DeletePlaylist(local) else Dialog.DeletePlaylist(account = shelf.account)
                            },
                        )
                    }
                }
            }
        }
        if (model.deleting) LinearProgressIndicator(Modifier.fillMaxWidth())
        LazyColumn(state = list, contentPadding = ListBottomPadding, modifier = Modifier.fillMaxSize()) {
            item(key = "head") {
                Column(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(contentAlignment = Alignment.Center) {
                        // Light spilling past the cover's upper right corner, as it does past the disc of the icon.
                        Canvas(Modifier.size(260.dp)) {
                            val c = Offset(size.width * 0.62f, size.height * 0.38f)
                            drawCircle(
                                Brush.radialGradient(
                                    0f to (tint ?: palette.glow).copy(alpha = 0.34f * (0.5f + 0.5f * palette.aura)),
                                    1f to Color.Transparent, center = c, radius = size.width * 0.5f,
                                ),
                                size.width * 0.5f, c,
                            )
                        }
                        Box {
                            Cover(cover, Modifier.size(196.dp).clickable(onClickLabel = s.chooseCover, onClick = pick), MaterialTheme.shapes.large, tint)
                            Box(
                                Modifier.align(Alignment.BottomEnd).padding(8.dp).size(34.dp).clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.55f)).clickable(onClick = pick),
                                contentAlignment = Alignment.Center,
                            ) { Icon(Icons.Rounded.Image, s.chooseCover, tint = Color.White, modifier = Modifier.size(18.dp)) }
                        }
                    }
                    Text(
                        name, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, maxLines = 2,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 24.dp),
                    )
                    val count = s.trackCount(tracks.size)
                    Text(
                        if (!account.signedIn) count else count + " · " + if (local != null) s.onThisPhone else s.youtubeMusic,
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    if (tracks.isNotEmpty()) PlayRow(playable, env, canDownload = true, from = from, centered = true)
                }
            }
            if (tracks.isEmpty()) item(key = "empty") { EmptyNote(s.nothingHere) }
            items(order.items, key = { it.key }, contentType = { "track" }) { entry ->
                ReorderableItem(reorder, key = entry.key, enabled = canReorder) { dragging ->
                    val back by animateColorAsState(if (dragging) palette.card else Color.Transparent, label = "lift")
                    TrackRow(
                        entry.track, env,
                        onClick = { model.play(playable, order.indexOf(entry.key), from = from) },
                        onMenu = { model.menu = target(entry.track) },
                        modifier = Modifier.padding(horizontal = 6.dp).clip(MaterialTheme.shapes.medium).background(back),
                        handle = if (!canReorder) null else {
                            {
                                Grip(picked = { order.held = entry.key }, dropped = {
                                    val start = source.indexOfFirst { it.key == order.held }
                                    val end = order.indexOf(order.held)
                                    order.held = null
                                    if (start >= 0 && end >= 0 && start != end) onReorder(start, end, order.items.map { it.track })
                                })
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun LocalListScreen(screen: Screen.LocalList, env: RowEnv) {
    val model = env.model
    val library by model.library.state.collectAsStateWithLifecycle()
    val list: Playlist? = library.lists.firstOrNull { it.id == screen.id }
    if (list == null) {
        Column { ScreenHeader("", onBack = { model.back() }) }
        return
    }
    val tracks = remember(list.ids, library.tracks) { library.resolve(list.ids) }
    PlaylistPage(
        Shelf(list.id, list.name, list.ids.size, local = list), tracks, env,
        canReorder = tracks.size > 1, canDelete = true,
        target = { MenuTarget(it, listId = list.id) },
        onReorder = { _, _, order -> model.library.orderPlaylist(list.id, order.map { it.id }) },
    )
}

@Composable
fun AccountListScreen(screen: Screen.AccountPlaylist, env: RowEnv) {
    val model = env.model
    val library by model.library.state.collectAsStateWithLifecycle()
    val account by model.account.state.collectAsStateWithLifecycle()
    val list: AccountList? = library.accountLists?.firstOrNull { it.id == screen.id }
    if (list == null) {
        Column { ScreenHeader("", onBack = { model.back() }) }
        return
    }
    PlaylistPage(
        Shelf(list.id, list.name, list.tracks.size, account = list), list.tracks, env,
        // Read through the state so the answer follows signing in and out.
        canReorder = account.signedIn && model.account.canReorder(list),
        canDelete = account.signedIn && model.account.canRemove(list),
        target = { MenuTarget(it, accountList = list) },
        onReorder = { from, to, _ -> model.account.move(list, from, to) },
    )
}

@Composable
internal fun FlowHistoryScreen(env: RowEnv) {
    val s = LocalStrings.current
    val data by env.model.library.state.collectAsStateWithLifecycle()
    val tracks = remember(data.previewIds, data.tracks) { data.resolve(data.previewIds) }
    var confirm by remember { mutableStateOf(false) }
    TrackListPage(s.flowHistory, tracks, env, s.nothingHere, "flow-history", actions = {
        if (tracks.isNotEmpty()) IconButton(onClick = { confirm = true }) { Icon(Icons.Rounded.DeleteSweep, s.clearHistory) }
    })
    if (confirm) androidx.compose.material3.AlertDialog(onDismissRequest = { confirm = false },
        title = { Text(if (s.turkish) "Akış geçmişi silinsin mi?" else "Clear Flow history?") },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { env.model.library.clearPreviews(); confirm = false }) { Text(s.clearHistory) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { confirm = false }) { Text(s.close) } })
}
