package app.philosophyreader.ui.theme

import android.app.Activity
import android.content.res.AssetManager
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import app.philosophyreader.data.settings.ReaderSettings

@Immutable
data class PhilColors(
    val id: String,
    val dark: Boolean,
    val bg: Color, val surface: Color, val surface2: Color, val sheet: Color,
    val ink: Color, val ink2: Color, val ink3: Color, val rule: Color,
    val accent: Color, val accentInk: Color, val accentSoft: Color,
    val badge: Color, val badgeSoft: Color,
    val hlYellow: Color, val hlGreen: Color, val hlBlue: Color, val hlPink: Color,
    val selBar: Color, val selInk: Color,
    val flat: Boolean = false,
) {
    fun highlight(name: String?): Color = when (name) {
        "yellow" -> hlYellow; "green" -> hlGreen; "blue" -> hlBlue; "pink" -> hlPink; else -> accentSoft
    }
    /** Solid swatch colours for small dots/ticks, readable in every theme. */
    fun swatch(name: String?): Color = when (name) {
        "yellow" -> Color(0xFFE2B93B); "green" -> Color(0xFF4FA77E); "blue" -> Color(0xFF5B8FD6); "pink" -> Color(0xFFD9709A); else -> ink3
    }
}

val LightColors = PhilColors(
    "light", false, Color(0xFFFBFBF9), Color(0xFFFFFFFF), Color(0xFFF0F1ED), Color(0xFFFFFFFF),
    Color(0xFF1B1E22), Color(0xFF50575F), Color(0xFF868C92), Color(0xFFE3E4DF),
    Color(0xFF1F6B52), Color(0xFFFFFFFF), Color(0xFFE0EDE7), Color(0xFF9A5B12), Color(0xFFF6E7D2),
    Color(0xFFF9E39B), Color(0xFFC9E8D3), Color(0xFFCFE0F5), Color(0xFFF5D2DF),
    Color(0xFF1B1E22), Color(0xFFFFFFFF),
)
val SepiaColors = PhilColors(
    "sepia", false, Color(0xFFF3ECDD), Color(0xFFF8F2E5), Color(0xFFE9E0CC), Color(0xFFF8F2E5),
    Color(0xFF3A2F22), Color(0xFF6B5D4B), Color(0xFF97886F), Color(0xFFDDD2BC),
    Color(0xFF3F6A4E), Color(0xFFFFFFFF), Color(0xFFE1E3CC), Color(0xFF8A4E10), Color(0xFFEED9B8),
    Color(0xFFF0D98A), Color(0xFFCFDDB4), Color(0xFFCBD6DE), Color(0xFFEBC9C4),
    Color(0xFF3A2F22), Color(0xFFF8F2E5),
)
val DarkColors = PhilColors(
    "dark", true, Color(0xFF17191C), Color(0xFF1F2226), Color(0xFF2A2E33), Color(0xFF22262A),
    Color(0xFFDADDD7), Color(0xFFA3A9A5), Color(0xFF737A77), Color(0xFF31353A),
    Color(0xFF74C3A2), Color(0xFF0F1E18), Color(0xFF203A30), Color(0xFFE7B46C), Color(0xFF3A2E1C),
    Color(0x4DE8C45A), Color(0x4774C3A2), Color(0x4D78A5E6), Color(0x47E682AA),
    Color(0xFFDADDD7), Color(0xFF17191C),
)
val AmoledColors = PhilColors(
    "amoled", true, Color(0xFF000000), Color(0xFF000000), Color(0xFF0F1010), Color(0xFF080909),
    Color(0xFFC6CAC4), Color(0xFF8E9490), Color(0xFF5F6562), Color(0xFF1E2121),
    Color(0xFF5FB491), Color(0xFF000000), Color(0xFF0E261C), Color(0xFFD9A75F), Color(0xFF241B0F),
    Color(0x38E8C45A), Color(0x385FB491), Color(0x3D78A5E6), Color(0x38E682AA),
    Color(0xFF1B1D1D), Color(0xFFC6CAC4), flat = true,
)

fun parseHex(hex: String, fallback: Color): Color = runCatching {
    Color(android.graphics.Color.parseColor(if (hex.startsWith("#")) hex else "#$hex"))
}.getOrDefault(fallback)

/** Resolves the theme id actually shown ("system" → light or the chosen dark variant). */
fun resolveTheme(s: ReaderSettings, systemDark: Boolean): String = when (s.theme) {
    "system" -> if (systemDark) s.systemDark else "light"
    else -> s.theme
}

fun colorsFor(s: ReaderSettings, systemDark: Boolean): PhilColors = when (val t = resolveTheme(s, systemDark)) {
    "sepia" -> SepiaColors
    "dark" -> DarkColors
    "amoled" -> AmoledColors
    "custom" -> {
        val bg = parseHex(s.customBg, Color.White)
        val ink = parseHex(s.customInk, Color.Black)
        val base = if (bg.luminance() < 0.5f) DarkColors else LightColors
        base.copy(id = t, bg = bg, surface = bg, sheet = bg, ink = ink,
            ink2 = ink.copy(alpha = 0.78f), ink3 = ink.copy(alpha = 0.55f), rule = ink.copy(alpha = 0.14f))
    }
    else -> LightColors
}

