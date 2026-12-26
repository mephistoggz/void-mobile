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
import app.nocturne.data.Discovery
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
import app.nocturne.net.ForeignList
import app.nocturne.net.ForeignSong
import app.nocturne.net.Lists
import app.nocturne.net.Match
import app.nocturne.net.Spotify
import app.nocturne.net.SpotifyPlaylist
import app.nocturne.data.Span
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

enum class Tab { Home, Search, Flow, Library }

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
    data object Explore : Screen { override val key = "explore" }
    data object FlowHistory : Screen { override val key = "flow-history" }
    data object History : Screen { override val key = "history" }
    data object Downloads : Screen { override val key = "downloads" }
    data object LocalFiles : Screen { override val key = "files" }
    data class SettingsDetail(val section: SettingsSection) : Screen { override val key = "settings-" + section.name }
    data object Settings : Screen { override val key = "settings" }
    data object SignIn : Screen { override val key = "signin" }
    data object Equalizer : Screen { override val key = "equalizer" }
    data object Import : Screen { override val key = "import" }
    data object Spotify : Screen { override val key = "spotify" }
}

/** Where bringing a list in from elsewhere stands. */
sealed interface ImportState {
    data object Idle : ImportState
    data object Loading : ImportState
    data class Found(val list: ForeignList) : ImportState
    data class Matching(val list: ForeignList, val done: Int) : ImportState
    data class Done(val name: String, val total: Int, val found: Int, val missed: List<ForeignSong>, val open: Screen?) : ImportState
    /** [empty] is a file without songs; otherwise [kind] says what went wrong. */
    data class Failed(val kind: Issue.Kind?, val empty: Boolean = false) : ImportState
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
    internal var lastCanvas: CanvasMemory? = null
    internal var upcoming: UpcomingFeed? = null
    var widgetShare by mutableStateOf(false)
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
        if (next == Tab.Flow && tab != next) previousTab = tab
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
    // region Import

    var importLink by mutableStateOf("")
    var importState by mutableStateOf<ImportState>(ImportState.Idle)
        private set
    private var importJob: Job? = null

    /** Opens the import page; with a link it starts reading the list at once. */
    fun openImport(link: String = "") {
        if (importState !is ImportState.Matching) {
            importLink = link.trim()
            importState = ImportState.Idle
        }
        open(Screen.Import)
        if (link.isNotBlank() && importState is ImportState.Idle) fetchImport()
    }

    fun resetImport() {
        importJob?.cancel()
        importState = ImportState.Idle
        importLink = ""
    }

    fun fetchImport() {
        val link = importLink.trim()
        if (link.isEmpty()) return
        importJob?.cancel()
        importState = ImportState.Loading
        importJob = viewModelScope.launch {
            importState = try {
                ImportState.Found(Spotify.load(app.http, link))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ImportState.Failed((e as? Issue)?.kind ?: Issue.Kind.Browse)
            }
        }
    }

    /** The signed-in Spotify library as it was last read, kept so that coming back to it shows it at once. */
    var spotifyLists by mutableStateOf<List<SpotifyPlaylist>>(emptyList())
    /** Shows the Spotify library from [spotifyLists] without a page behind it, for pictures of the screen. */
    var spotifyPreview = false

    /** A list read from the signed-in Spotify page: back on the import page it waits to be brought over. */
    fun foundImport(list: ForeignList) {
        importJob?.cancel()
        importLink = ""
        importState = ImportState.Found(list)
        if (screen == Screen.Spotify) back()
    }

