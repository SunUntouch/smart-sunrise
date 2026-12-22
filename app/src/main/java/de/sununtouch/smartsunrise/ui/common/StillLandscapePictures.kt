package de.sununtouch.smartsunrise.ui.common

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.unit.IntSize
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.landscape.StillLandscape
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Pictures further from the moment than this many steps show too different a light, for example when a preview starts over. On
 * the way through a fast preview they may lag behind.
 */
private const val MAX_STEPS_AWAY = 30f

/** The [landscape] at its moment [step] and at the next one on a screen of [size], for a fade between them. */
internal class StillLandscapePictures(
    private val landscape: StillLandscape,
    private val size: StillLandscape.Size,
    private val step: Int,
    private val first: Bitmap,
    private val second: Bitmap,
) {
    /** The picture of [wanted] if it is one of these, so that every step costs only one new picture. */
    fun pictureOf(landscape: StillLandscape, size: StillLandscape.Size, wanted: Int): Bitmap? = when {
        landscape !== this.landscape || size != this.size -> null
        wanted == step -> first
        wanted == step + 1 -> second
        else -> null
    }

    /**
     * Draws the land over the sun, or nothing if these pictures are for another moment or another screen.
     *
     * @param show From 0 for nothing to 1 for all of it.
     */
    fun draw(canvas: Canvas, width: Float, height: Float, progress: Float, show: Float, paint: Paint) {
        val away = progress * StillLandscape.STEPS - step
        if (away < -MAX_STEPS_AWAY || away > 1f + MAX_STEPS_AWAY) return
        if (width.roundToInt() != size.width || height.roundToInt() != size.height || show <= 0f) return
        val target = RectF(0f, height - size.rows * size.scale, (size.columns * size.scale).toFloat(), height)
        // Both shares are added up in a layer, so that the land covers the sky as much as each of the pictures does.
        val layer = canvas.saveLayerAlpha(target, (show * 255f).roundToInt().coerceIn(0, 255))
        val secondAlpha = (away.coerceIn(0f, 1f) * 255f).roundToInt()
        paint.alpha = 255 - secondAlpha
        canvas.drawBitmap(first, null, target, paint)
        if (secondAlpha > 0) {
            paint.alpha = secondAlpha
            paint.xfermode = ADD
            canvas.drawBitmap(second, null, target, paint)
            paint.xfermode = null
        }
        canvas.restoreToCount(layer)
    }

    private companion object {
        val ADD = PorterDuffXfermode(PorterDuff.Mode.ADD)
    }
}

/**
 * The pictures of the landscape of [light] around the moment of [progress] on a screen of the size [size], computed in the
 * background whenever the light has changed visibly. It is null without a landscape, until the first one is ready and
 * after a failure, such as a lack of memory: then the plain sun shows, and the alarm goes on.
 */
@Composable
internal fun rememberStillLandscape(light: ScreenLight, progress: () -> Float, size: IntSize): State<StillLandscapePictures?> {
    val currentProgress by rememberUpdatedState(progress)
    val landscape = remember(light) { StillLandscape.of(light) }
    return produceState(null, landscape, size) {
        if (landscape == null) {
            value = null
            return@produceState
        }
        if (size.width == 0 || size.height == 0) return@produceState
        try {
            // While one is computed, only the newest moment waits: a fast preview leaves some out.
            val target = landscape.sizeFor(size.width, size.height)
            snapshotFlow { StillLandscape.stepAt(currentProgress()) }.conflate().collect { step ->
                val previous = value
                value = withContext(Dispatchers.Default) {
                    fun picture(step: Int): Bitmap = previous?.pictureOf(landscape, target, step)
                        ?: landscape.picture(step, target) { ensureActive() }.let {
                            Bitmap.createBitmap(it, target.columns, target.rows, Bitmap.Config.ARGB_8888)
                        }
                    StillLandscapePictures(landscape, target, step, picture(step), picture(step + 1))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w("StillLandscape", "The landscape cannot be drawn", e)
            value = null
        } catch (_: OutOfMemoryError) {
            value = null
        }
    }
}
