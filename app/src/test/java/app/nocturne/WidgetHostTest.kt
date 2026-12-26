package app.nocturne

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.nocturne.playback.PlayerWidget
import java.io.File
import org.junit.Test
import app.nocturne.data.Track
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "tr-rTR-xhdpi")
class WidgetHostTest {
    @Test fun eachPresetHasItsOwnProviderAndLayout() {
        val app = ApplicationProvider.getApplicationContext<NocturneApp>()
        val providers = PlayerWidget.types
        check(providers.size == 11 && providers.distinct().size == 11)
        check(PlayerWidget.presets.distinct().size == providers.size)
        providers.forEachIndexed { i, provider ->
            val info = app.packageManager.getReceiverInfo(android.content.ComponentName(app,provider),
                android.content.pm.PackageManager.GET_META_DATA)
            val xml = info.metaData.getInt("android.appwidget.provider")
            app.resources.getXml(xml).use { parser ->
                while (parser.next() != org.xmlpull.v1.XmlPullParser.START_TAG) { }
                check(parser.getAttributeResourceValue("http://schemas.android.com/apk/res/android","initialLayout",0) == PlayerWidget.presets[i])
            }
        }
    }
    @Test fun opacityAcrossPresets() {
        val app = ApplicationProvider.getApplicationContext<NocturneApp>()
        val before = app.settings.value.widgetOpacity
        try {
            for (opacity in listOf(0,100)) {
                app.settings.update { it.copy(widgetOpacity=opacity) }
                for (layout in PlayerWidget.presets) {
                    val view = PlayerWidget.views(app, layout).apply(app, FrameLayout(app))
                    check(view.findViewById<ImageView>(R.id.widget_panel).imageAlpha == opacity * 255 / 100)
                }
            }
        } finally { app.settings.update { it.copy(widgetOpacity=before) } }
    }
    @Test fun renderPresetsAndModes() {
        val app = ApplicationProvider.getApplicationContext<NocturneApp>()
        val sizes = PlayerWidget.measures
        val density = app.resources.displayMetrics.density
        val shots = System.getProperty("nocturne.shots") == "1"
        val sheet = if (shots) Bitmap.createBitmap(1280, 1552, Bitmap.Config.ARGB_8888) else null
        val board = sheet?.let { Canvas(it).apply { drawColor(0xffeaeae8.toInt()) } }
        val offsets = listOf(1120 to 846, 840 to 846, 620 to 1392, 968 to 1032,
            52 to 50, 52 to 1000, 52 to 350, 840 to 350, 510 to 350, 660 to 50, 572 to 989)
        PlayerWidget.show(app, PlayerWidget.Now("demo", "Gece Treni", "Void", true,
            position = 80000, duration = 161000, next = listOf(
                Track("test-a","Kıyı","Atlas"),
                Track("test-b","Ufuk","Gün"),
                Track("test-c","Mavi","Ay"))))
        try {
            for ((index,size) in sizes.withIndex()) {
                val (w,h) = size
                val layout = PlayerWidget.presets[index]
                check(app.packageManager.getReceiverInfo(android.content.ComponentName(app,PlayerWidget.types[index]),0).enabled)
                for (mode in 0..(if (index in 4..9) 4 else 0)) {
                    val view = PlayerWidget.views(app, layout, 42, w, h, mode).apply(app,FrameLayout(app))
                    fun exact(dp: Int) = View.MeasureSpec.makeMeasureSpec((dp*density).toInt(),View.MeasureSpec.EXACTLY)
                    view.measure(exact(w),exact(h))
                    view.layout(0,0,view.measuredWidth,view.measuredHeight)
                    if (mode !in 2..3) check(view.findViewById<ImageView>(R.id.widget_play).width > 0)
                    if (mode > 0) check(view.findViewById<View>(R.id.widget_deck).height > 0)
                    if (shots) {
                        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                        view.draw(Canvas(bitmap))
                        val file = File("build/shots/new-$index-$mode.png")
                        file.parentFile?.mkdirs()
                        if (mode == 0) {
                            val (x,y) = offsets[index]
                            board?.drawBitmap(bitmap, x.toFloat(), y.toFloat(), null)
                        }
                        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
                    }
                }
            }
            if (sheet != null) File("build/shots/Void-Aura.png").outputStream().use {
                sheet.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        } finally { PlayerWidget.show(app,null) }
    }
}
