package app.nocturne.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.nocturne.NocturneApp
import android.net.Uri
import androidx.compose.ui.graphics.Color
import app.nocturne.data.AccountList
import app.nocturne.data.RecentList
import app.nocturne.data.Shelf
import coil.imageLoader
import coil.request.ImageRequest
import android.graphics.drawable.BitmapDrawable
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import app.nocturne.data.LocalAudio
import app.nocturne.net.Link
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import app.nocturne.data.Playlist
import app.nocturne.data.Track
import app.nocturne.net.BrowsePage
import app.nocturne.net.Issue
import app.nocturne.net.Item
import app.nocturne.net.Links
import app.nocturne.net.Release
import app.nocturne.net.Updates
import app.nocturne.BuildConfig
import app.nocturne.net.SearchKind
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

enum class Tab { Home, Search, Explore, Library }

sealed interface Screen {
    val key: String

    data class Browse(val id: String, val params: String?, val title: String) : Screen {
        override val key get() = "browse:$id:${params ?: ""}"
    }
    data class LocalList(val id: String) : Screen {
        override val key get() = "list:$id"
    }
    data class AccountPlaylist(val id: String) : Screen {
        override val key get() = "account:$id"
    }
    data object Favorites : Screen { override val key = "favorites" }
    data object History : Screen { override val key = "history" }
    data object Downloads : Screen { override val key = "downloads" }
    data object LocalFiles : Screen { override val key = "files" }
    data object Settings : Screen { override val key = "settings" }
    data object SignIn : Screen { override val key = "signin" }
    data object Equalizer : Screen { override val key = "equalizer" }
}

sealed interface PageState {
    data object Loading : PageState
    data class Ready(val page: BrowsePage) : PageState
    data class Failed(val kind: Issue.Kind) : PageState
}

/** Where a track menu was opened from, which decides the extra actions it offers. */
data class MenuTarget(
    val track: Track,
    val listId: String? = null,
    val accountList: AccountList? = null,
    val queueIndex: Int? = null,
    val removable: Boolean = false,
)

sealed interface Dialog {
    data class NewPlaylist(val tracks: List<Track> = emptyList()) : Dialog
    data class AddTo(val tracks: List<Track>) : Dialog
    data class Rename(val list: Playlist) : Dialog
    /** Exactly one of the two is set: a playlist on the phone, or one in the YouTube Music account. */
    data class DeletePlaylist(val list: Playlist? = null, val account: AccountList? = null) : Dialog
    data object ClearHistory : Dialog
    data object DeleteDownloads : Dialog
    data class Update(val release: Release) : Dialog
}

/** A picture waiting to be cropped into the cover of the playlist [listId]. */
class CropRequest(val listId: String, val picture: android.graphics.Bitmap)

enum class UpdateState { Idle, Checking, UpToDate, Failed }

class AppModel(val app: NocturneApp) : ViewModel() {
    val library get() = app.library
    val player get() = app.player
    val downloads get() = app.downloads
    val account get() = app.account
    val settings get() = app.settings
    private val s get() = app.strings

    // region Navigation

    var tab by mutableStateOf(Tab.Home)
        private set
    private val stacks = mutableStateMapOf<Tab, List<Screen>>()
    val screen: Screen? get() = stacks[tab]?.lastOrNull()
    var showPlayer by mutableStateOf(false)
    var menu by mutableStateOf<MenuTarget?>(null)
    var dialog by mutableStateOf<Dialog?>(null)
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    var wantsNotificationPermission by mutableStateOf(false)
    var sleepSheet by mutableStateOf(false)
    var crop by mutableStateOf<CropRequest?>(null)
    var updateState by mutableStateOf(UpdateState.Idle)
        private set

    fun select(next: Tab) {
        // Tapping the tab you are on returns to its first page.
        if (next == tab) stacks[tab] = emptyList() else tab = next
    }

    fun open(next: Screen) {
        if (screen == next) return
        stacks[tab] = stacks[tab].orEmpty() + next
    }

    fun open(link: Link) = open(Screen.Browse(link.id, link.params, link.title))

    /** False when there is nowhere left to go back to and the app should close. */
    fun back(): Boolean {
        val stack = stacks[tab].orEmpty()
        return when {
            stack.isNotEmpty() -> { stacks[tab] = stack.dropLast(1); true }
            tab != Tab.Home -> { tab = Tab.Home; true }
            else -> false
        }
    }

