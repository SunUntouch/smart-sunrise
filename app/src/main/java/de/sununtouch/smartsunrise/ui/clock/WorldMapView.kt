package de.sununtouch.smartsunrise.ui.clock

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.alarm.AutoLightWatcher
import de.sununtouch.smartsunrise.domain.SunPosition
import de.sununtouch.smartsunrise.domain.WorldMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant

/**
 * One mark on the map: a saved clock, or the place of the phone itself. [place] is that of a city of the list, and
 * otherwise the place of the zone is used. [key] stays the same while the time in the [label] changes, such as the
 * saved clock.
 */
internal class MapMark(
    val zoneId: String,
    val label: String,
    val isHere: Boolean = false,
    val place: SunPosition.Point? = null,
    val key: String = if (isHere) HERE_KEY else zoneId,
)

private const val HERE_KEY = "here"

/** The colors of the map, from the theme. */
private class MapColors(val ocean: Color, val land: Color, val coast: Color, val mark: Color, val here: Color, val label: Color)

/**
 * The world with the current day and night, and a mark for each clock at the place of its time zone. It draws again
 * once a minute, with [now], and costs nothing in between. Land and places are read off the main thread, once.
 * A tap on a dot brings the name of its city to the front, where names would cover each other (UH3).
 */
@Composable
internal fun WorldMapView(marks: List<MapMark>, now: Instant, description: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val land by produceState<List<Path>>(emptyList()) {
        value = withContext(Dispatchers.Default) {
            val text = resources.openRawResource(R.raw.world_land).bufferedReader().use { it.readText() }
            WorldMap.parseLand(text).map(::ringPath)
        }
    }
    val places by produceState<Map<String, SunPosition.Point>>(emptyMap()) {
        value = withContext(Dispatchers.Default) { AutoLightWatcher.zonePlaces(context) }
    }
    val sun = remember(now) { SunPosition.subsolarPoint(now) }
    val isDark = MaterialTheme.colorScheme.surface.luminance() < DARK_LUMINANCE
    // Stronger on a dark theme, where the map itself is dark already.
    val nightAlpha = if (isDark) DARK_NIGHT_ALPHA else NIGHT_ALPHA
    val night by produceState<ImageBitmap?>(null, sun, nightAlpha) {
        value = withContext(Dispatchers.Default) { nightPicture(sun, nightAlpha) }
    }
    val colors = MapColors(
        ocean = MaterialTheme.colorScheme.primaryContainer,
        // On a dark theme the surface is almost black, which would hide the night on the land.
        land = MaterialTheme.colorScheme.run {
            if (isDark) onSurfaceVariant.copy(alpha = DARK_LAND_ALPHA).compositeOver(surface) else surface
        },
        coast = MaterialTheme.colorScheme.outline,
        mark = MaterialTheme.colorScheme.primary,
        here = MaterialTheme.colorScheme.tertiary,
        label = MaterialTheme.colorScheme.surface,
    )
    val textMeasurer = rememberTextMeasurer()
    // At least 12 sp, as in the draft (W4).
    val labelStyle = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
    var selected by remember { mutableStateOf<String?>(null) }
    val currentMarks by rememberUpdatedState(marks)
    val currentPlaces by rememberUpdatedState(places)

    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(WorldMap.ASPECT)
            .clip(RoundedCornerShape(16.dp))
            .semantics { contentDescription = description }
            .pointerInput(Unit) {
                detectTapGestures { point ->
                    val dots = currentMarks.map { mark -> mark.key to dotOf(mark, currentPlaces, size.width.toFloat(), size.height.toFloat()) }
                    selected = nearestMark(dots, point, TAP_RADIUS.toPx()) ?: selected
                }
            }
            .drawWithCache {
                // The paths are in fractions of the map, and are scaled only when the land or the size changes.
                val matrix = Matrix().apply { scale(size.width, size.height) }
                val coasts = land.map { path -> Path().apply { addPath(path) }.also { it.transform(matrix) } }
                val coastStroke = Stroke(width = 0.5.dp.toPx())
                onDrawBehind {
                    drawRect(colors.ocean)
                    coasts.forEach { path ->
                        drawPath(path, colors.land)
                        drawPath(path, colors.coast.copy(alpha = COAST_ALPHA), style = coastStroke)
                    }
                    night?.let(::drawNight)
                    drawSun(Offset(WorldMap.x(sun.longitude) * size.width, WorldMap.y(sun.latitude) * size.height))
                    // The chosen one first, so that its name gets the first free spot and is drawn on top.
                    val ordered = marks.sortedByDescending { it.key == selected }
                    drawMarks(ordered, places, colors, textMeasurer, labelStyle)
                }
            },
    )
}

private fun DrawScope.drawNight(night: ImageBitmap) {
    drawImage(
        image = night,
        srcSize = IntSize(night.width, night.height),
        dstOffset = IntOffset.Zero,
        dstSize = IntSize(size.width.toInt(), size.height.toInt()),
        // Smooth, as the picture is small and the dusk would show steps otherwise.
        filterQuality = FilterQuality.Low,
    )
}

