package de.sununtouch.smartsunrise.ui.clock

import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.domain.EffectColorMode
import de.sununtouch.smartsunrise.domain.StopwatchEffect
import de.sununtouch.smartsunrise.ui.common.rememberAnimationsEnabled
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * One run of effects that play together. A new [id] plays them again, even if they are the same as before.
 *
 * @param color The color of the run, or null for the colors of the theme.
 */
@Immutable
data class EffectRun(val effects: Set<StopwatchEffect>, val id: Long, val color: Color? = null)

/** The color of one run, see [EffectColorMode]. A rainbow color is strong and bright, so that it stands out. */
fun effectColorOf(mode: EffectColorMode, custom: Int, random: Random = Random.Default): Color? = when (mode) {
    EffectColorMode.THEME -> null
    EffectColorMode.CUSTOM -> Color(custom)
    EffectColorMode.RAINBOW -> Color.hsv(random.nextFloat() * FULL_CIRCLE_DEGREES, RAINBOW_SATURATION, 1f)
}

@StringRes
fun StopwatchEffect.labelRes(): Int = when (this) {
    StopwatchEffect.PULSE -> R.string.stopwatch_effect_pulse
    StopwatchEffect.FADE -> R.string.stopwatch_effect_fade
    StopwatchEffect.ECHO -> R.string.stopwatch_effect_echo
    StopwatchEffect.COLOR -> R.string.stopwatch_effect_color
    StopwatchEffect.SHAKE -> R.string.stopwatch_effect_shake
    StopwatchEffect.RING -> R.string.stopwatch_effect_ring
    StopwatchEffect.RAYS -> R.string.stopwatch_effect_rays
    StopwatchEffect.WAVE -> R.string.stopwatch_effect_wave
    StopwatchEffect.RANDOM -> R.string.stopwatch_effect_random
}

private fun StopwatchEffect.durationMillis(): Int = when (this) {
    StopwatchEffect.PULSE, StopwatchEffect.SHAKE -> 600
    StopwatchEffect.FADE -> 700
    else -> 900
}

private const val FULL_CIRCLE_DEGREES = 360f
private const val RAINBOW_SATURATION = 0.85f
/** How much lighter every other ray is with a color of its own, as the theme has a second color for them. */
private const val SECOND_RAY_LIGHTER = 0.4f
private const val ECHO_COPIES = 3
private const val ECHO_DELAY = 0.15f
private const val ECHO_GROWTH = 0.6f
private const val ECHO_ALPHA = 0.5f
private const val PULSE_GROWTH = 0.18f
private const val FADE_DEPTH = 0.9f
private const val SHAKE_TURNS = 3
private const val SHAKE_ROTATION = 3f
private const val WAVE_SPREAD = 0.5f
private const val WAVE_HEIGHT = 0.3f
private const val RAY_COUNT = 12
private val SHAKE_DISTANCE = 16.dp
private val RING_WIDTH = 3.dp
private val RAY_LENGTH = 14.dp
private val RAY_WIDTH = 4.dp
private val RAY_TRAVEL = 48.dp

/** How far an effect of [run] is, from 0 to 1, or null if it does not play at the moment. */
private class EffectClock(private val run: EffectRun?, private val millis: Float) {
    fun progressOf(effect: StopwatchEffect): Float? {
        if (run == null || effect !in run.effects) return null
        return (millis / effect.durationMillis()).takeIf { it < 1f }
    }

    /** Rises from 0 to 1 and falls back, the shape most effects follow, or 0 if [effect] does not play. */
    fun bumpOf(effect: StopwatchEffect): Float = progressOf(effect)?.let { sin(PI * it).toFloat() } ?: 0f
}

/**
 * The time of the stopwatch, which plays the effects of [run] once whenever it changes, all at the same time, each in
 * its own duration. Each character is a text of its own, so that the digits can hop one after another. The digits have
 * even widths, so this looks the same as one text, and a screen reader still reads the time as a whole.
 *
 * With "Remove animations" switched on in the system (S7), nothing moves: the time only takes the color of the run
 * for as long as the effects would have played, a still picture that still tells that an interval has passed.
 */
