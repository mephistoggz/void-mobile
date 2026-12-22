package app.nocturne.net

import app.nocturne.data.AudioQuality
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.util.concurrent.ConcurrentHashMap

/** A direct audio address for one video. It stops working at [expires]. */
data class AudioSource(
    val url: String,
    val mime: String,
    val extension: String,
    val bitrate: Int,
    val expires: Long,
    val duration: Long,
)

/**
 * Audio addresses taken directly from YouTube with NewPipeExtractor. This is what lets playback
 * continue with the screen off and what downloads read from.
 */
object Streams {
    data class Video(val url: String, val quality: Int, val mime: String, val separateAudio: Boolean)
    private class Entry(val sources: List<AudioSource>, val hls: String?, val expires: Long, val videos: List<Video>)

    // Sound is already supplied by the original song, including for silent edits.
    internal fun picture(videoId: String, limit: Int) = entry(videoId).videos
        .filter { it.quality in 1..limit }
        .maxWithOrNull(compareBy<Video> { it.quality }.thenBy { it.separateAudio }.thenBy { it.mime == "video/mp4" })

    fun preview(videoId: String, limit: Int): Pair<Video, AudioSource?>? {
        val entry = entry(videoId)
        val video = select(entry.videos, limit, entry.sources.isNotEmpty()) ?: return null
        return video to if (video.separateAudio) resolve(videoId, compatible = true) else null
    }

    internal fun select(videos: List<Video>, limit: Int, audio: Boolean) = videos
        .filter { it.quality in 1..limit && (audio || !it.separateAudio) }
        .maxWithOrNull(compareBy<Video> { it.quality }.thenBy { !it.separateAudio }.thenBy { it.mime == "video/mp4" })


    private val cache = ConcurrentHashMap<String, Entry>()
    private val locks = Array(128) { Any() }
    @Volatile private var ready = false

    @Synchronized
    fun init(client: OkHttpClient) {
        if (ready) return
        NewPipe.init(Bridge(client), Localization("en", "US"), ContentCountry("US"))
        ready = true
    }

    fun invalidate(videoId: String) {
        cache.remove(videoId)
    }

    private fun entry(videoId: String): Entry {
        check(ready) { "Streams.init was not called" }
        return synchronized(locks[videoId.hashCode() and (locks.size - 1)]) {
            cache[videoId]?.takeIf { it.expires - 60_000 > System.currentTimeMillis() } ?: fetch(videoId).also { cache[videoId] = it }
        }
    }

    internal fun pickAudio(sources: List<AudioSource>, quality: AudioQuality, compatible: Boolean = false): AudioSource {
        val lossless = sources.filter { it.extension.lowercase() in setOf("flac", "alac") ||
            it.mime.substringBefore(';').lowercase() in setOf("audio/flac", "audio/alac", "audio/x-flac") }
        if (quality == AudioQuality.Lossless && lossless.isNotEmpty()) return lossless.maxBy { it.bitrate }
        val compressed = sources.filterNot { it in lossless }.ifEmpty { sources }
        val known = compressed.filter { it.bitrate > 0 }.ifEmpty { compressed }
        val cap = when (quality) {
            AudioQuality.Saver -> 64
            AudioQuality.Normal -> 128
            else -> Int.MAX_VALUE
        }
        val candidates = known.filter { it.bitrate <= cap }
        val rank = compareBy<AudioSource> { it.bitrate }.thenBy { compatible && it.extension == "m4a" }
        return candidates.maxWithOrNull(rank) ?: known.minByOrNull { it.bitrate } ?: throw Issue(Issue.Kind.Stream)
    }

    fun resolve(videoId: String, compatible: Boolean = false, quality: AudioQuality = AudioQuality.High): AudioSource =
        pickAudio(entry(videoId).sources, quality, compatible)

    /** The segmented (HLS) address, used when the direct one is refused. Blocking. */
    fun hls(videoId: String): String? = entry(videoId).hls