    /** A list exported to a file: CSV from an export tool, or plain "Artist - Song" lines. */
    fun importFile(uri: Uri?) {
        uri ?: return
        importJob?.cancel()
        importState = ImportState.Loading
        importJob = viewModelScope.launch {
            val read = withContext(Dispatchers.IO) {
                runCatching {
                    // Not every place a file can come from tells its name; the address usually ends in it.
                    val name = runCatching {
                        app.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
                    val text = app.contentResolver.openInputStream(uri)?.use { it.readBytes().take(4_000_000).toByteArray().toString(Charsets.UTF_8) }.orEmpty()
                    (name?.substringBeforeLast('.')?.replace('_', ' ')?.trim().orEmpty().ifEmpty { s.newPlaylist }) to Lists.read(text)
                }.getOrNull()
            }
            importState = if (read == null || read.second.isEmpty()) ImportState.Failed(null, empty = true)
            else ImportState.Found(ForeignList(read.first, "", null, read.second.take(2000)))
        }
    }

    /** Looks every song up on YouTube Music, a few at a time, and makes a playlist of the ones found. */
    fun runImport(list: ForeignList, toAccount: Boolean) {
        importJob?.cancel()
        importState = ImportState.Matching(list, 0)
        importJob = viewModelScope.launch {
            val gate = Semaphore(4)
            var done = 0
            val found = list.songs.map { song ->
                async {
                    gate.withPermit {
                        val hit = runCatching { Match.pick(song, app.innertube.searchSongs(Match.query(song))) }.getOrNull()
                        done++
                        (importState as? ImportState.Matching)?.let { importState = it.copy(done = done) }
                        hit
                    }
                }
            }.awaitAll()
            val tracks = found.filterNotNull().distinctBy { it.id }
            val missed = list.songs.filterIndexed { i, _ -> found[i] == null }
            if (tracks.isEmpty()) {
                importState = ImportState.Done(list.name, list.songs.size, 0, missed, null)
                return@launch
            }
            fun finish(open: Screen) {
                importState = ImportState.Done(list.name, list.songs.size, found.count { it != null }, missed, open)
            }
            if (toAccount && account.signedIn) {
                account.create(list.name, tracks) { made ->
                    finish(if (made != null) Screen.AccountPlaylist(made.id) else Screen.LocalList(library.createPlaylist(list.name, tracks)))
                    if (made == null) say(s.createdOnPhoneOnly)
                }
            } else finish(Screen.LocalList(library.createPlaylist(list.name, tracks)))
        }
    }

    // endregion
    // region Listening summary

    private var previousTab = Tab.Home
    var showFeed: Boolean
        get() = tab == Tab.Flow
        set(open) {
            if (open && !showFeed) select(Tab.Flow)
            else if (!open && showFeed) select(previousTab)
        }
    var tileIdentify by mutableStateOf(false)
    var showIdentify by mutableStateOf(false)
    var showRecap by mutableStateOf(false)
    var recapSpan by mutableStateOf(Span.Year)

    /** Saves a summary's top songs as a playlist on the phone. */
    fun saveTop(title: String, tracks: List<Track>) {
        if (tracks.isEmpty()) return
        library.createPlaylist(title, tracks)
        say(s.savedPlaylist)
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
        // A Spotify link is a list to bring over, not something to search for.
        if (Spotify.mentions(text)) {
            clearSearch()
            openImport(Regex("https?://\\S+|spotify:\\S+").find(text)?.value ?: text)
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
        val remote = account.state.value.history
        val seeds = Discovery.seeds(data, app.stats.data, remote).filter { it.video != null && !it.id.startsWith("local:") }.take(2)
        val key = seeds.joinToString("|") { it.id } + ":" + remote.hashCode()
        if (key != forYouKey) {
            forYou = emptyList()
            forYouSeeds = emptyList()
            forYouKey = ""
        }
        if (seeds.isEmpty()) {
            forYou = emptyList()
            forYouSeeds = emptyList()
            return
        }
        if (key == forYouKey && System.currentTimeMillis() - forYouAt < 3600_000 && forYou.isNotEmpty()) return
        forYouKey = key
        viewModelScope.launch {
            val lists = seeds.map { seed -> async { runCatching { app.innertube.related(seed.id) }.getOrDefault(emptyList()) } }.awaitAll()
            if (key != forYouKey || remote != account.state.value.history) return@launch
            val picks = Discovery.mix(library.data, app.stats.data, remote, seeds.zip(lists)).take(12).map { it.track }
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
