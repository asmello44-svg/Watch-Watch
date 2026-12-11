package com.watchwatcher.app.ui.theme

import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.hct.Hct
import com.materialkolor.scheme.DynamicScheme
import com.materialkolor.scheme.SchemeExpressive
import com.materialkolor.scheme.SchemeTonalSpot
import com.materialkolor.scheme.SchemeVibrant
import com.watchwatcher.app.data.settings.AppPalette
import com.watchwatcher.app.data.settings.ColorStyle
import com.watchwatcher.app.data.settings.ThemeMode

private val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

/** Semantic colors that Material doesn't define (gains/losses, deals). */
@Immutable
data class ExtendedColors(
    val gain: Color,
    val onGain: Color,
    val gainContainer: Color,
    val loss: Color,
    val deal: Color,
    val onDeal: Color,
)

val LocalExtendedColors = staticCompositionLocalOf {
    ExtendedColors(Color(0xFF1B7F3A), Color.White, Color(0xFFB7F1BE), Color(0xFFBA1A1A), Color(0xFFB8893A), Color.White)
}

/** Builds a Material 3 color scheme from a seed color, the way Android builds one from the wallpaper. */
fun schemeFor(seed: Long, style: ColorStyle, dark: Boolean): ColorScheme {
    val hct = Hct.fromInt(seed.toInt())
    val spec = ColorSpec.SpecVersion.SPEC_2025
    val platform = DynamicScheme.Platform.PHONE
    val s: DynamicScheme = when (style) {
        ColorStyle.CALM -> SchemeTonalSpot(hct, dark, 0.0, spec, platform)
        ColorStyle.VIBRANT -> SchemeVibrant(hct, dark, 0.0, spec, platform)
        ColorStyle.EXPRESSIVE -> SchemeExpressive(hct, dark, 0.0, spec, platform)
    }
    fun c(argb: Int) = Color(argb)
    return ColorScheme(
        primary = c(s.primary), onPrimary = c(s.onPrimary),
        primaryContainer = c(s.primaryContainer), onPrimaryContainer = c(s.onPrimaryContainer),
        inversePrimary = c(s.inversePrimary),
        secondary = c(s.secondary), onSecondary = c(s.onSecondary),
        secondaryContainer = c(s.secondaryContainer), onSecondaryContainer = c(s.onSecondaryContainer),
        tertiary = c(s.tertiary), onTertiary = c(s.onTertiary),
        tertiaryContainer = c(s.tertiaryContainer), onTertiaryContainer = c(s.onTertiaryContainer),
        background = c(s.background), onBackground = c(s.onBackground),
        surface = c(s.surface), onSurface = c(s.onSurface),
        surfaceVariant = c(s.surfaceVariant), onSurfaceVariant = c(s.onSurfaceVariant),
        surfaceTint = c(s.surfaceTint),
        inverseSurface = c(s.inverseSurface), inverseOnSurface = c(s.inverseOnSurface),
        error = c(s.error), onError = c(s.onError),
        errorContainer = c(s.errorContainer), onErrorContainer = c(s.onErrorContainer),
        outline = c(s.outline), outlineVariant = c(s.outlineVariant), scrim = c(s.scrim),
        surfaceBright = c(s.surfaceBright), surfaceDim = c(s.surfaceDim),
        surfaceContainer = c(s.surfaceContainer), surfaceContainerHigh = c(s.surfaceContainerHigh),
        surfaceContainerHighest = c(s.surfaceContainerHighest), surfaceContainerLow = c(s.surfaceContainerLow),
        surfaceContainerLowest = c(s.surfaceContainerLowest),
        primaryFixed = c(s.primaryFixed), primaryFixedDim = c(s.primaryFixedDim),
        onPrimaryFixed = c(s.onPrimaryFixed), onPrimaryFixedVariant = c(s.onPrimaryFixedVariant),
        secondaryFixed = c(s.secondaryFixed), secondaryFixedDim = c(s.secondaryFixedDim),
        onSecondaryFixed = c(s.onSecondaryFixed), onSecondaryFixedVariant = c(s.onSecondaryFixedVariant),
        tertiaryFixed = c(s.tertiaryFixed), tertiaryFixedDim = c(s.tertiaryFixedDim),
        onTertiaryFixed = c(s.onTertiaryFixed), onTertiaryFixedVariant = c(s.onTertiaryFixedVariant),
    ).let { if (dark) it.withDarkContainers() else it }
}

/**
 * In dark mode the 2025 color spec can make a container pale, with dark text on it. Screens
 * put accent text (primary, tertiary, onSurfaceVariant) on containers and expect a container
 * to be as dark as the page around it, so a pale container trades places with its text color.
 */
internal fun ColorScheme.withDarkContainers(): ColorScheme {
    fun Color.paler(than: Color) = luminance() > than.luminance()
    var s = this
    if (primaryContainer.paler(onPrimaryContainer)) s = s.copy(primaryContainer = onPrimaryContainer, onPrimaryContainer = primaryContainer)
    if (secondaryContainer.paler(onSecondaryContainer)) s = s.copy(secondaryContainer = onSecondaryContainer, onSecondaryContainer = secondaryContainer)
    if (tertiaryContainer.paler(onTertiaryContainer)) s = s.copy(tertiaryContainer = onTertiaryContainer, onTertiaryContainer = tertiaryContainer)
    if (errorContainer.paler(onErrorContainer)) s = s.copy(errorContainer = onErrorContainer, onErrorContainer = errorContainer)
    return s
}

/** Whether "Your wallpaper" can be offered: Android builds wallpaper colors from Android 12. */
val wallpaperColorsAvailable: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

@Composable
fun WatchWatcherTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    palette: AppPalette = AppPalette.HOROLOGY,
    colorStyle: ColorStyle = ColorStyle.EXPRESSIVE,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val context = LocalContext.current
    val colors: ColorScheme = if (palette == AppPalette.WALLPAPER && wallpaperColorsAvailable) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        val seed = if (palette == AppPalette.WALLPAPER) AppPalette.HOROLOGY.seed else palette.seed
        remember(seed, colorStyle, dark) { schemeFor(seed, colorStyle, dark) }
    }
    val extended = if (dark) {
        ExtendedColors(Color(0xFF7DDC8E), Color(0xFF00391A), Color(0xFF005227), Color(0xFFFFB4AB), colors.tertiary, colors.onTertiary)
    } else {
        ExtendedColors(Color(0xFF1B7F3A), Color.White, Color(0xFFB7F1BE), Color(0xFFBA1A1A), colors.tertiary, colors.onTertiary)
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalExtendedColors provides extended) {
        MaterialExpressiveTheme(
            colorScheme = colors,
            // Standard motion: quicker, settled springs. Expressive's bouncier, slower springs made the
            // app feel sluggish; shapes, colors and type stay expressive.
            motionScheme = MotionScheme.standard(),
            shapes = ExpressiveShapes,
            typography = MaterialTheme.typography,
            content = content,
        )
    }
}

object WatchTheme {
    val extended: ExtendedColors
        @Composable get() = LocalExtendedColors.current
}

/**
 * This color moved toward white or black, whichever it's already nearer, by [fraction]. Softens a
 * container without losing contrast with the text on it: the 2025 dark schemes have light
 * containers with dark text, which a fade toward the (black) dark surface would turn muddy.
 */
fun Color.softened(fraction: Float): Color = lerp(this, if (luminance() > 0.5f) Color.White else Color.Black, fraction)
