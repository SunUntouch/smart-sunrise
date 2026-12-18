package de.sununtouch.smartsunrise.ui.clock

import android.view.View
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.ui.theme.AppTheme
import java.util.WeakHashMap

private val MAIN_BUTTON_SIZE = 96.dp
internal val CLOCK_SIDE_BUTTON_SIZE = 72.dp

/** Below this width the halves of the stopwatch would squeeze its round buttons or its laps. */
internal val SIDE_BY_SIDE_MIN_WIDTH = 600.dp

/**
 * Whether timer and stopwatch put their two halves side by side: on a screen wider than high, and at least [minWidth]
 * wide, so that both halves fit, such as a phone held sideways next to the rail or a tablet. Otherwise they stack and
 * scroll, as in split screen.
 */
internal fun isSideBySide(width: Dp, height: Dp, minWidth: Dp = SIDE_BY_SIDE_MIN_WIDTH): Boolean =
    width > height && width >= minWidth

/** Digits of the same width, so that a time does not shake while it counts. */
internal val EVEN_DIGITS = TextStyle(fontFeatureSettings = "tnum")

/** Large and filled in the primary color, as this is what stopwatch and timer are mostly used for. */
@Composable
internal fun ClockMainButton(
    @DrawableRes icon: Int,
    @StringRes label: Int,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    FilledIconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(MAIN_BUTTON_SIZE)) {
        Icon(painterResource(icon), stringResource(label), modifier = Modifier.size(40.dp))
    }
}

/**
 * Smaller and calmer than the main button, for what is done less often.
 *
 * @param isActive For a button that switches something, which then stands out while it is on.
 */
@Composable
internal fun ClockSideButton(
    @DrawableRes icon: Int,
    @StringRes label: Int,
    isActive: Boolean = false,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = if (isActive) {
        IconButtonDefaults.filledTonalIconButtonColors(containerColor = scheme.tertiary, contentColor = scheme.onTertiary)
    } else {
        IconButtonDefaults.filledTonalIconButtonColors()
    }
    FilledTonalIconButton(onClick = onClick, modifier = Modifier.size(CLOCK_SIDE_BUTTON_SIZE), colors = colors) {
        Icon(painterResource(icon), stringResource(label))
    }
}

/**
 * The labelled switch "Screen on" (T1): a pill with an icon, the label and a switch that shows the state at a glance.
 * The whole pill switches, and a screen reader reads it as one switch.
 */
@Composable
internal fun ScreenOnSwitch(isOn: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val shape = AppTheme.shapes.full
    Row(
        modifier = modifier
            .clip(shape)
            .background(scheme.surfaceContainer)
            .border(1.dp, scheme.outlineVariant, shape)
            .toggleable(value = isOn, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(painterResource(R.drawable.ic_screen_on), contentDescription = null)
        Text(stringResource(R.string.timer_screen_on), style = AppTheme.type.label)
        // Null, as the whole pill takes the touch.
        Switch(checked = isOn, onCheckedChange = null)
    }
}

/** Keeps the display on while the returned state says so and this screen is there, and not a moment longer. */
@Composable
internal fun rememberKeepScreenOn(): MutableState<Boolean> {
    val isOn = rememberSaveable { mutableStateOf(false) }
    val view = LocalView.current
    DisposableEffect(view, isOn.value) {
        // Read once: by the time onDispose runs after a switch, isOn already holds the new value.
        val requested = isOn.value
        if (requested) KeepScreenOnRequests.acquire(view)
        onDispose { if (requested) KeepScreenOnRequests.release(view) }
    }
    return isOn
}

/**
 * Counts the screens that want the display on, per view. Timer and stopwatch share the activity's view, and during the
 * crossfade between them the leaving screen would otherwise switch off what the arriving one has just switched on.
 */
private object KeepScreenOnRequests {
    private val counts = WeakHashMap<View, Int>()

    fun acquire(view: View) {
        counts[view] = (counts[view] ?: 0) + 1
        view.keepScreenOn = true
    }

    fun release(view: View) {
        val left = (counts[view] ?: 1) - 1
        if (left > 0) counts[view] = left else counts.remove(view)
        view.keepScreenOn = left > 0
    }
}
