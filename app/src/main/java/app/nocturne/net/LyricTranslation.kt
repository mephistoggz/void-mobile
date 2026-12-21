package app.nocturne.net

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.*
import okhttp3.*
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Optional web translation. No account, cookie, track id, artist or timestamps are sent. */
internal object LyricTranslation {
    class Limited : IOException()
    class AlreadyInLanguage : Exception()

    val languages = ("af am ar az be bg bn bs ca ceb co cs cy da de el en eo es et eu fa fi fr fy ga gd gl gu " +
        "ha haw he hi hmn hr ht hu hy id ig is it ja jv ka kk km kn ko ku ky la lb lo lt lv mg mi mk ml mn mr " +
        "ms mt my ne nl no ny pa pl ps pt ro ru sd si sk sl sm sn so sq sr st su sv sw ta te tg th tk tl tr tt " +
        "ug uk ur uz vi xh yi yo zh-CN zh-TW zu").split(" ")

    private val http by lazy {
        OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS)
            .followRedirects(false).followSslRedirects(false).cookieJar(CookieJar.NO_COOKIES).build()
    }

    private data class Key(val source: String?, val target: String, val lyrics: List<Lyrics.Line>)
    private val recent = object : LinkedHashMap<Key, Map<Int, String>>(8, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, Map<Int, String>>?) = size > 6
    }

    internal fun parse(json: String): Pair<String, String?> {
        val response = Json.parseToJsonElement(json).jsonArray
        val segments = response.first().jsonArray
        val text = segments.joinToString("") { part ->
            (part as? JsonArray)?.firstOrNull()?.jsonPrimitive?.contentOrNull.orEmpty()
        }.trim()
        if (text.isEmpty()) throw IOException("Empty translation")
        return text to (response.getOrNull(2) as? JsonPrimitive)?.contentOrNull
    }

    private suspend fun request(text: String, source: String, target: String): Pair<String, String?> {
        val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=$source&tl=$target&dt=t"
        val body = FormBody.Builder().add("q", text).build()
        val call = http.newCall(Request.Builder().url(url).post(body).build())
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) { continuation.resumeWith(Result.failure(e)) }
                override fun onResponse(call: Call, response: Response) {
                    continuation.resumeWith(runCatching {
                        response.use {
                            if (it.code == 429 || it.code == 403) throw Limited()
                            if (!it.isSuccessful) throw IOException("Translation failed")
                            parse(it.body?.string() ?: throw IOException("Empty body"))
                        }
                    })
                }
            })
        }
    }

    suspend fun translate(lines: List<Lyrics.Line>, from: String?, to: String): Map<Int, String> {
        require((from == null || from in languages) && to in languages)
        val key = Key(from, to, lines)
        synchronized(recent) { recent[key] }?.let { return it }
        var source = from
        val result = align(lines) { text ->
            val (answer, detected) = request(text, source ?: "auto", to)
            if (source == null && detected in languages) source = detected
            if (source == to) throw AlreadyInLanguage()
            answer
        }
        if (result.isNotEmpty()) synchronized(recent) { recent[key] = result }
        return result
    }

    // Keep the entire song together where possible. For long songs, overlap chunks
    // so the next request includes the lead-in. Never replace an earlier refrain.
    // A model that merges lines cannot move a translation to the wrong time code.
    internal suspend fun align(lines: List<Lyrics.Line>, translate: suspend (String) -> String): Map<Int, String> {
        val byText = mutableMapOf<String, String>()
        val spaces = Regex("\\s+")
        fun key(line: Lyrics.Line) = spaces.replace(line.text.trim(), " ").lowercase()
        var requests = 0
        val output = mutableMapOf<Int, String>()
        suspend fun block(group: List<Lyrics.Line>) {
            currentCoroutineContext().ensureActive()
            if (group.isEmpty()) return
            if (group.any { key(it) !in byText }) {
                if (++requests > 14) throw IOException("Unable to preserve lyric timing")
                val text = translate(group.joinToString("\n") { it.text }).trim()
                val parts = if (group.size == 1) listOf(text) else text.lines().map { it.trim() }
                if (group.size > 1 && (parts.size != group.size || parts.any { it.isBlank() })) {
                    val cut = group.size / 2
                    block(group.take(cut))
                    block(group.drop(cut))
                    return
                }
                group.forEachIndexed { i, line ->
                    if (parts[i].isNotBlank()) byText.putIfAbsent(key(line), parts[i])
                }
            }
            for (line in group) byText[key(line)]?.let { output[line.id] = it }
        }
        val vocal = lines.filter { line -> line.text.any(Char::isLetter) }
        var start = 0
        while (start < vocal.size) {
            var end = start
            var size = 0
            while (end < vocal.size && size + vocal[end].text.length <= 4200) {
                size += vocal[end].text.length + 1
                end++
            }
            if (end == start) throw IOException("Lyric line too long")
            block(vocal.subList(start, end))
            if (end == vocal.size) break
            start = maxOf(start + 1, end - 2)
        }
        return output
    }
}
