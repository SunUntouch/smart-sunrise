package de.sununtouch.smartsunrise.ui.tutorial

import androidx.annotation.StringRes
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.domain.TutorialFlow
import de.sununtouch.smartsunrise.domain.TutorialStep
import de.sununtouch.smartsunrise.ui.alarm.ProbeAlarmActivity
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** How long a step waits for its target, such as the card of an alarm, before it gives up and moves on. */
private const val MISSING_TARGET_MILLIS = 700L
private const val SCRIM_ALPHA = 0.62f
private const val RING_PULSE_MILLIS = 900
private val HOLE_PADDING = 6.dp
private val HOLE_CORNER = 16.dp
private val RING_WIDTH = 3.dp
private val BUBBLE_GAP = 12.dp
private val BUBBLE_MARGIN = 16.dp
private val BUBBLE_MAX_WIDTH = 420.dp

/**
 * The guided tour over the real interface: everything is dimmed apart from a hole over the element the step is about.
 * The hole lets taps through, so the user learns by using the real thing, while the dimmed rest ignores them.
 *
 * @param onNext Moves on, also when the target of a step does not show up.
 * @param onEnd Ends the tour for good.
 */
@Composable
fun TutorialOverlay(controller: TutorialController, onNext: () -> Unit, onEnd: () -> Unit) {
    if (!controller.showsTourStep) return
    val step = controller.step
    val target = step.target
    val targetBounds = target?.let { controller.targets[it] }

    // The steps about an alarm card have nothing to show when no alarm was made, so they pass by themselves.
    if (target != null && targetBounds == null) {
        LaunchedEffect(step) {
            delay(MISSING_TARGET_MILLIS)
            if (controller.targets[target] == null) onNext()
        }
        return
    }

    var origin by remember { mutableStateOf(Offset.Zero) }
    val padding = with(LocalDensity.current) { HOLE_PADDING.toPx() }
    val hole = targetBounds?.translate(-origin)?.inflate(padding)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { origin = it.positionInWindow() },
    ) {
        Scrim(hole)
        TouchBlockers(hole)
        BubbleLayout(hole) {
            Bubble(step = step, onNext = onNext, onEnd = onEnd)
        }
    }
}

/** Dims the screen and cuts the hole out of it, with a slowly pulsing ring that draws the eye to it. */
@Composable
private fun Scrim(hole: Rect?) {
    val ringColor = MaterialTheme.colorScheme.primary
    val pulse by rememberInfiniteTransition(label = "tutorialRing").animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(RING_PULSE_MILLIS), RepeatMode.Reverse),
        label = "tutorialRingAlpha",
    )
    Canvas(
        modifier = Modifier
            .fillMaxSize()
            // Clearing the hole needs a layer of its own, or it would punch through the whole app as well.
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
    ) {
        drawRect(Color.Black.copy(alpha = SCRIM_ALPHA))
        if (hole != null) {
            // A target at the edge, such as a button in the top bar, would push the ring off the screen.
            val inset = RING_WIDTH.toPx()
            val shown = hole.intersect(Rect(inset, inset, size.width - inset, size.height - inset))
            val corner = CornerRadius(HOLE_CORNER.toPx())
            drawRoundRect(Color.Transparent, shown.topLeft, shown.size, corner, blendMode = BlendMode.Clear)
            drawRoundRect(ringColor.copy(alpha = pulse), shown.topLeft, shown.size, corner, style = Stroke(RING_WIDTH.toPx()))
        }
    }
}

/**
 * Catches every touch outside the hole. Compose hands a touch to one node only, so the hole must be left free instead
 * of letting touches pass: four blocks around it, or one over everything for a step without a target.
 */
@Composable
private fun TouchBlockers(hole: Rect?) {
    val blocking = Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) awaitPointerEvent().changes.forEach { it.consume() }
        }
    }
    Layout(
        content = { repeat(BLOCK_COUNT) { Box(blocking) } },
        modifier = Modifier.fillMaxSize(),
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val blocks = blocksAround(hole, width, height)
        layout(width, height) {
            measurables.zip(blocks).forEach { (measurable, block) ->
                measurable.measure(Constraints.fixed(block.width.coerceAtLeast(0), block.height.coerceAtLeast(0)))
                    .place(block.left, block.top)
            }
        }
    }
}

private const val BLOCK_COUNT = 4

/** Above, below, left and right of the hole; without one, the first block covers everything. */
private fun blocksAround(hole: Rect?, width: Int, height: Int): List<IntRect> {
    if (hole == null) return listOf(IntRect(0, 0, width, height)) + List(BLOCK_COUNT - 1) { IntRect.Zero }
    val left = hole.left.roundToInt().coerceIn(0, width)
    val top = hole.top.roundToInt().coerceIn(0, height)
    val right = hole.right.roundToInt().coerceIn(left, width)
    val bottom = hole.bottom.roundToInt().coerceIn(top, height)
    return listOf(
        IntRect(0, 0, width, top),
        IntRect(0, bottom, width, height),
        IntRect(0, top, left, bottom),
        IntRect(right, top, width, bottom),
    )
}

