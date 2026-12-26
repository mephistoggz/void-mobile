package app.nocturne.playback

import android.content.*
import android.graphics.Bitmap
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import app.nocturne.NocturneApp
import app.nocturne.ui.lyricImage
import kotlinx.coroutines.*
import java.io.File

/** Opened only by an explicit widget tap. Saving uses the system document picker. */
class WidgetShareActivity : ComponentActivity() {
    private val save = registerForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        if (uri == null) finish() else lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val file = File(cacheDir,"share/"+intent.getStringExtra("file"))
                    file.inputStream().use { input -> checkNotNull(contentResolver.openOutputStream(uri)).use { input.copyTo(it) } }
                }
            } catch (_: Exception) { errorToast() }
            finish()
        }
    }
    private fun errorToast() = Toast.makeText(this,(application as NocturneApp).strings.shareFailed,Toast.LENGTH_SHORT).show()
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("file",intent.getStringExtra("file"))
        super.onSaveInstanceState(outState)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.getString("file")?.let { intent.putExtra("file",it); return }
        val state = PlayerWidget.now
        val track = state?.track
        val s = (application as NocturneApp).strings
        val quote = PlayerWidget.quote()
        if (track == null || track.id != intent.getStringExtra("track")) {
            errorToast(); finish(); return
        }
        if (intent.action == "share1") {
            if (track.video != null) {
                getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(track.title,
                    "https://music.youtube.com/watch?v="+track.id+"&t="+(state.position/1000)))
                Toast.makeText(this,if (s.turkish) "Bağlantı kopyalandı" else "Link copied",Toast.LENGTH_SHORT).show()
            } else errorToast()
            finish(); return
        }
        if (quote.isBlank()) {
            Toast.makeText(this,s.noLyrics,Toast.LENGTH_SHORT).show()
            finish(); return
        }
        lifecycleScope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    val dir = File(cacheDir,"share").apply { mkdirs() }
                    dir.listFiles()?.filter { it.name.startsWith("lyrics-") && it.lastModified() < System.currentTimeMillis()-86400000L }?.forEach { it.delete() }
                    val image = lyricImage(track,quote)
                    try {
                        File.createTempFile("lyrics-",".png",dir).also { f ->
                            f.outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG,100,it)) }
                        }
                    } finally { image.recycle() }
                }
                if (intent.action == "share2") {
                    intent.putExtra("file",file.name)
                    save.launch("Void-"+System.currentTimeMillis()+".png")
                    return@launch
                }
                val uri = FileProvider.getUriForFile(this@WidgetShareActivity,packageName+".share",file)
                val normal = Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/png")
                    .putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),track.title)
                if (intent.action == "share0") {
                    try {
                        startActivity(Intent("com.instagram.share.ADD_TO_STORY").setPackage("com.instagram.android")
                            .setDataAndType(uri,"image/png").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                    } catch (_: ActivityNotFoundException) { startActivity(normal) }
                } else startActivity(normal)
            } catch (_: Exception) { errorToast() }
            finish()
        }
    }
}
