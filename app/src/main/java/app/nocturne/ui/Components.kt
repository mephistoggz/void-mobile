package app.nocturne.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nocturne.data.DownloadEntry
import app.nocturne.data.Shelf
import app.nocturne.data.StarterMix
import app.nocturne.data.Track
import app.nocturne.data.stamp
import app.nocturne.download.Downloads
import app.nocturne.net.Link
import coil.compose.AsyncImage

val LocalModel = staticCompositionLocalOf<AppModel> { error("no model") }

/** Space the mini player and navigation bar never cover; lists add it so their last row can scroll clear. */
val ListBottomPadding = PaddingValues(bottom = 24.dp)

/**
 * Artwork, or the app's own mark while there is none: a small eclipse, lit in [tint] when the
 * list has a colour of its own.
 */
@Composable
fun Cover(
    model: Any?,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.small,
    tint: Color? = null,
) {
    val palette = LocalPalette.current
    Box(
        modifier.clip(shape).background(Brush.linearGradient(listOf(palette.card, palette.panel))),
        contentAlignment = Alignment.Center,
    ) {
        Eclipse(
            Modifier.fillMaxSize(), glow = tint ?: palette.glow, strength = if (tint != null) 1f else 0.7f,
        )
        if (model != null) {
            AsyncImage(model = model, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

/** What a list of rows needs to know about the rest of the app, collected once per screen. */
class RowEnv(
    val model: AppModel,
    val downloaded: Map<String, DownloadEntry>,
    val active: Map<String, Downloads.State>,
    val currentId: String?,
    val playing: Boolean,
) {
    fun cover(track: Track): Any? =
        (if (track.id in downloaded) model.downloads.coverFor(track.id) else null) ?: track.coverUrl
}

@Composable
fun rememberRowEnv(): RowEnv {
    val model = LocalModel.current
    val library by model.library.state.collectAsStateWithLifecycle()
    val active by model.downloads.active.collectAsStateWithLifecycle()
    val now by model.player.state.collectAsStateWithLifecycle()
    return RowEnv(model, library.downloads, active, now.current?.id, now.playing)
}

@Composable
fun TrackRow(
    track: Track,
    env: RowEnv,
    onClick: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
    handle: (@Composable () -> Unit)? = null,
    quickAdd: Boolean = false,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val current = env.currentId == track.id
    val cover = remember(track.id, track.cover, track.id in env.downloaded) { env.cover(track) }
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Cover(cover, Modifier.size(50.dp))
            if (current) {
                Box(
                    Modifier.size(50.dp).clip(MaterialTheme.shapes.small).background(Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.GraphicEq, null, tint = MaterialTheme.colorScheme.primary) }
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                track.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge, fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
                color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                when (val state = env.active[track.id]) {
                    is Downloads.State.Running -> CircularProgressIndicator(
                        progress = { state.progress }, strokeWidth = 2.dp,
                        modifier = Modifier.padding(end = 6.dp).size(13.dp),
                    )
                    Downloads.State.Queued -> SmallMark(Icons.Rounded.Schedule, MaterialTheme.colorScheme.onSurfaceVariant)
                    Downloads.State.Failed -> SmallMark(Icons.Rounded.ErrorOutline, MaterialTheme.colorScheme.error)
                    null -> if (track.id in env.downloaded) SmallMark(Icons.Rounded.DownloadDone, MaterialTheme.colorScheme.primary)
                }
                Text(
                    listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" • "),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (trailing != null) trailing() else {
            // A row that can be dragged gives the room the length took to its grip.
            if (quickAdd) {
                IconButton(onClick = { env.model.dialog = Dialog.AddTo(listOf(track)) }) {
                    Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, LocalStrings.current.addToPlaylist,
                        tint = MaterialTheme.colorScheme.primary)
                }
            } else if (track.duration > 0 && handle == null) {
                Text(
                    stamp(track.duration), style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onMenu) {
                Icon(Icons.Rounded.MoreVert, LocalStrings.current.more, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            handle?.invoke()
        }
    }
}

@Composable
private fun SmallMark(icon: ImageVector, tint: Color) {
    Icon(icon, null, tint = tint, modifier = Modifier.padding(end = 5.dp).size(14.dp))
}

/** Track rows for a lazy list. Keys include the position because a playlist may repeat a song. */
fun LazyListScope.trackItems(
    tracks: List<Track>,
    env: RowEnv,
    prefix: String,
    target: (Int, Track) -> MenuTarget = { _, t -> MenuTarget(t) },
    quickAdd: Boolean = false,
    onPlay: (Int) -> Unit = { env.model.play(tracks, it) },
) {
    itemsIndexed(tracks, key = { i, t -> "$prefix/$i/${t.id}" }, contentType = { _, _ -> "track" }) { i, track ->
        TrackRow(track, env, quickAdd = quickAdd, onClick = { onPlay(i) }, onMenu = { env.model.menu = target(i, track) })
    }
}

@Composable
fun LinkCard(link: Link, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val round = link.id.startsWith("UC")
    Column(modifier.width(140.dp).clip(MaterialTheme.shapes.medium).clickable(onClick = onClick).padding(4.dp)) {
        Cover(
            link.cover, Modifier.fillMaxWidth().aspectRatio(1f),
            shape = if (round) CircleShape else MaterialTheme.shapes.medium,
        )
        Text(
            link.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp),
        )
        if (link.subtitle.isNotBlank()) {
            Text(
                link.subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun LinkRow(link: Link, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(
            link.cover, Modifier.size(56.dp),
            shape = if (link.id.startsWith("UC")) CircleShape else MaterialTheme.shapes.small,
        )
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(link.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
            if (link.subtitle.isNotBlank()) {
                Text(
                    link.subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 22.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        action?.invoke()
    }
}

/** The bar at the top of pages reached from a tab. */
@Composable
fun ScreenHeader(title: String, onBack: (() -> Unit)?, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, LocalStrings.current.back) }
        } else Spacer(Modifier.width(12.dp))
        Text(
            title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
        )
        actions()
    }
}

@Composable
fun EmptyNote(text: String, modifier: Modifier = Modifier) {
    Text(
        text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge,
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
    )
}

@Composable
fun Loading(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

/** A playlist's picture and, for the starter mixes that have none, the colour their mark is lit in. */
fun shelfArt(shelf: Shelf, env: RowEnv): Pair<Any?, Color?> {
    val mix = StarterMix.named(shelf.local?.starter)
    val own = env.model.app.covers.fileFor(shelf.id)
    val cover = own ?: if (mix != null) null else env.model.shelfCover(shelf) { env.cover(it) }
    return cover to if (own == null) mix?.let { Color(it.color) } else null
}

@Composable
fun MenuRow(icon: ImageVector, text: String, tint: Color = MaterialTheme.colorScheme.onSurface, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tint.copy(alpha = 0.85f))
        Text(text, color = tint, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 20.dp))
    }
}

/** The actions for one song, shown from the three dots on any row and in the player. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackMenuSheet(target: MenuTarget, env: RowEnv) {
    val model = env.model
    val s = LocalStrings.current
    val context = LocalContext.current
    val track = target.track
    val library by model.library.state.collectAsStateWithLifecycle()
    fun done(action: () -> Unit) {
        model.menu = null
        action()
    }
    ModalBottomSheet(onDismissRequest = { model.menu = null }) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            Row(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Cover(env.cover(track), Modifier.size(52.dp))
                Column(Modifier.padding(start = 14.dp)) {
                    Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                    Text(
                        track.artist, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            HorizontalDivider()
            if (target.queueIndex == null) {
                MenuRow(Icons.AutoMirrored.Rounded.PlaylistPlay, s.playNext) { done { model.playNext(track) } }
                MenuRow(Icons.AutoMirrored.Rounded.QueueMusic, s.addToQueue) { done { model.enqueue(listOf(track)) } }
            }
            val favorite = library.isFavorite(track.id)
            MenuRow(
                if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                if (favorite) s.unfavorite else s.favorite,
            ) { done { model.toggleFavorite(track) } }
            MenuRow(Icons.AutoMirrored.Rounded.PlaylistAdd, s.addToPlaylist) { done { model.dialog = Dialog.AddTo(listOf(track)) } }
            if (track.video != null) {
                when {
                    env.active[track.id].let { it != null && it !is Downloads.State.Failed } ->
                        MenuRow(Icons.Rounded.Close, s.cancelDownload) { done { model.downloads.cancel(track.id) } }
                    track.id in library.downloads ->
                        MenuRow(Icons.Rounded.Delete, s.removeDownload) { done { model.downloads.delete(track.id) } }
                    else -> MenuRow(Icons.Rounded.Download, s.download) { done { model.download(listOf(track)) } }
                }
            }
            target.listId?.let { listId ->
                val ids = library.lists.firstOrNull { it.id == listId }?.ids.orEmpty()
                val i = ids.indexOf(track.id)
                if (i > 0) MenuRow(Icons.Rounded.ArrowUpward, s.moveUp) { done { model.library.movePlaylistTrack(listId, i, i - 1) } }
                if (i >= 0 && i < ids.lastIndex) {
                    MenuRow(Icons.Rounded.ArrowDownward, s.moveDown) { done { model.library.movePlaylistTrack(listId, i, i + 1) } }
                }
                MenuRow(Icons.Rounded.RemoveCircleOutline, s.removeFromPlaylist) {
                    done { model.library.removeFromPlaylist(listId, track.id) }
                }
            }
            target.accountList?.let { list ->
                if (list.id == "VLLM" || track.setId != null) {
                    MenuRow(Icons.Rounded.RemoveCircleOutline, s.removeFromPlaylist) { done { model.account.remove(track, list) } }
                }
            }
            target.queueIndex?.let { index ->
                MenuRow(Icons.Rounded.RemoveCircleOutline, s.removeFromQueue) { done { model.player.remove(index) } }
            }
            if (track.video != null) {
                MenuRow(Icons.Rounded.Share, s.share) {
                    done {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, "https://music.youtube.com/watch?v=${track.id}")
                        runCatching { context.startActivity(Intent.createChooser(send, s.share)) }
                    }
                }
            }
            if (target.removable) {
                MenuRow(Icons.Rounded.Delete, s.removeFromLibrary, MaterialTheme.colorScheme.error) {
                    done { model.removeLocalFile(track) }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun NameDialog(
    title: String, initial: String, confirm: String, note: String? = null, onDone: (String) -> Unit, onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    var name by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = name, onValueChange = { name = it.take(80) }, singleLine = true,
                    label = { Text(s.playlistName) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (name.isNotBlank()) onDone(name) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                if (note != null) {
                    Text(
                        note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onDone(name) }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(s.cancel) } },
    )
}

@Composable
private fun ConfirmDialog(title: String, note: String?, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val s = LocalStrings.current
    val body: (@Composable () -> Unit)? = if (note != null) { { Text(note) } } else null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = body,
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm, color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(s.cancel) } },
    )
}

@Composable
fun Dialogs(env: RowEnv) {
    val model = env.model
    val s = LocalStrings.current
    val close = { model.dialog = null }
    when (val dialog = model.dialog) {
        null -> {}
        is Dialog.NewPlaylist -> {
            val account by model.account.state.collectAsStateWithLifecycle()
            // Only lists made of YouTube songs can live in the account.
            val online = account.signedIn && dialog.tracks.all { it.video != null }
            NameDialog(s.newPlaylist, "", s.create, note = if (online) s.createsOnYouTube else null, onDismiss = close, onDone = {
                close()
                model.createPlaylist(it, dialog.tracks)
            })
        }
        is Dialog.Rename -> NameDialog(s.rename, dialog.list.name, s.save, onDismiss = close, onDone = {
            close()
            model.library.renamePlaylist(dialog.list.id, it.trim())
        })
        is Dialog.DeletePlaylist -> {
            val remote = dialog.account
            ConfirmDialog(
                s.deletePlaylistQuestion, if (remote != null) s.deleteAccountNote else s.deletePlaylistNote, s.delete,
                onDismiss = close,
                onConfirm = {
                    close()
                    if (remote != null) model.deleteAccountList(remote) else dialog.list?.let { model.deletePlaylist(it) }
                },
            )
        }
        Dialog.ClearHistory -> ConfirmDialog(s.clearHistoryQuestion, null, s.clear, onDismiss = close, onConfirm = {
            close()
            model.library.clearHistory()
        })
        Dialog.DeleteDownloads -> ConfirmDialog(s.deleteDownloadsQuestion, null, s.delete, onDismiss = close, onConfirm = {
            close()
            model.downloads.deleteAll()
        })
        is Dialog.AddTo -> AddToDialog(dialog.tracks, env, close)
        is Dialog.Update -> {
            val links = androidx.compose.ui.platform.LocalUriHandler.current
            val release = dialog.release
            AlertDialog(
                onDismissRequest = close,
                title = { Text(s.updateReady(release.version)) },
                text = {
                    Column {
                        if (release.notes.isNotBlank()) Text(release.notes, modifier = Modifier.padding(bottom = 12.dp))
                        Text(s.updateNote, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        close()
                        runCatching { links.openUri(release.url) }
                    }) { Text(s.download2) }
                },
                dismissButton = {
                    Row {
                        TextButton(onClick = {
                            close()
                            model.settings.update { it.copy(skippedVersion = release.version) }
                        }) { Text(s.skipVersion) }
                        TextButton(onClick = close) { Text(s.later) }
                    }
                },
            )
        }
    }
}

@Composable
private fun AddToDialog(tracks: List<Track>, env: RowEnv, close: () -> Unit) {
    val model = env.model
    val s = LocalStrings.current
    val library by model.library.state.collectAsStateWithLifecycle()
    val account by model.account.state.collectAsStateWithLifecycle()
    val online = tracks.all { it.video != null }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(s.addToPlaylist) },
        text = {
            LazyColumn(Modifier.heightIn(max = 380.dp)) {
                item {
                    PickRow(null, Color.Transparent, s.newPlaylist, null, Icons.Rounded.Add) {
                        model.dialog = Dialog.NewPlaylist(tracks)
                    }
                }
                items(library.shelves(account.signedIn && online), key = { it.id }) { shelf ->
                    val (cover, tint) = shelfArt(shelf, env)
                    val local = shelf.local
                    PickRow(
                        cover, tint, if (local?.starter != null) s.mixName(shelf.name) else shelf.name,
                        if (local != null) s.trackCount(shelf.count) else s.youtubeMusic,
                    ) {
                        close()
                        if (local != null) model.addToPlaylist(local, tracks) else shelf.account?.let { model.addToAccountList(it, tracks) }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = close) { Text(s.cancel) } },
    )
}

@Composable
private fun PickRow(cover: Any?, tint: Color?, title: String, subtitle: String?, icon: ImageVector? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Box(Modifier.size(44.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.primaryContainer), Alignment.Center) {
                Icon(icon, null)
            }
        } else Cover(cover, Modifier.size(44.dp), tint = tint)
        Column(Modifier.padding(start = 12.dp)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** A horizontal strip of cards, used for carousels on Home and the browse pages. */
@Composable
fun LinkStrip(links: List<Link>, onOpen: (Link) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        items(links) { link -> LinkCard(link, onClick = { onOpen(link) }) }
    }
}
