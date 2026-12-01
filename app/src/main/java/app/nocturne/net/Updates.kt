package app.nocturne.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

/** A version newer than the one installed, and where to get it. */
data class Release(val version: String, val url: String, val notes: String = "")

/**
 * The app is not in a store, so it looks for new versions itself: a small file next to the source
 * code names the newest version and the address of its APK.
 */
object Updates {
    /** Reads [address]. Returns the release it names when that is newer than [installed], else null. */
    suspend fun check(http: OkHttpClient, address: String, installed: String, turkish: Boolean): Release? =
        withContext(Dispatchers.IO) {
            val request = Request.Builder().url(address).header("Cache-Control", "no-cache").build()
            val text = http.newCall(request).execute().use { if (it.isSuccessful) it.body?.string() else null } ?: throw Issue(Issue.Kind.Offline)
            parse(text, installed, turkish)
        }

    fun parse(text: String, installed: String, turkish: Boolean): Release? {
        val json = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
        fun field(name: String) = runCatching { json[name]?.jsonPrimitive?.content }.getOrNull().orEmpty()
        val version = field("version")
        val url = field("apk")
        if (version.isEmpty() || !url.startsWith("https://") || !newer(version, installed)) return null
        return Release(version, url, field(if (turkish) "notes_tr" else "notes").ifEmpty { field("notes") })
    }

    /** True when version [a] is later than [b]: "1.10" is later than "1.9", "1.2" equals "1.2.0". */
    fun newer(a: String, b: String): Boolean {
        fun parts(v: String) = v.trim().removePrefix("v").split('.', '-', '+').map { it.toIntOrNull() ?: 0 }
        val x = parts(a)
        val y = parts(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
            if (d != 0) return d > 0
        }
        return false
    }
}
