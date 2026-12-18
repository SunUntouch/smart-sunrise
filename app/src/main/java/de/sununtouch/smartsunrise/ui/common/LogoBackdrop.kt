package de.sununtouch.smartsunrise.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.dp
import kotlin.math.min

// The shapes of ic_launcher_monochrome, where sun and horizon are apart, so that they stay readable in one shade.
private const val SUN = "M36,66a18,18 0 0,1 36,0z"
private const val HORIZON = "M30,69h48v3h-48z"
private const val RAYS = "M54,42v-8M37,49l-5.5,-5.5M71,49l5.5,-5.5"
private const val RAY_WIDTH = 4f

private const val LOGO_CENTER_X = 54f
private const val LOGO_CENTER_Y = 52f
private const val LOGO_WIDTH = 48f
private const val LOGO_BOTTOM_Y = 72f
private const val LOGO_SHARE_OF_SHORT_SIDE = 0.68f
private const val EDGE_WIDTH = 0.3f

/** The middle of what the eye sees of the logo, lower than the middle of its outline, as the sun outweighs its rays. */
private const val LOGO_VISIBLE_CENTER_Y = 56f

/**
 * How far below the middle of the area the logo looks centered, in the unit of [shortSide]. Whatever is to surround the
 * logo, such as the ring of the timer, belongs there.
 */
fun logoVisibleCenterDrop(shortSide: Float): Float =
    (LOGO_VISIBLE_CENTER_Y - LOGO_CENTER_Y) * shortSide * LOGO_SHARE_OF_SHORT_SIDE / LOGO_WIDTH

/**
 * Fills the area with [background] and the logo in two faint shades, as if punched out of it. The colors are opaque,
 * as the edges would otherwise shine through the logo. Content on top needs a transparent background of its own.
 *
 * The paths are scaled themselves rather than the canvas, as Android 8 draws a path at its own size and then stretches
 * the result, which blurs a logo that is defined 48 units wide. They are only built again when the size changes.
 */
fun Modifier.logoBackdrop(background: Color): Modifier {
    val isLight = background.luminance() > 0.5f
    val first = lerp(background, Color.Black, if (isLight) 0.04f else 0.06f)
    val second = lerp(background, Color.Black, if (isLight) 0.025f else 0.035f)
    val shadow = lerp(background, Color.Black, if (isLight) 0.07f else 0.09f)
    val highlight = lerp(background, Color.White, if (isLight) 0.4f else 0.01f)

    return background(background).drawWithCache {
        val logoScale = size.minDimension * LOGO_SHARE_OF_SHORT_SIDE / LOGO_WIDTH
        val matrix = Matrix().apply {
            translate(size.width / 2, size.height / 2)
            scale(logoScale, logoScale)
            translate(-LOGO_CENTER_X, -LOGO_CENTER_Y)
        }
        val logo = Logo(
            sun = scaledPath(SUN, matrix),
            horizon = scaledPath(HORIZON, matrix),
            rays = scaledPath(RAYS, matrix),
            rayStroke = Stroke(width = RAY_WIDTH * logoScale, cap = StrokeCap.Round),
        )
        val edge = EDGE_WIDTH * logoScale

        onDrawBehind {
            // Light falls from above, so the upper edge lies in shadow and the lower edge catches the light.
            translate(top = -edge) { drawLogo(logo, shadow, shadow) }
            translate(top = edge) { drawLogo(logo, highlight, highlight) }
            drawLogo(logo, first, second)
        }
    }
}

/**
 * Centers [content] below the logo of [logoBackdrop], for a hint that would be hard to read across it. It needs the whole
 * area of the backdrop, which the content of a Scaffold has. Where there is no room below the logo, as in landscape, the
 * content stays above the bottom edge and may overlap the logo.
 *
 * @param padding Keeps the content clear of bars, such as the padding a Scaffold gives its content.
 */
@Composable
fun BelowLogo(padding: PaddingValues, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier.fillMaxSize()) { measurables, constraints ->
        val gap = 24.dp.roundToPx()
        val bottom = constraints.maxHeight - padding.calculateBottomPadding().roundToPx() - gap
        val logoScale = min(constraints.maxWidth, constraints.maxHeight) * LOGO_SHARE_OF_SHORT_SIDE / LOGO_WIDTH
        val logoBottom = constraints.maxHeight / 2 + ((LOGO_BOTTOM_Y - LOGO_CENTER_Y) * logoScale).toInt()
        val width = (constraints.maxWidth - 2 * gap).coerceAtLeast(0)
        val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0, maxWidth = width)) }

        layout(constraints.maxWidth, constraints.maxHeight) {
            placeables.forEach { placeable ->
                val y = min(logoBottom + gap, bottom - placeable.height)
                placeable.place((constraints.maxWidth - placeable.width) / 2, y)
            }
        }
    }
}

private class Logo(val sun: Path, val horizon: Path, val rays: Path, val rayStroke: Stroke)

private fun scaledPath(pathData: String, matrix: Matrix): Path =
    PathParser().parsePathString(pathData).toPath().apply { transform(matrix) }

private fun DrawScope.drawLogo(logo: Logo, sunColor: Color, restColor: Color) {
    drawPath(logo.sun, sunColor)
    drawPath(logo.horizon, restColor)
    drawPath(logo.rays, restColor, style = logo.rayStroke)
}
