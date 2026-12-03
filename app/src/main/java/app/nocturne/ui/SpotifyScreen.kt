package app.nocturne.ui

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import app.nocturne.data.PageAsk
import app.nocturne.net.SpotifyPage
import app.nocturne.net.SpotifyPlaylist
import app.nocturne.net.SpotifyStatus
import app.nocturne.net.SpotifyWatch
import kotlinx.coroutines.delay

private sealed interface Step {
    /** Spotify's own sign-in page, for the user to fill in. */
    data object SignIn : Step
    /** The library: being read, then shown to pick from. */
    data object Library : Step
    /** One list's songs are being read off its page. */
    data class Songs(val list: SpotifyPlaylist) : Step
    data class Failed(val detail: String) : Step
}

private fun spotifyCookie(): String? = runCatching { CookieManager.getInstance().getCookie(SpotifyPage.HOME) }.getOrNull()

/** Takes back every cookie Spotify set, which signs the page in the app out. */
private fun forgetSpotify() = runCatching {
    val jar = CookieManager.getInstance()
    for (site in listOf(SpotifyPage.HOME, "https://accounts.spotify.com/", "https://www.spotify.com/")) {
        for (name in SpotifyPage.cookieNames(jar.getCookie(site))) {
            jar.setCookie(site, "$name=; Max-Age=0; Path=/; Domain=.spotify.com")
            jar.setCookie(site, "$name=; Max-Age=0; Path=/")
        }
    }
    jar.flush()
}

