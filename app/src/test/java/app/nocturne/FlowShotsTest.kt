package app.nocturne

import android.app.Application
import android.view.inspector.WindowInspector
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.*
import androidx.core.view.descendants
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import app.nocturne.ui.*
import app.nocturne.data.*
import app.nocturne.net.BrowsePage
import app.nocturne.net.Section
import app.nocturne.net.Lyrics
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import android.content.ComponentName
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import app.nocturne.playback.PlaybackService
import org.junit.rules.ExternalResource
import org.robolectric.Shadows.shadowOf
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performClick
import app.nocturne.ui.Ambient
import java.io.File
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.nocturne.data.Track
import app.nocturne.net.Item
import app.nocturne.ui.AppModel
import app.nocturne.ui.Dialog
import app.nocturne.ui.Screen
import app.nocturne.ui.Tab
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Android UI and navigation checks. Pass a folder of example frames via void.fixtures. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class FlowShotsTest {
    // The simulated phone cannot host the playback service, so the player bar is fed by hand below.
    @get:Rule(order = 0)
    val noService = object : ExternalResource() {
        override fun before() {
            // A picture cannot wait for lights that never stop moving. Set before the first page is drawn.
            Ambient.motion = false
            val context = ApplicationProvider.getApplicationContext<Application>()
            shadowOf(context).declareComponentUnbindable(ComponentName(context, PlaybackService::class.java))
        }
    }

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<MainActivity>()

    private val app get() = rule.activity.application as NocturneApp
    private lateinit var model: AppModel

    @Before
    fun onlyWhenAsked() {
        assumeTrue(System.getProperty("nocturne.shots") == "1")
        model = androidx.lifecycle.ViewModelProvider(rule.activity, AppModel.Factory(app))[AppModel::class.java]
    }

    private fun shot(name: String) {
        rule.waitForIdle()
        Thread.sleep(500)
        rule.waitForIdle()
        captureScreenRoboImage("build/shots/Void-$name.png")
    }

    @Test fun tabsAndPreview() {
        val folder = File(System.getProperty("void.fixtures") ?: "")
        assumeTrue(File(folder, "4NRXx6U8ABQ.jpg").exists())
        fun song(id: String, title: String, artist: String, seconds: Double) =
            Track(id, title, artist, duration = seconds, cover = Uri.fromFile(File(folder, "$id.jpg")).toString())
        val clip = song("4NRXx6U8ABQ", "Blinding Lights", "The Weeknd", 200.0)
        val amv = song("dX3k_QDnzHE", "Midnight City", "M83", 243.0)
        val normal = song("MV_3Dpw-BRY", "Nightcall", "Kavinsky", 258.0)
        val songs = listOf(normal, amv, clip)
        rule.runOnUiThread {
            app.settings.update { it.copy(language = "tr", onboarded = true, suggestions = false, autoUpdate = false) }
            app.library.createPlaylist("Gece yolculuğu", listOf(normal))
            app.library.createPlaylist("Haftanın keşifleri", listOf(amv))
            songs.forEach { app.library.recordPlayed(it) }
            val page = BrowsePage(null, null, null, listOf(Section("Yeni keşifler", songs.map { Item.Song(it) })), null)
            model.pages[Screen.Browse("FEmusic_explore", null, "").key] = PageState.Ready(page)
        }
        rule.mainClock.advanceTimeBy(1000)
        shot("Ana-Sayfa")
        rule.onNodeWithText("Keşfet").performClick()
        shot("Kesfet")
        rule.onAllNodesWithContentDescription("Çalma listesine ekle")[0].performClick()
        rule.onNodeWithText("Vazgeç").performClick()
        rule.runOnUiThread { model.back() }
        rule.waitForIdle()
        rule.onRoot().performTouchInput { swipeLeft() }
        rule.waitForIdle()
        check(model.tab == Tab.Search)
        rule.onRoot().performTouchInput { swipeRight() }
        rule.waitForIdle()
        check(model.tab == Tab.Home)
        rule.runOnUiThread {
            app.library.clearHistory()
            check(app.settings.value.feedMode == FeedMode.Clip)
        }
        rule.onNodeWithText("Akış").performClick()
        rule.waitForIdle()
        check(model.tab == Tab.Flow)
        rule.onNodeWithText("AMV").performClick()
        rule.waitForIdle()
        check(app.settings.value.feedMode == FeedMode.Amv)
        rule.onRoot().performTouchInput { swipeLeft() }
        rule.waitForIdle()
        check(model.tab == Tab.Library)
        rule.onRoot().performTouchInput { swipeRight() }
        rule.waitForIdle()
        check(model.tab == Tab.Flow)
        rule.onNodeWithText("Klip").performClick()
        rule.waitForIdle()
        check(app.settings.value.feedMode == FeedMode.Clip)
        rule.runOnUiThread { model.showFeed = false }
        rule.waitForIdle()
        check(model.tab == Tab.Library)
        val clipFrame = android.graphics.BitmapFactory.decodeFile(File(folder, "4NRXx6U8ABQ.jpg").path)
        val amvFrame = android.graphics.BitmapFactory.decodeFile(File(folder, "x1CqwZ-hZFg.jpg").path)
        var stopped by mutableStateOf(false)
        var lightFeed by mutableStateOf(false)
        rule.runOnUiThread {
            rule.activity.setContent {
                CompositionLocalProvider(LocalModel provides model, LocalStrings provides Strings(true)) {
                    NocturneTheme(if (lightFeed) app.settings.value.copy(theme = ThemeMode.Adaptive, appearance = Appearance.Light)
                        else app.settings.value, androidx.compose.ui.graphics.Color.Green) {
                        val env = rememberRowEnv()
                        var mode by remember { mutableStateOf(FeedMode.Clip) }
                        val frame = when (mode) { FeedMode.Normal -> null; FeedMode.Amv -> amvFrame; FeedMode.Clip -> clipFrame }
                        val track = when (mode) { FeedMode.Normal -> normal; FeedMode.Amv -> amv; FeedMode.Clip -> clip }
                        Box(Modifier.fillMaxSize()) {
                            FlowCard(env, Pick(track, if (mode == FeedMode.Amv) "MGMT" else "Daft Punk"), frame ?: env.cover(track),
                                if (mode == FeedMode.Amv) .62f else .37f, stopped, false, false, false, { stopped = !stopped }, {},
                                video = if (frame == null) null else ({
                                    ClipWindow(frame.width.toFloat() / frame.height) { bounds ->
                                        Image(frame.asImageBitmap(), null, bounds, contentScale = ContentScale.Crop)
                                    }
                                }))
                            FlowHeader(mode, { mode = it }, {})
                        }
                        Dialogs(env)
                    }
                }
            }
        }
        shot("Klip")
        rule.runOnUiThread { lightFeed = true }
        rule.mainClock.advanceTimeBy(3000)
        shot("Klip-Light")
        rule.runOnUiThread { lightFeed = false }
        rule.mainClock.advanceTimeBy(3000)
        rule.onRoot().performTouchInput { click() }
        rule.mainClock.advanceTimeBy(650)
        rule.waitForIdle()
        check(stopped)
        rule.onRoot().performTouchInput { advanceEventTime(800); click() }
        rule.mainClock.advanceTimeBy(650)
        rule.waitForIdle()
        check(!stopped)
        rule.onNodeWithContentDescription("Listeye ekle").performClick()
        shot("Liste")
        rule.onNodeWithText("Gece yolculuğu").performClick()
        rule.waitForIdle()
        check(app.library.data.lists.any { it.name == "Gece yolculuğu" && clip.id in it.ids })
        rule.onNodeWithText("AMV").performClick()
        rule.onRoot().performTouchInput { doubleClick() }
        rule.mainClock.advanceTimeBy(1000)
        check(app.library.data.isFavorite(amv.id))
        shot("AMV")
        rule.onNodeWithText("Normal").performClick()
        shot("Normal")
        val verse = listOf(
            "The last train hums beneath the rain", "I trace a coastline on the glass",
            "We left a light beside the door", "So every night could find its way",
            "The city folds into the sea", "A ribbon of reflected stars")
        // Recorded response for the sample text above. No live request in screenshot tests.
        val sample = listOf(
            "Son tren yağmurun altında uğultu yapıyor",
            "Camın üzerinde bir sahil şeridi çiziyorum",
            "Kapının yanına bir ışık bıraktık",
            "Böylece her gece yolunu bulabilir",
            "Şehir denize katlanır",
            "Yansıyan yıldızlardan oluşan bir şerit")
        rule.runOnUiThread {
            rule.activity.setContent {
                CompositionLocalProvider(LocalModel provides model, LocalStrings provides Strings(true)) {
                    NocturneTheme(app.settings.value) {
                        Surface(Modifier.fillMaxSize()) {
                            Column(Modifier.fillMaxSize().padding(20.dp)) {
                                Text("Şarkı sözleri", style = MaterialTheme.typography.titleLarge)
                                SyncedLyrics("demo", verse.mapIndexed { i, text -> Lyrics.Line(i, 5.0 * i, text) },
                                    1, rememberRowEnv()) { _, _, language ->
                                    check(language == "tr")
                                    sample.indices.associateWith { sample[it] }
                                }
                            }
                        }
                    }
                }
            }
        }
        // Robolectric keeps an active EditText window busy. Drive frames explicitly
        // and use the actual dialog semantics to exercise the confirmation action.
        rule.onNodeWithText(verse[1]).assertIsDisplayed()
        rule.onNodeWithText("Sözleri çevir").performClick()
        repeat(8) {
            rule.mainClock.advanceTimeBy(100)
            rule.runOnUiThread { shadowOf(android.os.Looper.getMainLooper()).idle() }
        }
        captureScreenRoboImage("build/shots/Void-Dil.png")
        rule.runOnUiThread {
            fun findButton(node: SemanticsNode): Boolean {
                if (node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Google ile çevir" } == true)
                    return node.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true
                return node.children.any { findButton(it) }
            }
            val roots = WindowInspector.getGlobalWindowViews().flatMap { view ->
                if (view is android.view.ViewGroup) view.descendants.filterIsInstance<RootForTest>().toList()
                else emptyList()
            }
            check(roots.any { findButton(it.semanticsOwner.rootSemanticsNode) })
        }
        rule.mainClock.advanceTimeBy(800)
        rule.waitForIdle()
        sample.forEach { rule.onNodeWithText(it).assertIsDisplayed() }
        verse.forEach { rule.onNodeWithText(it).assertDoesNotExist() }
        rule.onNodeWithContentDescription("Powered by Google Translate").assertDoesNotExist()
        shot("Sozler")
        rule.onNodeWithText("Orijinal").performClick()
        verse.forEach { rule.onNodeWithText(it).assertIsDisplayed() }
        sample.forEach { rule.onNodeWithText(it).assertDoesNotExist() }
    }
}
