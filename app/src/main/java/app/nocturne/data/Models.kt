package app.nocturne.data

import kotlinx.serialization.Serializable

/** One song. YouTube tracks use the 11-character video id; local files use "local:" + a hash of their URI. */
@Serializable
data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val duration: Double = 0.0,
    /** content:// URI of an audio file on the phone; null for YouTube tracks. */
    val file: String? = null,
    val cover: String? = null,
    /** This track's entry in a YouTube Music playlist; needed to remove or move it there. */
    val setId: String? = null,
    @kotlinx.serialization.Transient val isShort: Boolean = false,
) {
    val isLocal: Boolean get() = file != null
    val video: String? get() = if (file == null) id else null
    val coverUrl: String? get() = cover ?: video?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
}

@Serializable
data class Playlist(
    val id: String,
    val name: String,
    val ids: List<String> = emptyList(),
    /** Browse id of the YouTube Music page this list was saved from. */
    val sourceId: String? = null,
    /** Name of the starter mix this list was installed as, used for its colour. */
    val starter: String? = null,
)

/** A playlist that lives in the signed-in YouTube Music account. */
@Serializable
data class AccountList(val id: String, val name: String, val tracks: List<Track> = emptyList())

/** A playlist, album or account list that was played from, kept so Home can offer it again. */
@Serializable
data class RecentList(
    /** "local", "account" or "browse" (a YouTube Music page). */
    val kind: String,
    val id: String,
    val title: String,
    val cover: String? = null,
    val params: String? = null,
)

/** One row in the list of playlists: either a playlist kept on the phone or one from the account. */
data class Shelf(
    val id: String,
    val name: String,
    val count: Int,
    val local: Playlist? = null,
    val account: AccountList? = null,
)

@Serializable
data class DownloadEntry(
    val id: String,
    val file: String,
    val bytes: Long = 0,
    val mime: String = "audio/mp4",
    val at: Long = 0,
)

@Serializable
data class LibraryData(
    val tracks: Map<String, Track> = emptyMap(),
    /** Newest first. */
    val favorites: List<String> = emptyList(),
    val lists: List<Playlist> = emptyList(),
    // Previews are never counted in the listening diary.
    val artistFeedback: Map<String, Int> = emptyMap(),
    val interests: Map<String, Boolean> = emptyMap(),
    val previewIds: List<String> = emptyList(),
    val previewKeys: List<String> = emptyList(),
    /** Newest first, at most 300. */
    val history: List<String> = emptyList(),
    /** Newest first, at most 12. */
    val searches: List<String> = emptyList(),
    val accountLists: List<AccountList>? = null,
    val accountSync: Long? = null,
    val installedStarterMixes: Boolean = false,
    val downloads: Map<String, DownloadEntry> = emptyMap(),
    /** Ids of audio files imported from the phone, newest first. */
    val localFiles: List<String> = emptyList(),
    /** The order the user gave their playlists, phone and account lists together, top first. */
    val listOrder: List<String> = emptyList(),
    /** Playlist id to the name of a picture in the covers folder, for lists given their own cover. */
    val listCovers: Map<String, String> = emptyMap(),
    /** Newest first, at most 12. */
    val recentLists: List<RecentList> = emptyList(),
) {
    /** Every playlist in the user's order. Lists the order does not know yet come last. */
    fun shelves(withAccount: Boolean): List<Shelf> {
        val all = lists.map { Shelf(it.id, it.name, it.ids.size, local = it) } +
            (if (withAccount) accountLists.orEmpty() else emptyList()).map { Shelf(it.id, it.name, it.tracks.size, account = it) }
        if (listOrder.isEmpty()) return all
        val rank = HashMap<String, Int>()
        listOrder.forEachIndexed { i, id -> rank.putIfAbsent(id, i) }
        return all.sortedBy { rank[it.id] ?: Int.MAX_VALUE }
    }

    /** Puts a new playlist at the top of the user's order. */
    fun withListFirst(id: String): LibraryData =
        copy(listOrder = listOf(id) + shelves(true).map { it.id }.filter { it != id })

    /** Drops what was kept about a playlist that no longer exists. */
    fun withoutList(id: String): LibraryData = copy(
        listOrder = listOrder - id,
        listCovers = listCovers - id,
        recentLists = recentLists.filter { it.id != id },
    )

    fun resolve(ids: List<String>): List<Track> = ids.mapNotNull { tracks[it] }
    // Preserve the device's newest-first order. Remote entries may have no local metadata.
    // Only merge for display. Importing them as plays would echo history and inflate stats.
    fun listeningHistory(remote: List<Track>, older: List<Track> = emptyList(), limit: Int = Int.MAX_VALUE): List<Track> =
        (history.asSequence().mapNotNull { tracks[it] } + remote.asSequence() + older.asSequence())
            .distinctBy { it.id }.take(limit).toList()

    fun isFavorite(id: String) = id in favorites
    fun add(track: Track): LibraryData = copy(tracks = tracks + (track.id to merge(tracks[track.id], track)))
    fun addAll(more: List<Track>): LibraryData {
        if (more.isEmpty()) return this
        val next = LinkedHashMap(tracks)
        for (t in more) next[t.id] = merge(next[t.id], t)
        return copy(tracks = next)
    }

    /** Keeps what the library already knew when a fresh copy of the track has less detail. */
    private fun merge(old: Track?, new: Track): Track {
        if (old == null) return new
        return new.copy(
            duration = if (new.duration > 0) new.duration else old.duration,
            album = new.album.ifEmpty { old.album },
            cover = new.cover ?: old.cover,
            setId = new.setId ?: old.setId,
        )
    }
}

