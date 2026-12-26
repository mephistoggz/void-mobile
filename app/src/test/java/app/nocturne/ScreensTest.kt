package app.nocturne

import android.app.Application
import android.content.ComponentName
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import app.nocturne.playback.PlaybackService
import org.junit.rules.ExternalResource
import org.robolectric.Shadows.shadowOf
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.click
import app.nocturne.ui.Ambient
import java.io.File
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.nocturne.data.Appearance
import app.nocturne.data.DownloadEntry
import app.nocturne.data.AccountList
import app.nocturne.data.RecentList
import app.nocturne.data.ThemeMode
import app.nocturne.data.Track
import app.nocturne.net.Item
import app.nocturne.net.Release
import app.nocturne.net.SearchKind
import app.nocturne.playback.PlayerState
import app.nocturne.ui.AppModel
import app.nocturne.ui.ImportState
import app.nocturne.net.Identity
import app.nocturne.net.SpotifyPlaylist
import app.nocturne.audio.MixNote
import app.nocturne.audio.MixStyle
import app.nocturne.playback.MixEvent
import app.nocturne.playback.MixMonitor
import app.nocturne.data.Span
import app.nocturne.ui.Dialog
import app.nocturne.ui.MenuTarget
import app.nocturne.ui.Screen
import app.nocturne.ui.SettingsSection
import app.nocturne.ui.Tab
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Opens every screen in a simulated phone and saves a picture of it. A crash while a screen is
 * drawn fails the test. Run with: ./gradlew testDebugUnitTest -Pshots --tests '*ScreensTest*'
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class ScreensTest {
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

    private val songs = listOf(
        Track("gAjR4_CbPpQ", "Harder, Better, Faster, Stronger", "Daft Punk", album = "Discovery", duration = 224.0),
        Track("FGBhQbmPwH8", "One More Time", "Daft Punk", album = "Discovery", duration = 321.0),
        Track("MV_3Dpw-BRY", "Nightcall", "Kavinsky", duration = 258.0),
        Track("dX3k_QDnzHE", "Midnight City", "M83", duration = 244.0),
        Track("60ItHLz5WEA", "Faded", "Alan Walker", duration = 213.0),
    )

    private fun shot(name: String, settle: Long = 1500, idle: Boolean = true) {
        if (idle) rule.waitForIdle()
        Thread.sleep(settle)
        if (idle) rule.waitForIdle()
        captureScreenRoboImage("build/shots/$name.png")
    }

    /** Presses the grip of row [index] and drags it [dy] pixels down (or up). */
    private fun drag(index: Int, dy: Float) {
        rule.onAllNodesWithContentDescription("Sıralamak için sürükle", useUnmergedTree = true)[index].performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, dy / 10)) }
            up()
        }
        rule.waitForIdle()
    }

    /** Waits for work that finishes on another thread and reports back to the main one. */
    private fun waitFor(what: String, timeout: Long = 10_000, done: () -> Boolean) {
        val end = System.currentTimeMillis() + timeout
        while (true) {
            rule.waitForIdle()
            if (done()) return
            check(System.currentTimeMillis() < end) { "timed out waiting for $what" }
            Thread.sleep(50)
        }
    }

    private fun waitForText(text: String, timeout: Long = 25_000) = runCatching {
        rule.waitUntil(timeout) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun seed() {
        app.library.change { d ->
            d.addAll(songs).copy(
                history = songs.map { it.id },
                favorites = songs.take(3).map { it.id },
                searches = listOf("daft punk", "tarkan kuzu kuzu"),
                downloads = songs.take(2).associate { it.id to DownloadEntry(it.id, it.id + ".m4a", 3_600_000) },
            )
        }
        // Three weeks of listening for the summary: evenings mostly, some songs far more than others.
        val day = 24 * 3600_000L
        val evening = java.time.LocalDate.now().atTime(21, 10).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        for (back in 0 until 21) {
            if (back % 6 == 4) continue
            songs.forEachIndexed { i, song ->
                val times = (5 - i) * (if (back % 3 == 0) 2 else 1) - (back % 2)
                repeat(maxOf(0, times)) { n -> app.stats.add(song, song.duration.toInt(), true, evening - back * day + (n - i) * 1500_000L) }
            }
        }
    }

    @Test
    fun everyScreenDraws() {
        app.settings.update { it.copy(language = "tr", suggestions = false) }
        rule.waitForIdle()
        // The first-run questions come before anything else.
        shot("00-onboarding-theme")
        app.settings.update { it.copy(theme = ThemeMode.Adaptive) }
        shot("00-onboarding-adaptive", 3000)
        rule.onNodeWithText("Devam").performClick()
        shot("00-onboarding-echo")
        rule.onNodeWithText("Şimdi değil").performClick()
        rule.waitForIdle()
        shot("00-onboarding-sync")
        rule.onNodeWithText("Şimdi değil").performClick()
        rule.waitForIdle()
        check(app.settings.value.onboarded)
        app.settings.update { it.copy(theme = ThemeMode.Normal) }

        shot("01-home-empty")
        seed()
        rule.runOnUiThread { app.player.preview(PlayerState(current = songs[0], queue = songs, index = 0, playing = true, duration = 224_000), 71_000) }
        shot("02-home", 4000)

        rule.runOnUiThread { model.select(Tab.Search) }
        shot("03-search-recent")
        rule.runOnUiThread { model.search("daft punk") }
        waitForText("Daft Punk")
        shot("04-search-songs", 3000)
        rule.runOnUiThread { model.choose(SearchKind.Playlists) }
        waitForText("views")
        shot("05-search-playlists", 3000)
        val playlist = rule.activity.let { model.results?.firstNotNullOfOrNull { (it as? Item.Page)?.link } }

        rule.runOnUiThread { model.open(Screen.Explore) }
        waitForText("Trend")
        shot("06-explore", 4000)

        if (playlist != null) {
            rule.runOnUiThread { model.open(playlist) }
            waitForText("parça")
            shot("07-playlist", 4000)
            rule.runOnUiThread { model.back() }
        }

        // A playlist with a cover of the user's own, and lists that were played from.
        val chill = app.library.createPlaylist("Chill", songs.take(2))
        val mine = app.library.createPlaylist("Gece yolculuğu", songs)
        val picture = File(app.cacheDir, "cover.png")
        Bitmap.createBitmap(600, 400, Bitmap.Config.ARGB_8888).also { bitmap ->
            Canvas(bitmap).drawPaint(Paint().apply {
                shader = LinearGradient(0f, 0f, 600f, 400f, 0xFFFF7A3D.toInt(), 0xFF5B2DD6.toInt(), Shader.TileMode.CLAMP)
            })
            picture.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        check(app.covers.choose(mine, Uri.fromFile(picture)))
        app.library.recordList(RecentList("local", chill, "Chill"))
        app.library.recordList(RecentList("local", mine, "Gece yolculuğu"))

        rule.runOnUiThread { model.select(Tab.Library) }
        shot("08-library")
        // Dragging the first playlist's grip below the second one swaps them, and the order is kept.
        val before = app.library.data.shelves(false).map { it.id }
        drag(0, 150f)
        val after = app.library.data.shelves(false).map { it.id }
        check(after.take(2) == listOf(before[1], before[0]) && after.drop(2) == before.drop(2)) { "lists: $before -> $after" }
        shot("08-library-reordered")
        drag(1, -150f)
        check(app.library.data.shelves(false).map { it.id } == before) { "lists were not dragged back" }
        rule.runOnUiThread { model.open(Screen.Favorites) }
        shot("09-favorites", 2500)
        rule.runOnUiThread { model.back(); model.open(Screen.Downloads) }
        shot("10-downloads", 2500)
        rule.runOnUiThread { model.back(); model.open(Screen.LocalList(mine)) }
        shot("11-local-playlist", 2500)
        // The same for songs inside a playlist: the first song is dragged past the second.
        drag(0, 140f)
        val dragged = app.library.data.lists.first { it.id == mine }.ids
        check(dragged == listOf(songs[1].id, songs[0].id) + songs.drop(2).map { it.id }) { "songs: $dragged" }
        shot("11-local-playlist-reordered")
        // A second drag on a page that is already open must be saved too, not only the first.
        drag(1, -140f)
        check(app.library.data.lists.first { it.id == mine }.ids == songs.map { it.id }) { "songs were not dragged back" }
        rule.runOnUiThread { model.menu = MenuTarget(songs[1], listId = mine) }
        shot("12-track-menu")
        rule.runOnUiThread { model.menu = null; model.dialog = Dialog.AddTo(listOf(songs[1])) }
        shot("13-add-to-playlist")
        rule.runOnUiThread { model.dialog = Dialog.NewPlaylist() }
        shot("14-new-playlist", idle = false)
        rule.runOnUiThread { model.dialog = Dialog.DeletePlaylist(account = AccountList("VLPLtest", "Yol şarkıları", songs)) }
        shot("14-delete-account-playlist")
        rule.runOnUiThread { model.dialog = null; model.back(); model.open(Screen.Settings) }
        shot("15-settings")
        rule.runOnUiThread { model.open(Screen.SettingsDetail(SettingsSection.Personalize)) }
        shot("15-icons")
        rule.runOnUiThread { model.back(); model.open(Screen.SettingsDetail(SettingsSection.Player)) }
        shot("15-playback")
        rule.runOnUiThread { model.back(); model.open(Screen.SettingsDetail(SettingsSection.Sound)) }

        // The pages that came with 1.2.0: sound, sleep timer, cover crop and the update notice.
        rule.runOnUiThread { model.open(Screen.Equalizer) }
        shot("21-equalizer-off")
        rule.onNodeWithText("Rock").performScrollTo().performClick()
        check(app.settings.value.equalizer && app.settings.value.eqPreset == "rock") { "the preset was not applied" }
        shot("21-equalizer-rock")
        rule.runOnUiThread { model.back() }
        app.settings.update { it.copy(normalize = true, crossfade = 6) }
        rule.onNodeWithText("Ses seviyesini dengele").performScrollTo()
        shot("22-settings-sound")
        rule.runOnUiThread { model.back(); model.open(Screen.SettingsDetail(SettingsSection.About)) }
        rule.onNodeWithText("Güncellemeleri denetle").performScrollTo()
        shot("22-settings-updates")
        rule.runOnUiThread { model.back(); model.open(Screen.SettingsDetail(SettingsSection.Sound)) }
        rule.runOnUiThread { model.sleepSheet = true }
        shot("23-sleep-sheet")
        rule.onNodeWithText("30 dakika").performClick()
        rule.waitForIdle()
        check(app.sleep.state.value?.endOfSong == false && !model.sleepSheet) { "the sleep timer did not start" }
        rule.runOnUiThread { model.sleepSheet = true }
        shot("23-sleep-running")
        rule.onNodeWithText("Zamanlayıcıyı kapat").performClick()
        rule.waitForIdle()
        check(app.sleep.state.value == null) { "the sleep timer was not turned off" }

        // A picture picked as a cover opens in the crop page; dragging it decides which part is kept.
        val photo = File(app.cacheDir, "photo.png")
        Bitmap.createBitmap(1200, 800, Bitmap.Config.ARGB_8888).also { bitmap ->
            val canvas = Canvas(bitmap)
            canvas.drawPaint(Paint().apply {
                shader = LinearGradient(0f, 0f, 1200f, 0f, 0xFF12C2A0.toInt(), 0xFFE0457B.toInt(), Shader.TileMode.CLAMP)
            })
            val dots = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x55FFFFFF }
            for (i in 0 until 6) canvas.drawCircle(120f + i * 190f, 400f, 70f, dots)
            photo.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        val coverBefore = app.covers.fileFor(mine)
        rule.runOnUiThread { model.chooseCover(mine, Uri.fromFile(photo)) }
        waitFor("the crop page") { model.crop != null }
        shot("24-crop")
        // Pulled far to the right, the left end of the picture is what stays in the frame.
        rule.onNodeWithContentDescription("Kapağı kırp").performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(120f, 0f)) }
            up()
        }
        shot("24-crop-dragged")
        rule.onNodeWithText("Kullan").performClick()
        waitFor("the cropped cover") { model.crop == null && app.covers.fileFor(mine).let { it != null && it != coverBefore } }
        val kept = android.graphics.BitmapFactory.decodeFile(app.covers.fileFor(mine)!!.path)
        val middle = kept.getPixel(kept.width / 2, 20)
        check(kept.width == kept.height && android.graphics.Color.green(middle) > android.graphics.Color.red(middle)) {
            "the left, green end of the picture should have been kept"
        }
        rule.runOnUiThread {
            model.dialog = Dialog.Update(
                Release("1.3.0", "https://example.org/Void-Android-1.3.0.apk", "Daha hızlı arama ve küçük düzeltmeler.")
            )
        }
        shot("25-update")
        rule.runOnUiThread { model.dialog = null }

        // What came with 1.3.0. First the smart transition: switching it on sets a length when there is none.
        // The note about the sleep timer has said its piece; let it leave before the next pictures.
        rule.mainClock.advanceTimeBy(12_000)
        app.settings.update { it.copy(crossfade = 0, smartMix = true) }
        rule.onNodeWithText("Akıllı geçiş").performScrollTo().performClick()
        rule.waitForIdle()
        check(app.settings.value.smartMix && app.settings.value.crossfade == 8) { "the smart transition did not switch on" }
        shot("26-settings-smart-mix")
        // What the engine did lately is listed, and the player says so while a transition is heard.
        val mix = MixEvent(MixNote(MixStyle.Beat, 125.0, 121.9, 0.975, 7.9, 1.9, 5.4, 3.0), songs[0].title, songs[1].title, System.currentTimeMillis())
        rule.runOnUiThread {
            MixMonitor.started(MixEvent(MixNote(MixStyle.Filter, 125.0, 101.0, 1.0, 3.8, 1.7, 5.4, 0.0), songs[2].title, songs[0].title, System.currentTimeMillis() - 240_000))
            MixMonitor.started(mix)
        }
        rule.onNodeWithText("Son geçişler").performScrollTo().performClick()
        shot("26-recent-mixes")
        rule.onNodeWithText("Kapat").performClick()
        rule.runOnUiThread { model.showPlayer = true }
        shot("26-player-mix-badge")
        rule.runOnUiThread { model.showPlayer = false; MixMonitor.over(mix) }
        rule.waitForIdle()
        // One sign-in with two YouTube Music libraries: the question that is asked.
        app.settings.update { it.copy(accountName = "Meyus") }
        rule.runOnUiThread {
            app.account.preview(
                listOf(
                    Identity("Meyus", "301 abone", null, null, 0, false, "@meyus", "Meyus", "meyus@example.com"),
                    Identity("Void Müzik", "Abone yok", null, "112233445566778899001", 0, true, "@voidmuzik", "Meyus", "meyus@example.com"),
                )
            )
        }
        shot("27-account-chooser")
        rule.onNodeWithText("Void Müzik").performClick()
        rule.waitForIdle()
        check(app.account.state.value.choices == null) { "the question did not close" }
        app.settings.update { it.copy(accountName = "") }

        // A list brought over from a file, then looked up song by song on YouTube Music.
        rule.runOnUiThread { model.back(); model.back(); model.openImport() }
        shot("28-import")
        // The user's own Spotify playlists, as they are listed after signing in on Spotify's page.
        rule.runOnUiThread {
            model.spotifyPreview = true
            model.spotifyLists = listOf(
                SpotifyPlaylist("liked", "", "", null, 412),
                SpotifyPlaylist("37i9dQZF1DXcBWIGoYBM5M", "Yol şarkıları", "Meyus", songs[0].cover, 86),
                SpotifyPlaylist("37i9dQZF1DX4o1oenSJRJd", "Gece yarısı", "Meyus", songs[1].cover, 240),
                SpotifyPlaylist("37i9dQZF1DX0XUsuxWHRQd", "Spor", "Meyus", songs[2].cover, 57),
                SpotifyPlaylist("37i9dQZF1DWXRqgorJj26U", "2000'ler", "Spotify", songs[3].cover, 150),
            )
            model.open(Screen.Spotify)
        }
        shot("28-spotify-lists")
        rule.runOnUiThread { model.back(); model.spotifyPreview = false }
        rule.waitForIdle()
        val export = File(app.cacheDir, "Yaz_2026.csv")
        export.writeText(
            "Track Name,Artist Name(s),Duration (ms)\n" + songs.joinToString("\n") { "\"${it.title}\",\"${it.artist}\",${(it.duration * 1000).toInt()}" } +
                "\n\"Böyle Bir Şarkı Hiç Olmadı Qxzv\",\"Kimse Bilmez Wjq\",200000"
        )
        rule.runOnUiThread { model.importFile(Uri.fromFile(export)) }
        waitFor("the file") { model.importState is ImportState.Found }
        val read = (model.importState as ImportState.Found).list
        check(read.name == "Yaz 2026" && read.songs.size == 6) { "read ${read.name} with ${read.songs.size} songs" }
        shot("28-import-found")
        rule.runOnUiThread { model.runImport(read, false) }
        waitFor("the lookups", 60_000) { model.importState is ImportState.Done }
        val done = model.importState as ImportState.Done
        println("import: ${done.found} of ${done.total} found, missed ${done.missed.map { it.title }}")
        check(done.found >= 4 && done.missed.any { it.title.startsWith("Böyle") }) { "found ${done.found}, missed ${done.missed}" }
        shot("28-import-done")
        rule.runOnUiThread { model.resetImport(); model.back() }

        // The listening summary, page by page.
        rule.runOnUiThread { model.showRecap = true }
        shot("29-recap-1", 2500)
        for (page in 2..11) {
            rule.onRoot().performTouchInput { click(Offset(width * 0.8f, height * 0.6f)) }
            shot("29-recap-$page", 2500)
        }
        rule.runOnUiThread { model.recapSpan = Span.Month }
        shot("29-recap-month", 1500)
        rule.runOnUiThread { model.showRecap = false; model.recapSpan = Span.Year }

        rule.runOnUiThread { model.open(Screen.Settings); model.back(); model.showPlayer = true }
        shot("16-player", 5000)

        // The adaptive theme, as it looks once the cover's colour has been read.
        app.settings.update { it.copy(theme = ThemeMode.Adaptive) }
        for ((name, color) in listOf("violet" to 0xFF7B5CFF, "amber" to 0xFFFF8A3D, "teal" to 0xFF1FB8A6)) {
            rule.runOnUiThread { model.previewSeed(Color(color)) }
            shot("17-player-adaptive-$name", 800)
        }
        rule.runOnUiThread { model.showPlayer = false; model.select(Tab.Home) }
        shot("18-home-adaptive", 2500)
        rule.runOnUiThread { model.select(Tab.Library) }
        shot("18-library-adaptive", 1500)
        rule.runOnUiThread { model.open(Screen.LocalList(mine)) }
        shot("18-playlist-adaptive", 1500)

        app.settings.update { it.copy(appearance = Appearance.Light, language = "en") }
        rule.runOnUiThread { model.back(); model.select(Tab.Home) }
        shot("19-home-adaptive-light-english", 2500)
        app.settings.update { it.copy(theme = ThemeMode.Normal) }
        shot("19-home-normal-light", 1500)
        rule.onRoot().captureRoboImage("build/shots/20-root.png")
    }
}
