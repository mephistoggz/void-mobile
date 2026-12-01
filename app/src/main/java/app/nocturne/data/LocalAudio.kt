package app.nocturne.data

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.security.MessageDigest

/** Audio files picked from the phone. The app keeps read access and plays them where they are. */
object LocalAudio {
    fun id(uri: Uri): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(uri.toString().toByteArray())
        return "local:" + digest.take(8).joinToString("") { "%02x".format(it) }
    }

    fun read(context: Context, uri: Uri): Track? = runCatching {
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val id = id(uri)
        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }?.substringBeforeLast('.') ?: "Audio"
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            fun tag(key: Int) = retriever.extractMetadata(key)?.trim()?.takeIf { it.isNotEmpty() }
            val cover = retriever.embeddedPicture?.let { bytes ->
                val dir = File(context.filesDir, "art").apply { mkdirs() }
                val file = File(dir, id.removePrefix("local:") + ".jpg")
                file.writeBytes(bytes)
                Uri.fromFile(file).toString()
            }
            Track(
                id = id,
                title = tag(MediaMetadataRetriever.METADATA_KEY_TITLE) ?: name,
                artist = tag(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                    ?: tag(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST) ?: "",
                album = tag(MediaMetadataRetriever.METADATA_KEY_ALBUM) ?: "",
                duration = (tag(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toDoubleOrNull() ?: 0.0) / 1000.0,
                file = uri.toString(),
                cover = cover,
            )
        } finally {
            runCatching { retriever.release() }
        }
    }.getOrNull()

    fun forget(context: Context, track: Track) {
        track.file?.let { runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(it), Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
        track.cover?.takeIf { it.startsWith("file:") }?.let { runCatching { File(Uri.parse(it).path ?: return).delete() } }
    }
}