enum class StarterMix(val title: String, val color: Long, val songs: List<Triple<String, String, String>>) {
    NightDrive(
        "Night Drive", 0xFF3B4DA3,
        listOf(Triple("MV_3Dpw-BRY", "Nightcall", "Kavinsky"), Triple("dX3k_QDnzHE", "Midnight City", "M83")),
    ),
    Gaming(
        "Gaming", 0xFF9C4FD1,
        listOf(Triple("n8X9_MgEdCg", "Unity", "TheFatRat"), Triple("60ItHLz5WEA", "Faded", "Alan Walker")),
    ),
    Chill(
        "Chill", 0xFF42A391,
        listOf(Triple("S0Q4gqBUs7c", "Kerala", "Bonobo"), Triple("mehLx_Fjv_c", "A Walk", "Tycho")),
    ),
    Focus(
        "Focus", 0xFFD19E45,
        listOf(
            Triple("xarC5jAiO7w", "A Moment Apart", "ODESZA"),
            Triple("hN_q-_nGv4U", "Experience (Live at Fabric)", "Ludovico Einaudi"),
        ),
    ),
    Energy(
        "Energy", 0xFFDE5C52,
        listOf(
            Triple("LO2RPDZkY88", "Go", "The Chemical Brothers"),
            Triple("gAjR4_CbPpQ", "Harder, Better, Faster, Stronger", "Daft Punk"),
        ),
    );

    val tracks: List<Track> get() = songs.map { (id, title, artist) -> Track(id = id, title = title, artist = artist) }

    companion object {
        fun named(name: String?): StarterMix? = entries.firstOrNull { it.name == name }
    }
}

/** Only retire lists that still match the complete built-in template. */
fun LibraryData.retireStarterMixes(): LibraryData {
    if (lists.none { it.starter != null }) return this
    val retired = mutableSetOf<String>()
    val kept = lists.mapNotNull { list ->
        val mix = StarterMix.named(list.starter) ?: return@mapNotNull list
        if (list.name == mix.title && list.ids == mix.songs.map { it.first } &&
            list.sourceId == null && list.id !in listCovers) {
            retired.add(list.id)
            null
        } else list.copy(starter = null)
    }
    return copy(
        lists = kept,
        listOrder = listOrder.filterNot { it in retired },
        recentLists = recentLists.filterNot { it.kind == "local" && it.id in retired },
    )
}

fun stamp(seconds: Double): String {
    val total = seconds.toLong().coerceAtLeast(0)
    val h = total / 3600
    val m = total % 3600 / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
