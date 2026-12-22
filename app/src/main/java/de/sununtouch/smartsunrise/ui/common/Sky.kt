package de.sununtouch.smartsunrise.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import de.sununtouch.smartsunrise.domain.ReadableColor
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.SkyColors
import de.sununtouch.smartsunrise.domain.SunriseEffect
import kotlin.math.sqrt

/** Plasma and fractal show the middle of the sunrise, where both colors are there. */
private const val SKY_EFFECT_PROGRESS = 0.55f

/** The sun rises by this distance once when the sky appears, unless animations are off. */
private val SUN_RISE_DISTANCE = 24.dp
private const val SUN_RISE_MILLIS = 5_000

/** The height of the hills along the lower edge. */
private val HILLS_HEIGHT = 40.dp

/** The hills of the draft, in a box of 360 x 40 that is stretched to the width. */
private const val HILLS_VIEW_WIDTH = 360f
private const val HILLS_VIEW_HEIGHT = 40f

/**
 * The sky of the design base (B1): a gradient from twilight over the start color of the next alarm to the horizon,
 * with the effect of that alarm (sun, plasma or fractal) in brightness-limited colors and hills along the lower edge in
 * the color of the surface, so that the content below continues seamlessly.
 *
 * Inside [content], `LocalContentColor` is [skyContentColor]: text and icons that take it (do not pass a color) reach
 * 4.5:1 against every color of the sky. This does not hold over the sun disc, so keep text clear of it (the disc sits
 * at the top end, see [sunTop] and [sunEnd]). Dimmed colors such as `onSurfaceVariant` do not reach it on the sky.
 *
 * Performance: the sun is a gradient and a disc, which costs nothing. The plasma moves at 15 frames per second on a
 * picture of 64 pixels along its short side, about as much as a small list scroll; the fractal is always a still,
 * as its zoom would need a full computation per frame, and so are the extended effects. With the system setting "Remove
 * animations" the sun does not rise and the plasma stands still.
 *
 * @param light The sunrise of the next alarm, or null for the color of the app (then without an effect).
 * @param seed Chooses the pattern of the plasma and the place of the fractal; use the id of the alarm, so that the
 * picture stays the same.
 * @param sunSize The size of the sun disc.
 * @param sunTop The distance of the sun disc from the top.
 * @param sunEnd The distance of the sun disc from the end.
 * @param showHills False to leave out the hills, for a sky that does not end on the surface.
 * @param animated Whether plasma and sun may move; follows the system setting by default.
 */
@Composable
fun Sky(
    light: ScreenLight?,
    modifier: Modifier = Modifier,
    seed: Int = 0,
    sunSize: Dp = 88.dp,
    sunTop: Dp = 96.dp,
    sunEnd: Dp = 18.dp,
    showHills: Boolean = true,
    animated: Boolean = rememberAnimationsEnabled(),
    content: @Composable BoxScope.() -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val surface = scheme.surface.toArgb()
    val dark = ReadableColor.luminance(surface) < 0.5
    val start = light?.startColor ?: scheme.primary.toArgb()
    val end = light?.endColor ?: start
    val colors = remember(start, end, surface, dark) { SkyColors.of(start, end, surface, dark) }
    val contentColor = skyContentColor(light)
    val limitColor: (Int) -> Int = remember(dark) { { color -> SkyColors.limit(color, dark) } }
    val limitPicture: (IntArray) -> Unit = remember(dark) { { pixels -> SkyColors.limitPicture(pixels, dark) } }
    val limitedLight = remember(light, limitColor) {
        light?.copy(
            startColor = SkyColors.limit(light.startColor, dark),
            endColor = SkyColors.limit(light.endColor, dark),
        )
    }

    // The effect keeps the tallest size the sky had at this width, and is cut off while the sky folds away, so that a
    // folding band does not compute its picture anew on every frame.
    val tallest = remember { TallestSize() }
    Box(
        modifier
            .clipToBounds()
            .background(
                Brush.verticalGradient(
                    0f to Color(colors.twilight),
                    0.52f to Color(colors.middle),
                    1f to Color(colors.horizon),
                ),
            ),
    ) {
        val effectModifier = Modifier.matchParentSize().keepTallest(tallest)
        when (limitedLight?.effect) {
            SunriseEffect.GRADIENT, null -> Unit
            // The same small sun for both variants: rays would lie behind the texts of the header. With a landscape it is a
            // still, as the land belongs below its own sun.
            SunriseEffect.RISING_SUN, SunriseEffect.RISING_SUN_EXTENDED -> if (limitedLight.hasLandscape) {
                EffectStill(limitedLight, seed, effectModifier, limitColor, limitPicture)
            } else {
                SunDisc(colors, sunSize, sunTop, sunEnd, animated)
            }
            SunriseEffect.PLASMA -> if (animated) {
                PlasmaCanvas(limitedLight, SKY_EFFECT_PROGRESS, seed, effectModifier, limitColor)
            } else {
                EffectStill(limitedLight, seed, effectModifier, limitColor)
            }
            // An extended effect needs a graphics context of its own, too much for a header: always a still, like the
            // fractal.
            else -> EffectStill(limitedLight, seed, effectModifier, limitColor)
        }
        if (showHills) Hills(scheme.surface, Modifier.align(Alignment.BottomCenter))
        CompositionLocalProvider(LocalContentColor provides contentColor) { content() }
    }
}

