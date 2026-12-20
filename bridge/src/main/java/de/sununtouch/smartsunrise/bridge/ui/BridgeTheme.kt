package de.sununtouch.smartsunrise.bridge.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/**
 * The look of the bridge, close to the one of the app (`app/.../ui/theme/Theme.kt`): it follows light and dark of the
 * system, takes the colors of the wallpaper from Android 12 on, and otherwise a warm scheme around the orange of the
 * app icon. The shapes are those of the app: cards 24 dp, dialogs 28 dp.
 *
 * @param dynamicColor false for the fixed scheme, as in the screenshot tests.
 */
@Composable
fun BridgeTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colors = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> DarkColors
        else -> LightColors
    }
    CompositionLocalProvider(LocalStatusColors provides if (darkTheme) DarkStatus else LightStatus) {
        MaterialTheme(colorScheme = colors, shapes = BridgeShapes, content = content)
    }
}

/**
 * The calm green of the "ready" state, which Material has no slot for; fixed, also with the colors of the wallpaper,
 * whose primary container may be brown or red and read like a warning. Text on it has a contrast of 9.6:1 (light) and
 * 7.8:1 (dark).
 *
 * @property good the container.
 * @property onGood text and icons on it.
 */
@Immutable
data class StatusColors(val good: Color, val onGood: Color)

/** The [StatusColors] of the current theme, set by [BridgeTheme]. */
val LocalStatusColors = staticCompositionLocalOf { LightStatus }

private val LightStatus = StatusColors(good = Color(0xFFC8EBCB), onGood = Color(0xFF0B3D17))
private val DarkStatus = StatusColors(good = Color(0xFF1F4D2B), onGood = Color(0xFFC6F0CC))

/** The measures of the screen, the ones of the app (design base B7). */
object BridgeDimens {
    /** The margin between the content and the edges of the screen. */
    val screenMargin = 16.dp

    /** The space between two cards. */
    val cardSpacing = 12.dp

    /** The widest a column of content gets, so that lines stay readable on a tablet or in landscape. */
    val maxContentWidth = 560.dp

    /** The corner radius of a card. */
    val cardCorner = 24.dp
}

private val BridgeShapes = Shapes(
    medium = RoundedCornerShape(BridgeDimens.cardCorner),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

// Material 3 tones of the orange 0xFFE0703C of the app icon.
private val LightColors = lightColorScheme(
    primary = Color(0xFF8F4C2E),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDBCC),
    onPrimaryContainer = Color(0xFF351000),
    secondary = Color(0xFF77574A),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFDBCC),
    onSecondaryContainer = Color(0xFF2C160C),
    tertiary = Color(0xFF675F30),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFEFE3A9),
    onTertiaryContainer = Color(0xFF201C00),
    background = Color(0xFFFFF8F6),
    onBackground = Color(0xFF231A16),
    surface = Color(0xFFFFF8F6),
    onSurface = Color(0xFF231A16),
    surfaceVariant = Color(0xFFF5DED6),
    onSurfaceVariant = Color(0xFF53433D),
    outline = Color(0xFF85736C),
    outlineVariant = Color(0xFFD8C2BA),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFF1EC),
    surfaceContainer = Color(0xFFFCEAE4),
    surfaceContainerHigh = Color(0xFFF6E5DE),
    surfaceContainerHighest = Color(0xFFF1DFD9),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFB695),
    onPrimary = Color(0xFF552005),
    primaryContainer = Color(0xFF723519),
    onPrimaryContainer = Color(0xFFFFDBCC),
    secondary = Color(0xFFE7BEAD),
    onSecondary = Color(0xFF442A1F),
    secondaryContainer = Color(0xFF5D4034),
    onSecondaryContainer = Color(0xFFFFDBCC),
    tertiary = Color(0xFFD2C78F),
    onTertiary = Color(0xFF363106),
    tertiaryContainer = Color(0xFF4E471B),
    onTertiaryContainer = Color(0xFFEFE3A9),
    background = Color(0xFF1A120E),
    onBackground = Color(0xFFF1DFD9),
    surface = Color(0xFF1A120E),
    onSurface = Color(0xFFF1DFD9),
    surfaceVariant = Color(0xFF53433D),
    onSurfaceVariant = Color(0xFFD8C2BA),
    outline = Color(0xFFA08D86),
    outlineVariant = Color(0xFF53433D),
    surfaceContainerLowest = Color(0xFF140C09),
    surfaceContainerLow = Color(0xFF231A16),
    surfaceContainer = Color(0xFF271E1A),
    surfaceContainerHigh = Color(0xFF322824),
    surfaceContainerHighest = Color(0xFF3D332F),
)
