package app.nocturne.playback

import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.*
import androidx.media3.datasource.okhttp.OkHttpDataSource
import app.nocturne.NocturneApp
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File

internal const val VIDEO_AHEAD = 10
internal fun hasVideoRoom(page: Int, size: Int) = size <= page + VIDEO_AHEAD

/** Only one cache instance may own this directory. Both movie playback and warming use the same keys. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class FlowCache(app: NocturneApp) {
    private val permits = Semaphore(2)
    private val cache = SimpleCache(File(app.cacheDir, "flow-v1"),
        LeastRecentlyUsedCacheEvictor(16L * 1024 * 1024), StandaloneDatabaseProvider(app))
    val factory = CacheDataSource.Factory()
        .setCache(cache)
        .setUpstreamDataSourceFactory(OkHttpDataSource.Factory(app.streamClient))
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    suspend fun warm(url: String, bytes: Long) = permits.withPermit {
        try {
            runInterruptible(Dispatchers.IO) {
                val spec = DataSpec.Builder().setUri(url).setLength(bytes).build()
                CacheWriter(factory.createDataSource(), spec, null, null).cache()
            }
        } catch (e: CancellationException) { throw e }
          catch (_: Exception) { /* The foreground player can still fetch the stream directly. */ }
    }
}
