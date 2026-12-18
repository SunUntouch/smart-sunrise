package de.sununtouch.smartsunrise.ui.list

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.alarm.runStatusText
import de.sununtouch.smartsunrise.domain.RunButton
import de.sununtouch.smartsunrise.domain.RunStatusKind
import de.sununtouch.smartsunrise.domain.RunningAlarm
import de.sununtouch.smartsunrise.ui.theme.AppTheme
import java.util.Date

/**
 * Shows the alarm whose run is in progress at the top of the list, with the same buttons as its notification
 * (smart-sunrise#49, L7), in the look of the overview (#53, Ü7): a calm surface in the primary container color with a
 * bell, the name and time, and Snooze in a tonal button beside a filled Stop.
 *
 * @param onStop Stops the run, which with a dismiss task has to go through the task, see [RunningAlarm.needsTask].
 * @param onSnooze Snoozes a ringing alarm, which needs no task.
 * @param onEndLight Ends the light only, while the alarm still rings later.
 */
@Composable
internal fun RunningAlarmBanner(
    running: RunningAlarm,
    onStop: () -> Unit,
    onSnooze: () -> Unit,
    onEndLight: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val status = running.status
    val isRinging = status.kind == RunStatusKind.RINGING
    val title = if (isRinging) stringResource(R.string.running_banner_ringing) else runStatusText(context, status)
    val subtitle = if (isRinging) {
        stringResource(R.string.running_banner_name_time, running.name, DateFormat.getTimeFormat(context).format(Date.from(status.countsTo)))
    } else {
        running.name
    }
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(scheme.primaryContainer, RoundedCornerShape(BANNER_CORNER))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CompositionLocalProvider(LocalContentColor provides scheme.onPrimaryContainer) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(painterResource(R.drawable.ic_bell), contentDescription = null)
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = AppTheme.type.titleMedium)
                    Text(subtitle, style = AppTheme.type.bodySmall)
                }
            }
            // Like the notification, but with Stop last, where the thumb finds the main button.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                status.buttons.filter { it != RunButton.STOP }.forEach { button ->
                    FilledTonalButton(
                        onClick = if (button == RunButton.SNOOZE) onSnooze else onEndLight,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            stringResource(if (button == RunButton.SNOOZE) R.string.alarm_snooze else R.string.notification_end_light),
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                Button(
                    onClick = onStop,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = scheme.onPrimaryContainer,
                        contentColor = scheme.primaryContainer,
                    ),
                ) {
                    Text(stringResource(R.string.alarm_stop), textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/** The corner radius of the banner, as in the draft. */
private val BANNER_CORNER = 20.dp
