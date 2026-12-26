package app.nocturne.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nocturne.data.ThemeMode
import kotlinx.coroutines.delay

/** Cover colours the adaptive theme is shown off with before any music has played. */
private val Demo = listOf(Color(0xFF7B5CFF), Color(0xFF1FB8A6), Color(0xFFFF8A3D), Color(0xFFE0457B), Color(0xFF3D8BFF))

/** The two themes side by side. The adaptive one shows what it does by drifting through a few colours. */
@Composable
fun ThemeChoice(selected: ThemeMode, modifier: Modifier = Modifier, onPick: (ThemeMode) -> Unit) {
    val s = LocalStrings.current
    var turn by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (Ambient.motion) {
            delay(3200)
            turn++
        }
    }
    val drifting by animateColorAsState(Demo[turn % Demo.size], tween(TONE_SHIFT_MS, easing = Drift), label = "demo")
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ThemeCard(s.themeAdaptive, s.themeAdaptiveNote, drifting, selected == ThemeMode.Adaptive, Modifier.weight(1f)) {
            onPick(ThemeMode.Adaptive)
        }
        ThemeCard(s.themeNormal, s.themeNormalNote, null, selected == ThemeMode.Normal, Modifier.weight(1f)) {
            onPick(ThemeMode.Normal)
        }
    }
}

