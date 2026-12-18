package de.sununtouch.smartsunrise.ui.common

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withSave
import de.sununtouch.smartsunrise.domain.MandelbrotZoom
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.WavePalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** The time for one doubling of the zoom, which is also how rarely a new picture is computed. */
private const val MILLIS_PER_DOUBLING = 20_000f

/**
 * The next picture fades in over this last part of a doubling. It shows the same place as the current one
 * at twice the zoom, so the only visible change during the fade is that the details get sharper.
 */
private const val FADE_START = 0.75f

/**
 * Each picture reaches beyond the screen by this factor. The next picture still is smaller than the current
 * one when it starts to fade in, namely by 2^(FADE_START - 1), and this makes up for it to fill the screen.
 */
private val OVERSCAN = 2f.pow(1f - FADE_START)

/** The enlarging moves only slowly, so that this rate looks fluid. */
private const val FRAME_MILLIS = 50L

/** The threads that share the computing of one picture. */
private const val COMPUTING_PARTS = 4

/** The size to go back to when the memory does not suffice, equal to the low quality. */
private const val FALLBACK_SHORT_SIDE = 320

/** Limits the memory of a turning picture, which is far larger than a screen. */
private const val MAX_ROTATING_SIDE = 1600

/** One turn in three minutes at the normal speed. */
private const val DEGREES_PER_MILLI = 360f / 180_000f
private const val FULL_TURN = 360f

private const val PALETTE_SIZE = 256

/** Coloring means sending whole pictures to the screen again, so only for a change large enough to see. */
private const val RECOLOR_PROGRESS_STEP = 0.002f

/** Also limits the coloring in a preview, where the sunrise passes in seconds. */
private const val RECOLOR_MILLIS = 250L

/** Makes larger pictures change their colors less often, which keeps the zoom fluid. */
private const val PIXELS_PER_RECOLOR_MILLI = 2_000L

/**
 * Draws the Mandelbrot zoom. The computing takes place away from the main thread, so that it cannot slow
 * down the Stop button. Waiting for a frame also pauses it while the screen is not visible.
 *
 * Two pictures are on hand at any time: the current one, which grows from its normal size to twice that
 * over one doubling, and the next one, which fades in over the end of it. When the doubling is over, the
 * next one takes the place of the current one at exactly the same size, so that nothing visibly changes.
 *
 * @param seed Chooses the first place of the zoom. A new value starts the zoom over.
 * @param onPictureChange Called with the running number of the picture each time the zoom moves on to
 * the next one, which the preview uses to know when it has shown enough.
 */