    fun say(text: String) { messages.tryEmit(text) }

    // endregion
    // region Playing

    /** [from] names the playlist or album the songs were started from, so Home can offer it again. */
    fun play(tracks: List<Track>, index: Int = 0, shuffle: Boolean? = null, from: RecentList? = null) {
        if (tracks.isEmpty()) return
        player.play(tracks, index, shuffle)
        if (from != null && from.title.isNotBlank()) library.recordList(from)
        if (!settings.value.askedNotifications && settings.value.onboarded) wantsNotificationPermission = true
    }

    fun shufflePlay(tracks: List<Track>, from: RecentList? = null) {
        if (tracks.isEmpty()) return
        play(tracks, tracks.indices.random(), shuffle = true, from = from)
    }

    /** Opens a list Home remembered. False when it no longer exists. */
    fun open(recent: RecentList): Boolean {
        when (recent.kind) {
            "local" -> if (library.data.lists.any { it.id == recent.id }) open(Screen.LocalList(recent.id)) else return false
            "account" -> if (library.data.accountLists.orEmpty().any { it.id == recent.id }) open(Screen.AccountPlaylist(recent.id)) else return false
            else -> open(Screen.Browse(recent.id, recent.params, recent.title))
        }
        return true
    }

    // endregion
    // region Adaptive colour

    /** The colour of the playing song's cover, or null when nothing plays or the cover has no colour. */
    var seed by mutableStateOf<Color?>(null)
        private set

    @androidx.annotation.VisibleForTesting
    fun previewSeed(color: Color?) { seed = color }

    /** A colour shown instead of [seed] while the first-run page demonstrates the adaptive theme. */
    var demoSeed by mutableStateOf<Color?>(null)

    private suspend fun coverColor(track: Track): Color? = withContext(Dispatchers.IO) {
        val source: Any = (if (track.id in library.data.downloads) downloads.coverFor(track.id) else null) ?: track.coverUrl ?: return@withContext null
        runCatching {
            val request = ImageRequest.Builder(app).data(source).size(72).allowHardware(false).build()
            val bitmap = (app.imageLoader.execute(request).drawable as? BitmapDrawable)?.bitmap ?: return@runCatching null
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            CoverTone.of(pixels)?.let { Color(it) }
        }.getOrNull()
    }

    init {
        if (settings.value.autoUpdate && settings.value.onboarded) checkUpdate(asked = false)
        viewModelScope.launch {
            // The old colour stays until the new cover has been read, so the page never flashes back to grey between songs.
            player.state.map { it.current }.distinctUntilChanged { a, b -> a?.id == b?.id && a?.cover == b?.cover }
                .collectLatest { track -> seed = if (track == null) null else coverColor(track) }
        }
    }

    fun playNext(track: Track) {
        player.playNext(track)
        say(s.addedToQueue)
    }

    fun enqueue(tracks: List<Track>) {
        player.enqueue(tracks)
        say(s.addedToQueue)
    }

    init {
        viewModelScope.launch {
            player.errors.collect {
                // The service retries on its own first; only speak up if playback stays stopped.
                delay(6000)
                if (player.failed()) say(s.playbackFailed)
            }
        }
    }

    // endregion
    // region Library actions

    fun toggleFavorite(track: Track) {
        val on = library.toggleFavorite(track)
        account.like(track, on)
        say(if (on) s.addedToFavorites else s.removedFromFavorites)
    }

    fun download(tracks: List<Track>) {
        val wanted = tracks.filter { it.video != null && it.id !in library.data.downloads }.distinctBy { it.id }
        if (wanted.isEmpty()) {
            say(s.allDownloaded)
            return
        }
        downloads.enqueue(wanted)
        say(s.downloadStarted(wanted.size))
        if (!settings.value.askedNotifications) wantsNotificationPermission = true
    }

    fun addToPlaylist(list: Playlist, tracks: List<Track>) {
        library.addToPlaylist(list.id, tracks)
        say(s.added(s.mixName(list.name).takeIf { list.starter != null } ?: list.name))
    }

    fun addToAccountList(list: AccountList, tracks: List<Track>) {
        tracks.forEach { account.add(it, list) }
        say(s.added(list.name))
    }

