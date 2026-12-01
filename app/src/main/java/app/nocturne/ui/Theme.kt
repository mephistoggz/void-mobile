package app.nocturne.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nocturne.data.Appearance
import app.nocturne.data.Prefs
import app.nocturne.data.ThemeMode
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The app's colours. The look follows the Void icon: a black field, one soft light, and little
 * else. [glow] is that light; in the adaptive theme it and the tint of every surface come from the
 * cover of the song that is playing.
 */
data class Palette(
    val canvas: Color,
    val panel: Color,
    val card: Color,
    val accent: Color,
    val onAccent: Color,
    val glow: Color,
    val ink: Color,
    val muted: Color,
    /** How strongly the light behind the page shows, 0 to 1. */
    val aura: Float,
    val dark: Boolean,
)

/** The Normal theme: black, white and the greys between, like the icon. */
fun basePalette(dark: Boolean): Palette = if (dark) Palette(
    canvas = Color(0xFF050506), panel = Color(0xFF0F0F11), card = Color(0xFF18181B),
    accent = Color(0xFFFFFFFF), onAccent = Color(0xFF050506), glow = Color(0xFFFFFFFF),
    ink = Color(0xFFF5F5F7), muted = Color(0xFF8E8E97), aura = 0.42f, dark = true,
) else Palette(
    canvas = Color(0xFFF4F4F6), panel = Color(0xFFE9E9EC), card = Color(0xFFFFFFFF),
    accent = Color(0xFF0A0A0C), onAccent = Color(0xFFFFFFFF), glow = Color(0xFF6E6E78),
    ink = Color(0xFF0E0E11), muted = Color(0xFF6A6A73), aura = 0.5f, dark = false,
)

private fun hueOf(color: Color): Pair<Float, Float> {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(color.toArgb(), hsv)
    return hsv[0] to hsv[1]
}

/** The Adaptive theme: the same quiet layout, lit and tinted by [seed], the colour of the cover. */
fun adaptivePalette(seed: Color, dark: Boolean): Palette {
    val (hue, strength) = hueOf(seed)
    // Pale covers give a gentle tint, vivid ones a strong one, but never a loud interface.
    val s = strength.coerceIn(0.25f, 0.9f)
    return if (dark) Palette(
        canvas = Color.hsl(hue, 0.42f * s + 0.08f, 0.045f),
        panel = Color.hsl(hue, 0.36f * s + 0.08f, 0.085f),
        card = Color.hsl(hue, 0.32f * s + 0.07f, 0.125f),
        accent = Color.hsl(hue, (0.55f * s + 0.35f).coerceAtMost(0.88f), 0.77f),
        onAccent = Color.hsl(hue, 0.5f, 0.07f),
        glow = Color.hsl(hue, (0.6f * s + 0.3f).coerceAtMost(0.9f), 0.56f),
        ink = Color.hsl(hue, 0.18f, 0.965f),
        muted = Color.hsl(hue, 0.12f, 0.64f),
        aura = 1f, dark = true,
    ) else Palette(
        canvas = Color.hsl(hue, 0.5f * s + 0.1f, 0.965f),
        panel = Color.hsl(hue, 0.42f * s + 0.1f, 0.925f),
        card = Color.hsl(hue, 0.5f * s + 0.1f, 0.99f),
        accent = Color.hsl(hue, (0.5f * s + 0.3f).coerceAtMost(0.8f), 0.32f),
        onAccent = Color.White,
        glow = Color.hsl(hue, (0.6f * s + 0.3f).coerceAtMost(0.9f), 0.62f),
        ink = Color.hsl(hue, 0.3f, 0.08f),
        muted = Color.hsl(hue, 0.12f, 0.42f),
        aura = 1f, dark = false,
    )
}

val LocalPalette = staticCompositionLocalOf { basePalette(true) }

@Composable
fun isDark(prefs: Prefs): Boolean = when (prefs.appearance) {
    Appearance.System -> isSystemInDarkTheme()
    Appearance.Dark -> true
    Appearance.Light -> false
}

/** How long the interface takes to drift from one cover's colours to the next. */
const val TONE_SHIFT_MS = 2600

// Starts without a jolt and settles for a long time, so the change is felt rather than noticed.
val Drift = CubicBezierEasing(0.33f, 0f, 0.12f, 1f)

