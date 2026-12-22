package de.sununtouch.smartsunrise.ui.alarm

import android.graphics.Bitmap
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/** One pixel of the mask covers this many of the screen: the edge is so soft that scaling it up does not show. */
private const val PIXELS_PER_MASK_PIXEL = 8

/**
 * Lays a veil in [color] behind the content. It covers the whole content evenly, so that the contrast counted on is
 * there, and fades out over [fade] beyond it, so that no box shows. [color] is only read while drawing.
 */
internal fun Modifier.softVeil(fade: Dp, color: () -> Color): Modifier = drawWithCache {
    val mask = veilMask(fade)
    val margin = maskMargin(fade.toPx()) * PIXELS_PER_MASK_PIXEL
    val offset = IntOffset(-margin, -margin)
    val area = IntSize(mask.width * PIXELS_PER_MASK_PIXEL, mask.height * PIXELS_PER_MASK_PIXEL)
    onDrawBehind {
        val veil = color()
        if (veil.alpha > 0f) drawImage(mask, dstOffset = offset, dstSize = area, colorFilter = ColorFilter.tint(veil))
    }
}

/** How many mask pixels lie outside of the content on each side: the fade and one more on which it begins. */
private fun maskMargin(fadePx: Float): Int = ceil(fadePx / PIXELS_PER_MASK_PIXEL).toInt() + 1

private fun CacheDrawScope.veilMask(fade: Dp): ImageBitmap {
    val margin = maskMargin(fade.toPx())
    val contentWidth = ceil(size.width / PIXELS_PER_MASK_PIXEL)
    val contentHeight = ceil(size.height / PIXELS_PER_MASK_PIXEL)
    val width = contentWidth.toInt() + 2 * margin
    val height = contentHeight.toInt() + 2 * margin
    val reach = fade.toPx() / PIXELS_PER_MASK_PIXEL
    val pixels = IntArray(width * height) { index ->
        // From the content outwards. The first pixel outside is still full, as scaling up mixes it into the content.
        val x = index % width + 0.5f - margin
        val y = index / width + 0.5f - margin
        val outsideX = max(-x, x - contentWidth) - 1f
        val outsideY = max(-y, y - contentHeight) - 1f
        (veilStrength(outsideX, outsideY, reach) * 255).roundToInt() shl 24
    }
    return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888).asImageBitmap()
}

/**
 * How much of the veil is left at a place that lies [outsideX] and [outsideY] beyond the edges of the content (negative
 * inside): 1 at the content, 0 from [reach] on, without a visible beginning or end in between.
 */
internal fun veilStrength(outsideX: Float, outsideY: Float, reach: Float): Float {
    val distance = hypot(max(outsideX, 0f), max(outsideY, 0f))
    if (distance <= 0f) return 1f
    val left = (1f - distance / reach).coerceIn(0f, 1f)
    return left * left * (3f - 2f * left)
}