    /**
     * A new playlist is made in the YouTube Music account when signed in, so it exists there too.
     * Songs that are files on the phone cannot live on YouTube, so a list with any of those stays here.
     */
    fun createPlaylist(name: String, tracks: List<Track>) {
        val title = name.trim().ifEmpty { s.newPlaylist }
        fun local() {
            val id = library.createPlaylist(title, tracks)
            if (tracks.isEmpty()) open(Screen.LocalList(id)) else say(s.added(title))
        }
        if (!account.signedIn || tracks.any { it.video == null }) return local()
        creating = true
        account.create(title, tracks) { made ->
            creating = false
            if (made == null) {
                local()
                say(s.createdOnPhoneOnly)
            } else if (tracks.isEmpty()) {
                open(Screen.AccountPlaylist(made.id))
                say(s.createdOnYouTube)
            } else say(s.added(title))
        }
    }

    /** True while YouTube Music is being asked to make a playlist. */
    var creating by mutableStateOf(false)
        private set
    var deleting by mutableStateOf(false)
        private set

    /** Removes a playlist from the account too. The page closes only once YouTube Music has agreed. */
    fun deleteAccountList(list: AccountList) {
        deleting = true
        account.delete(list) { ok ->
            deleting = false
            if (ok) {
                forget(Screen.AccountPlaylist(list.id))
                app.covers.prune()
                say(s.deletedFromYouTube)
            } else say(s.issue(Issue.Kind.Write))
        }
    }

    private fun forget(gone: Screen) {
        stacks.keys.toList().forEach { t -> stacks[t] = stacks[t].orEmpty().filter { it != gone } }
    }

    /** A picture was picked for a playlist: open it in the crop page. */
    fun chooseCover(listId: String, uri: Uri?) {
        uri ?: return
        viewModelScope.launch {
            val picture = withContext(Dispatchers.IO) { app.covers.load(uri) }
            if (picture == null) say(s.coverFailed) else crop = CropRequest(listId, picture)
        }
    }

