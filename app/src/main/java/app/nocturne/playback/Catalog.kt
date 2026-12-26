package app.nocturne.playback

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import app.nocturne.data.LibraryData
import app.nocturne.data.Track
import app.nocturne.ui.Strings

/**
 * The library as a tree a car screen can browse: favourites, downloads, recently played and the
 * playlists. A song in the tree remembers which list it sits in, so choosing it plays that list
 * from there on.
 */
class Catalog(
    private val library: () -> LibraryData,
    private val signedIn: () -> Boolean,
    private val strings: () -> Strings,
) {
    private fun folder(id: String, title: String, type: Int = MediaMetadata.MEDIA_TYPE_PLAYLIST): MediaItem =
        MediaItem.Builder().setMediaId(id).setMediaMetadata(
            MediaMetadata.Builder().setTitle(title).setIsBrowsable(true).setIsPlayable(false).setMediaType(type).build()
        ).build()

    val root: MediaItem get() = folder(ROOT, "Void Music", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)

    /** The songs of a list by its key, or null when there is no such list. */
    fun tracks(key: String): List<Track>? {
        val d = library()
        return when (key) {
            FAVORITES -> d.resolve(d.favorites)
            DOWNLOADS -> d.resolve(d.downloads.values.sortedByDescending { it.at }.map { it.id })
            RECENT -> d.resolve(d.history.take(50))
            else -> d.lists.firstOrNull { it.id == key }?.let { d.resolve(it.ids) }
                ?: d.accountLists.orEmpty().takeIf { signedIn() }?.firstOrNull { it.id == key }?.tracks
        }
    }

    private fun song(key: String, track: Track): MediaItem =
        MediaItem.Builder().setMediaId("$PLAY$key|${track.id}").setMediaMetadata(
            MediaMetadata.Builder().setTitle(track.title).setArtist(track.artist)
                .setAlbumTitle(track.album.ifEmpty { null })
                .setArtworkUri(track.coverUrl?.let(Uri::parse))
                .setIsBrowsable(false).setIsPlayable(true).setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC).build()
        ).build()

    /** What is inside [parent], or null when it is not a folder of this tree. */
    fun children(parent: String): List<MediaItem>? {
        val s = strings()
        return when {
            parent == ROOT -> listOf(
                folder(FAVORITES, s.favorites), folder(DOWNLOADS, s.downloads),
                folder(RECENT, s.recentSongs), folder(LISTS, s.playlists, MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
            )
            parent == LISTS -> library().shelves(signedIn()).map {
                folder(LIST + it.id, if (it.local?.starter != null) s.mixName(it.name) else it.name)
            }
            parent.startsWith(LIST) -> parent.removePrefix(LIST).let { key -> tracks(key)?.map { song(key, it) } }
            else -> tracks(parent)?.map { song(parent, it) }
        }
    }

    fun item(id: String): MediaItem? {
        if (id == ROOT) return root
        if (id.startsWith(PLAY)) {
            val (key, track) = split(id) ?: return null
            return tracks(key)?.firstOrNull { it.id == track }?.let { song(key, it) }
        }
        val parent = if (id.startsWith(LIST)) LISTS else ROOT
        return children(parent)?.firstOrNull { it.mediaId == id }
    }

    private fun split(id: String): Pair<String, String>? {
        val rest = id.removePrefix(PLAY)
        val bar = rest.indexOf('|')
        return if (bar <= 0) null else rest.substring(0, bar) to rest.substring(bar + 1)
    }

    /** For a song chosen in the tree: the whole list it belongs to and where in it to start. */
    fun queueFor(id: String): Pair<List<Track>, Int>? {
        if (!id.startsWith(PLAY)) return null
        val (key, track) = split(id) ?: return null
        val all = tracks(key) ?: return null
        val at = all.indexOfFirst { it.id == track }
        return if (at < 0) null else all to at
    }

    companion object {
        const val ROOT = "void:root"
        const val FAVORITES = "void:favorites"
        const val DOWNLOADS = "void:downloads"
        const val RECENT = "void:recent"
        const val LISTS = "void:lists"
        const val LIST = "void:list|"
        const val PLAY = "void:play|"
    }
}
