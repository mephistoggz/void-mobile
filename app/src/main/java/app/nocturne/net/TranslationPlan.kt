package app.nocturne.net

import kotlin.math.abs

/** Indexes always refer to the original player rows. Never synthesize new seek times. */
object TranslationPlan {
    fun fileNames(id: String, artist: String, title: String, target: String) =
        listOf(id, "$artist - $title", title).flatMap { listOf("$it.$target.lrc", "$it.$target.txt") }

    fun cacheSource(id: String, lines: List<Lyrics.Line>, target: String) =
        lines.joinToString("\n", id + "\n$target-v1\n") { "${it.time}:${it.text}" }

    fun targetLanguage(saved: String?, device: String, supported: List<String>): String =
        listOfNotNull(saved, device, "en").firstOrNull { it in supported } ?: supported.first()

    data class Phrase(val first: Int, val last: Int, val text: String)

    private val stop = Regex("""[.!?…。！？:;♪]["'’”)]*$""")
    private val unfinished = Regex(
        """(?i)\b(a|an|the|my|your|his|her|their|our|to|with|on|for|in|of|without|when|if|that|because|until|and|but|can't|cannot|couldn't|wanna|gonna|get|keep|wish|hope|need|want|stop|know|tell me)$"""
    )
    private val continuation = Regex("""(?i)^(because|while|until|that|where|when|without|as long as|so that|over you)\b""")

    fun phrases(lines: List<Lyrics.Line>, language: String): List<Phrase> {
        val result = mutableListOf<Phrase>()
        var start = 0
        while (start < lines.size) {
            var end = start
            var text = lines[start].text
            while (end + 1 < lines.size && end - start < 2) {
                val a = lines[end]
                val b = lines[end + 1]
                if (a.time != null && b.time != null && b.time - a.time !in 0.01..5.5) break
                if (text.length + b.text.length > 220 || stop.containsMatchIn(a.text) ||
                    a.text.equals(b.text, true) || b.text.firstOrNull() in listOf('(', '[', '♪')) break
                val join = a.text.endsWith(',') || a.text.endsWith('，') ||
                    (language == "en" && (unfinished.containsMatchIn(a.text.replace('’', '\'')) ||
                        continuation.containsMatchIn(b.text)))
                if (!join) break
                text += " " + b.text
                end++
            }
            result += Phrase(start, end, text)
            start = end + 1
        }
        return result
    }

    /** A blank continuation row keeps a multi-line phrase together in target-language word order. */
    suspend fun translate(lines: List<Lyrics.Line>, language: String, translatePhrase: suspend (String) -> String): List<String> {
        val translated = mutableMapOf<String, String>()
        val rows = MutableList(lines.size) { "" }
        for (phrase in phrases(lines, language)) {
            rows[phrase.first] = translated.getOrPut(phrase.text) {
                translatePhrase(phrase.text).trim().also { require(it.isNotEmpty()) }
            }
        }
        return rows
    }

    /** Timed files need a unique, ordered match for every cue. Never shift later lines after a gap. */
    fun align(lines: List<Lyrics.Line>, raw: String): List<String>? {
        val body = raw.removePrefix("\uFEFF").trim()
        if (lines.isEmpty() || '\u0000' in body || '\uFFFD' in body) return null
        val timed = Lyrics.parse(body)
        if (timed.isEmpty()) {
            val rows = body.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (rows.any { it.matches(Regex("""^\[\d+:.*""")) }) return null
            return rows.takeIf { it.size == lines.size }
        }
        if (timed.size != lines.size) return null
        for (i in lines.indices) {
            val time = lines[i].time ?: return null
            val translated = timed[i].time ?: return null
            val delta = abs(time - translated)
            if (!delta.isFinite() || delta > 0.8) return null
            for (j in listOf(i - 1, i + 1)) {
                val neighbor = lines.getOrNull(j)?.time ?: continue
                if (abs(neighbor - translated) <= delta) return null
            }
        }
        return timed.map { it.text }
    }
}