    /** Saves the part of the picture inside the crop frame as the playlist's cover. */
    fun finishCrop(request: CropRequest, left: Int, top: Int, side: Int) {
        crop = null
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { app.covers.save(request.listId, request.picture, left, top, side) }
            if (!ok) say(s.coverFailed)
        }
    }

    // endregion
    // region Updates

    /** Looks for a newer version. A check the user asked for always answers; the one at start-up only speaks up when there is news. */
    fun checkUpdate(asked: Boolean) {
        if (updateState == UpdateState.Checking || BuildConfig.UPDATE_URL.isEmpty()) return
        updateState = UpdateState.Checking
        viewModelScope.launch {
            val found = runCatching { Updates.check(app.http, BuildConfig.UPDATE_URL, BuildConfig.VERSION_NAME, s.turkish) }
            val release = found.getOrNull()
            updateState = when {
                found.isFailure -> if (asked) UpdateState.Failed else UpdateState.Idle
                release == null -> if (asked) UpdateState.UpToDate else UpdateState.Idle
                else -> UpdateState.Idle
            }
            if (release != null && (asked || release.version != settings.value.skippedVersion)) dialog = Dialog.Update(release)
        }
    }

    fun clearCover(listId: String) = app.covers.clear(listId)

    /** The picture to show for a playlist: its own cover if it has one, else its first song's. */
    fun shelfCover(shelf: Shelf, cover: (Track) -> Any?): Any? =
        app.covers.fileFor(shelf.id)
            ?: (shelf.account?.tracks?.firstOrNull() ?: shelf.local?.ids?.firstNotNullOfOrNull { library.data.tracks[it] })?.let(cover)

    /** Copies a YouTube Music playlist or album into the local playlists. */
    fun savePage(screen: Screen.Browse, page: BrowsePage) {
        val existing = library.data.lists.firstOrNull { it.sourceId == screen.id }
        if (existing != null) {
            say(s.alreadySaved)
            return
        }
        if (page.tracks.isEmpty()) return
        library.createPlaylist(page.title ?: screen.title, page.tracks, sourceId = screen.id)
        say(s.savedPlaylist)
    }

    fun deletePlaylist(list: Playlist) {
        library.deletePlaylist(list.id)
        forget(Screen.LocalList(list.id))
        app.covers.prune()
    }

    fun removeLocalFile(track: Track) {
        player.forget(track.id)
        app.library.removeTrack(track.id)
        app.scope.launch(Dispatchers.IO) { LocalAudio.forget(app, track) }
    }

    fun importFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val tracks = withContext(Dispatchers.IO) {
                uris.mapNotNull { LocalAudio.read(app, it) }
            }
            library.change { d ->
                d.addAll(tracks).copy(localFiles = (tracks.map { it.id } + d.localFiles).distinct())
            }
        }
    }

    // endregion
    // region Browse pages

    val pages = mutableStateMapOf<String, PageState>()
    private val pageJobs = HashMap<String, Job>()

    fun loadPage(screen: Screen.Browse, force: Boolean = false) {
        val key = screen.key
        if (!force && (pages[key] is PageState.Ready || pageJobs[key]?.isActive == true)) return
        pageJobs[key]?.cancel()
        if (pages[key] !is PageState.Ready) pages[key] = PageState.Loading
        pageJobs[key] = viewModelScope.launch {
            pages[key] = try {
                PageState.Ready(app.innertube.load(screen.id, screen.params))
            } catch (e: Issue) {
                PageState.Failed(e.kind)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PageState.Failed(Issue.Kind.Browse)
            }
            // Keep memory bounded: old pages reload when revisited.
            if (pages.size > 40) pages.keys.filter { it != key }.take(pages.size - 40).forEach { pages.remove(it) }
        }
    }

    // endregion
    // region Search

    var query by mutableStateOf("")
    var kind by mutableStateOf(SearchKind.Songs)
        private set
    var results by mutableStateOf<List<Item>?>(null)
        private set
    var searching by mutableStateOf(false)
        private set
    var searchIssue by mutableStateOf<Issue.Kind?>(null)
        private set
    private var searchJob: Job? = null

    fun choose(next: SearchKind) {
        if (kind == next) return
        kind = next
        if (query.isNotBlank()) search()
    }

    fun clearSearch() {
        searchJob?.cancel()
        query = ""
        results = null
        searching = false
        searchIssue = null
    }

    fun search(term: String = query) {
        val text = term.trim()
        query = text
        searchJob?.cancel()
        if (text.isEmpty()) {
            clearSearch()
            return
        }
        // A pasted link opens what it points at instead of searching for its text.
        Links.browseId(text)?.takeIf { Links.videoId(text) == null }?.let { id ->
            clearSearch()
            open(Screen.Browse(id, null, ""))
            return
        }
        searching = true
        searchIssue = null
        searchJob = viewModelScope.launch {
            try {
                val video = Links.videoId(text)
                if (video != null) {
                    val track = Links.describe(video, app.http)
                    results = listOf(Item.Song(track))
                    play(listOf(track))
                } else {
                    results = app.innertube.search(text, kind).items
                    library.recordSearch(text)
                }
            } catch (e: Issue) {
                results = null
                searchIssue = e.kind
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                results = null
                searchIssue = Issue.Kind.Search
            }
            searching = false
        }
    }

    // endregion
    // region Recommendations

    var forYou by mutableStateOf<List<Track>>(emptyList())
        private set
    var forYouSeeds by mutableStateOf<List<Track>>(emptyList())
        private set
    private var forYouKey = ""
    private var forYouAt = 0L

    /** "For you" on Home: the radios of the two artists listened to most recently. */
    fun refreshForYou() {
        val data = library.data
        val artists = HashSet<String>()
        val seeds = data.resolve(data.history.take(30)).filter { it.video != null && artists.add(it.artist.lowercase()) }.take(2)
        val key = seeds.joinToString("|") { it.id }
        if (seeds.isEmpty()) {
            forYou = emptyList()
            forYouSeeds = emptyList()
            return
        }
        if (key == forYouKey && System.currentTimeMillis() - forYouAt < 3600_000 && forYou.isNotEmpty()) return
        forYouKey = key
        viewModelScope.launch {
            val lists = seeds.map { seed -> async { runCatching { app.innertube.related(seed.id) }.getOrDefault(emptyList()) } }.awaitAll()
            val heard = library.data.history.toHashSet()
            // Interleave the radios so both artists show up near the top.
            val mixed = ArrayList<Track>()
            for (i in 0 until (lists.maxOfOrNull { it.size } ?: 0)) lists.forEach { l -> l.getOrNull(i)?.let { mixed += it } }
            val picks = mixed.filter { it.id !in heard }.distinctBy { it.id }.take(12)
            if (picks.isNotEmpty() && key == forYouKey) {
                forYou = picks
                forYouSeeds = seeds
                forYouAt = System.currentTimeMillis()
            } else if (picks.isEmpty()) forYouKey = ""
        }
    }

    // endregion

    class Factory(private val app: NocturneApp) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = AppModel(app) as T
    }
}
