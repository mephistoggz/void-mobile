package app.nocturne.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nocturne.data.*
import kotlinx.coroutines.*
import java.time.LocalDate
import kotlin.random.Random

@Composable
internal fun DailyDiscovery(env: RowEnv) {
    val model = env.model
    val s = LocalStrings.current
    val tr = s.turkish
    val account by model.account.state.collectAsStateWithLifecycle()
    val library by model.library.state.collectAsStateWithLifecycle()
    val stats by model.app.stats.state.collectAsStateWithLifecycle()
    val today = LocalDate.now()
    val remote = account.history
    val labels = if (tr) listOf("Günlük 30", "Enerjik", "Sakin", "Melankolik", "Eski favoriler")
                 else listOf("Daily 30", "Energy", "Chill", "Melancholy", "Old favourites")
    var mood by remember { mutableIntStateOf(0) }
    var refresh by remember { mutableIntStateOf(0) }
    val cache = remember(remote, today, library.interests, refresh) { mutableStateMapOf<Int, List<Track>>() }
    var error by remember(mood, refresh, remote) { mutableStateOf(false) }
    val recent = remember(stats, today) {
        fun week(start: Long) = (start..start + 6).sumOf { stats.days[today.minusDays(it).toString()]?.seconds?.values?.sum()?.toLong() ?: 0L } / 60
        week(0) to week(7)
    }
    val old = remember(library.favorites, library.history, remote) {
        val exclude = (library.history.take(30) + remote.take(30).map { it.id }).toSet()
        library.resolve(library.favorites).asReversed().filterNot { it.id in exclude }
    }
    val tracks = if (mood == 4) old else cache[mood]
    LaunchedEffect(mood, cache, refresh, remote, library.interests) {
        val index = mood
        if (index == 4 || cache.containsKey(index)) return@LaunchedEffect
        error = false
        try {
            val results = withContext(Dispatchers.IO) {
                val seeds = Discovery.seeds(library, stats, remote)
                val selected = seeds.take(18).shuffled(Random(today.toEpochDay())).take(5)
                val radios = if (index == 0) selected.map { seed -> async {
                    try { radio(model, seed) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
                } }.awaitAll().filterNotNull() else {
                    val term = listOf("", "upbeat dance", "chill acoustic", "melancholy sad")[index]
                    val seed = model.app.innertube.searchSongs(term + " " + selected.firstOrNull()?.artist.orEmpty())
                        .firstOrNull() ?: return@withContext emptyList()
                    listOf(seed to model.app.innertube.related(seed.id))
                }
                if (radios.isEmpty() && seeds.isNotEmpty()) error("radio")
                Discovery.mix(library, stats, remote, radios).take(30).map { it.track }
            }
            cache[index] = results
        } catch (e: CancellationException) { throw e } catch (_: Exception) { error = true }
    }
    LazyColumn(contentPadding = ListBottomPadding) {
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 18.dp)) {
                Text(if (tr) "Son 7 gün" else "Past 7 days", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text(recent.first.toString() + if (tr) " dakika" else " min", style = MaterialTheme.typography.headlineLarge)
                Text((if (tr) "Önceki 7 gün  ·  " else "Previous 7 days  ·  ") + recent.second + if (tr) " dk" else " min",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(labels) { i, title -> FilterChip(mood == i, { mood = i }, { Text(title) }) }
            }
        }
        when {
            error -> item { TextButton(onClick = { refresh++ }, modifier = Modifier.padding(16.dp)) { Text(s.retry) } }
            tracks == null -> item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(18.dp)) }
            tracks.isEmpty() -> item { Text(if (mood == 0) s.noSeeds else s.nothingHere, Modifier.padding(20.dp)) }
            else -> {
                item { PlayRow(tracks, env, true) }
                trackItems(tracks, env, "daily", quickAdd = true)
            }
        }
    }
}
