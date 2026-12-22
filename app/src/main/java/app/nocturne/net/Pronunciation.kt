package app.nocturne.net

import android.content.Context
import android.os.Build
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.*

/** Read only the letters needed by this song, keeping just its vocabulary in memory. */
object Pronunciation {
    private val word = Regex("[A-Za-z]+(?:['’][A-Za-z]+)*")
    private fun key(value: String) = value.lowercase().replace('’', '\'')
    private val cyrillic = "абвгдеёжзийклмнопрстуфхцчшщъыьэюя".toList().zip(
        listOf("a","b","v","g","d","e","yo","j","z","i","y","k","l","m","n","o","p","r","s","t","u","f","h","ts","ç","ş","şç","","ı","","e","yu","ya")
    ).toMap()

    suspend fun read(context: Context, lines: List<Lyrics.Line>): Map<Int, String> = withContext(Dispatchers.IO) {
        val text = lines.joinToString(" ") { it.text }
        val words = word.findAll(text).map { key(it.value) }.toSet()
        val known = mutableMapOf<String,String>()
        for (letter in words.map { it.first() }.distinct()) {
            ensureActive()
            GZIPInputStream(context.assets.open("speech/" + letter + ".bin")).bufferedReader().useLines { rows ->
                rows.forEach { row ->
                    val w = row.substringBefore(' ')
                    if (w in words) known[w] = row.substringAfter(' ')
                }
            }
        }
        val english = known.size * 10 >= words.size * 6 && text.none { it in "ıİğĞşŞ" }
        val kana = text.any { it in 'ぁ'..'ヿ' }
        val convert = if (Build.VERSION.SDK_INT >= 29 && text.any { it in 'ぁ'..'ヿ' || it in '가'..'힣' || it in '一'..'鿿' }) {
            runCatching {
                android.icu.text.Transliterator.getInstance(if (kana) "Katakana-Latin; Hiragana-Latin; Latin-ASCII" else "Any-Latin; Latin-ASCII")
            }.getOrNull()
        } else null
        lines.associate { line ->
            val raw = line.text
            val result = when {
                raw.any { it.lowercaseChar() in cyrillic } -> raw.map { cyrillic[it.lowercaseChar()] ?: it.toString() }.joinToString("")
                convert != null && Build.VERSION.SDK_INT >= 29 && raw.any { it.code > 0x3000 } ->
                    convert.transliterate(raw).lowercase().replace("ch","ç").replace("sh","ş").replace("j","c")
                        .replace("eo","o").replace("eu","ı").replace("w","v")
                english -> word.replace(raw) { m -> known[key(m.value)] ?: m.value }
                else -> raw
            }
            line.id to result.replaceFirstChar { it.titlecase(java.util.Locale.forLanguageTag("tr")) }
        }
    }
}
