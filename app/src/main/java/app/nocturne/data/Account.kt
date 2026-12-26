package app.nocturne.data

import android.webkit.CookieManager
import app.nocturne.net.Credentials
import app.nocturne.net.Identity
import app.nocturne.net.Innertube
import app.nocturne.net.Issue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AccountState(
    val signedIn: Boolean = false,
    val history: List<Track> = emptyList(),
    val recentLists: List<RecentList> = emptyList(),
    val older: List<Track>? = null,
    val reading: Boolean = false,
    val readFailed: Boolean = false,
    val sendFailed: Boolean = false,
    val busy: Boolean = false,
    val problem: Issue.Kind? = null,
    /** The libraries to choose from, while the user is being asked which one to sync with. */
    val choices: List<Identity>? = null,
    /** True while the list of libraries is being fetched, right after sign-in or because the user asked. */
    val asking: Boolean = false,
    /** Set when the user asked to switch but this sign-in has only the one library. */
    val onlyOne: Boolean = false,
    /** The list of libraries could not be fetched; holds what went wrong, in a form that can be passed on. */
    val askFailed: String? = null,
) {
    /** The account question is on screen in one of its forms. */
    val questioning: Boolean get() = asking || choices != null || askFailed != null
}

/**
 * Account pairing without an API key: the user signs in to YouTube Music once in an in-app page,
 * and library requests then carry that session the same way music.youtube.com does.
 */
