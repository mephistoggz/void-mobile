package app.nocturne.net

import app.nocturne.data.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** Understands pasted YouTube and YouTube Music links. */
object Links {
    private val HOSTS = setOf("youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com")

    private fun url(text: String): HttpUrl? = text.trim().takeIf { it.startsWith("https://") }?.toHttpUrlOrNull()

    fun videoId(text: String): String? {
        val url = url(text) ?: return null
        val id = when {
            url.host == "youtu.be" -> url.pathSegments.firstOrNull()
            url.host in HOSTS && url.encodedPath == "/watch" -> url.queryParameter("v")
            url.host in HOSTS && url.pathSegments.firstOrNull() == "shorts" -> url.pathSegments.getOrNull(1)
            else -> null
        }
        return Innertube.valid(id, video = true)
    }

    /** The browse id the native pages load for a shared playlist, album or artist link. */
    fun browseId(text: String): String? {
        val url = url(text) ?: return null
        if (url.host !in HOSTS) return null
        val segments = url.pathSegments
        val id = when (segments.firstOrNull()) {
            "playlist" -> url.queryParameter("list")?.let { "VL$it" }
            "browse", "channel" -> segments.getOrNull(1)
            else -> null
        }
        return Innertube.valid(id, video = false)
    }

    /** Title and channel for a pasted track link, from YouTube's public oEmbed service. */
    suspend fun describe(videoId: String, http: OkHttpClient): Track = withContext(Dispatchers.IO) {
        val fallback = Track(id = videoId, title = videoId, artist = "YouTube")
        runCatching {
            val url = "https://www.youtube.com/oembed".toHttpUrl().newBuilder()
                .addQueryParameter("url", "https://www.youtube.com/watch?v=$videoId")
                .addQueryParameter("format", "json").build()
            http.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (response.code != 200) return@use fallback
                val json = Json.parseToJsonElement(response.body?.string() ?: "") as? JsonObject ?: return@use fallback
                Track(
                    id = videoId,
                    title = Innertube.string(json["title"]) ?: videoId,
                    artist = (Innertube.string(json["author_name"]) ?: "YouTube").removeSuffix(" - Topic"),
                )
            }
        }.getOrDefault(fallback)
    }
}
