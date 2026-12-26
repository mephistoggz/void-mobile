package app.nocturne.ui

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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nocturne.data.RecentList
import app.nocturne.data.Track
import java.util.Calendar

/** What one card in a row of lists shows. */
private class ListCard(val key: String, val title: String, val subtitle: String, val cover: Any?, val tint: Color?, val open: () -> Unit)

@Composable
fun HomeScreen(env: RowEnv) {
    val model = env.model
    val s = LocalStrings.current
    val palette = LocalPalette.current
    val library by model.library.state.collectAsStateWithLifecycle()
    val prefs by model.settings.state.collectAsStateWithLifecycle()
    val account by model.account.state.collectAsStateWithLifecycle()
    val recent = remember(library.history, library.tracks, account.history) {
        library.listeningHistory(account.history, limit = 12)
    }
    val hour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    val stats by model.app.stats.state.collectAsStateWithLifecycle()
    // The summary is offered once about ten minutes have been listened to.
    val heard = remember(stats) { stats.days.values.sumOf { day -> day.seconds.values.sum() } >= 600 }
    val shelves = remember(library.lists, library.accountLists, library.listOrder, account.signedIn) {
        library.shelves(account.signedIn)
    }

    fun card(shelf: app.nocturne.data.Shelf, key: String): ListCard {
        val (cover, tint) = shelfArt(shelf, env)
        val local = shelf.local
        return ListCard(
            key, if (local?.starter != null) s.mixName(shelf.name) else shelf.name, s.trackCount(shelf.count), cover, tint,
        ) { model.open(if (local != null) Screen.LocalList(shelf.id) else Screen.AccountPlaylist(shelf.id)) }
    }
    // Lists that were played from, newest first. One that has since been deleted is simply left out.
    val recentLists = (library.recentLists + account.recentLists).mapNotNull { r: RecentList ->
        if (r.kind == "browse") ListCard("r:" + r.id, r.title, s.youtubeMusic, r.cover, null) { model.open(r) }
        else shelves.firstOrNull { it.id == r.id }?.let { card(it, "r:" + r.id) }
    }.distinctBy { it.key }.take(12)

    LaunchedEffect(library.history.firstOrNull(), account.history, prefs.suggestions) { if (prefs.suggestions) model.refreshForYou() }

    LazyColumn(state = rememberLazyListState(), contentPadding = ListBottomPadding, modifier = Modifier.fillMaxSize()) {
        item(key = "hero") {
            Box(Modifier.fillMaxWidth()) {
                // The mark of the app, rising behind the greeting.
                Canvas(Modifier.matchParentSize()) {
                    eclipse(
                        Offset(size.width - 92.dp.toPx(), size.height - 60.dp.toPx()), 42.dp.toPx(),
                        palette.glow, palette.disc, strength = if (palette.dark) 0.95f else 0.75f,
                    )
                }
                Column(Modifier.statusBarsPadding().padding(start = 20.dp, end = 4.dp, top = 8.dp, bottom = 30.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "VOID MUSIC", style = MaterialTheme.typography.labelLarge, letterSpacing = 3.sp,
                            color = palette.muted, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { model.open(Screen.Settings) }) { Icon(Icons.Rounded.Settings, s.settings) }
                    }
                    Text(s.greeting(hour), style = MaterialTheme.typography.headlineLarge, modifier = Modifier.padding(top = 34.dp))
                }
            }
        }
        item(key = "discovery") {
            Row(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Shortcut(Icons.Rounded.Explore, s.explore, s.exploreHint, Modifier.weight(1f)) { model.open(Screen.Explore) }
                Shortcut(Icons.Rounded.Mic, s.identify, s.nearby, Modifier.weight(1f)) { model.showIdentify = true }
            }
        }
        if (heard || account.history.isNotEmpty()) {
            item(key = "recap") {
                // The way into the listening summary, once there is something to tell.
                Row(
                    Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp).fillMaxWidth().clip(MaterialTheme.shapes.medium)
                        .background(Brush.horizontalGradient(listOf(palette.glow.copy(alpha = 0.30f), palette.card.copy(alpha = 0.72f))))
                        .border(1.dp, palette.ink.copy(alpha = 0.06f), MaterialTheme.shapes.medium)
                        .clickable {
                            if (account.history.isNotEmpty()) model.recapSpan = app.nocturne.data.Span.All
                            model.showRecap = true
                        }.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Canvas(Modifier.size(40.dp)) { eclipse(Offset(size.width / 2, size.height / 2), size.width * 0.3f, palette.glow, palette.disc) }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(s.recap, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            s.recapTeaser, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = palette.muted)
                }
            }
        }
        if (recent.isEmpty() && recentLists.isEmpty()) {
            if (account.reading || account.readFailed) {
                item(key = "historyStatus") {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 24.dp)) {
                        Text(if (account.reading) s.readingHistory else s.historyProblem,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (!account.reading) {
                            FilledTonalButton(onClick = { model.account.sync() }, modifier = Modifier.padding(top = 12.dp)) {
                                Text(s.syncNow)
                            }
                        }
                    }
                }
            } else item(key = "empty") {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 24.dp)) {
                    Text(s.emptyHome, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FilledTonalButton(onClick = { model.select(Tab.Search) }, modifier = Modifier.padding(top = 12.dp)) {
                        Icon(Icons.Rounded.Search, null, Modifier.size(18.dp))
                        Text(s.searchMusic, Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
        if (recentLists.isNotEmpty()) {
            item(key = "recentLists") {
                SectionTitle(s.recentLists)
                CardRow(recentLists)
            }
        }
        if (recent.isNotEmpty()) {
            item(key = "recent") {
                SectionTitle(s.recentSongs)
                LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(recent, key = { it.id }) { track ->
                        TrackCard(track, env, onClick = { model.play(recent, recent.indexOf(track)) })
                    }
                }
            }
        }
        if (prefs.suggestions && model.forYou.isNotEmpty()) {
            item(key = "foryou") {
                SectionTitle(s.forYou)
                Text(
                    s.basedOnListening + " · " + model.forYouSeeds.joinToString(" / ") { it.artist },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
            trackItems(model.forYou, env, "foryou", quickAdd = true)
        }
        if (shelves.isNotEmpty()) {
            item(key = "lists") {
                SectionTitle(s.yourPlaylists)
                CardRow(shelves.map { card(it, it.id) })
            }
        }
    }
}

@Composable
private fun CardRow(cards: List<ListCard>) {
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        items(cards, key = { it.key }) { card ->
            Column(Modifier.width(140.dp).clip(MaterialTheme.shapes.medium).clickable(onClick = card.open).padding(4.dp)) {
                Cover(card.cover, Modifier.size(132.dp), MaterialTheme.shapes.medium, card.tint)
                Text(
                    card.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp),
                )
                Text(
                    card.subtitle, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** A rounded tile for one of the library's fixed shelves. */
@Composable
fun Shortcut(icon: ImageVector, title: String, subtitle: String, modifier: Modifier, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Row(
        modifier.clip(MaterialTheme.shapes.medium).background(palette.card.copy(alpha = 0.72f))
            .border(1.dp, palette.ink.copy(alpha = 0.06f), MaterialTheme.shapes.medium)
            .clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(palette.ink.copy(alpha = 0.09f)),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = palette.accent, modifier = Modifier.size(20.dp)) }
        Column(Modifier.padding(start = 10.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun TrackCard(track: Track, env: RowEnv, onClick: () -> Unit) {
    val cover = remember(track.id, track.cover, track.id in env.downloaded) { env.cover(track) }
    Column(Modifier.width(140.dp).clip(MaterialTheme.shapes.medium).clickable(onClick = onClick).padding(4.dp)) {
        Cover(cover, Modifier.size(132.dp), MaterialTheme.shapes.medium)
        Text(
            track.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.bodyMedium,
            color = if (env.currentId == track.id) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            track.artist, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
