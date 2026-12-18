package de.sununtouch.smartsunrise.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import de.sununtouch.smartsunrise.domain.SliderMarks
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A slider with its name and value above it. A screen reader announces the same name and value on
 * the slider itself, as it would otherwise only read a bare percentage of the range.
 *
 * @param marks Values shown as dots on the track, which the slider catches with a short vibration.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LabeledSlider(
    label: String,
    value: Int,
    range: IntRange,
    valueText: String,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onValueChangeFinished: (() -> Unit)? = null,
    marks: SliderMarks = SliderMarks(),
) {
    val haptics = LocalHapticFeedback.current
    val onActive = MaterialTheme.colorScheme.onPrimary
    val onInactive = MaterialTheme.colorScheme.primary
    val density = LocalDensity.current
    var trackSize by remember { mutableStateOf(IntSize.Zero) }
    // The track draws a dot of its own at its end, which counts as taken.
    val shown = remember(marks, range, trackSize) {
        val width = trackSize.width.toFloat()
        marks.spacedOut(range, width, with(density) { MARK_SPACING.toPx() }, taken = listOf(width - trackSize.height / 2f))
    }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clearAndSetSemantics { },
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(valueText, style = MaterialTheme.typography.bodyMedium)
        }
        // Material3 1.5 removed the value-based Slider with a custom track; the state-based one takes over.
        val trackRange = range.first.toFloat()..range.last.toFloat()
        val sliderState = remember(trackRange) { SliderState(value = value.toFloat(), trackRange = trackRange) }
        sliderState.value = value.toFloat()
        Slider(
            state = sliderState,
            onValueChange = {
                val caught = shown.snap(it.roundToInt(), range)
                if (caught != value && shown.isMark(caught)) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                onValueChange(caught)
            },
            onValueChangeFinished = onValueChangeFinished,
            track = { state ->
                SliderDefaults.Track(
                    sliderState = state,
                    modifier = Modifier
                        .onSizeChanged { trackSize = it }
                        .drawWithContent {
                            drawContent()
                            drawMarks(shown, range, state.value, onActive, onInactive)
                        },
                )
            },
            modifier = Modifier.semantics {
                contentDescription = label
                stateDescription = valueText
            },
        )
    }
}

/** Half the gap that the track leaves around the thumb, where marks would float on the background. */
private val THUMB_GAP = 8.dp
private val MAIN_MARK_RADIUS = 2.dp
private val MINOR_MARK_RADIUS = 1.2.dp
private val MARK_SPACING = 10.dp
private const val RECOMMENDED_ALPHA = 0.3f

/**
 * Draws [marks] on the track, which runs from the first to the last value of [range] over its whole width. They take the
 * color that stands out on the part of the track they lie on, which changes at the thumb.
 */
private fun DrawScope.drawMarks(marks: SliderMarks, range: IntRange, value: Float, onActive: Color, onInactive: Color) {
    val span = (range.last - range.first).toFloat()
    if (span <= 0f) return
    fun x(of: Float) = (of - range.first) / span * size.width
    val thumb = x(value)
    val gap = THUMB_GAP.toPx()

    marks.recommended?.let { recommended ->
        val start = x(recommended.first.coerceIn(range).toFloat())
        val end = x(recommended.last.coerceIn(range).toFloat())
        val activeEnd = min(end, thumb - gap)
        if (activeEnd > start) drawRect(onActive.copy(alpha = RECOMMENDED_ALPHA), Offset(start, 0f), Size(activeEnd - start, size.height))
        val inactiveStart = max(start, thumb + gap)
        if (end > inactiveStart) {
            drawRect(onInactive.copy(alpha = RECOMMENDED_ALPHA), Offset(inactiveStart, 0f), Size(end - inactiveStart, size.height))
        }
    }
    // The marks are spaced out already, see SliderMarks.spacedOut.
    fun dots(values: List<Int>, radius: Float) = values.filter { it in range }.forEach {
        val at = x(it.toFloat())
        if (at < thumb - gap || at > thumb + gap) {
            drawCircle(if (at < thumb) onActive else onInactive, radius, Offset(at, size.height / 2))
        }
    }
    dots(marks.main, MAIN_MARK_RADIUS.toPx())
    dots(marks.minor, MINOR_MARK_RADIUS.toPx())
}

/**
 * A switch with its name. The whole row reacts to a tap, which makes it easier to hit, and a screen
 * reader treats both as one control, so that it announces what the switch is for.
 */
@Composable
fun LabeledSwitch(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}
