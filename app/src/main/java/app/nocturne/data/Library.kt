package app.nocturne.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors

/**
 * The whole library is one JSON document, replaced atomically on every change so related edits
 * (a playlist and the tracks it needs) are never half written.
 */
class Library(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val writer = Executors.newSingleThreadExecutor { Thread(it, "library-writer").apply { isDaemon = true } }
    private val _state: MutableStateFlow<LibraryData>
    val state: StateFlow<LibraryData> get() = _state
    val data: LibraryData get() = _state.value

    init {
        var restored = runCatching { json.decodeFromString(LibraryData.serializer(), file.readText()) }
            .getOrElse {
                // Keep an unreadable library aside instead of overwriting it with an empty one.
                if (file.exists() && file.length() > 0) file.copyTo(File(file.path + ".broken"), overwrite = true)
                LibraryData()
            }
        var dirty = false
        if (!restored.installedStarterMixes) {
            restored = restored.withStarterMixes { UUID.randomUUID().toString() }
            dirty = true
        }
        _state = MutableStateFlow(restored)
        if (dirty) save(restored)
    }

    @Synchronized
    fun change(operation: (LibraryData) -> LibraryData) {
        val next = operation(_state.value)
        if (next === _state.value) return
        _state.value = next
        save(next)
    }

    private fun save(value: LibraryData) {
        writer.execute {
            // Several changes can queue up; only the newest needs to reach the disk.
            if (value !== _state.value) return@execute
            runCatching {
                file.parentFile?.mkdirs()
                val temp = File(file.path + ".tmp")
                temp.writeText(json.encodeToString(LibraryData.serializer(), value))
                if (!temp.renameTo(file)) {
                    temp.copyTo(file, overwrite = true)
                    temp.delete()
                }
            }
        }
    }

    fun toggleFavorite(track: Track): Boolean {
        var now = false
        change { d ->
            now = track.id !in d.favorites
            d.add(track).copy(favorites = if (now) listOf(track.id) + d.favorites else d.favorites - track.id)
        }
        return now
    }

    fun recordPlayed(track: Track) = change { d ->
        d.add(track).copy(history = (listOf(track.id) + (d.history - track.id)).take(300))
    }

    fun previewed(track: Track) = change { d ->
        val key = Discovery.songKey(track.title, track.artist)
        d.add(track).copy(
            previewIds = (listOf(track.id) + (d.previewIds - track.id)).take(1000),
            previewKeys = (listOf(key) + (d.previewKeys - key)).take(1000),
        )
    }

    fun recordSearch(term: String) = change { d ->
        d.copy(searches = (listOf(term) + (d.searches - term)).take(12))
    }

    fun createPlaylist(name: String, tracks: List<Track> = emptyList(), sourceId: String? = null): String {
        val id = UUID.randomUUID().toString()
        val unique = tracks.distinctBy { it.id }
        change { d ->
            d.addAll(unique).copy(lists = d.lists + Playlist(id = id, name = name, ids = unique.map { it.id }, sourceId = sourceId))
                .withListFirst(id)
        }
        return id
    }

    fun addToPlaylist(listId: String, tracks: List<Track>) = change { d ->
        d.addAll(tracks).copy(lists = d.lists.map { l ->
            if (l.id == listId) l.copy(ids = l.ids + tracks.map { it.id }.filter { it !in l.ids }.distinct()) else l
        })
    }

    fun removeFromPlaylist(listId: String, trackId: String) = change { d ->
        d.copy(lists = d.lists.map { if (it.id == listId) it.copy(ids = it.ids - trackId) else it })
    }

    fun movePlaylistTrack(listId: String, from: Int, to: Int) = change { d ->
        d.copy(lists = d.lists.map { l ->
            if (l.id != listId || from !in l.ids.indices || to !in l.ids.indices) l
            else l.copy(ids = l.ids.toMutableList().apply { add(to, removeAt(from)) })
        })
    }

    /** Saves the order the user dragged a playlist's songs into. */
    fun orderPlaylist(listId: String, ids: List<String>) = change { d ->
        d.copy(lists = d.lists.map { l ->
            // Only songs the list already has are kept, and none of them can be lost by a reorder.
            if (l.id != listId) l else l.copy(ids = (ids.filter { it in l.ids } + l.ids.filter { it !in ids }).distinct())
        })
    }

    fun renamePlaylist(listId: String, name: String) = change { d ->
        d.copy(lists = d.lists.map { if (it.id == listId) it.copy(name = name) else it })
    }

    fun deletePlaylist(listId: String) = change { d -> d.copy(lists = d.lists.filter { it.id != listId }).withoutList(listId) }

    /** Saves the order the user dragged their playlists into. */
    fun reorderLists(ids: List<String>) = change { d -> if (ids == d.listOrder) d else d.copy(listOrder = ids) }

    /** Sets or clears a playlist's own cover. The caller looks after the picture file. */
    fun setListCover(listId: String, file: String?) = change { d ->
        d.copy(listCovers = if (file == null) d.listCovers - listId else d.listCovers + (listId to file))
    }

    fun recordList(list: RecentList) = change { d ->
        if (d.recentLists.firstOrNull() == list) d
        else d.copy(recentLists = (listOf(list) + d.recentLists.filter { it.id != list.id || it.kind != list.kind }).take(12))
    }

    fun interest(track: Track, like: Boolean) = change { Discovery.rate(it.add(track), track, like) }
    fun clearPreviews() = change { it.copy(previewIds = emptyList(), previewKeys = emptyList()) }

    fun feedback(pick: Pick, playedMs: Long) = change { Discovery.feedback(it, pick, playedMs) }

    fun clearHistory() = change { it.copy(history = emptyList(), artistFeedback = emptyMap(), interests = emptyMap(), previewIds = emptyList(), previewKeys = emptyList()) }
    fun clearSearches() = change { it.copy(searches = emptyList()) }

    /** Forgets a track everywhere. The caller deletes its downloaded file. */
    fun removeTrack(id: String) = change { d ->
        d.copy(
            tracks = d.tracks - id,
            favorites = d.favorites - id,
            history = d.history - id,
            localFiles = d.localFiles - id,
            downloads = d.downloads - id,
            lists = d.lists.map { it.copy(ids = it.ids - id) },
        )
    }
}
