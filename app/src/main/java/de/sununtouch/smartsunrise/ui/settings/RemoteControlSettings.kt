package de.sununtouch.smartsunrise.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.domain.AppSettings
import de.sununtouch.smartsunrise.domain.GuardWindow
import de.sununtouch.smartsunrise.remote.RemoteBridgeNotifier
import de.sununtouch.smartsunrise.remote.RemoteLogEntry
import de.sununtouch.smartsunrise.remote.RemoteStatus
import de.sununtouch.smartsunrise.remote.RemoteTexts
import de.sununtouch.smartsunrise.ui.common.LabeledSlider
import de.sununtouch.smartsunrise.ui.theme.AppTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/**
 * The steps of the slider for the guard window: "Off" first, then 2 to 24 hours (smart-sunrise#4). The slider works on
 * the index of a step, as the gap between 0 and 2 would otherwise be a step of its own.
 */
internal object GuardSteps {
    /** The hours of each step, [GuardWindow.OFF] first. */
    val hours: List<Int> = listOf(GuardWindow.OFF) + GuardWindow.HOURS_RANGE

    /** The indices of the slider. */
    val indices: IntRange = hours.indices

    /** The step of [hours]; a stored value out of range counts as the default, like [GuardWindow.sanitize]. */
    fun indexOf(hours: Int): Int = this.hours.indexOf(GuardWindow.sanitize(hours))

    /** The hours of the step [index], clamped to the slider. */
    fun hoursAt(index: Int): Int = hours[index.coerceIn(indices)]

    /** Whether the page warns that a command from outside can switch off a close alarm without asking. */
    fun showsWarning(hours: Int): Boolean = GuardWindow.sanitize(hours) == GuardWindow.OFF
}

/**
 * What the page "Remote control" changes, apart from its drawing, so that tests can check what is written to the
 * [AppSettings] (the role a view model plays elsewhere).
 */
internal class RemoteControlSettingsModel(private val save: SettingsChange) {
    /** Allows or forbids the operations of [group], 1 to 4. */
    fun setGroupEnabled(group: Int, enabled: Boolean) = save.save { setRemoteGroupEnabled(group, enabled) }

    /** Sets the guard window to the slider step [index]. */
    fun setGuardStep(index: Int) = save.save { setRemoteGuardHours(GuardSteps.hoursAt(index)) }
}

/** The four groups of operations with their switch texts, in the order of the protocol. */
private val GROUP_TITLES = listOf(
    R.string.remote_group_1,
    R.string.remote_group_2,
    R.string.remote_group_3,
    R.string.remote_group_4,
)

/**
 * The page "Remote control": what it is, the four groups (all off by default), the guard window with a warning at
 * "Off", whether the bridge is installed and when the last command came, and the log of the commands, newest first.
 *
 * @param readLog Reads the log of the executor, oldest first; it runs off the main thread, once per visit of the page.
 * @param initiallyShowsLog Whether the log is open from the start, for the screenshot tests.
 * @param bridgeInstalled Whether the bridge app is installed; asked of Android unless a test sets it.
 */
