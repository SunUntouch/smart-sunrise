package de.sununtouch.smartsunrise.ui.editor

import android.view.WindowManager
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.domain.HsvColor
import de.sununtouch.smartsunrise.domain.SliderMarks
import de.sununtouch.smartsunrise.ui.common.LabeledSlider
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private data class PresetColor(val argb: Int, @param:StringRes val name: Int)

/** Warm sunrise tones plus a few common colors. */
private val PRESET_COLORS = listOf(
    PresetColor(0xFF8B0000.toInt(), R.string.color_dark_red),
    PresetColor(0xFFFF0000.toInt(), R.string.color_red),
    PresetColor(0xFFFF4500.toInt(), R.string.color_orange_red),
    PresetColor(0xFFFF8C00.toInt(), R.string.color_orange),
    PresetColor(0xFFFFB74D.toInt(), R.string.color_light_orange),
    PresetColor(0xFFFFD54F.toInt(), R.string.color_yellow),
    PresetColor(0xFFFFF3E0.toInt(), R.string.color_warm_white),
    PresetColor(0xFFFFFFFF.toInt(), R.string.color_white),
    PresetColor(0xFF7B1FA2.toInt(), R.string.color_purple),
    PresetColor(0xFFE91E63.toInt(), R.string.color_pink),
    PresetColor(0xFF0000FF.toInt(), R.string.color_blue),
    PresetColor(0xFF4FC3F7.toInt(), R.string.color_light_blue),
)

private const val OPAQUE = 0xFF000000.toInt()
// Four, as six columns left each swatch less than the 48 dp of a touch target in a dialog on a phone.
private const val PRESET_COLUMNS = 4
private const val DIALOG_ALPHA = 0.6f
private val WHEEL_SIZE = 220.dp
private val THUMB_RADIUS = 12.dp

/** The hues in the order of [HsvColor.hue]. */
private val WHEEL_HUES = listOf(
    Color.Red,
    Color.Yellow,
    Color.Green,
    Color.Cyan,
    Color.Blue,
    Color.Magenta,
    Color.Red,
)

/** Names a color for a screen reader, as a color cannot be perceived from its swatch alone. */
@Composable
internal fun colorDescription(color: Int): String {
    val preset = PRESET_COLORS.firstOrNull { it.argb == (color or OPAQUE) }
    return if (preset != null) {
        stringResource(preset.name)
    } else {
        "#%06X".format(color and 0xFFFFFF)
    }
}

/**
 * See-through and without darkening what lies behind, as every change goes to [onColorChange] at once to
 * show on what it colors. Canceling therefore has to restore the state from before, which by default is
 * the [initial] color.
 *
 * Nothing goes out before the first change, so that opening the wheel and confirming it untouched keeps
 * the state from before, for example the automatic colors instead of the [initial] one.
 *
 * @param onConfirm Gets the chosen color on "OK", but only after a change, for callers that save it only then.
 */
@Composable
internal fun ColorPickerDialog(
    initial: Int,
    onColorChange: (Int) -> Unit,
    onClose: () -> Unit,
    onCancel: () -> Unit = { onColorChange(initial) },
    onConfirm: (Int) -> Unit = {},
    isSeeThrough: Boolean = true,
) {
    var hsv by remember { mutableStateOf(HsvColor.fromArgb(initial or OPAQUE)) }
    var isChanged by remember { mutableStateOf(false) }
    val change = { next: HsvColor ->
        hsv = next
        isChanged = true
    }
    val color = hsv.toArgb()
    val cancel = {
        // Before the first change nothing went out, so there is nothing to restore, and restoring the initial
        // color would set it where the state before was another one, such as the automatic colors.
        if (isChanged) onCancel()
        onClose()
    }

    AlertDialog(
        onDismissRequest = cancel,
        containerColor = if (isSeeThrough) seeThroughSurface(DIALOG_ALPHA) else AlertDialogDefaults.containerColor,
        title = { Text(stringResource(R.string.alarm_color)) },
        text = {
            val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
            // Without dimming, by taking the flag away rather than setting its amount to 0: the system takes the look
            // of the system bars from a dimming window above the app, whatever its amount, which made their icons
            // white on a light theme.
            SideEffect { dialogWindow?.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND) }
            LaunchedEffect(color, isChanged) { if (isChanged) onColorChange(color) }

            // Scrolls for a phone on its side, where the wheel alone nearly fills the height.
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                val currentColor = colorDescription(color)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp)
                        .background(Color(color), RoundedCornerShape(8.dp))
                        .semantics { stateDescription = currentColor },
                )
                ColorWheel(hsv, onChange = change)
                val brightness = (hsv.value * 100f).roundToInt()
                LabeledSlider(
                    label = stringResource(R.string.alarm_brightness),
                    value = brightness,
                    range = 0..100,
                    marks = SliderMarks(minor = SliderMarks.PERCENT_QUARTERS),
                    valueText = stringResource(R.string.value_percent, brightness),
                    onValueChange = { change(hsv.copy(value = it / 100f)) },
                )
                // The presets are quick to reach and also the way to choose a color without seeing the wheel.
                PRESET_COLORS.chunked(PRESET_COLUMNS).forEach { row ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        row.forEach { preset ->
                            val name = stringResource(preset.name)
                            // The columns share the width, and the tap area is larger than the swatch.
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clickable(role = Role.Button, onClick = { change(HsvColor.fromArgb(preset.argb)) })
                                    .semantics {
                                        contentDescription = name
                                        selected = color == preset.argb
                                    },
                            ) {
                                ColorSwatch(preset.argb)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (isChanged) onConfirm(color)
                    onClose()
                },
            ) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = { TextButton(onClick = cancel) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** Hue around the circle and saturation towards the edge, darkened to show the chosen brightness. */
@Composable
private fun ColorWheel(hsv: HsvColor, onChange: (HsvColor) -> Unit) {
    val current by rememberUpdatedState(hsv)
    val currentOnChange by rememberUpdatedState(onChange)

    Canvas(
        modifier = Modifier
            .padding(THUMB_RADIUS)
            .size(WHEEL_SIZE)
            .pointerInput(Unit) {
                val pick = { position: Offset ->
                    currentOnChange(
                        current.atWheelPoint(
                            x = position.x - size.width / 2f,
                            y = position.y - size.height / 2f,
                            radius = size.width / 2f,
                        ),
                    )
                }
                // Takes every touch at once, so that the dialog does not scroll instead.
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    pick(down.position)
                    do {
                        val event = awaitPointerEvent()
                        event.changes.forEach { change ->
                            if (change.pressed) pick(change.position)
                            change.consume()
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
    ) {
        val radius = size.minDimension / 2f
        drawCircle(Brush.sweepGradient(WHEEL_HUES), radius)
        drawCircle(Brush.radialGradient(listOf(Color.White, Color.White.copy(alpha = 0f)), center, radius), radius)
        drawCircle(Color.Black.copy(alpha = 1f - hsv.value), radius)

        val angle = Math.toRadians(hsv.hue.toDouble())
        val thumb = center + Offset(
            x = (cos(angle) * hsv.saturation * radius).toFloat(),
            y = (sin(angle) * hsv.saturation * radius).toFloat(),
        )
        // Two rings, so that the thumb stays visible on every color.
        drawCircle(Color(hsv.toArgb()), THUMB_RADIUS.toPx(), thumb)
        drawCircle(Color.White, THUMB_RADIUS.toPx(), thumb, style = Stroke(3.dp.toPx()))
        drawCircle(Color.Black, THUMB_RADIUS.toPx() + 2.dp.toPx(), thumb, style = Stroke(1.dp.toPx()))
    }
}
