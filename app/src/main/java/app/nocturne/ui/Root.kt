package app.nocturne.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.collectLatest

@Composable
fun AppRoot(model: AppModel) {
    CompositionLocalProvider(LocalModel provides model) {
        val env = rememberRowEnv()
        val s = LocalStrings.current
        val prefs by model.settings.state.collectAsStateWithLifecycle()
        val snackbars = remember { SnackbarHostState() }
        val holder = rememberSaveableStateHolder()

        LaunchedEffect(Unit) { model.player.connect() }
        // Messages show above the navigation bar, or over the full-screen player when it is open.
        val overPlayer = remember { SnackbarHostState() }
        LaunchedEffect(Unit) {
            model.messages.collectLatest {
                snackbars.currentSnackbarData?.dismiss()
                overPlayer.currentSnackbarData?.dismiss()
                (if (model.showPlayer || model.showRecap || model.showFeed) overPlayer else snackbars).showSnackbar(it)
            }
        }
        // Android 13 and later ask before the playback and download notifications may appear.
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
        LaunchedEffect(model.wantsNotificationPermission) {
            if (model.wantsNotificationPermission) {
                model.wantsNotificationPermission = false
                model.settings.update { it.copy(askedNotifications = true) }
                if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        BackHandler(
            enabled = prefs.onboarded && model.crop == null &&
                (model.showFeed || model.showRecap || model.showPlayer || model.screen != null || model.tab != Tab.Home)
        ) {
            when {
                model.showFeed -> model.showFeed = false
                model.showRecap -> model.showRecap = false
                model.showPlayer -> model.showPlayer = false
                else -> model.back()
            }
        }

        Box(Modifier.fillMaxSize()) {
            // One sheet of light behind every page; the pages themselves are see-through.
            Backdrop(env.playing)
            Scaffold(
                containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onSurface,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                snackbarHost = { SnackbarHost(snackbars) },
                bottomBar = {
                    Column {
                        if (!model.showFeed) MiniPlayer(env)
                        NavBar(model, s)
                    }
                },
            ) { padding ->
                Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
                    val screen = model.screen
                    // Each page keeps its scroll position while you visit another one and come back.
                    holder.SaveableStateProvider(screen?.key ?: "mainTabs") {
                        when (screen) {
                            null -> MainTabs(env)
                            Screen.Explore -> ExploreScreen(env)
                            is Screen.Browse -> BrowseScreen(screen, env)
                            is Screen.LocalList -> LocalListScreen(screen, env)
                            is Screen.AccountPlaylist -> AccountListScreen(screen, env)
                            Screen.Favorites -> FavoritesScreen(env)
                            Screen.History -> HistoryScreen(env)
                            Screen.FlowHistory -> FlowHistoryScreen(env)
                            Screen.Downloads -> DownloadsScreen(env)
                            Screen.LocalFiles -> LocalFilesScreen(env)
                            Screen.Settings -> SettingsScreen(env)
                            is Screen.SettingsDetail -> SettingsScreen(env, screen.section)
                            Screen.SignIn -> SignInScreen(env)
                            Screen.Equalizer -> EqualizerScreen(env)
                            Screen.Import -> ImportScreen(env)
                            Screen.Spotify -> SpotifyScreen(env)
                        }
                    }
                }
            }
            AnimatedVisibility(
                visible = model.showPlayer,
                enter = slideInVertically(tween(420)) { it } + fadeIn(tween(260)),
                exit = slideOutVertically(tween(320)) { it } + fadeOut(tween(260)),
            ) { NowPlaying(env) }
            // The listening summary is a story that takes the whole screen.
            AnimatedVisibility(visible = model.showRecap, enter = fadeIn(tween(320)), exit = fadeOut(tween(260))) { RecapScreen(env) }
            if (model.showIdentify) IdentifyDialog(model)
            SnackbarHost(overPlayer, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 8.dp))
            // The first-run questions cover everything until they are answered.
            AnimatedVisibility(visible = !prefs.onboarded, enter = fadeIn(tween(0)), exit = fadeOut(tween(500))) {
                Onboarding(env)
            }
            // A picture picked as a playlist cover is cropped on a page of its own.
            model.crop?.let { CropScreen(it, env) }
        }
        model.menu?.let { TrackMenuSheet(it, env) }
        if (model.sleepSheet) SleepSheet(env)
        Dialogs(env)
        AccountChooser(env)
    }
}

@Composable
private fun MainTabs(env: RowEnv) {
    val model = env.model
    val focus = LocalFocusManager.current
    val tabs = Tab.entries
    val pager = rememberPagerState(initialPage = model.tab.ordinal) { tabs.size }
    // Navigation and back can also change the selected tab. Only a settled swipe
    // should update the model, never an intermediate page during a jump.
    val selected = model.tab
    LaunchedEffect(selected) {
        focus.clearFocus()
        if (pager.settledPage != selected.ordinal) pager.scrollToPage(selected.ordinal)
        snapshotFlow { pager.settledPage }.collect { index ->
            if (model.tab == selected && tabs[index] != selected) model.select(tabs[index])
        }
    }
    HorizontalPager(state = pager, key = { tabs[it].name }, modifier = Modifier.fillMaxSize(),
        userScrollEnabled = !model.showPlayer && !model.showRecap && model.dialog == null && !model.showIdentify
    ) { index ->
        when (tabs[index]) {
            Tab.Home -> HomeScreen(env)
            Tab.Search -> SearchScreen(env)
            Tab.Flow -> if (selected == Tab.Flow) FlowScreen(env) else
                Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.GraphicEq, null, Modifier.size(54.dp), tint = Color.White)
                }
            Tab.Library -> LibraryScreen(env)
        }
    }
}

/** The four tabs, in one rounded bar that floats over the page like the tile of the icon. */
@Composable
private fun NavBar(model: AppModel, s: Strings) {
    val palette = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 10.dp)
            .clip(MaterialTheme.shapes.large).background(palette.panel.copy(alpha = 0.94f))
            .border(1.dp, palette.ink.copy(alpha = 0.07f), MaterialTheme.shapes.large)
            .height(62.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides palette.ink) {
            NavItem(model, Tab.Home, Icons.Rounded.Home, s.home)
            NavItem(model, Tab.Search, Icons.Rounded.Search, s.search)
            NavItem(model, Tab.Flow, Icons.Rounded.GraphicEq, s.flowTitle)
            NavItem(model, Tab.Library, Icons.Rounded.LibraryMusic, s.library)
        }
    }
}

@Composable
private fun RowScope.NavItem(model: AppModel, tab: Tab, icon: ImageVector, label: String) {
    val palette = LocalPalette.current
    val selected = model.tab == tab
    val tint by animateColorAsState(if (selected) palette.accent else palette.muted, tween(260), label = "nav")
    val lit by animateFloatAsState(if (selected) 1f else 0f, tween(320), label = "lit")
    Column(
        Modifier.weight(1f).height(62.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Tab,
            ) { model.select(tab) },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(24.dp))
        Text(label, maxLines = 1, color = tint, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 3.dp))
        // A point of light under the tab you are on.
        Box(
            Modifier.padding(top = 4.dp).size(width = 14.dp, height = 3.dp)
                .graphicsLayer { alpha = lit; scaleX = 0.4f + 0.6f * lit }
                .clip(CircleShape).background(palette.glow)
        )
    }
}
