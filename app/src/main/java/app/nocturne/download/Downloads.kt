package app.nocturne.download

import android.content.Context
import app.nocturne.data.DownloadEntry
import app.nocturne.data.Library
import app.nocturne.data.Track
import app.nocturne.net.Issue
import app.nocturne.net.Streams
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

/**
 * Saves the audio of YouTube tracks into the app's private storage so they play without a
 * connection. Finished downloads are recorded in the library; this class only tracks the ones
 * still in flight.
 */
class Downloads(
    private val context: Context,
    private val library: Library,
    private val http: OkHttpClient,
    private val scope: CoroutineScope,
) {
    sealed interface State {
        data object Queued : State
        data class Running(val progress: Float) : State
        data object Failed : State
    }

    val dir = File(context.filesDir, "downloads")
    private val _active = MutableStateFlow<Map<String, State>>(emptyMap())
    val active: StateFlow<Map<String, State>> get() = _active
    private val jobs = ConcurrentHashMap<String, Job>()
    private val gate = Semaphore(2)

    /** How many downloads were asked for and how many of those are finished, for the notification. */
    @Volatile var batchTotal = 0; private set
    @Volatile var batchDone = 0; private set

    val busy: Boolean get() = _active.value.values.any { it !is State.Failed }

    fun fileFor(id: String): File? = library.data.downloads[id]?.let { File(dir, it.file) }?.takeIf { it.exists() }
    fun coverFor(id: String): File? = File(dir, "$id.jpg").takeIf { it.exists() }

    fun enqueue(tracks: List<Track>) {
        val known = library.data.downloads
        val fresh = tracks.filter { it.video != null }.distinctBy { it.id }.filter {
            (it.id !in known || fileFor(it.id) == null) && _active.value[it.id].let { s -> s == null || s is State.Failed }
        }
        if (fresh.isEmpty()) return
        library.change { it.addAll(fresh) }
        if (!busy) {
            batchTotal = 0
            batchDone = 0
        }
        batchTotal += fresh.size
        _active.update { it + fresh.associate { t -> t.id to State.Queued } }
        DownloadService.start(context)
        for (track in fresh) {
            jobs[track.id] = scope.launch(Dispatchers.IO) {
                try {
                    gate.withPermit { fetch(track) }
                    batchDone++
                    _active.update { it - track.id }
                } catch (e: CancellationException) {
                    _active.update { it - track.id }
                    throw e
                } catch (e: Exception) {
                    batchDone++
                    _active.update { it + (track.id to State.Failed) }
                } finally {
                    jobs.remove(track.id)
                    partials(track.id).forEach { it.delete() }
                }
            }
        }
    }

    fun cancel(id: String) {
        jobs[id]?.cancel()
        _active.update { it - id }
    }

    fun cancelAll() {
        jobs.values.forEach { it.cancel() }
        _active.value = emptyMap()
    }

    fun delete(id: String) {
        cancel(id)
        library.data.downloads[id]?.let { File(dir, it.file).delete() }
        File(dir, "$id.jpg").delete()
        library.change { it.copy(downloads = it.downloads - id) }
    }

    fun deleteAll() {
        cancelAll()
        dir.listFiles()?.forEach { it.delete() }
        library.change { it.copy(downloads = emptyMap()) }
    }

    fun totalBytes(): Long = library.data.downloads.values.sumOf { it.bytes }

    /** Drops records whose file has gone missing (for example after the app's storage was cleared). */
    fun prune() {
        val missing = library.data.downloads.filter { !File(dir, it.value.file).exists() }.keys
        if (missing.isNotEmpty()) library.change { it.copy(downloads = it.downloads - missing) }
    }

    private fun partials(id: String) = dir.listFiles { f -> f.name.startsWith("$id.") && f.name.endsWith(".part") }.orEmpty()

    private suspend fun fetch(track: Track) {
        dir.mkdirs()
        _active.update { it + (track.id to State.Running(0f)) }
        val quality = (context.applicationContext as app.nocturne.NocturneApp).audioQuality()
        var source = Streams.resolve(track.id, compatible = true, quality = quality)
        var part = File(dir, "${track.id}.${source.extension}.part")
        try {
            copy(source.url, part, track.id)
        } catch (e: Refused) {
            // The address may have expired or been bound to another network; ask for a new one once.
            Streams.invalidate(track.id)
            source = Streams.resolve(track.id, compatible = true, quality = quality)
            part = File(dir, "${track.id}.${source.extension}.part")
            copy(source.url, part, track.id)
        }
        val name = "${track.id}.${source.extension}"
        val file = File(dir, name)
        file.delete()
        if (!part.renameTo(file)) throw IOException("could not finish ${file.name}")
        saveCover(track)
        val entry = DownloadEntry(id = track.id, file = name, bytes = file.length(), mime = source.mime, at = System.currentTimeMillis())
        library.change { d ->
            val known = d.tracks[track.id] ?: track
            val timed = if (known.duration <= 0 && source.duration > 0) known.copy(duration = source.duration.toDouble()) else known
            d.copy(tracks = d.tracks + (track.id to timed), downloads = d.downloads + (track.id to entry))
        }
    }

    private class Refused(code: Int) : IOException("HTTP $code")

    /** Ranged requests keep YouTube from slowing a long transfer down. */
    internal suspend fun copy(url: String, target: File, id: String) {
        var offset = 0L
        var total = -1L
        var shown = -1
        target.outputStream().use { out ->
            val buffer = ByteArray(64 * 1024)
            while (total < 0 || offset < total) {
                coroutineContext.ensureActive()
                val request = Request.Builder().url(url).header("Range", "bytes=$offset-${offset + CHUNK - 1}").build()
                http.newCall(request).execute().use { response ->
                    if (response.code == 403 || response.code == 410) throw Refused(response.code)
                    if (response.code != 206 && response.code != 200) throw IOException("HTTP ${response.code}")
                    val body = response.body ?: throw IOException("empty response")
                    if (response.code == 200) {
                        // The server ignored the range and is sending the whole file.
                        if (offset != 0L) throw IOException("range ignored")
                        total = body.contentLength()
                    } else if (total < 0) {
                        total = response.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull() ?: throw IOException("no length")
                    }
                    val start = offset
                    body.byteStream().use { input ->
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                            offset += n
                            if (total > 0) {
                                val percent = (offset * 100 / total).toInt()
                                if (percent != shown) {
                                    shown = percent
                                    _active.update { it + (id to State.Running(percent / 100f)) }
                                }
                            }
                        }
                    }
                    if (offset == start) throw IOException("no data")
                    if (response.code == 200) total = offset
                }
            }
        }
        if (offset <= 0) throw Issue(Issue.Kind.Stream)
    }

    private fun saveCover(track: Track) {
        val url = track.coverUrl ?: return
        runCatching {
            http.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (response.code != 200) return
                val bytes = response.body?.bytes() ?: return
                File(dir, "${track.id}.jpg").writeBytes(bytes)
            }
        }
    }

    private companion object {
        const val CHUNK = 2L * 1024 * 1024
    }
}