/**
 * The color for text and icons on the [Sky] of [light], the same that [Sky] provides to its content as
 * `LocalContentColor`; for content that lies over the sky without being inside it.
 */
@Composable
fun skyContentColor(light: ScreenLight?): Color {
    val scheme = MaterialTheme.colorScheme
    val surface = scheme.surface.toArgb()
    val dark = ReadableColor.luminance(surface) < 0.5
    val start = light?.startColor ?: scheme.primary.toArgb()
    val end = light?.endColor ?: start
    val onSurface = scheme.onSurface.toArgb()
    return remember(start, end, surface, onSurface, dark) {
        Color(SkyColors.contentColor(SkyColors.of(start, end, surface, dark), onSurface, dark))
    }
}

/** The sun: a solid disc with a soft halo in the horizon color, as `radial-gradient` in the draft. */
@Composable
private fun BoxScope.SunDisc(colors: SkyColors, size: Dp, top: Dp, end: Dp, animated: Boolean) {
    val rise = remember { Animatable(if (animated) 1f else 0f) }
    LaunchedEffect(animated) {
        if (animated) rise.animateTo(0f, tween(SUN_RISE_MILLIS, easing = FastOutSlowInEasing)) else rise.snapTo(0f)
    }
    val disc = Color(colors.disc)
    val halo = Color(ReadableColor.mix(colors.disc, colors.horizon, 0.5)).copy(alpha = 0x66 / 255f)
    // Drawn over the whole sky instead of in a box of its own, which would keep the sky from folding below the sun.
    Canvas(Modifier.matchParentSize()) {
        val side = size.toPx()
        val isRtl = layoutDirection == LayoutDirection.Rtl
        val left = if (isRtl) end.toPx() else this.size.width - end.toPx() - side
        val center = Offset(left + side / 2f, top.toPx() + rise.value * SUN_RISE_DISTANCE.toPx() + side / 2f)
        // A CSS circle gradient reaches to the farthest corner of its square, half the diagonal.
        val radius = side / 2f * sqrt(2f)
        drawCircle(
            brush = Brush.radialGradient(
                0f to disc,
                0.46f to disc,
                0.60f to halo,
                0.72f to Color.Transparent,
                center = center,
                radius = radius,
            ),
            radius = radius,
            center = center,
        )
    }
}

/** The tallest height a sky had at its current width. */
private class TallestSize {
    var width = 0
    var height = 0
}

/**
 * Measures at the tallest height seen at this width and places from the top, so that a sky that folds away cuts its
 * effect off instead of shrinking it. Only read during layout, so it is no state.
 */
private fun Modifier.keepTallest(tallest: TallestSize): Modifier = layout { measurable, constraints ->
    if (tallest.width != constraints.maxWidth) {
        tallest.width = constraints.maxWidth
        tallest.height = 0
    }
    tallest.height = maxOf(tallest.height, constraints.maxHeight)
    val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth, tallest.height))
    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, 0) }
}

/** The hills along the lower edge, in the color of what follows below the sky. */
@Composable
private fun Hills(color: Color, modifier: Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(HILLS_HEIGHT)
            .drawBehind {
                val sx = size.width / HILLS_VIEW_WIDTH
                val sy = size.height / HILLS_VIEW_HEIGHT
                fun p(x: Float, y: Float) = Offset(x * sx, y * sy)
                // M0 24 C50 8 90 30 150 20 S260 6 310 18 350 22 360 18 V40 H0 z
                val path = Path().apply {
                    p(0f, 24f).let { moveTo(it.x, it.y) }
                    cubic(p(50f, 8f), p(90f, 30f), p(150f, 20f))
                    // The smooth curves mirror the last control point around the current point.
                    cubic(p(210f, 10f), p(260f, 6f), p(310f, 18f))
                    cubic(p(360f, 30f), p(350f, 22f), p(360f, 18f))
                    p(360f, 40f).let { lineTo(it.x, it.y) }
                    p(0f, 40f).let { lineTo(it.x, it.y) }
                    close()
                }
                // One pixel lower, so that no seam shows against the surface below.
                translate(top = 1f) { drawPath(path, color) }
            },
    )
}

private fun Path.cubic(first: Offset, second: Offset, end: Offset) =
    cubicTo(first.x, first.y, second.x, second.y, end.x, end.y)