@Composable
fun MandelbrotCanvas(
    light: ScreenLight,
    progress: Float,
    seed: Int,
    modifier: Modifier = Modifier,
    onPictureChange: (Int) -> Unit = {},
) {
    val currentOnPictureChange by rememberUpdatedState(onPictureChange)
    var size by remember { mutableStateOf(IntSize.Zero) }
    var pictures by remember { mutableStateOf<Pair<ZoomPicture, ZoomPicture>?>(null) }
    // How far the current doubling has come, from 0 to 1. Only drawing reads it, which spares the recomposing.
    var doubling by remember { mutableFloatStateOf(0f) }
    var rotation by remember { mutableFloatStateOf(0f) }
    // Lowered by a lack of memory, and 0 means to give up on pictures altogether.
    var shortSideLimit by remember { mutableIntStateOf(Int.MAX_VALUE) }
    val speedFactor by rememberUpdatedState(light.fractalSpeedPercent / 100f)
    val colors = remember(light.startColor, light.endColor, light.fadeBetweenColors) {
        PictureColors(WavePalette(light), progress)
    }
    val currentProgress by rememberUpdatedState(progress)
    val millisPerDoubling by rememberUpdatedState(
        MILLIS_PER_DOUBLING * 100f / light.fractalSpeedPercent.coerceAtLeast(1),
    )

    // Follows the sunrise by changing the colors of the finished pictures, which needs no new computing. It
    // takes place away from the main thread like the computing, and only as often as the size of the pictures
    // allows. A picture counts as stale when it shows another table than the current one, which also covers a
    // new picture that was colored while the table changed.
    LaunchedEffect(colors) {
        while (true) {
            val pixelCount = pictures?.first?.waves?.size ?: 0
            delay(max(RECOLOR_MILLIS, pixelCount / PIXELS_PER_RECOLOR_MILLI))
            withFrameMillis { }
            withContext(Dispatchers.Default) { colors.update(currentProgress) }
            val table = colors.table
            val stale = pictures?.toList().orEmpty().filter { it.paintedTable !== table }
            if (stale.isNotEmpty()) {
                withContext(Dispatchers.Default) { stale.forEach { it.prepareColors(table) } }
                stale.forEach { it.applyColors(table) }
            }
        }
    }

    // The old pictures stay until the new ones are ready, so that moving a slider does not make it flicker.
    LaunchedEffect(
        size,
        seed,
        light.fractalRingsPercent,
        light.fractalQuality,
        light.fractalRotation,
        light.fractalStartLevel,
        light.fractalJumps,
        shortSideLimit,
    ) {
        if (size.width > 0 && size.height > 0 && shortSideLimit > 0) {
            val zoom = MandelbrotZoom(seed, light.fractalRingsPercent, light.fractalJumps, light.fractalStartLevel)
            val shortSide = min(light.fractalQuality.shortSide, shortSideLimit)
            val isRotating = light.fractalRotation
            val (width, height) = pictureSize(size, shortSide, isRotating)
            val overscan = if (isRotating) OVERSCAN * diagonalRatio(size) else OVERSCAN
            suspend fun computed(index: Int) = withContext(Dispatchers.Default) {
                val picture = ZoomPicture(width, height, isRotating)
                val view = zoom.viewAt(index)
                // Shared between threads, so that a picture is ready in time also at the highest speed.
                (0 until height).chunked(height / COMPUTING_PARTS + 1).map { rows ->
                    async { zoom.fill(picture.waves, width, height, view, overscan, rows.first()..rows.last()) }
                }.awaitAll()
                val table = colors.table
                picture.prepareColors(table)
                picture.applyColors(table)
                picture
            }

            // The sound of the alarm runs in this process, so a lack of memory must never take it down.
            // A smaller picture is the first answer, and the plain sunrise color behind it the last one.
            try {
                coroutineScope {
                    var index = 0
                    var current = computed(index)
                    var next = computed(index + 1)
                    pictures = current to next
                    var lastFrame = withFrameMillis { it }
                    while (true) {
                        // Computed ahead, so that the next picture is ready when it has to fade in.
                        val following = async { computed(index + 2) }
                        var part = 0f
                        // Advances bit by bit, so that a change of speed does not make the picture jump.
                        while (part < 1f) {
                            delay(FRAME_MILLIS)
                            val now = withFrameMillis { it }
                            part += (now - lastFrame) / millisPerDoubling
                            rotation = (rotation + (now - lastFrame) * DEGREES_PER_MILLI * speedFactor) % FULL_TURN
                            lastFrame = now
                            doubling = part
                        }
                        // The old picture is left to the garbage collector, as the screen may still be drawing it.
                        current = next
                        next = following.await()
                        pictures = current to next
                        index++
                        doubling = 0f
                        currentOnPictureChange(index)
                    }
                }
            } catch (_: OutOfMemoryError) {
                pictures = null
                shortSideLimit = if (shortSide > FALLBACK_SHORT_SIDE) FALLBACK_SHORT_SIDE else 0
            }
        }
    }

    Canvas(modifier = modifier.onSizeChanged { size = it }) {
        val shown = pictures
        if (shown == null) {
            // Until the first pictures are ready, or for good without memory for them, the plain sunrise color.
            drawRect(Color(WavePalette(light).typicalColorAt(currentProgress)))
        } else {
            val (current, next) = shown
            val part = doubling.coerceIn(0f, 1f)
            drawPicture(current, colors, 2f.pow(part) * OVERSCAN, rotation, alpha = 1f)
            if (part > FADE_START) {
                val fade = (part - FADE_START) / (1f - FADE_START)
                drawPicture(next, colors, 2f.pow(part - 1f) * OVERSCAN, rotation, alpha = fade)
            }
        }
    }
}