@Composable
internal fun RemoteControlPage(
    settings: AppSettings,
    save: SettingsChange,
    readLog: () -> List<RemoteLogEntry>,
    initiallyShowsLog: Boolean = false,
    bridgeInstalled: Boolean = rememberBridgeInstalled(),
) {
    val model = RemoteControlSettingsModel(save)
    SettingsHint(stringResource(R.string.remote_intro))
    SettingsSection(stringResource(R.string.remote_permissions))
    SettingsGroup {
        GROUP_TITLES.forEachIndexed { index, title ->
            val group = index + 1
            SettingsSwitchRow(
                title = stringResource(title),
                checked = settings.isRemoteGroupEnabled(group),
                onCheckedChange = { enabled -> model.setGroupEnabled(group, enabled) },
            )
        }
    }
    val hours = GuardWindow.sanitize(settings.remoteGuardHours)
    LabeledSlider(
        label = stringResource(R.string.remote_guard_label),
        value = GuardSteps.indexOf(hours),
        range = GuardSteps.indices,
        valueText = if (hours == GuardWindow.OFF) {
            stringResource(R.string.remote_guard_off)
        } else {
            stringResource(R.string.remote_guard_hours, hours)
        },
        onValueChange = model::setGuardStep,
        modifier = Modifier.padding(horizontal = LOOSE_LINE_PADDING),
    )
    SettingsHint(stringResource(R.string.remote_guard_hint))
    if (GuardSteps.showsWarning(hours)) GuardWarning()
    val log = rememberRemoteLog(readLog)
    SettingsGroup {
        SettingsRow(
            title = stringResource(R.string.remote_bridge_installed),
            summary = stringResource(if (bridgeInstalled) R.string.remote_bridge_yes else R.string.remote_bridge_no),
            onClick = {},
            trailingIcon = null,
            isEnabled = bridgeInstalled,
        )
        // Only the bridge knows whether it is paired; the time of the last command shows that commands come through.
        val newest = log?.firstOrNull()
        SettingsRow(
            title = stringResource(R.string.remote_last_command),
            summary = if (newest == null) stringResource(R.string.remote_last_command_none) else formatLogTime(newest.at),
            onClick = {},
            trailingIcon = null,
            isEnabled = newest != null,
        )
    }
    var showsLog by rememberSaveable { mutableStateOf(initiallyShowsLog) }
    SettingsGroup {
        SettingsRow(
            title = stringResource(if (showsLog) R.string.remote_log_close else R.string.remote_log_open),
            icon = R.drawable.ic_log,
            trailingIcon = if (showsLog) R.drawable.ic_arrow_up else R.drawable.ic_arrow_down,
            onClick = { showsLog = !showsLog },
        )
    }
    if (showsLog) log?.let { RemoteLog(it) }
}

/** Whether the bridge app is installed, asked once per visit of the page. */
@Composable
private fun rememberBridgeInstalled(): Boolean {
    val context = LocalContext.current
    return remember(context) { RemoteBridgeNotifier.isBridgeInstalled(context) }
}

/** The log, newest first, read off the main thread; null while it is read. A log that cannot be read counts as empty. */
@Composable
private fun rememberRemoteLog(readLog: () -> List<RemoteLogEntry>): List<RemoteLogEntry>? {
    val entries by produceState<List<RemoteLogEntry>?>(initialValue = null, readLog) {
        value = try {
            withContext(Dispatchers.IO) { readLog() }.asReversed()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w("RemoteControlPage", "Could not read the log of the remote control", e)
            emptyList()
        }
    }
    return entries
}

/** Date and time of a log entry in the short form of the locale. */
private fun formatLogTime(at: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(at))

/** The warning at "Off", in the error color so that it cannot be missed. */
@Composable
private fun GuardWarning() {
    val colors = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.errorContainer, AppTheme.shapes.card)
            .padding(12.dp)
            .semantics(mergeDescendants = true) {},
    ) {
        Icon(painterResource(R.drawable.ic_warning), contentDescription = null, tint = colors.onErrorContainer, modifier = Modifier.size(24.dp))
        Text(stringResource(R.string.remote_guard_warning), style = AppTheme.type.body, color = colors.onErrorContainer)
    }
}

/** The log, newest first: time and sender, then the command and its outcome in plain words. */
@Composable
private fun RemoteLog(shown: List<RemoteLogEntry>) {
    if (shown.isEmpty()) {
        SettingsHint(stringResource(R.string.remote_log_empty))
        return
    }
    val context = LocalContext.current
    SettingsGroup {
        shown.forEach { entry ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .semantics(mergeDescendants = true) {},
            ) {
                Text(
                    text = "${formatLogTime(entry.at)} · ${RemoteTexts.client(context, entry.client)}",
                    style = AppTheme.type.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(stringResource(RemoteTexts.op(entry.op)), style = AppTheme.type.titleMedium)
                Text(
                    text = stringResource(RemoteTexts.outcome(entry.status, entry.reason)),
                    style = AppTheme.type.bodySmall,
                    color = if (entry.reason != null || entry.status == RemoteStatus.FAILED) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}
