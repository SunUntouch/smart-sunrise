package de.sununtouch.smartsunrise.ui.common

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.createBitmap
import de.sununtouch.smartsunrise.domain.ExtendedSunScene
import de.sununtouch.smartsunrise.domain.GradientScene
import de.sununtouch.smartsunrise.domain.LightPlayScene
import de.sununtouch.smartsunrise.domain.MandelbrotZoom
import de.sununtouch.smartsunrise.domain.PlasmaScene
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.SunScene
import de.sununtouch.smartsunrise.domain.SunriseEffect
import de.sununtouch.smartsunrise.domain.WavePalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Shows the sun well into the sunrise, where size and transition are easy to judge. */
private const val SUN_STILL_PROGRESS = 0.8f

/** The middle of the sunrise, where plasma and fractal show both colors. By the end, the second one is all there is. */
private const val WAVE_STILL_PROGRESS = 0.55f
/** The extended gradient shows an early moment at the top and a late one at the lower edge. */
private const val GRADIENT_STILL_TOP = 0.3f
private const val GRADIENT_STILL_HORIZON = 0.8f

/** The light play shows its sun well up, with the sky already lit. */
private const val LIGHT_PLAY_STILL_PROGRESS = 0.6f

/** How much deeper the still of the fractal goes than its zoom starts, as a small card needs a close view to show shapes. */
private const val STILL_EXTRA_DEPTH = 5
private const val PALETTE_SIZE = 256

/** The soft shapes lose nothing by a smaller picture, which is computed far faster for a whole list. */
private const val PIXELS_PER_COMPUTED_PIXEL = 3

/** Finer, as a landscape has sharp edges. */
private const val PIXELS_PER_LANDSCAPE_PIXEL = 2

/**
 * Renders a still picture of an effect at the height of the sunrise, without Compose so that the alarm
 * cards and the widget can share it. It may take a moment, so it belongs on a background thread.
 *
 * @param seed Chooses the pattern of the plasma and the place of the fractal, to keep them the same on redraws.
 * @param mapColor Changes every color of plasma and fractal, such as the brightness limit of the sky; null for none.
 * @param mapPicture Changes the pixels of a sun with a landscape as one picture, in place of [mapColor].
 */
fun renderEffectStill(
    light: ScreenLight,
    width: Int,
    height: Int,
    seed: Int,
    mapColor: ((Int) -> Int)? = null,
    mapPicture: ((IntArray) -> Unit)? = null,
): Bitmap {
    val bitmap = createBitmap(width, height)
    when (light.effect) {
        SunriseEffect.GRADIENT -> {
            val end = if (light.fadeBetweenColors) light.endColor else light.startColor
            val shader = LinearGradient(0f, 0f, width.toFloat(), 0f, light.startColor, end, Shader.TileMode.CLAMP)
            Canvas(bitmap).drawPaint(Paint(Paint.DITHER_FLAG).apply { this.shader = shader })
        }
        // One moment of the alarm screen has a single color behind the clouds, so this shows the sunrise from an early sky
        // at the top to a late one at the horizon.
        SunriseEffect.GRADIENT_EXTENDED -> {
            val pixels = IntArray(width * height)
            GradientScene(light, seed, mapColor).fill(pixels, width, height, timeMillis = 0L) { heightShare ->
                GRADIENT_STILL_HORIZON + (GRADIENT_STILL_TOP - GRADIENT_STILL_HORIZON) * heightShare
            }
            bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
        }
        SunriseEffect.RISING_SUN -> if (light.hasLandscape) {
            drawExtendedSun(bitmap, light, mapColor, mapPicture)
        } else {
            val frame = SunScene(light).frameAt(SUN_STILL_PROGRESS, width.toFloat(), height.toFloat())
            drawSunFrame(Canvas(bitmap), width.toFloat(), height.toFloat(), frame, sceneryPaint())
        }
        SunriseEffect.RISING_SUN_EXTENDED -> drawExtendedSun(bitmap, light, mapColor, mapPicture)
        // On the processor also for the extended one, as for the light play below.
        SunriseEffect.PLASMA, SunriseEffect.PLASMA_EXTENDED -> {
            val pixels = IntArray(width * height)
            PlasmaScene(light, seed, mapColor).fill(pixels, width, height, WAVE_STILL_PROGRESS, timeMillis = 0L, lightLevel = 1f)
            bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
        }
        // The live zoom of the extended one passes the same view, as long as it goes that deep.
        SunriseEffect.MANDELBROT, SunriseEffect.MANDELBROT_EXTENDED -> {
            val waves = FloatArray(width * height)
            val zoom = MandelbrotZoom(seed, light.fractalRingsPercent, light.fractalJumps, light.fractalStartLevel)
            val start = zoom.viewAt(0)
            zoom.fill(waves, width, height, start.copy(level = start.level + STILL_EXTRA_DEPTH), overscan = 1f)
            val table = IntArray(PALETTE_SIZE).also { WavePalette(light).fillTable(it, WAVE_STILL_PROGRESS, lightLevel = 1f) }
            mapColor?.let { map -> for (index in table.indices) table[index] = map(table[index]) }
            val pixels = IntArray(width * height) { table[(waves[it] * (PALETTE_SIZE - 1)).toInt()] }
            bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
        }
        SunriseEffect.LIGHT_PLAY -> {
            // One frame without its trails, computed on the processor: a list of cards needs no graphics context.
            val pixels = IntArray(width * height)
            LightPlayScene(light).fill(pixels, width, height, LIGHT_PLAY_STILL_PROGRESS)
            mapColor?.let { map -> for (index in pixels.indices) pixels[index] = map(pixels[index]) }
            bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
        }
    }
    return bitmap
}

