package app.nocturne

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nocturne.ui.AppModel
import app.nocturne.ui.AppRoot
import app.nocturne.ui.LocalStrings
import app.nocturne.ui.NocturneTheme
import app.nocturne.ui.Strings
import app.nocturne.ui.Tab
import app.nocturne.ui.isDark

class MainActivity : ComponentActivity() {
    private val model: AppModel by viewModels { AppModel.Factory(application as NocturneApp) }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handle(intent)
        setContent {
            val prefs by model.settings.state.collectAsStateWithLifecycle()
            val dark = isDark(prefs)
            // Status and navigation bar icons follow the app's own light or dark choice.
            DisposableEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }
            CompositionLocalProvider(LocalStrings provides Strings.of(prefs.language)) {
                NocturneTheme(prefs, model.demoSeed ?: model.seed) { AppRoot(model) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        intent ?: return
        if (IdentifyTile.consume(intent)) {
            model.showFeed = false
            model.showPlayer = false
            model.showRecap = false
            model.tileIdentify = true
            model.showIdentify = true
            return
        }
        if (intent.getBooleanExtra(OPEN_PLAYER, false)) {
            model.showFeed = false
            model.showIdentify = false
            model.widgetShare = intent.getBooleanExtra("widgetShare", false)
            model.showPlayer = true
        }
        // A link shared from YouTube or a browser is searched, which opens or plays what it points at.
        if (intent.action == Intent.ACTION_SEND) {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
            val link = Regex("https://\\S+").find(text)?.value ?: text
            if (link.isNotEmpty()) {
                model.showFeed = false
                model.showIdentify = false
                model.select(Tab.Search)
                model.search(link)
            }
        }
    }

    companion object {
        const val OPEN_PLAYER = "open_player"
    }
}
