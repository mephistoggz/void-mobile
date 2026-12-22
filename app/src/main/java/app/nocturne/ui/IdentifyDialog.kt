package app.nocturne.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import app.nocturne.net.Identify
import app.nocturne.net.IdentifiedSong
import app.nocturne.net.MicrophoneUnavailable
import app.nocturne.net.SearchKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
fun IdentifyDialog(model: AppModel) {
    val s = LocalStrings.current
    val scope = rememberCoroutineScope()
    var active by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var match by remember { mutableStateOf<IdentifiedSong?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }

    fun close() {
        job?.cancel()
        model.tileIdentify = false
        model.showIdentify = false
    }

    LifecycleStartEffect(Unit) {
        active = true
        onStopOrDispose {
            active = false
            job?.cancel()
        }
    }
    fun start() {
        if (busy || !active) return
        busy = true
        error = null
        progress = 0f
        val before = model.player.state.value
        if (before.playing || before.loading) model.player.pause()
        job = scope.launch {
            try {
                match = Identify.listen(model.app.http) { progress = it }
                if (match == null) error = s.notFound
            } catch (e: CancellationException) {
                throw e
            } catch (_: SecurityException) {
                error = s.micOff
            } catch (_: MicrophoneUnavailable) {
                error = s.micError
            } catch (_: Exception) {
                error = if (progress < 1f) s.micError else s.identifyError
            } finally {
                busy = false
                if ((before.playing || before.loading) && model.player.state.value.current?.id == before.current?.id) model.player.resume()
            }
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) start() else error = s.micOff
    }

    LaunchedEffect(active, model.tileIdentify) {
        if (active && model.tileIdentify) {
            model.tileIdentify = false
            if (ContextCompat.checkSelfPermission(model.app, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) start()
        }
    }

    AlertDialog(
        onDismissRequest = ::close,
        icon = { Icon(Icons.Rounded.GraphicEq, null, Modifier.size(38.dp)) },
        title = { Text(match?.title ?: s.identify) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                when {
                    busy -> {
                        Text(if (progress < 1f) s.listening else s.matching)
                        Spacer(Modifier.height(14.dp))
                        if (progress < 1f) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                        else LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    match != null -> Text(match!!.artist, style = MaterialTheme.typography.titleMedium)
                    else -> {
                        error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 12.dp)) }
                        Text(s.micNote)
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = ::close) { Text(if (busy) s.cancel else s.close) } },
        confirmButton = {
            if (!busy) Button(onClick = {
                val found = match
                if (found != null) {
                    close()
                    if (model.tab != Tab.Search) model.select(Tab.Search)
                    model.select(Tab.Search)
                    model.clearSearch()
                    model.choose(SearchKind.Songs)
                    model.search(found.artist + " " + found.title)
                } else if (ContextCompat.checkSelfPermission(model.app, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    start()
                } else permission.launch(Manifest.permission.RECORD_AUDIO)
            }) { Text(if (match != null) s.search else if (error != null) s.retry else s.listen) }
        },
    )
}