    /** YouTube expects the audio to be fetched by the same kind of client that asked for it. */
    fun userAgentFor(url: String): String {
        val client = Regex("[?&/]c[=/]([A-Z_0-9]+)").find(url)?.groupValues?.get(1) ?: ""
        return when {
            client.startsWith("WEB") || client.startsWith("TV") -> USER_AGENT
            client.startsWith("ANDROID") -> "com.google.android.youtube/19.28.35 (Linux; U; Android 15; US) gzip"
            else -> appleAgent
        }
    }

    private val appleAgent: String by lazy {
        runCatching { YoutubeParsingHelper.getVisionOsUserAgent(Localization("en", "US")) }
            .getOrDefault("com.google.visionos.youtube/1.04(RealityDevice17,1; U; CPU visionOS 26_6_0 like Mac OS X; US)")
    }

    private fun fetch(videoId: String): Entry {
        val info = try {
            StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$videoId")
        } catch (e: Exception) {
            throw Issue(Issue.Kind.Stream, e)
        }
        val direct = info.audioStreams.filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
        // Dubbed videos carry several audio tracks; keep the original recording.
        val original = direct.filter { it.audioTrackType == null || it.audioTrackType == AudioTrackType.ORIGINAL }
        val now = System.currentTimeMillis()
        val list = original.ifEmpty { direct }.mapNotNull { it.toSource(now, info.duration) }
        val hls = info.hlsUrl?.takeIf { it.startsWith("https://") }
        val videos = (info.videoStreams + info.videoOnlyStreams).mapNotNull { stream ->
            if (!stream.isUrl || stream.deliveryMethod != DeliveryMethod.PROGRESSIVE_HTTP) return@mapNotNull null
            val size = minOf(stream.height, stream.width).takeIf { it > 0 }
                ?: stream.resolution.takeWhile { it.isDigit() }.toIntOrNull() ?: return@mapNotNull null
            if (size > 720 || !stream.content.startsWith("https://")) return@mapNotNull null
            Video(stream.content, size, stream.format?.mimeType ?: return@mapNotNull null, stream.isVideoOnly)
        }.distinctBy { Triple(it.quality, it.mime, it.separateAudio) }
        if (list.isEmpty() && hls == null && videos.isEmpty()) throw Issue(Issue.Kind.Stream)
        if (cache.size > 128) cache.entries.minByOrNull { it.value.expires }?.let { cache.remove(it.key, it.value) }
        return Entry(list, hls, list.minOfOrNull { it.expires } ?: (now + 3 * 3600_000L), videos)
    }

    private fun AudioStream.toSource(now: Long, duration: Long): AudioSource? {
        val url = content ?: return null
        val suffix = format?.suffix ?: return null
        val mime = format?.mimeType ?: return null
        val expire = Regex("[?&]expire=(\\d+)").find(url)?.groupValues?.get(1)?.toLongOrNull()?.times(1000)
        return AudioSource(
            url = url,
            mime = mime,
            extension = if (suffix == "webm" || suffix == "opus") "webm" else suffix,
            bitrate = if (averageBitrate > 0) averageBitrate else if (bitrate > 1000) bitrate / 1000 else bitrate,
            expires = expire ?: (now + 5 * 3600_000L),
            duration = duration,
        )
    }

    private class Bridge(private val client: OkHttpClient) : Downloader() {
        override fun execute(request: Request): Response {
            val method = request.httpMethod()
            val data = request.dataToSend()
            val body = data?.toRequestBody() ?: if (method == "POST" || method == "PUT") ByteArray(0).toRequestBody() else null
            val builder = okhttp3.Request.Builder().method(method, body).url(request.url())
                .header("User-Agent", USER_AGENT)
            for ((name, values) in request.headers()) {
                builder.removeHeader(name)
                values.forEach { builder.addHeader(name, it) }
            }
            client.newCall(builder.build()).execute().use { response ->
                if (response.code == 429) throw ReCaptchaException("reCaptcha Challenge requested", request.url())
                return Response(
                    response.code, response.message, response.headers.toMultimap(),
                    response.body?.string(), response.request.url.toString(),
                )
            }
        }
    }

    private const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"
}
