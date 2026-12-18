package de.sununtouch.smartsunrise.ui.theme

import android.content.Context
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import de.sununtouch.smartsunrise.domain.TonalPalette

/**
 * A theme color that is only tried out, as on the wheel of the settings, and not saved yet. Null while nothing is
 * tried out. The activity draws its theme with this color, so that the try lasts no longer than the screen.
 */
val LocalThemeColorTrial = staticCompositionLocalOf<MutableState<Int?>> { mutableStateOf(null) }

/** @param seedColor The color chosen for the app, or null for the colors of the system. */
@Composable
fun SmartSunriseTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    seedColor: Int? = null,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        seedColor != null -> remember(seedColor, darkTheme) { schemeFromSeed(seedColor, darkTheme) }
        else -> systemColorScheme(darkTheme)
    }

    val density = LocalDensity.current
    val type = remember(density.density, density.fontScale) { TypeRoles.create(density) }
    val shapes = remember { AppShapes() }
    CompositionLocalProvider(LocalTypeRoles provides type, LocalAppShapes provides shapes) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = type.toTypography(),
            shapes = shapes.toMaterialShapes(),
            content = content,
        )
    }
}

private val LocalTypeRoles = staticCompositionLocalOf { TypeRoles.create(Density(1f)) }
private val LocalAppShapes = staticCompositionLocalOf { AppShapes() }

/**
 * The parts of the design base that Material has no slot for. Use them inside [SmartSunriseTheme]:
 * `Text(time, style = AppTheme.type.timeCard)`, `Card(shape = AppTheme.shapes.card)`, `AppDimens.screenMargin`.
 */
object AppTheme {
    /** The text roles, already sized for the font scale of the system (B3). */
    val type: TypeRoles
        @Composable @ReadOnlyComposable
        get() = LocalTypeRoles.current

    /** The shape scale (B4). */
    val shapes: AppShapes
        @Composable @ReadOnlyComposable
        get() = LocalAppShapes.current
}

/** The colors of the wallpaper where the system offers them, and otherwise the Material defaults. */
@Composable
fun systemColorScheme(darkTheme: Boolean): ColorScheme = systemColorScheme(LocalContext.current, darkTheme)

private fun systemColorScheme(context: Context, darkTheme: Boolean): ColorScheme = when {
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    darkTheme -> darkColorScheme()
    else -> lightColorScheme()
}

/** The colors of the app for places outside of Compose, such as a notification. */
fun appColorScheme(context: Context, seedColor: Int?, darkTheme: Boolean): ColorScheme =
    seedColor?.let { schemeFromSeed(it, darkTheme) } ?: systemColorScheme(context, darkTheme)

/** Assigns the tones like Material 3 does for its own schemes. The error colors stay the default ones. */
private fun schemeFromSeed(seed: Int, dark: Boolean): ColorScheme {
    val set = TonalPalette.Set(seed)
    fun TonalPalette.color(tone: Int) = Color(tone(tone))

    return if (dark) {
        darkColorScheme(
            primary = set.primary.color(80),
            onPrimary = set.primary.color(20),
            primaryContainer = set.primary.color(30),
            onPrimaryContainer = set.primary.color(90),
            inversePrimary = set.primary.color(40),
            secondary = set.secondary.color(80),
            onSecondary = set.secondary.color(20),
            secondaryContainer = set.secondary.color(30),
            onSecondaryContainer = set.secondary.color(90),
            tertiary = set.tertiary.color(80),
            onTertiary = set.tertiary.color(20),
            tertiaryContainer = set.tertiary.color(30),
            onTertiaryContainer = set.tertiary.color(90),
            // A little lighter than the Material default, as its near black would hide the color.
            background = set.neutral.color(8),
            onBackground = set.neutral.color(90),
            surface = set.neutral.color(8),
            onSurface = set.neutral.color(90),
            surfaceVariant = set.neutralVariant.color(30),
            onSurfaceVariant = set.neutralVariant.color(80),
            surfaceTint = set.primary.color(80),
            inverseSurface = set.neutral.color(90),
            inverseOnSurface = set.neutral.color(20),
            outline = set.neutralVariant.color(60),
            outlineVariant = set.neutralVariant.color(30),
            surfaceBright = set.neutral.color(24),
            surfaceDim = set.neutral.color(8),
            surfaceContainerLowest = set.neutral.color(4),
            surfaceContainerLow = set.neutral.color(10),
            surfaceContainer = set.neutral.color(12),
            surfaceContainerHigh = set.neutral.color(17),
            surfaceContainerHighest = set.neutral.color(22),
        )
    } else {
        lightColorScheme(
            primary = set.primary.color(40),
            onPrimary = set.primary.color(100),
            primaryContainer = set.primary.color(90),
            onPrimaryContainer = set.primary.color(10),
            inversePrimary = set.primary.color(80),
            secondary = set.secondary.color(40),
            onSecondary = set.secondary.color(100),
            secondaryContainer = set.secondary.color(90),
            onSecondaryContainer = set.secondary.color(10),
            tertiary = set.tertiary.color(40),
            onTertiary = set.tertiary.color(100),
            tertiaryContainer = set.tertiary.color(90),
            onTertiaryContainer = set.tertiary.color(10),
            // A little darker than the Material default, as its near white would hide the color.
            background = set.neutral.color(94),
            onBackground = set.neutral.color(10),
            surface = set.neutral.color(94),
            onSurface = set.neutral.color(10),
            surfaceVariant = set.neutralVariant.color(90),
            onSurfaceVariant = set.neutralVariant.color(30),
            surfaceTint = set.primary.color(40),
            inverseSurface = set.neutral.color(20),
            inverseOnSurface = set.neutral.color(95),
            outline = set.neutralVariant.color(50),
            outlineVariant = set.neutralVariant.color(80),
            surfaceBright = set.neutral.color(94),
            surfaceDim = set.neutral.color(84),
            surfaceContainerLowest = set.neutral.color(98),
            surfaceContainerLow = set.neutral.color(96),
            surfaceContainer = set.neutral.color(92),
            surfaceContainerHigh = set.neutral.color(90),
            surfaceContainerHighest = set.neutral.color(88),
        )
    }
}