/** The sun pixel by pixel, with everything that lies on it and in front of it. */
private fun drawExtendedSun(
    bitmap: Bitmap,
    light: ScreenLight,
    mapColor: ((Int) -> Int)?,
    mapPicture: ((IntArray) -> Unit)?,
) {
    val pixels = IntArray(bitmap.width * bitmap.height)
    ExtendedSunScene(light).fill(pixels, bitmap.width, bitmap.height, SUN_STILL_PROGRESS)
    if (light.hasLandscape && mapPicture != null) {
        mapPicture(pixels)
    } else {
        mapColor?.let { map -> for (index in pixels.indices) pixels[index] = map(pixels[index]) }
    }
    bitmap.setPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
}

/**
 * A still picture of an effect that fills its place, for the background of an alarm card or the sky.
 *
 * @param mapColor See [renderEffectStill]. Pass a remembered function, as a new one renders the picture again.
 * @param mapPicture See [renderEffectStill], remembered as well.
 */
@Composable
fun EffectStill(
    light: ScreenLight,
    seed: Int,
    modifier: Modifier = Modifier,
    mapColor: ((Int) -> Int)? = null,
    mapPicture: ((IntArray) -> Unit)? = null,
) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    val paint = remember { Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG) }
    val still by produceState<Bitmap?>(null, light, seed, size, mapColor, mapPicture) {
        if (size.width > 0 && size.height > 0) {
            val scale = if (light.hasLandscape) PIXELS_PER_LANDSCAPE_PIXEL else PIXELS_PER_COMPUTED_PIXEL
            val width = (size.width / scale).coerceAtLeast(1)
            val height = (size.height / scale).coerceAtLeast(1)
            value = withContext(Dispatchers.Default) {
                // Only decoration, so a lack of memory simply leaves the plain card behind it.
                try {
                    renderEffectStill(light, width, height, seed, mapColor, mapPicture)
                } catch (_: OutOfMemoryError) {
                    null
                }
            }
        }
    }

    Canvas(modifier = modifier.onSizeChanged { size = it }) {
        still?.let { bitmap ->
            drawIntoCanvas { canvas ->
                val target = Rect(0, 0, this.size.width.toInt(), this.size.height.toInt())
                canvas.nativeCanvas.drawBitmap(bitmap, null, target, paint)
            }
        }
    }
}