@Composable
private fun ThemeCard(title: String, note: String, seed: Color?, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val here = LocalPalette.current
    // Each card is drawn in the colours of the theme it stands for, not the ones in use right now.
    val p = if (seed != null) adaptivePalette(seed, here.dark) else basePalette(here.dark)
    val edge by animateColorAsState(if (selected) here.accent else here.ink.copy(alpha = 0.10f), tween(300), label = "edge")
    Column(
        modifier.clip(MaterialTheme.shapes.large).background(p.panel)
            .border(if (selected) 2.dp else 1.dp, edge, MaterialTheme.shapes.large)
            .clickable(role = Role.RadioButton, onClick = onClick),
    ) {
        Box(Modifier.fillMaxWidth().height(132.dp).background(p.canvas)) {
            Canvas(Modifier.fillMaxSize()) {
                val c = Offset(size.width / 2, size.height / 2)
                drawCircle(
                    Brush.radialGradient(
                        0f to p.glow.copy(alpha = 0.34f * p.aura), 1f to Color.Transparent,
                        center = Offset(size.width, 0f), radius = size.width,
                    ),
                    size.width, Offset(size.width, 0f),
                )
                eclipse(c, size.height * 0.27f, p.glow, p.disc, strength = if (p.dark) 1f else 0.8f)
            }
        }
        Column(Modifier.padding(start = 14.dp, end = 12.dp, top = 12.dp, bottom = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = p.ink, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (selected) Icon(Icons.Rounded.CheckCircle, null, tint = p.accent, modifier = Modifier.size(20.dp))
            }
            Text(note, color = p.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/**
 * The first-run questions: theme, optional shortcut, then whether to pair a Google account. Shown once, over
 * everything else, and never again once answered or skipped.
 */
@Composable
fun Onboarding(env: RowEnv) {
    val model = env.model
    val s = LocalStrings.current
    val palette = LocalPalette.current
    val prefs by model.settings.state.collectAsStateWithLifecycle()
    val account by model.account.state.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    var step by rememberSaveable { mutableIntStateOf(0) }
    val finish = { model.settings.update { it.copy(onboarded = true) } }

    // With the adaptive theme chosen and nothing playing yet, the whole page shows how colours will drift.
    val adaptive = prefs.theme == ThemeMode.Adaptive
    LaunchedEffect(adaptive) {
        if (!adaptive) {
            model.demoSeed = null
            return@LaunchedEffect
        }
        var i = 0
        do {
            model.demoSeed = Demo[i++ % Demo.size]
            delay(3600)
        } while (Ambient.motion)
    }
    DisposableEffect(Unit) { onDispose { model.demoSeed = null } }
    // Signing in on the last step is the end of the questions.
    LaunchedEffect(account.signedIn, step) { if (account.signedIn && step >= 2) finish() }
    BackHandler(enabled = step > 0) { step-- }

    Box(
        Modifier.fillMaxSize()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
    ) {
        Backdrop(playing = true)
        CompositionLocalProvider(LocalContentColor provides palette.ink) {
            AnimatedContent(
                step, transitionSpec = { fadeIn(tween(420)) togetherWith fadeOut(tween(260)) }, label = "step",
                modifier = Modifier.fillMaxSize(),
            ) { shown ->
                when (shown) {
                    0 -> Page(
                        mark = true, step = 0, title = s.welcome, note = s.chooseTheme,
                        body = {
                            ThemeChoice(prefs.theme) { choice -> model.settings.update { it.copy(theme = choice) } }
                            Text(
                                s.changeLater, style = MaterialTheme.typography.bodySmall, color = palette.muted,
                                modifier = Modifier.padding(top = 14.dp),
                            )
                        },
                        actions = {
                            Button(
                                onClick = { step = 1 },
                                contentPadding = PaddingValues(vertical = 15.dp), modifier = Modifier.fillMaxWidth(),
                            ) { Text(s.next2, fontWeight = FontWeight.SemiBold) }
                        },
                    )
                    1 -> Page(
                        mark = true, step = 1, title = context.getString(app.nocturne.R.string.tile_title),
                        note = if (s.turkish) "Çevrende çalan şarkıyı bul. Void Echo’yu denetim merkezine eklemek ister misin?"
                            else "Identify songs around you. Add Void Echo to Quick Settings?",
                        body = {
                            Text(if (android.os.Build.VERSION.SDK_INT < 33) {
                                if (s.turkish) "Denetim merkezini aç, Düzenle’ye dokun ve Void Echo’yu ekle."
                                else "Open Quick Settings, tap Edit and add Void Echo."
                            } else if (s.turkish) "Daha sonra Ayarlar’dan da ekleyebilirsin."
                              else "You can also add it later in Settings.",
                                style = MaterialTheme.typography.bodySmall, color = palette.muted)
                        },
                        actions = {
                            if (android.os.Build.VERSION.SDK_INT >= 33) {
                                Button(onClick = {
                                    requestEcho(context, s.turkish)
                                    step = 2
                                }, contentPadding = PaddingValues(vertical = 15.dp), modifier = Modifier.fillMaxWidth()) {
                                    Text(if (s.turkish) "Ekle" else "Add")
                                }
                            }
                            TextButton(onClick = { step = 2 }, modifier = Modifier.fillMaxWidth()) {
                                Text(if (android.os.Build.VERSION.SDK_INT >= 33) s.notNow else s.next2)
                            }
                        },
                    )
                    2 -> Page(
                        mark = true, step = 2, title = s.syncTitle, note = s.syncNote,
                        body = {},
                        actions = {
                            Button(
                                onClick = { step = 3 },
                                contentPadding = PaddingValues(vertical = 15.dp), modifier = Modifier.fillMaxWidth(),
                            ) { Text(s.signInGoogle, fontWeight = FontWeight.SemiBold) }
                            TextButton(onClick = finish, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) { Text(s.notNow) }
                        },
                    )
                    else -> Box(Modifier.fillMaxSize().background(palette.canvas)) {
                        SignInPane(env, onBack = { step = 2 }, onDone = finish)
                    }
                }
            }
        }
    }
}

@Composable
private fun Page(
    mark: Boolean, step: Int, title: String, note: String,
    body: @Composable () -> Unit, actions: @Composable () -> Unit,
) {
    val palette = LocalPalette.current
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            if (mark) Eclipse(Modifier.padding(top = 28.dp).size(132.dp).align(Alignment.CenterHorizontally))
            Text(title, style = MaterialTheme.typography.headlineLarge, modifier = Modifier.padding(top = 18.dp))
            Text(
                note, style = MaterialTheme.typography.bodyLarge, color = palette.muted,
                modifier = Modifier.padding(top = 10.dp, bottom = 22.dp),
            )
            body()
        }
        // Which of the three questions this is.
        Row(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(3) { i ->
                Box(
                    Modifier.height(4.dp).width(if (i == step) 22.dp else 8.dp).clip(CircleShape)
                        .background(if (i == step) palette.accent else palette.ink.copy(alpha = 0.22f))
                )
            }
        }
        actions()
        Spacer(Modifier.height(18.dp))
    }
}
