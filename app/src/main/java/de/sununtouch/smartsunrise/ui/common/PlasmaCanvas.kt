package de.sununtouch.smartsunrise.ui.common

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.core.graphics.createBitmap
import de.sununtouch.smartsunrise.domain.PlasmaScene
import de.sununtouch.smartsunrise.domain.ScreenLight
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The shapes move so slowly that this looks fluid, at a fraction of the power of the full frame rate. */
private const val FRAME_MILLIS = 66L

/** The number of computed pixels along the short side of the screen. */
private const val PICTURE_SHORT_SIDE = 64

/**
 * Draws the plasma effect. It keeps its own clock, so that only this drawing repeats at this rate and not
 * the screen around it. Waiting for a frame also pauses it while the screen is not visible.
 *
 * Only the drawing phase reads the time, so a new frame neither measures nor composes anything again.
 *
 * @param progress How far the sunrise has come, from 0 to 1.
 * @param seed Chooses the waves, so that a new value gives a different picture.
 * @param mapColor Changes every color, such as the brightness limit of the sky; null for none. Pass a remembered
 * function, as a new one starts the scene anew.
 */
@Composable
fun PlasmaCanvas(
    light: ScreenLight,
    progress: Float,
    seed: Int,
    modifier: Modifier = Modifier,
    mapColor: ((Int) -> Int)? = null,
) {
    val scene = remember(light, seed, mapColor) { PlasmaScene(light, seed, mapColor) }
    val picture = remember { PlasmaPicture() }
    var timeMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(FRAME_MILLIS)
            withFrameMillis { }
            timeMillis = System.currentTimeMillis()
        }
    }

    Canvas(modifier = modifier) {
        if (size.minDimension > 0f) {
            val aspectRatio = max(size.width, size.height) / min(size.width, size.height)
            val longSide = (PICTURE_SHORT_SIDE * aspectRatio).roundToInt()
            val isWide = size.width > size.height
            picture.resize(
                width = if (isWide) longSide else PICTURE_SHORT_SIDE,
                height = if (isWide) PICTURE_SHORT_SIDE else longSide,
            )
            scene.fill(picture.pixels, picture.width, picture.height, progress, timeMillis)
            drawIntoCanvas { canvas -> picture.drawTo(canvas.nativeCanvas, size.width, size.height) }
        }
    }
}

/** Keeps the memory of the small picture from frame to frame. */
private class PlasmaPicture {
    // Filtering smooths the enlarged pixels, and dithering removes the visible steps in dark colors.
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val target = RectF()
    private var bitmap: Bitmap? = null

    var width = 0
        private set
    var height = 0
        private set
    var pixels = IntArray(0)
        private set

    /** Only allocates anew when the size has changed, as this is asked on every frame. */
    fun resize(width: Int, height: Int) {
        if (width == this.width && height == this.height) return
        this.width = width
        this.height = height
        pixels = IntArray(width * height)
        bitmap = createBitmap(width, height)
    }

    /** Scales the small picture up to the screen, which also softens it. */
    fun drawTo(canvas: android.graphics.Canvas, targetWidth: Float, targetHeight: Float) {
        val current = bitmap ?: return
        current.setPixels(pixels, 0, width, 0, 0, width, height)
        target.set(0f, 0f, targetWidth, targetHeight)
        canvas.drawBitmap(current, null, target, paint)
    }
}