/**
 * Puts the bubble below the hole if it fits there, else above it, and in the middle for a step without a target. It
 * keeps clear of the system bars and of a display cutout.
 */
@Composable
private fun BubbleLayout(hole: Rect?, content: @Composable () -> Unit) {
    val insets = WindowInsets.safeDrawing
    Layout(content = content, modifier = Modifier.fillMaxSize()) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val margin = BUBBLE_MARGIN.roundToPx()
        val gap = BUBBLE_GAP.roundToPx()
        val top = insets.getTop(this) + margin
        val bottom = height - insets.getBottom(this) - margin
        val bubbleWidth = minOf(width - 2 * margin, BUBBLE_MAX_WIDTH.roundToPx()).coerceAtLeast(0)
        val bubble = measurables.first().measure(
            Constraints(maxWidth = bubbleWidth, maxHeight = (bottom - top).coerceAtLeast(0)),
        )
        val y = when {
            hole == null -> (top + bottom - bubble.height) / 2
            hole.bottom + gap + bubble.height <= bottom -> hole.bottom.roundToInt() + gap
            hole.top - gap - bubble.height >= top -> hole.top.roundToInt() - gap - bubble.height
            // Neither fits: the bigger side, even if the bubble then covers a part of the hole.
            bottom - hole.bottom > hole.top - top -> bottom - bubble.height
            else -> top
        }
        layout(width, height) { bubble.place((width - bubble.width) / 2, y.coerceIn(top, maxOf(top, bottom - bubble.height))) }
    }
}

@Composable
private fun Bubble(step: TutorialStep, onNext: () -> Unit, onEnd: () -> Unit) {
    val title = stringResource(step.titleRes)
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
        modifier = Modifier.semantics { paneTitle = title },
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(R.string.tutorial_step_counter, TutorialFlow.position(step), TutorialFlow.count),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            // Read out on each new step, as the focus of a screen reader stays where it was.
            Column(
                modifier = Modifier
                    .padding(end = 8.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(stringResource(step.textRes), style = MaterialTheme.typography.bodyMedium)
            }
            // A silent rehearsal of the alarm screen, so the first real alarm holds no surprise (#36).
            if (step == TutorialStep.RINGING) {
                val context = LocalContext.current
                OutlinedButton(onClick = { ProbeAlarmActivity.start(context) }) {
                    Text(stringResource(R.string.tutorial_probe_alarm))
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                // The last step has nothing left to tap and closes the tour with its own button.
                val isLast = !TutorialFlow.canGoNext(step) && step.opensScreen == null
                // With large text "End tour" wraps onto two lines, instead of splitting the word on the main button.
                if (isLast) {
                    Spacer(Modifier)
                } else {
                    TextButton(onClick = onEnd, modifier = Modifier.weight(1f, fill = false)) {
                        Text(stringResource(R.string.tutorial_end))
                    }
                }
                when {
                    TutorialFlow.canGoNext(step) -> Button(onClick = onNext) { Text(stringResource(R.string.tutorial_next)) }
                    isLast -> Button(onClick = onEnd) { Text(stringResource(R.string.tutorial_done)) }
                    else -> Text(
                        text = stringResource(R.string.tutorial_tap_hint),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(end = 8.dp),
                    )
                }
            }
        }
    }
}

private val TutorialStep.titleRes: Int
    @StringRes get() = when (this) {
        TutorialStep.ADD_ALARM -> R.string.tutorial_add_alarm_title
        TutorialStep.ALARM_TIME -> R.string.tutorial_alarm_time_title
        TutorialStep.REPEAT_DAYS -> R.string.tutorial_repeat_days_title
        TutorialStep.LIGHT -> R.string.tutorial_light_title
        TutorialStep.SAVE -> R.string.tutorial_save_title
        TutorialStep.ALARM_SWITCH -> R.string.tutorial_alarm_switch_title
        TutorialStep.ALARM_CARD -> R.string.tutorial_alarm_card_title
        TutorialStep.RINGING -> R.string.tutorial_ringing_title
        TutorialStep.SETTINGS -> R.string.tutorial_settings_title
        TutorialStep.RESTART -> R.string.tutorial_restart_title
    }

private val TutorialStep.textRes: Int
    @StringRes get() = when (this) {
        TutorialStep.ADD_ALARM -> R.string.tutorial_add_alarm_text
        TutorialStep.ALARM_TIME -> R.string.tutorial_alarm_time_text
        TutorialStep.REPEAT_DAYS -> R.string.tutorial_repeat_days_text
        TutorialStep.LIGHT -> R.string.tutorial_light_text
        TutorialStep.SAVE -> R.string.tutorial_save_text
        TutorialStep.ALARM_SWITCH -> R.string.tutorial_alarm_switch_text
        TutorialStep.ALARM_CARD -> R.string.tutorial_alarm_card_text
        TutorialStep.RINGING -> R.string.tutorial_ringing_text
        TutorialStep.SETTINGS -> R.string.tutorial_settings_text
        TutorialStep.RESTART -> R.string.tutorial_restart_text
    }