val LocalPhil = staticCompositionLocalOf { LightColors }

object Fonts {
    @Volatile private var ui: FontFamily? = null
    @Volatile private var serif: FontFamily? = null

    private fun variable(assets: AssetManager, path: String, w: Int, style: FontStyle = FontStyle.Normal) =
        Font(path, assets, FontWeight(w), style, FontVariation.Settings(FontVariation.weight(w)))

    fun ui(assets: AssetManager): FontFamily = ui ?: FontFamily(
        listOf(400, 500, 600, 700).map { variable(assets, "reader/fonts/SchibstedGrotesk.ttf", it) }
    ).also { ui = it }

    fun serif(assets: AssetManager): FontFamily = serif ?: FontFamily(
        listOf(400, 500, 600).map { variable(assets, "reader/fonts/Literata.ttf", it) } +
            listOf(400, 600).map { variable(assets, "reader/fonts/Literata-Italic.ttf", it, FontStyle.Italic) }
    ).also { serif = it }
}

object PhilTheme {
    val colors: PhilColors @Composable get() = LocalPhil.current
    val serif: FontFamily @Composable get() = Fonts.serif(LocalContext.current.assets)
}

@Composable
fun PhilosophyTheme(settings: ReaderSettings, content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val c = colorsFor(settings, systemDark)
    val context = LocalContext.current
    val ui = remember { Fonts.ui(context.assets) }
    val scheme = if (c.dark) darkColorScheme(
        primary = c.accent, onPrimary = c.accentInk, primaryContainer = c.accentSoft, onPrimaryContainer = c.ink,
        secondary = c.accent, onSecondary = c.accentInk, secondaryContainer = c.accentSoft, onSecondaryContainer = c.ink,
        background = c.bg, onBackground = c.ink, surface = c.bg, onSurface = c.ink,
        surfaceVariant = c.surface2, onSurfaceVariant = c.ink2, surfaceContainer = c.surface,
        surfaceContainerLow = c.surface, surfaceContainerHigh = c.sheet, surfaceContainerHighest = c.surface2,
        surfaceContainerLowest = c.bg, outline = c.ink3, outlineVariant = c.rule, error = Color(0xFFE5807A),
        inverseSurface = c.selBar, inverseOnSurface = c.selInk, scrim = Color.Black,
    ) else lightColorScheme(
        primary = c.accent, onPrimary = c.accentInk, primaryContainer = c.accentSoft, onPrimaryContainer = c.ink,
        secondary = c.accent, onSecondary = c.accentInk, secondaryContainer = c.accentSoft, onSecondaryContainer = c.ink,
        background = c.bg, onBackground = c.ink, surface = c.bg, onSurface = c.ink,
        surfaceVariant = c.surface2, onSurfaceVariant = c.ink2, surfaceContainer = c.surface,
        surfaceContainerLow = c.surface, surfaceContainerHigh = c.sheet, surfaceContainerHighest = c.surface2,
        surfaceContainerLowest = c.bg, outline = c.ink3, outlineVariant = c.rule, error = Color(0xFFB3261E),
        inverseSurface = c.selBar, inverseOnSurface = c.selInk,
    )
    val base = Typography()
    fun TextStyle.ui() = copy(fontFamily = ui)
    val typography = Typography(
        displayLarge = base.displayLarge.ui(), displayMedium = base.displayMedium.ui(), displaySmall = base.displaySmall.ui(),
        headlineLarge = base.headlineLarge.ui(), headlineMedium = base.headlineMedium.ui(), headlineSmall = base.headlineSmall.ui(),
        titleLarge = base.titleLarge.ui().copy(fontWeight = FontWeight.SemiBold),
        titleMedium = base.titleMedium.ui().copy(fontWeight = FontWeight.SemiBold),
        titleSmall = base.titleSmall.ui().copy(fontWeight = FontWeight.SemiBold),
        bodyLarge = base.bodyLarge.ui(), bodyMedium = base.bodyMedium.ui(), bodySmall = base.bodySmall.ui(),
        labelLarge = base.labelLarge.ui().copy(fontWeight = FontWeight.SemiBold), labelMedium = base.labelMedium.ui(),
        labelSmall = base.labelSmall.ui().copy(fontSize = 11.5.sp),
    )
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !c.dark
                isAppearanceLightNavigationBars = !c.dark
            }
            window.decorView.setBackgroundColor(android.graphics.Color.argb(255,
                (c.bg.red * 255).toInt(), (c.bg.green * 255).toInt(), (c.bg.blue * 255).toInt()))
        }
    }
    CompositionLocalProvider(LocalPhil provides c) {
        MaterialTheme(colorScheme = scheme, typography = typography, content = content)
    }
}
