package app.nocturne.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import java.io.File
import java.util.UUID

/** Pictures the user chose as playlist covers, copied into the app so they survive the original. */
class Covers(private val context: Context, private val library: Library) {
    val dir = File(context.filesDir, "covers")

    fun fileFor(listId: String): File? =
        library.data.listCovers[listId]?.let { File(dir, it) }?.takeIf { it.exists() }

    /** Copies the middle square of the picture at [uri], scaled down, and makes it the list's cover. */
    fun choose(listId: String, uri: Uri): Boolean {
        val full = load(uri) ?: return false
        val edge = minOf(full.width, full.height)
        return save(listId, full, (full.width - edge) / 2, (full.height - edge) / 2, edge)
    }

    /** Saves the square of [picture] that starts at [left], [top] and is [side] wide as the list's cover. */
    fun save(listId: String, picture: Bitmap, left: Int, top: Int, side: Int): Boolean {
        val bitmap = runCatching {
            val x = left.coerceIn(0, picture.width - 1)
            val y = top.coerceIn(0, picture.height - 1)
            val edge = side.coerceIn(1, minOf(picture.width - x, picture.height - y))
            val square = Bitmap.createBitmap(picture, x, y, edge, edge)
            if (edge <= SIDE) square else Bitmap.createScaledBitmap(square, SIDE, SIDE, true)
        }.getOrNull() ?: return false
        dir.mkdirs()
        val name = UUID.randomUUID().toString() + ".jpg"
        val saved = runCatching {
            File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        }.getOrDefault(false)
        if (!saved) {
            File(dir, name).delete()
            return false
        }
        val old = library.data.listCovers[listId]
        library.setListCover(listId, name)
        old?.let { File(dir, it).delete() }
        return true
    }

    fun clear(listId: String) {
        val old = library.data.listCovers[listId] ?: return
        library.setListCover(listId, null)
        File(dir, old).delete()
    }

    /** Deletes pictures no playlist points at any more, for example after a playlist was deleted. */
    fun prune() {
        val used = library.data.listCovers.values.toHashSet()
        dir.listFiles()?.filter { it.name !in used }?.forEach { it.delete() }
    }

    /** Reads the picture at [uri] the right way up, small enough to handle but larger than a cover needs. */
    fun load(uri: Uri): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > SIDE * 3) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val full = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
        // Cameras store photos lying on their side with a note saying which way is up.
        val turn = runCatching {
            context.contentResolver.openInputStream(uri)?.use {
                when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            }
        }.getOrNull() ?: 0f
        if (turn == 0f) full
        else Bitmap.createBitmap(full, 0, 0, full.width, full.height, Matrix().apply { postRotate(turn) }, true)
    }.getOrNull()

    private companion object {
        const val SIDE = 900
    }
}
