package de.sununtouch.smartsunrise.ui.common

import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.SunFrame
import de.sununtouch.smartsunrise.domain.SunScene

/** The disc fades out over its outer part, so that it has a soft edge. */
private const val SOLID_DISC_FRACTION = 0.85f

/** A radial gradient needs a radius above zero. */
private const val MIN_RADIUS = 1f

private const val LAND_FADE_MILLIS = 300

/** Removes the alpha value of a color, for the transparent edge of the disc. */
private const val COLOR_MASK = 0x00FFFFFF

/** Draws the rising sun and its landscape. It is shared by the alarm screen and the previews in the editor. */
@Composable
fun SunSceneCanvas(
    light: ScreenLight,
    progress: Float,
    flatness: Float,
    modifier: Modifier = Modifier,
) {
    SunSceneCanvas(light, progress = { progress }, flatness = { flatness }, modifier)
}

/**
 * Draws the rising sun, reading [progress] and [flatness] only while drawing: a new value then draws the sun again
 * without composing anything, as long as both functions stay the same (smart-sunrise#15).
 */
@Composable
fun SunSceneCanvas(
    light: ScreenLight,
    progress: () -> Float,
    flatness: () -> Float,
    modifier: Modifier = Modifier,
) {
    val scene = remember(light) { SunScene(light) }
    val paint = remember { sceneryPaint() }
    val landPaint = remember { Paint(Paint.FILTER_BITMAP_FLAG) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val land = rememberStillLandscape(light, progress, canvasSize)
    // The first picture of the land takes a moment, so it comes in softly.
    val landShow = animateFloatAsState(if (land.value == null) 0f else 1f, tween(LAND_FADE_MILLIS), label = "land")
    Canvas(modifier = modifier.onSizeChanged { canvasSize = it }) {
        val moment = progress()
        val flat = flatness()
        val frame = scene.frameAt(moment, size.width, size.height, flat)
        drawIntoCanvas { canvas ->
            drawSunFrame(canvas.nativeCanvas, size.width, size.height, frame, paint)
            // A phone lying flat has no horizon.
            land.value?.draw(canvas.nativeCanvas, size.width, size.height, moment, landShow.value * (1f - flat), landPaint)
        }
    }
}

/** Dithering removes the visible rings of a slow gradient, which are strongest in dark colors. */
internal fun sceneryPaint() = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)

/** Draws one moment of the sun, on a screen as well as into a still picture. */
internal fun drawSunFrame(canvas: android.graphics.Canvas, width: Float, height: Float, frame: SunFrame, paint: Paint) {
    paint.shader = RadialGradient(
        frame.sunX,
        frame.sunY,
        frame.glowRadius.coerceAtLeast(MIN_RADIUS),
        frame.sky.map { it.color }.toIntArray(),
        frame.sky.map { it.fraction }.toFloatArray(),
        Shader.TileMode.CLAMP,
    )
    canvas.drawRect(0f, 0f, width, height, paint)

    if (frame.sunRadius >= MIN_RADIUS) {
        paint.shader = RadialGradient(
            frame.sunX,
            frame.sunY,
            frame.sunRadius,
            intArrayOf(frame.sunColor, frame.sunColor, frame.sunColor and COLOR_MASK),
            floatArrayOf(0f, SOLID_DISC_FRACTION, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(frame.sunX, frame.sunY, frame.sunRadius, paint)
    }
}