@Composable
fun EffectTime(
    text: String,
    run: EffectRun?,
    style: TextStyle,
    modifier: Modifier = Modifier,
    animated: Boolean = rememberAnimationsEnabled(),
) {
    val elapsed = remember { Animatable(Float.MAX_VALUE) }
    var isStillShown by remember { mutableStateOf(false) }
    LaunchedEffect(run, animated) {
        val longest = run?.effects?.maxOfOrNull { it.durationMillis() } ?: return@LaunchedEffect
        if (!animated) {
            isStillShown = true
            delay(longest.toLong())
            isStillShown = false
            return@LaunchedEffect
        }
        elapsed.snapTo(0f)
        elapsed.animateTo(longest.toFloat(), tween(longest, easing = LinearEasing))
        elapsed.snapTo(Float.MAX_VALUE)
    }
    val clock = EffectClock(run.takeIf { animated }, elapsed.value)
    val primary = run?.color ?: MaterialTheme.colorScheme.primary
    val tertiary = run?.color ?: MaterialTheme.colorScheme.tertiary
    val color = if (isStillShown) tertiary else style.color.takeOrElse { LocalContentColor.current }
    val secondRay = run?.color?.let { lerp(it, Color.White, SECOND_RAY_LIGHTER) } ?: MaterialTheme.colorScheme.tertiary

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clearAndSetSemantics { contentDescription = text }
            .drawBehind {
                clock.progressOf(StopwatchEffect.RING)?.let { p ->
                    drawCircle(
                        color = primary.copy(alpha = 1 - p),
                        radius = size.height / 2 + (size.width * 0.75f - size.height / 2) * p,
                        style = Stroke(RING_WIDTH.toPx()),
                    )
                }
                clock.progressOf(StopwatchEffect.RAYS)?.let { p ->
                    repeat(RAY_COUNT) { index ->
                        // The rays leave the time along an ellipse around it, which suits the wide text.
                        val angle = 2 * PI * index / RAY_COUNT
                        val travel = RAY_TRAVEL.toPx() * p
                        fun point(extra: Float) = Offset(
                            center.x + cos(angle).toFloat() * (size.width / 2 + extra),
                            center.y + sin(angle).toFloat() * (size.height / 2 + extra),
                        )
                        drawLine(
                            color = (if (index % 2 == 0) primary else secondRay).copy(alpha = 1 - p),
                            start = point(travel),
                            end = point(travel + RAY_LENGTH.toPx() * (1 - p)),
                            strokeWidth = RAY_WIDTH.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }
            },
    ) {
        clock.progressOf(StopwatchEffect.ECHO)?.let { p ->
            repeat(ECHO_COPIES) { copy ->
                val local = ((p - copy * ECHO_DELAY) / (1 - (ECHO_COPIES - 1) * ECHO_DELAY)).coerceIn(0f, 1f)
                if (local > 0f && local < 1f) {
                    Text(
                        text = text,
                        style = style,
                        color = primary.copy(alpha = (1 - local) * ECHO_ALPHA),
                        modifier = Modifier.graphicsLayer {
                            scaleX = 1 + local * ECHO_GROWTH
                            scaleY = 1 + local * ECHO_GROWTH
                        },
                    )
                }
            }
        }
        Row(
            modifier = Modifier.graphicsLayer {
                val pulse = clock.bumpOf(StopwatchEffect.PULSE)
                scaleX = 1 + pulse * PULSE_GROWTH
                scaleY = 1 + pulse * PULSE_GROWTH
                alpha = 1 - clock.bumpOf(StopwatchEffect.FADE) * FADE_DEPTH
                clock.progressOf(StopwatchEffect.SHAKE)?.let { p ->
                    val swing = sin(p * 2 * PI * SHAKE_TURNS).toFloat() * (1 - p)
                    translationX = swing * SHAKE_DISTANCE.toPx()
                    rotationZ = swing * SHAKE_ROTATION
                }
            },
        ) {
            text.forEachIndexed { index, character ->
                Text(
                    text = character.toString(),
                    style = style,
                    color = lerp(color, tertiary, clock.bumpOf(StopwatchEffect.COLOR)),
                    modifier = Modifier.graphicsLayer {
                        clock.progressOf(StopwatchEffect.WAVE)?.let { p ->
                            // Each character hops a little later than the one before it.
                            val start = index.toFloat() / text.length * WAVE_SPREAD
                            val local = ((p - start) / (1 - WAVE_SPREAD)).coerceIn(0f, 1f)
                            translationY = -sin(PI * local).toFloat() * size.height * WAVE_HEIGHT
                        }
                    },
                )
            }
        }
    }
}