@Composable
fun NocturneTheme(prefs: Prefs, seed: Color? = null, content: @Composable () -> Unit) {
    val dark = isDark(prefs)
    val target = if (prefs.theme == ThemeMode.Adaptive && seed != null) adaptivePalette(seed, dark) else basePalette(dark)
    // A new song drifts in slowly; switching between light and dark by hand should not take as long.
    val lastDark = remember { mutableStateOf(dark) }
    val time = if (lastDark.value != dark) 450 else TONE_SHIFT_MS
    SideEffect { lastDark.value = dark }
    val spec = tween<Color>(time, easing = Drift)
    val canvas by animateColorAsState(target.canvas, spec, label = "canvas")
    val panel by animateColorAsState(target.panel, spec, label = "panel")
    val card by animateColorAsState(target.card, spec, label = "card")
    val accent by animateColorAsState(target.accent, spec, label = "accent")
    val onAccent by animateColorAsState(target.onAccent, spec, label = "onAccent")
    val glow by animateColorAsState(target.glow, spec, label = "glow")
    val ink by animateColorAsState(target.ink, spec, label = "ink")
    val muted by animateColorAsState(target.muted, spec, label = "muted")
    val aura by animateFloatAsState(target.aura, tween(time, easing = Drift), label = "aura")
    val p = Palette(canvas, panel, card, accent, onAccent, glow, ink, muted, aura, dark)

    val soft = p.ink.copy(alpha = if (dark) 0.10f else 0.07f).compositeOver(p.canvas)
    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = p.accent, onPrimary = p.onAccent,
        primaryContainer = soft, onPrimaryContainer = p.ink,
        secondary = p.accent, onSecondary = p.onAccent,
        secondaryContainer = soft, onSecondaryContainer = p.ink,
        tertiary = p.glow, onTertiary = p.onAccent,
        background = p.canvas, onBackground = p.ink,
        surface = p.canvas, onSurface = p.ink,
        surfaceVariant = p.card, onSurfaceVariant = p.muted,
        surfaceTint = Color.Transparent,
        surfaceContainerLowest = p.canvas, surfaceContainerLow = p.panel, surfaceContainer = p.panel,
        surfaceContainerHigh = p.card, surfaceContainerHighest = p.card,
        outline = p.muted.copy(alpha = 0.45f), outlineVariant = p.ink.copy(alpha = 0.09f),
        inverseSurface = p.ink, inverseOnSurface = p.canvas, inversePrimary = p.onAccent,
        scrim = Color.Black,
    )
    // Generous, even curves, like the tile of the icon.
    val shapes = Shapes(
        extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(26.dp), extraLarge = RoundedCornerShape(32.dp),
    )
    val base = Typography()
    val type = base.copy(
        displaySmall = base.displaySmall.copy(fontWeight = FontWeight.Light, letterSpacing = (-0.6).sp),
        headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.Light, fontSize = 34.sp, letterSpacing = (-0.6).sp),
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Normal, letterSpacing = (-0.4).sp),
        headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Medium, letterSpacing = (-0.2).sp),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 20.sp, letterSpacing = (-0.2).sp),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.3.sp),
    )
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme, shapes = shapes, typography = type, content = content)
    }
}

/** What the disc of the mark is filled with: the page itself in the dark, ink on a light page. */
val Palette.disc: Color get() = if (dark) canvas else ink

/**
 * The shape of the icon, drawn small or large: a dark disc with light spilling past its upper
 * right edge, thinning to a faint rim on the lower left.
 */
fun DrawScope.eclipse(center: Offset, radius: Float, glow: Color, disc: Color, strength: Float = 1f) {
    // The light sits behind the disc, pushed up and to the right, so that is where most of it escapes.
    val corona = center + Offset(radius * 0.2f, -radius * 0.2f)
    val reach = radius * 1.5f
    drawCircle(
        Brush.radialGradient(
            0f to glow.copy(alpha = strength),
            0.60f to glow.copy(alpha = 0.92f * strength),
            0.72f to glow.copy(alpha = 0.34f * strength),
            0.86f to glow.copy(alpha = 0.10f * strength),
            1f to Color.Transparent,
            center = corona, radius = reach,
        ),
        reach, corona,
    )
    drawCircle(glow.copy(alpha = 0.30f * strength), radius * 1.018f, center)
    drawCircle(disc, radius, center)
}

@Composable
fun Eclipse(modifier: Modifier = Modifier, glow: Color = LocalPalette.current.glow, disc: Color = LocalPalette.current.disc, strength: Float = 1f) {
    Canvas(modifier) {
        val r = minOf(size.width, size.height) * 0.3f
        eclipse(Offset(size.width / 2, size.height / 2), r, glow, disc, strength)
    }
}

/** Tests switch this off: a picture of the screen cannot wait for a light that never stops moving. */
object Ambient {
    @Volatile var motion = true
}

/**
 * What every page sits on: the canvas colour and two soft lights that take the theme's glow. While
 * music plays the lights wander very slowly, so the page feels alive without anything moving in
 * front of the eye.
 */
@Composable
fun Backdrop(playing: Boolean, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val angle = remember { Animatable(0.6f) }
    LaunchedEffect(playing) {
        if (!playing || !Ambient.motion) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            // One slow turn takes about a minute and a half.
            angle.snapTo((angle.value + (now - last) / 1e9f * (2f * PI.toFloat() / 90f)) % (2f * PI.toFloat()))
            last = now
        }
    }
    Canvas(modifier.fillMaxSize()) {
        drawRect(p.canvas)
        val w = size.width
        val h = size.height
        val a = angle.value
        val lift = if (p.dark) 1f else 0.55f
        val first = Offset(w * (0.9f + 0.1f * cos(a)), h * (0.02f + 0.05f * sin(a)))
        drawCircle(
            Brush.radialGradient(
                0f to p.glow.copy(alpha = 0.30f * p.aura * lift), 0.45f to p.glow.copy(alpha = 0.10f * p.aura * lift),
                1f to Color.Transparent, center = first, radius = w * 1.05f,
            ),
            w * 1.05f, first,
        )
        val second = Offset(w * (0.05f - 0.12f * cos(a * 0.7f)), h * (0.88f + 0.06f * sin(a * 0.7f)))
        drawCircle(
            Brush.radialGradient(
                0f to p.glow.copy(alpha = 0.16f * p.aura * lift), 1f to Color.Transparent, center = second, radius = w * 0.85f,
            ),
            w * 0.85f, second,
        )
    }
}
