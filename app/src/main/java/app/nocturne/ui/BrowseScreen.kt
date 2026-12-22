package app.nocturne.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.LibraryAddCheck
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TabRow
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nocturne.data.RecentList
import app.nocturne.net.BrowsePage
import app.nocturne.net.Section

private val EXPLORE = Screen.Browse("FEmusic_explore", null, "")
private val CHARTS = Screen.Browse("FEmusic_charts", null, "")

@Composable
fun ExploreScreen(env: RowEnv) {
    val s = LocalStrings.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(s.explore, onBack = { env.model.back() })
        TabRow(selectedTabIndex = tab, containerColor = Color.Transparent) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(s.explore) })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(if (s.turkish) "Yeniler" else "New") })
            Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text(s.charts) })
        }
        if (tab == 0) DailyDiscovery(env) else BrowseContent(if (tab == 1) EXPLORE else CHARTS, env)
    }
}

/** A playlist, album, artist, genre or any other YouTube Music page reached from search or Explore. */
@Composable
fun BrowseScreen(screen: Screen.Browse, env: RowEnv) {
    val model = env.model
    val state = model.pages[screen.key]
    val title = (state as? PageState.Ready)?.page?.title ?: screen.title
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title, onBack = { model.back() })
        BrowseContent(screen, env)
    }
}

@Composable
private fun BrowseContent(screen: Screen.Browse, env: RowEnv) {
    val model = env.model
    val s = LocalStrings.current
    LaunchedEffect(screen.key) { model.loadPage(screen) }
    when (val state = model.pages[screen.key]) {
        null, PageState.Loading -> Loading()
        is PageState.Failed -> Column {
            EmptyNote(s.issue(state.kind))
            TextButton(onClick = { model.loadPage(screen, force = true) }, modifier = Modifier.padding(horizontal = 16.dp)) {
                Text(s.retry)
            }
        }
        is PageState.Ready -> if (state.page.sections.isEmpty()) EmptyNote(s.noResults) else PageBody(screen, state.page, env)
    }
}

@Composable
private fun PageBody(screen: Screen.Browse, page: BrowsePage, env: RowEnv) {
    val model = env.model
    val collection = page.trackShelf != null
    val expanded = remember(screen.key) { mutableStateMapOf<Int, Boolean>() }
    LazyColumn(state = rememberLazyListState(), contentPadding = ListBottomPadding, modifier = Modifier.fillMaxSize()) {
        if (collection || page.cover != null) item(key = "header") { PageHeader(screen, page, env) }
        page.sections.forEachIndexed { index, section ->
            if (index == page.trackShelf) {
                val from = RecentList("browse", screen.id, page.title ?: screen.title, page.cover, screen.params)
                trackItems(section.tracks, env, "shelf", quickAdd = screen == EXPLORE || screen == CHARTS, onPlay = { model.play(section.tracks, it, from = from) })
            } else {
                section(index, section, env, expanded[index] == true) { expanded[index] = expanded[index] != true }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.section(index: Int, section: Section, env: RowEnv, open: Boolean, toggle: () -> Unit) {
    val model = env.model
    val links = section.links
    val tracks = section.tracks
    if (section.title.isNotBlank()) item(key = "title$index") { SectionTitle(section.title) }
    if (links.isNotEmpty()) {
        item(key = "links$index") {
            if (links.all { it.cover == null }) {
                // Genres and moods come without artwork: show them as chips.
                FlowRow(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    links.forEach { link -> SuggestionChip(onClick = { model.open(link) }, label = { Text(link.title) }) }
                }
            } else LinkStrip(links) { model.open(it) }
        }
    }
    if (tracks.isNotEmpty()) {
        val shown = if (open || tracks.size <= 5) tracks else tracks.take(5)
        trackItems(shown, env, "s$index", quickAdd = true, onPlay = { model.play(tracks, it) })
        if (tracks.size > 5) {
            item(key = "more$index") {
                val s = LocalStrings.current
                TextButton(onClick = toggle, modifier = Modifier.padding(horizontal = 8.dp)) {
                    Text(if (open) s.showLess else s.showAll + " (${tracks.size})")
                }
            }
        }
    }
}

@Composable
private fun PageHeader(screen: Screen.Browse, page: BrowsePage, env: RowEnv) {
    val model = env.model
    val s = LocalStrings.current
    val library by model.library.state.collectAsStateWithLifecycle()
    val tracks = page.tracks
    val artist = screen.id.startsWith("UC")
    val from = RecentList("browse", screen.id, page.title ?: screen.title, page.cover, screen.params)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Cover(
            page.cover, Modifier.size(if (artist) 150.dp else 190.dp),
            shape = if (artist) CircleShape else MaterialTheme.shapes.large,
        )
        if (page.subtitle != null) {
            Text(
                page.subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
        if (page.trackShelf != null && tracks.isNotEmpty()) {
            val saved = library.lists.any { it.sourceId == screen.id }
            Row(
                Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FilledTonalIconButton(onClick = { model.download(tracks) }) { Icon(Icons.Rounded.Download, s.downloadAll) }
                FilledTonalIconButton(onClick = { model.savePage(screen, page) }) {
                    Icon(if (saved) Icons.Rounded.LibraryAddCheck else Icons.Rounded.LibraryAdd, s.saveAsPlaylist)
                }
                Button(onClick = { model.play(tracks, 0, shuffle = false, from = from) }, contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp)) {
                    Icon(Icons.Rounded.PlayArrow, null)
                    Text(s.play, Modifier.padding(start = 6.dp))
                }
                FilledTonalIconButton(onClick = { model.shufflePlay(tracks, from) }) { Icon(Icons.Rounded.Shuffle, s.shuffle) }
            }
            Text(
                s.trackCount(tracks.size), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