/** How much longer the diagonal of the screen is than its short side. */
private fun diagonalRatio(screen: IntSize): Float =
    hypot(screen.width.toFloat(), screen.height.toFloat()) / min(screen.width, screen.height)

/** A turning picture has to be a square as wide as the diagonal, to cover the corners at any angle. */
private fun pictureSize(screen: IntSize, shortSide: Int, isRotating: Boolean): Pair<Int, Int> {
    if (isRotating) {
        val side = min((shortSide * diagonalRatio(screen)).roundToInt(), MAX_ROTATING_SIDE)
        return side to side
    }
    val aspectRatio = max(screen.width, screen.height).toFloat() / min(screen.width, screen.height)
    val longSide = (shortSide * aspectRatio).roundToInt()
    return if (screen.width > screen.height) longSide to shortSide else shortSide to longSide
}

/**
 * Draws one picture around the center of the screen.
 *
 * @param scale The size in relation to a picture that exactly fills the screen.
 * @param rotation The angle in degrees, only used by a picture made for turning.
 * @param alpha The opacity from 0 to 1, for fading in.
 */
private fun DrawScope.drawPicture(
    picture: ZoomPicture,
    colors: PictureColors,
    scale: Float,
    rotation: Float,
    alpha: Float,
) {
    val bitmap = picture.bitmap
    colors.paint.alpha = (alpha * 255).roundToInt()
    val diagonal = hypot(size.width, size.height)
    val drawnWidth = (if (picture.isRotating) diagonal else size.width) * scale
    val drawnHeight = (if (picture.isRotating) diagonal else size.height) * scale
    colors.target.set(
        (size.width - drawnWidth) / 2,
        (size.height - drawnHeight) / 2,
        (size.width + drawnWidth) / 2,
        (size.height + drawnHeight) / 2,
    )
    drawIntoCanvas { canvas ->
        canvas.nativeCanvas.withSave {
            if (picture.isRotating) rotate(rotation, size.width / 2, size.height / 2)
            drawBitmap(bitmap, null, colors.target, colors.paint)
        }
    }
}

/**
 * The colors for the current point of the sunrise. Each change makes a new [table], which is read from
 * several threads and tells the pictures that they have to change.
 */
private class PictureColors(private val palette: WavePalette, progress: Float) {
    // Filtering smooths the enlarged pixels, and dithering removes the visible steps in dark colors.
    val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    val target = RectF()

    @Volatile
    var table = tableFor(progress)
        private set
    private var tableProgress = progress

    /** Recolors only in steps, as a new color table for every frame would cost far more than anyone can see. */
    fun update(progress: Float) {
        val isFinal = progress >= 1f && tableProgress != progress
        if (isFinal || abs(progress - tableProgress) >= RECOLOR_PROGRESS_STEP) {
            table = tableFor(progress)
            tableProgress = progress
        }
    }

    private fun tableFor(progress: Float) = IntArray(PALETTE_SIZE).also { palette.fillTable(it, progress) }
}

/**
 * One computed picture, which keeps its values to change its colors along with the sunrise. All memory is
 * taken when it is created, on the background thread where a lack of it can be caught.
 *
 * @property isRotating Whether it was made as a square for turning, which changes how it is drawn.
 */
private class ZoomPicture(private val width: Int, private val height: Int, val isRotating: Boolean) {
    /** The computed height of each pixel for the palette, which never changes for this picture. */
    val waves = FloatArray(width * height)
    private val pixels = IntArray(width * height)
    val bitmap: Bitmap = createBitmap(width, height)

    /** The table that the picture currently shows. */
    var paintedTable: IntArray? = null
        private set

    /** The slow part of changing the colors, which belongs on a background thread. */
    fun prepareColors(table: IntArray) {
        for (index in pixels.indices) {
            pixels[index] = table[(waves[index] * (PALETTE_SIZE - 1)).toInt()]
        }
    }

    /** Shows the prepared colors, on the main thread once the picture is on the screen. */
    fun applyColors(table: IntArray) {
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
        paintedTable = table
    }
}
