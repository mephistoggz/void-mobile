package app.nocturne.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nocturne.net.Item
import app.nocturne.net.SearchKind

@Composable
fun SearchScreen(env: RowEnv) {
    val model = env.model
    val s = LocalStrings.current
    val focus = LocalFocusManager.current
    val library by model.library.state.collectAsStateWithLifecycle()
    val account by model.account.state.collectAsStateWithLifecycle()
    val results = model.results
    val tracks = remember(results) { results.orEmpty().mapNotNull { (it as? Item.Song)?.track } }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        TextField(
            value = model.query,
            onValueChange = { model.query = it },
            placeholder = { Text(s.searchHint, maxLines = 1) },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = {
                if (model.query.isNotEmpty()) {
                    IconButton(onClick = { model.clearSearch() }) { Icon(Icons.Rounded.Close, s.clear) }
                }
            },
            singleLine = true,
            shape = MaterialTheme.shapes.extraLarge,
            colors = TextFieldDefaults.colors(
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                focus.clearFocus()
                model.search()
            }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (kind in SearchKind.entries) {
                FilterChip(
                    selected = model.kind == kind,
                    onClick = { model.choose(kind) },
                    label = {
                        Text(
                            when (kind) {
                                SearchKind.Songs -> s.songs
                                SearchKind.Playlists -> s.playlists
                                SearchKind.Artists -> s.artists
                                SearchKind.Albums -> s.albums
                            }
                        )
                    },
                )
            }
        }
        val issue = model.searchIssue
        when {
            model.searching -> Loading()
            issue != null -> Column {
                EmptyNote(s.issue(issue))
                TextButton(onClick = { model.search() }, modifier = Modifier.padding(horizontal = 16.dp)) { Text(s.retry) }
            }
            results == null -> LazyColumn(contentPadding = ListBottomPadding, modifier = Modifier.fillMaxSize()) {
                if (library.searches.isNotEmpty()) {
                    item {
                        SectionTitle(s.recentSearches) {
                            TextButton(onClick = { model.library.clearSearches() }) { Text(s.clear) }
                        }
                    }
                    items(library.searches, key = { it }) { term ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                focus.clearFocus()
                                model.search(term)
                            }.padding(horizontal = 16.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.History, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(term, Modifier.padding(start = 16.dp))
                        }
                    }
                }
            }
            results.isEmpty() -> EmptyNote(
                if (model.kind == SearchKind.Albums && !account.signedIn) s.albumsNeedSignIn else s.noResults
            )
            else -> LazyColumn(contentPadding = ListBottomPadding, modifier = Modifier.fillMaxSize()) {
                if (tracks.isNotEmpty()) {
                    // A search result starts a queue of its own, so the radio follows it rather than the result list.
                    trackItems(tracks, env, "search", onPlay = { model.play(listOf(tracks[it])) })
                } else {
                    items(results.mapNotNull { (it as? Item.Page)?.link }) { link -> LinkRow(link) { model.open(link) } }
                }
            }
        }
    }
}