class Account(
    private val api: Innertube,
    private val library: Library,
    private val settings: Settings,
    private val scope: CoroutineScope,
    /**
     * A second way to the list of libraries: the same question put from inside the signed-in
     * YouTube Music page, which answers with the raw reply or null.
     */
    private val page: (suspend () -> String?)? = null,
) {
    private val _state = MutableStateFlow(AccountState())
    val state: StateFlow<AccountState> get() = _state
    private var schedule: Job? = null
    private var work: Job? = null
    private var again = false
    private var runs = 0

    val signedIn: Boolean get() = _state.value.signedIn && api.credentials != null

    fun restore() {
        val prefs = settings.value
        if (!prefs.signedIn) return
        val credentials = parse(prefs.cookie)
        if (credentials == null) {
            _state.update { it.copy(problem = Issue.Kind.SignedOut) }
            return
        }
        api.credentials = credentials
        api.page = prefs.accountPage.ifEmpty { null }
        api.authUser = prefs.accountUser
        _state.update { it.copy(signedIn = true) }
        startSchedule()
        sync()
    }

    /** Called when the sign-in page reaches music.youtube.com. True once a session cookie is present. */
    fun adopt(cookie: String?): Boolean {
        val credentials = parse(cookie ?: "") ?: return false
        resetHistory()
        api.credentials = credentials
        api.page = null
        api.authUser = 0
        settings.update { it.copy(signedIn = true, cookie = credentials.cookie, accountPage = "", accountUser = 0, accountName = "") }
        _state.value = AccountState(signedIn = true, asking = true)
        startSchedule()
        ask(afterSignIn = true)
        return true
    }

    /** Fetches the libraries of this sign-in so the user can switch to another one. */
    fun askIdentities() {
        if (!signedIn || _state.value.asking) return
        _state.update { it.copy(asking = true, onlyOne = false, askFailed = null, problem = null) }
        ask(afterSignIn = false)
    }

    /** Puts the question again after it could not be fetched. */
    fun askAgain() {
        if (!signedIn || _state.value.asking) return
        _state.update { it.copy(asking = true, askFailed = null) }
        ask(afterSignIn = first)
    }

    /** True until a library has been settled on for this sign-in. */
    private val first: Boolean get() = settings.value.accountName.isEmpty() && library.data.accountSync == null

    /**
     * One address can hold several libraries. Right after sign-in nothing is pulled until the user has
     * said which, so the wrong one's likes never land in the favourites.
     */
    private fun ask(afterSignIn: Boolean) {
        scope.launch {
            val found = try {
                identities()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (_state.value.signedIn) _state.update { it.copy(asking = false, askFailed = e.message ?: e.javaClass.simpleName) }
                return@launch
            }
            if (!_state.value.signedIn) return@launch
            when {
                found.size > 1 -> _state.update { it.copy(asking = false, choices = found) }
                afterSignIn -> {
                    _state.update { it.copy(asking = false) }
                    found.singleOrNull()?.let { one -> settings.update { it.copy(accountName = one.name) } }
                    sync()
                }
                else -> _state.update { it.copy(asking = false, onlyOne = true) }
            }
        }
    }

    /** The libraries, asked directly first and from inside the signed-in page when that brings nothing. */
    private suspend fun identities(): List<Identity> {
        val notes = ArrayList<String>()
        try {
            for ((how, ask) in Innertube.ACCOUNT_ASKS) {
                val reply = withContext(Dispatchers.IO) { api.accounts(ask) }
                Innertube.identities(reply).takeIf { it.isNotEmpty() }?.let { return it }
                notes += "direct $how " + Innertube.taken(reply) + Innertube.shape(reply)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            notes += "direct " + if (e is Issue) e.kind.name + (if (e.code != 0) " " + e.code else "") else e.javaClass.simpleName
        }
        val answer = page?.let { ask -> runCatching { ask() }.getOrNull() }
        if (answer == null) notes += "page none" else {
            val (found, said) = Innertube.pageIdentities(answer)
            if (found.isNotEmpty()) return found
            notes += said
        }
        // What each way got, by the names of its fields only: it says why, and holds nothing personal.
        throw java.io.IOException(("accounts_list " + notes.joinToString("; ")).take(2400))
    }

    /** The library requests are made as right now, matched against [AccountState.choices]. */
    fun isCurrent(identity: Identity): Boolean = identity.page == api.page && identity.user == api.authUser

    /** Whether [identity] gets the tick: what YouTube has selected before a choice was made here, what is in use after. */
    fun marked(identity: Identity): Boolean = if (first) identity.selected else isCurrent(identity)

    /**
     * Syncs with [identity] from now on. Null closes the question: the first time that settles on the
     * one YouTube itself has selected, later it keeps what was in use.
     */
    fun choose(identity: Identity?) {
        val first = first
        val wanted = identity ?: if (first) _state.value.choices?.firstOrNull { it.selected } else null
        _state.update { it.copy(choices = null, askFailed = null, asking = false) }
        if (!signedIn) return
        if (wanted == null || (isCurrent(wanted) && !first)) {
            // Declining the very first question still has to start the sync, with the default library.
            if (first) sync()
            return
        }
        val changed = !isCurrent(wanted)
        work?.cancel()
        if (changed) resetHistory()
        api.page = wanted.page
        api.authUser = wanted.user
        settings.update { it.copy(accountPage = wanted.page.orEmpty(), accountUser = wanted.user, accountName = wanted.name) }
        created.clear()
        removed.clear()
        // The other library's playlists are not this one's: they go until the pull brings the right ones.
        if (changed) library.change { d ->
            val gone = d.accountLists.orEmpty().map { it.id }.toSet()
            d.copy(accountLists = null, accountSync = null, recentLists = d.recentLists.filter { it.kind != "account" || it.id !in gone })
        }
        runs++
        _state.update { it.copy(busy = false, problem = null) }
        again = false
        sync()
    }

    fun clearOnlyOne() = _state.update { it.copy(onlyOne = false) }

    /** Shows the question with [choices] as they are, for pictures of the screen. */
    fun preview(choices: List<Identity>?, failed: String? = null) = _state.update { it.copy(choices = choices, askFailed = failed) }

    fun signOut() {
        resetHistory()
        schedule?.cancel()
        work?.cancel()
        api.credentials = null
        api.page = null
        api.authUser = 0
        settings.update { it.copy(signedIn = false, cookie = "", accountPage = "", accountUser = 0, accountName = "") }
        runCatching {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
        }
        _state.value = AccountState()
        library.change { it.copy(accountLists = null, accountSync = null) }
    }

    private fun startSchedule() {
        schedule?.cancel()
        schedule = scope.launch {
            while (isActive) {
                delay(30 * 60_000L)
                sync()
            }
        }
    }

    private var reading: Job? = null
    private var extending: Job? = null
    fun extendHistory() {
        if (!signedIn || state.value.questioning || !settings.value.readHistory ||
            state.value.older != null || extending?.isActive == true) return
        extending = scope.launch {
            try {
                val tracks = withContext(Dispatchers.IO) { api.extendedHistory() }
                if (isActive) _state.update { it.copy(older = tracks) }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
              catch (_: Exception) { /* The initial shelf remains available. */ }
        }
    }
    @Volatile private var historyGeneration = 0

    /** Drop the previous channel's data, leaving the user's device preferences intact. */
    private fun resetHistory() {
        historyGeneration++
        extending?.cancel()
        extending = null
        reading?.cancel()
        reading = null
        _state.update { it.copy(history = emptyList(), recentLists = emptyList(), older = null, reading = false, readFailed = false, sendFailed = false) }
    }

    fun readHistory(on: Boolean) {
        if (!on) {
            settings.update { it.copy(readHistory = false, sendHistory = false) }
            resetHistory()
            return
        }
        if (!signedIn) return
        settings.update { it.copy(readHistory = true) }
        refreshHistory()
    }

    fun sharePlays(on: Boolean) {
        historyGeneration++
        settings.update { it.copy(sendHistory = on && signedIn && it.readHistory) }
        _state.update { it.copy(sendFailed = false) }
    }

    private fun refreshHistory() {
        if (!signedIn || state.value.questioning || !settings.value.readHistory || reading?.isActive == true) return
        _state.update { it.copy(reading = true, readFailed = false) }
        reading = scope.launch {
            try {
                val (recent, links) = withContext(Dispatchers.IO) { api.historySnapshot() }
                if (isActive) {
                    // Drop pages belonging to a previous snapshot, including after a remote clear.
                    val changed = recent != state.value.history
                    if (changed) {
                        extending?.cancel()
                        extending = null
                    }
                    val explicit = links.map { RecentList("browse", it.id, it.title, it.cover, it.params) }
                    _state.update { it.copy(history = recent, recentLists = explicit,
                        older = if (changed) null else it.older, reading = false) }
                    val more = api.recentShelves().map { RecentList("browse", it.id, it.title, it.cover, it.params) }
                    if (isActive && more.isNotEmpty()) _state.update {
                        it.copy(recentLists = (explicit + more).distinctBy { r -> r.id }.take(12))
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                if (isActive) _state.update { it.copy(reading = false, readFailed = true) }
            }
        }
    }

    fun onPlay(track: Track) {
        val id = track.video ?: return
        val generation = historyGeneration
        fun enabled() = signedIn && !state.value.questioning && settings.value.readHistory &&
            settings.value.sendHistory && generation == historyGeneration
        if (!enabled()) return
        scope.launch {
            try {
                api.reportPlay(id, ::enabled)
                if (enabled()) _state.update { it.copy(sendFailed = false) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                if (enabled()) _state.update { it.copy(sendFailed = true) }
            }
        }
    }

    fun sync() {
        if (!_state.value.signedIn) return
        refreshHistory()
        if (_state.value.busy) {
            again = true
            return
        }
        _state.update { it.copy(busy = true, problem = null) }
        val run = ++runs
        work = scope.launch {
            try {
                val fetched = withContext(Dispatchers.IO) { api.accountLists() }
                library.change { d ->
                    val lists = settle(fetched, d.accountLists.orEmpty())
                    // Liked Music is mirrored into favourites so hearts agree on both sides.
                    val liked = lists.firstOrNull { it.id == "VLLM" }?.tracks.orEmpty()
                    val known = d.favorites.toHashSet()
                    d.addAll(liked).copy(
                        accountLists = lists,
                        accountSync = System.currentTimeMillis(),
                        favorites = liked.map { it.id }.filter { it !in known } + d.favorites,
                    )
                }
            } catch (e: Issue) {
                _state.update { it.copy(problem = e.kind) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(problem = Issue.Kind.Browse) }
            } finally {
                // A pull that was called off for another library must not mark the new one as finished.
                if (run == runs) {
                    _state.update { it.copy(busy = false) }
                    if (again) {
                        again = false
                        sync()
                    }
                }
            }
        }
    }

    /** Sends one change to the account, then pulls so the local copy matches what YouTube Music kept. */
    private fun write(action: suspend () -> Unit, failed: () -> Unit = {}) {
        if (!signedIn) return
        scope.launch {
            try {
                withContext(Dispatchers.IO) { action() }
            } catch (e: Exception) {
                _state.update { it.copy(problem = (e as? Issue)?.kind ?: Issue.Kind.Write) }
                failed()
            }
            sync()
        }
    }

    private fun show(list: AccountList, tracks: List<Track>) = library.change { d ->
        d.copy(accountLists = d.accountLists?.map { if (it.id == list.id) it.copy(tracks = tracks) else it })
    }

    fun like(track: Track, on: Boolean) {
        val id = track.video ?: return
        write({ api.like(id, on) })
    }

    fun add(track: Track, list: AccountList) {
        val id = track.video ?: return
        if (!signedIn || list.tracks.any { it.id == id }) return
        show(list, list.tracks + track)
        write({ if (list.id == "VLLM") api.like(id, true) else api.addToAccountList(list.id, id) })
    }

    fun remove(track: Track, list: AccountList) {
        if (!signedIn) return
        show(list, list.tracks.filter { it.id != track.id })
        write({ if (list.id == "VLLM") api.like(track.id, false) else api.removeFromAccountList(list.id, track) })
    }

    /**
     * YouTube Music can take a moment to list a playlist that was just made, or to stop listing one
     * that was just removed. Until it catches up, a pull must not undo what the user just did.
     */
    private fun settle(fetched: List<AccountList>, current: List<AccountList>): List<AccountList> {
        val now = System.currentTimeMillis()
        created.values.removeAll { now - it > SETTLE }
        removed.values.removeAll { now - it > SETTLE }
        val known = fetched.map { it.id }.toHashSet()
        created.keys.removeAll { it in known }
        val waiting = current.filter { created.containsKey(it.id) && it.id !in known }
        return waiting + fetched.filter { !removed.containsKey(it.id) }
    }

    /** Moves a song inside an account playlist, here at once and then in the account. */
    fun move(list: AccountList, from: Int, to: Int) {
        if (!signedIn || from == to || from !in list.tracks.indices || to !in list.tracks.indices) return
        val order = list.tracks.toMutableList().apply { add(to, removeAt(from)) }
        val moved = order[to]
        val setId = moved.setId ?: return
        show(list, order)
        write({ api.moveInAccountList(list.id, setId, order.getOrNull(to + 1)?.setId) })
    }

    /** True when every song of the list can be reordered in the account. */
    fun canReorder(list: AccountList): Boolean =
        signedIn && list.id != "VLLM" && list.tracks.size > 1 && list.tracks.all { it.setId != null }

    /**
     * Makes a playlist in the account and shows it at once. [done] gets the new list, or null when
     * YouTube Music did not accept it, so the caller can keep the playlist on the phone instead.
     */
    fun create(name: String, tracks: List<Track>, done: (AccountList?) -> Unit) {
        if (!signedIn) return done(null)
        val songs = tracks.filter { it.video != null }.distinctBy { it.id }
        scope.launch {
            val id = try {
                withContext(Dispatchers.IO) {
                    // Long lists are made with their first hundred songs and filled up afterwards.
                    val made = api.createAccountList(name, songs.take(100).map { it.id })
                    if (songs.size > 100) runCatching { api.addAllToAccountList(made, songs.drop(100).map { it.id }) }
                    made
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(problem = (e as? Issue)?.kind ?: Issue.Kind.Write) }
                done(null)
                return@launch
            }
            val list = AccountList(id = id, name = name, tracks = songs)
            created[id] = System.currentTimeMillis()
            library.change { d ->
                d.addAll(songs).copy(accountLists = listOf(list) + d.accountLists.orEmpty().filter { it.id != id }).withListFirst(id)
            }
            done(list)
            // The pull fills in what only YouTube Music knows, such as each song's place in the list.
            delay(4000)
            sync()
        }
    }

    /** Whether the account lets this list be removed at all (Liked Music and the like cannot be). */
    fun canRemove(list: AccountList): Boolean = signedIn && Innertube.removableId(list.id) != null

    /** Removes a playlist from the account, and from the phone once the account has accepted it. */
    fun delete(list: AccountList, done: (Boolean) -> Unit) {
        if (!canRemove(list)) return done(false)
        scope.launch {
            try {
                withContext(Dispatchers.IO) { api.removeAccountList(list.id) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(problem = (e as? Issue)?.kind ?: Issue.Kind.Write) }
                done(false)
                return@launch
            }
            removed[list.id] = System.currentTimeMillis()
            created.remove(list.id)
            library.change { d -> d.copy(accountLists = d.accountLists?.filter { it.id != list.id }).withoutList(list.id) }
            done(true)
        }
    }

    private val created = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val removed = java.util.concurrent.ConcurrentHashMap<String, Long>()

    fun clearProblem() = _state.update { it.copy(problem = null) }

    companion object {
        private const val SETTLE = 3 * 60_000L

        /** A cookie header is only a session when it carries the value requests are signed with. */
        fun parse(cookie: String): Credentials? {
            val pairs = cookie.split(";").mapNotNull {
                val i = it.indexOf('=')
                if (i <= 0) null else it.substring(0, i).trim() to it.substring(i + 1).trim()
            }.toMap()
            val sapisid = pairs["SAPISID"] ?: pairs["__Secure-3PAPISID"] ?: return null
            return Credentials(cookie.trim(), sapisid)
        }
    }
}
