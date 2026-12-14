package app.nocturne.net

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.AtomicFile
import app.nocturne.data.Track
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray

/** All disk, provider and model operations run on the caller's IO dispatcher. */
class LyricTranslations(
    private val context: Context,
    private val track: Track,
    private val lines: List<Lyrics.Line>,
    private val target: String,
) {
    data class Result(val rows: List<String>, val automatic: Boolean)
    class SameLanguage : Exception()
    class Unsupported : Exception()
    class Mismatch : Exception()
    class DownloadFailed : Exception()

    private val key by lazy {
        val source = TranslationPlan.cacheSource(track.id, lines, target)
        MessageDigest.getInstance("SHA-256").digest(source.toByteArray()).joinToString("") { "%02x".format(it) }
    }
    private fun file(auto: Boolean) = File(if (auto) context.cacheDir else context.noBackupFilesDir,
        "translations/$key.json")

    private fun cached(auto: Boolean): Result? {
        val f = file(auto)
        if (!f.isFile) return null
        return runCatching {
            val json = JSONArray(String(AtomicFile(f).readFully(), Charsets.UTF_8))
            require(json.length() == lines.size)
            Result(List(lines.size) { json.getString(it) }, auto)
        }.getOrNull()
    }

    private fun store(result: Result): Result {
        val file = AtomicFile(file(result.automatic))
        val bytes = JSONArray(result.rows).toString().toByteArray()
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
        return result
    }

    fun forget() {
        AtomicFile(file(false)).delete()
        AtomicFile(file(true)).delete()
    }

    private fun inFolder(tree: Uri): Uri? {
        val folder = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val fields = arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_DOCUMENT_ID)
        val names = TranslationPlan.fileNames(track.id, track.artist, track.title, target)
        var best = names.size
        var found: Uri? = null
        val cursor = context.contentResolver.query(folder, fields, null, null, null) ?: error("Folder unavailable")
        cursor.use {
            while (it.moveToNext()) {
                val name = it.getString(0) ?: continue
                val rank = names.indexOfFirst { candidate -> candidate.equals(name, true) }
                if (rank in 0 until best) {
                    best = rank
                    found = DocumentsContract.buildDocumentUriUsingTree(tree, it.getString(1))
                }
            }
        }
        return found
    }

    fun importFile(uri: Uri): Result {
        require(uri.scheme == "content")
        val text = context.contentResolver.openInputStream(uri)!!.bufferedReader().use { input ->
            val buf = CharArray(4096)
            val out = StringBuilder()
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                require(out.length + n <= 128 * 1024)
                out.append(buf, 0, n)
            }
            out.toString()
        }
        val rows = TranslationPlan.align(lines, text) ?: throw Mismatch()
        return store(Result(rows, false))
    }

    fun lookup(tree: Uri?): Result? {
        cached(false)?.let { return it }
        if (tree != null) inFolder(tree)?.let { return importFile(it) }
        return cached(true)
    }

    suspend fun translate(): Result {
        cached(true)?.let { return it }
        val detector = LanguageIdentification.getClient()
        val language = try {
            detector.identifyLanguage(lines.joinToString("\n") { it.text }.take(1000)).await()
        } finally {
            detector.close()
        }
        val source = TranslateLanguage.fromLanguageTag(language) ?: throw Unsupported()
        if (source == target) throw SameLanguage()
        val options = TranslatorOptions.Builder().setSourceLanguage(source)
            .setTargetLanguage(target).build()
        val translator = Translation.getClient(options)
        try {
            try {
                withTimeoutOrNull(120_000L) {
                    translator.downloadModelIfNeeded(DownloadConditions.Builder().requireWifi().build()).await()
                    true
                } ?: throw DownloadFailed()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                throw DownloadFailed()
            }
            val rows = TranslationPlan.translate(lines, source) { phrase ->
                currentCoroutineContext().ensureActive()
                translator.translate(phrase).await()
            }
            currentCoroutineContext().ensureActive()
            val result = Result(rows, true)
            return try { store(result) } catch (_: java.io.IOException) { result }
        } finally {
            translator.close()
        }
    }
}
