package app.nocturne

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Draws the launcher icon the way a launcher would (rounded square and circle masks) and the
 * status bar icon, so they can be compared with the macOS icon by eye.
 * Run with: ./gradlew testDebugUnitTest -Pshots --tests '*IconTest*'
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class IconTest {
    @Test
    fun icons() {
        assumeTrue(System.getProperty("nocturne.shots") == "1")
        val context = ApplicationProvider.getApplicationContext<Application>()
        val icon = context.getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable
        val size = 432
        val sheet = Bitmap.createBitmap(size * 3 + 80, size + 40, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(Color.rgb(120, 130, 150))
        // The launcher shows the middle two thirds of each layer.
        fun masked(left: Float, mask: Path) {
            canvas.save()
            canvas.translate(left, 20f)
            canvas.clipPath(mask)
            val bleed = size / 4
            for (layer in listOf(icon.background, icon.foreground)) {
                layer.setBounds(-bleed, -bleed, size + bleed, size + bleed)
                layer.draw(canvas)
            }
            canvas.restore()
        }
        val s = size.toFloat()
        masked(20f, Path().apply { addRoundRect(0f, 0f, s, s, s * 0.22f, s * 0.22f, Path.Direction.CW) })
        masked(40f + size, Path().apply { addCircle(s / 2, s / 2, s / 2, Path.Direction.CW) })
        val small = context.getDrawable(R.drawable.ic_stat_nocturne)!!
        small.setBounds(60 + size * 2, 20, 60 + size * 3, 20 + size)
        small.draw(canvas)
        val out = File("build/shots/icon.png").apply { parentFile?.mkdirs() }
        out.outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(out.length() > 0)
    }
}