private fun DrawScope.drawSun(center: Offset) {
    drawCircle(MAP_SUN_COLOR.copy(alpha = SUN_GLOW_ALPHA), radius = 9.dp.toPx(), center = center)
    drawCircle(MAP_SUN_COLOR, radius = 5.dp.toPx(), center = center)
}

/** Where the dot of [mark] stands on a map of [width] by [height], or null for a place that is not known yet. */
private fun dotOf(mark: MapMark, places: Map<String, SunPosition.Point>, width: Float, height: Float): Offset? {
    val place = mark.place ?: places[mark.zoneId] ?: return null
    return Offset(WorldMap.x(place.longitude) * width, WorldMap.y(place.latitude) * height)
}

/** The key of the dot nearest to [point] within [radius], or null if no dot is that close. */
internal fun <K> nearestMark(dots: List<Pair<K, Offset?>>, point: Offset, radius: Float): K? = dots
    .mapNotNull { (key, dot) -> dot?.let { key to (it - point).getDistance() } }
    .filter { (_, distance) -> distance <= radius }
    .minByOrNull { (_, distance) -> distance }
    ?.first

/**
 * A dot for each mark, and its name beside it where it covers no other name, see [WorldMap.placeLabels]. The dots
 * come first, so that no name hides one of them. The first marks get the best spots for their names.
 */
private fun DrawScope.drawMarks(
    marks: List<MapMark>,
    places: Map<String, SunPosition.Point>,
    colors: MapColors,
    textMeasurer: TextMeasurer,
    style: TextStyle,
) {
    val shown = marks.mapNotNull { mark ->
        val place = mark.place ?: places[mark.zoneId] ?: return@mapNotNull null
        val center = Offset(WorldMap.x(place.longitude) * size.width, WorldMap.y(place.latitude) * size.height)
        (mark to center).takeIf { center.y in 0f..size.height }
    }
    val layouts = shown.map { (mark, _) -> textMeasurer.measure(mark.label, style) }
    val padding = 2.dp.toPx()
    val boxes = WorldMap.placeLabels(
        dots = shown.map { (_, center) -> WorldMap.Offset(center.x, center.y) },
        sizes = layouts.map { WorldMap.Offset(it.size.width + 2 * padding, it.size.height.toFloat()) },
        width = size.width,
        height = size.height,
        gap = 6.dp.toPx(),
    )
    shown.forEach { (mark, center) ->
        drawCircle(Color.White, radius = 5.dp.toPx(), center = center)
        drawCircle(if (mark.isHere) colors.here else colors.mark, radius = 3.5.dp.toPx(), center = center)
    }
    // The first placed names last, so that they are on top where names still cover each other.
    layouts.indices.reversed().forEach { index ->
        val layout = layouts[index]
        val box = boxes[index]
        drawRoundRect(
            color = colors.label.copy(alpha = LABEL_BACKGROUND_ALPHA),
            topLeft = Offset(box.left, box.top),
            size = Size(box.width, box.height),
            cornerRadius = CornerRadius(4.dp.toPx()),
        )
        drawText(layout, topLeft = Offset(box.left + padding, box.top))
    }
}

/** A ring of the coast in fractions of the map, from 0 to 1 in both directions. */
private fun ringPath(ring: FloatArray): Path = Path().apply {
    fillType = PathFillType.EvenOdd
    for (index in ring.indices step 2) {
        val x = WorldMap.x(ring[index].toDouble())
        val y = WorldMap.y(ring[index + 1].toDouble())
        if (index == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/** A small picture of the night, one pixel per two degrees, which the map stretches smoothly over itself. */
private fun nightPicture(sun: SunPosition.Point, strength: Float): ImageBitmap {
    val columns = NIGHT_COLUMNS
    val rows = (columns / WorldMap.ASPECT).toInt()
    val darkness = WorldMap.darknessGrid(columns, rows, sun)
    val pixels = IntArray(darkness.size) { index ->
        val alpha = (darkness[index] * strength * MAX_ALPHA).toInt()
        (alpha shl ALPHA_SHIFT) or NIGHT_RGB
    }
    return Bitmap.createBitmap(pixels, columns, rows, Bitmap.Config.ARGB_8888).asImageBitmap()
}

private const val NIGHT_COLUMNS = 180
private const val DARK_LUMINANCE = 0.5f
private const val NIGHT_ALPHA = 0.55f
private const val DARK_NIGHT_ALPHA = 0.75f
private const val DARK_LAND_ALPHA = 0.4f
private const val MAX_ALPHA = 255
private const val ALPHA_SHIFT = 24
private const val NIGHT_RGB = 0x05070F
private const val COAST_ALPHA = 0.5f
private const val LABEL_BACKGROUND_ALPHA = 0.75f
private const val SUN_GLOW_ALPHA = 0.3f
/** The sun on the map and in its legend. */
internal val MAP_SUN_COLOR = Color(0xFFFFB300)

/** How far from a dot a tap still chooses it, about the size of a fingertip. */
private val TAP_RADIUS = 24.dp