/**
 * The user's own Spotify playlists. They sign in on Spotify's page in a web view; after that the
 * same view holds Spotify's web player out of sight, and what it loads and shows is read to list
 * the playlists and, for the one that is picked, its songs. The songs then go the usual way of an
 * import: looked up on YouTube Music and made into a playlist.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SpotifyScreen(env: RowEnv) {
    val model = env.model
    val s = LocalStrings.current
    val palette = LocalPalette.current
    val clipboard = LocalClipboardManager.current
    val preview = model.spotifyPreview
    var step by remember { mutableStateOf<Step>(if (preview || SpotifyPage.signedIn(spotifyCookie())) Step.Library else Step.SignIn) }
    var view by remember { mutableStateOf<WebView?>(null) }
    var loading by remember { mutableStateOf(!preview) }
    var reading by remember { mutableStateOf(!preview) }
    var round by remember { mutableIntStateOf(0) }
    var shown by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<SpotifyStatus?>(null) }
    var mobileAgent by remember { mutableStateOf("") }
    DisposableEffect(Unit) { onDispose { view?.destroy() } }

    suspend fun report(what: String): SpotifyStatus? {
        val page = view ?: return null
        return SpotifyPage.status(PageAsk.read(page, "window.__void ? window.__void.step('$what') : null"))
    }

    fun toSignIn() {
        forgetSpotify()
        model.spotifyLists = emptyList()
        view?.let {
            it.settings.userAgentString = mobileAgent
            it.loadUrl(SpotifyPage.LOGIN)
        }
        step = Step.SignIn
    }

    // The library: the page is scrolled until it has named every playlist.
    LaunchedEffect(step, view, round) {
        val page = view ?: return@LaunchedEffect
        if (step != Step.Library || !reading) return@LaunchedEffect
        val watch = SpotifyWatch()
        while (true) {
            delay(600)
            val status = report("library")
            if (status != null && status.lists != model.spotifyLists.size && status.lists > 0) {
                SpotifyPage.library(PageAsk.read(page, "window.__void.library()")).takeIf { it.isNotEmpty() }?.let { model.spotifyLists = it }
            }
            when (watch.library(status)) {
                SpotifyWatch.Verdict.Wait -> {}
                SpotifyWatch.Verdict.Done -> {
                    reading = false
                    break
                }
                SpotifyWatch.Verdict.SignedOut -> {
                    toSignIn()
                    break
                }
                SpotifyWatch.Verdict.Failed -> {
                    step = Step.Failed(status?.raw ?: "no report from the page at ${page.url}")
                    break
                }
            }
        }
    }

    // One list: its page is scrolled to the end, and the songs it showed go to the import page.
    LaunchedEffect(step, view) {
        val page = view ?: return@LaunchedEffect
        val list = (step as? Step.Songs)?.list ?: return@LaunchedEffect
        progress = null
        page.loadUrl(SpotifyPage.address(list.id) ?: return@LaunchedEffect)
        val watch = SpotifyWatch()
        while (true) {
            delay(600)
            val status = report("tracks")
            if (status?.list == list.id) progress = status
            val verdict = watch.tracks(status, list.id)
            if (verdict == SpotifyWatch.Verdict.Wait) continue
            val read = if (verdict == SpotifyWatch.Verdict.Done) {
                SpotifyPage.songs(PageAsk.read(page, "window.__void.songs('${list.id}')"), list.copy(name = list.name.ifBlank { s.likedSongs }))
            } else null
            if (read != null) model.foundImport(read) else step = Step.Failed(status?.raw ?: "no report from the page at ${page.url}")
            break
        }
    }

    BackHandler(enabled = shown || step is Step.Songs) {
        if (shown) shown = false else step = Step.Library
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            if (step == Step.SignIn) s.spotifySignIn else "Spotify",
            onBack = { if (step is Step.Songs) step = Step.Library else model.back() },
        ) {
            if (step == Step.SignIn && !preview) {
                IconButton(onClick = { view?.loadUrl(SpotifyPage.LOGIN) }) { Icon(Icons.Rounded.Refresh, s.refresh) }
            }
            if (step == Step.Library && !preview) {
                IconButton(enabled = !reading, onClick = {
                    reading = true
                    round++
                    view?.loadUrl(SpotifyPage.HOME)
                }) { Icon(Icons.Rounded.Refresh, s.refresh) }
                IconButton(onClick = { toSignIn() }) { Icon(Icons.AutoMirrored.Rounded.Logout, s.spotifySignOut) }
            }
        }
        if (loading && (step == Step.SignIn || shown)) LinearProgressIndicator(Modifier.fillMaxWidth())
        Box(Modifier.fillMaxSize()) {
            // The page stays in place under everything else: it has to be laid out to load its lists.
            if (!preview) AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    WebView(context).apply {
                        // Without this a web view takes its height from the page, and a page that fills
                        // the window (Spotify's sign-in and its player both do) is then given no height
                        // at all: nothing but its background is drawn.
                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.mediaPlaybackRequiresUserGesture = true
                        // Sign-in pages (Google's among them) refuse a browser that says it is an embedded view.
                        mobileAgent = settings.userAgentString.replace("; wv", "")
                        val signedIn = SpotifyPage.signedIn(spotifyCookie())
                        settings.userAgentString = if (signedIn) SpotifyPage.DESKTOP else mobileAgent
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        val script = runCatching { context.assets.open("spotify.js").use { it.readBytes().decodeToString() } }.getOrDefault("")
                        // Best is to have the listener in the page before the page's own code runs.
                        val early = script.isNotEmpty() && runCatching {
                            WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT).also {
                                if (it) WebViewCompat.addDocumentStartJavaScript(this, script, setOf("https://open.spotify.com"))
                            }
                        }.getOrDefault(false)
                        webViewClient = object : WebViewClient() {
                            private fun settle(v: WebView?, url: String?) {
                                if (!early && v != null && url != null && android.net.Uri.parse(url).host == "open.spotify.com") v.evaluateJavascript(script, null)
                                if (step == Step.SignIn && SpotifyPage.signedIn(spotifyCookie())) {
                                    CookieManager.getInstance().flush()
                                    step = Step.Library
                                    reading = true
                                    round++
                                    v?.settings?.userAgentString = SpotifyPage.DESKTOP
                                    v?.loadUrl(SpotifyPage.HOME)
                                }
                            }

                            // Links that would leave for another app (the Spotify app, a store) stay unopened.
                            override fun shouldOverrideUrlLoading(v: WebView?, request: WebResourceRequest?): Boolean =
                                request?.url?.scheme !in setOf("https", "http")

                            // A sign-in page that did not arrive says so, instead of leaving an empty screen.
                            override fun onReceivedError(v: WebView?, request: WebResourceRequest?, error: android.webkit.WebResourceError?) {
                                if (request?.isForMainFrame == true && step == Step.SignIn && request.url?.host == "accounts.spotify.com") {
                                    step = Step.Failed("sign-in page: ${error?.description} (${error?.errorCode}) at ${request.url?.host}")
                                }
                            }

                            override fun onPageStarted(v: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                loading = true
                                settle(v, url)
                            }

                            override fun onPageFinished(v: WebView?, url: String?) {
                                loading = false
                                settle(v, url)
                            }
                        }
                        loadUrl(if (signedIn) SpotifyPage.HOME else SpotifyPage.LOGIN)
                        view = this
                    }
                },
            )
            // Everything but the sign-in is shown by the app itself, over the page.
            if (step != Step.SignIn && !shown) Column(
                Modifier.fillMaxSize().background(palette.canvas)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
            ) {
                when (val now = step) {
                    is Step.Songs -> Column(Modifier.padding(horizontal = 16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SpotifyCover(now.list, Modifier.size(84.dp))
                            Column(Modifier.padding(start = 14.dp)) {
                                Text(
                                    now.list.name.ifBlank { s.likedSongs }, style = MaterialTheme.typography.titleLarge,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                                )
                                if (now.list.owner.isNotBlank()) {
                                    Text(now.list.owner, style = MaterialTheme.typography.bodyMedium, color = palette.muted, maxLines = 1)
                                }
                            }
                        }
                        val got = progress?.got ?: 0
                        val total = progress?.total ?: -1
                        if (total > 0) LinearProgressIndicator(progress = { got.toFloat() / total }, modifier = Modifier.fillMaxWidth().padding(top = 22.dp))
                        else LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 22.dp))
                        Text(s.spotifySongs(got, total), color = palette.muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 10.dp))
                        TextButton(onClick = { step = Step.Library }, modifier = Modifier.padding(top = 6.dp)) { Text(s.stop) }
                    }
                    is Step.Failed -> Column(Modifier.padding(horizontal = 16.dp)) {
                        Text(s.spotifyFailed, style = MaterialTheme.typography.bodyLarge)
                        Text(s.spotifyUnofficial, color = palette.muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
                        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            FilledTonalButton(onClick = {
                                reading = model.spotifyLists.isEmpty()
                                round++
                                step = Step.Library
                                if (reading) view?.loadUrl(SpotifyPage.HOME)
                            }) { Text(s.retry) }
                            OutlinedButton(onClick = { shown = true }) { Text(s.spotifyShowPage) }
                        }
                        TextButton(onClick = {
                            clipboard.setText(AnnotatedString(now.detail))
                            model.say(s.copied)
                        }) { Text(s.accountsDetail) }
                    }
                    else -> {
                        val lists = model.spotifyLists
                        if (lists.isEmpty()) Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 28.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 2.5.dp)
                            Text(s.spotifyReading, style = MaterialTheme.typography.bodyLarge)
                        } else LazyColumn(contentPadding = ListBottomPadding, modifier = Modifier.fillMaxSize()) {
                            item {
                                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) {
                                    Text(s.spotifyLists, style = MaterialTheme.typography.headlineSmall)
                                    Text(
                                        if (reading) s.spotifyReading else s.spotifyPick, color = palette.muted,
                                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp),
                                    )
                                    if (reading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 10.dp))
                                }
                            }
                            items(lists, key = { it.id }) { list ->
                                Row(
                                    Modifier.fillMaxWidth().clickable { if (!preview) step = Step.Songs(list) }
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    SpotifyCover(list, Modifier.size(58.dp))
                                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                                        Text(
                                            list.name.ifBlank { s.likedSongs }, fontWeight = FontWeight.Medium,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        )
                                        val under = listOf(list.owner, if (list.count >= 0) s.songCount(list.count) else "").filter { it.isNotBlank() }
                                        if (under.isNotEmpty()) Text(
                                            under.joinToString(" · "), color = palette.muted, style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                            item {
                                Text(
                                    s.spotifyUnofficial, color = palette.muted, style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                )
                            }
                        }
                    }
                }
            }
            if (shown) FilledTonalButton(
                onClick = { shown = false }, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp),
            ) { Text(s.spotifyHidePage) }
        }
    }
}

@Composable
private fun SpotifyCover(list: SpotifyPlaylist, modifier: Modifier) {
    val palette = LocalPalette.current
    if (list.image != null || list.id != SpotifyPage.LIKED) Cover(list.image, modifier, MaterialTheme.shapes.small)
    else Box(modifier.background(palette.card, MaterialTheme.shapes.small), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Favorite, null, tint = palette.ink)
    }
}
