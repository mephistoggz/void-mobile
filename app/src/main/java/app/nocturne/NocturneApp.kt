package app.nocturne

import android.app.Application
import app.nocturne.data.Account
import app.nocturne.data.Covers
import app.nocturne.data.Library
import app.nocturne.data.PageAsk
import app.nocturne.data.Settings
import app.nocturne.data.Stats
import app.nocturne.download.Downloads
import app.nocturne.net.Innertube
import app.nocturne.net.Streams
import app.nocturne.playback.PlayerConnection
import app.nocturne.ui.Strings
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit

/** The few long-lived objects every screen and both services share. */
class NocturneApp : Application(), ImageLoaderFactory {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var http: OkHttpClient; private set
    lateinit var streamClient: OkHttpClient; private set
    internal val flowCache by lazy { app.nocturne.playback.FlowCache(this) }
    lateinit var settings: Settings; private set
    lateinit var library: Library; private set
    lateinit var innertube: Innertube; private set
    lateinit var downloads: Downloads; private set
    lateinit var account: Account; private set
    lateinit var covers: Covers; private set
    lateinit var stats: Stats; private set
    lateinit var player: PlayerConnection; private set
    val sleep = app.nocturne.playback.SleepTimer()

    val strings: Strings get() = Strings.of(settings.value.language)

    override fun onCreate() {
        super.onCreate()
        http = Innertube.defaultClient()
        // Audio is fetched with the identity of the client that asked YouTube for the address.
        streamClient = http.newBuilder()
            .readTimeout(30, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val request = chain.request()
                if (request.url.host.endsWith("googlevideo.com")) {
                    chain.proceed(request.newBuilder().header("User-Agent", Streams.userAgentFor(request.url.toString())).build())
                } else chain.proceed(request)
            }
            .build()
        settings = Settings(this)
        library = Library(File(filesDir, "library.json"))
        covers = Covers(this, library)
        stats = Stats(File(filesDir, "stats.json"))
        innertube = Innertube(http)
        applyLanguage()
        Streams.init(http)
        downloads = Downloads(this, library, streamClient, scope)
        account = Account(innertube, library, settings, scope, page = { PageAsk.accounts(this) })
        player = PlayerConnection(this, scope)
        account.restore()
        // Search and browse answers follow the language chosen in Settings as soon as it changes.
        scope.launch { settings.state.collect { applyLanguage() } }
        scope.launch(Dispatchers.IO) { downloads.prune() }
    }

    /** Search and browse results come back in the app's language and the phone's region. */
    fun audioQuality(): app.nocturne.data.AudioQuality {
        val network = getSystemService(android.net.ConnectivityManager::class.java)
        val wifi = network?.getNetworkCapabilities(network.activeNetwork)
            ?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true
        return if (wifi) settings.value.wifiQuality else settings.value.mobileQuality
    }

    fun applyLanguage() {
        innertube.language = if (strings.turkish) "tr" else "en"
        innertube.country = Locale.getDefault().country.takeIf { it.length == 2 } ?: "US"
    }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient(http)
        // Artwork never changes for an address, so a cached copy is always good, also offline.
        .respectCacheHeaders(false)
        // Pictures fade in, except in tests, where a screenshot cannot wait for the fade.
        .crossfade(app.nocturne.ui.Ambient.motion)
        .diskCache { DiskCache.Builder().directory(File(cacheDir, "artwork")).maxSizeBytes(200L * 1024 * 1024).build() }
        .build()
}
