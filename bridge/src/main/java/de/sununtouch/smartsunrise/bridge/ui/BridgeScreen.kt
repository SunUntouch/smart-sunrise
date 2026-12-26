package de.sununtouch.smartsunrise.bridge.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sununtouch.smartsunrise.bridge.CommandLogEntry
import de.sununtouch.smartsunrise.bridge.R
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * What the user can do on the screen.
 *
 * @property onUnpair forgets the pairing; the screen has asked before.
 * @property onFetchNow fetches the waiting commands now.
 * @property onFix opens what resolves a readiness line: the permission request, a system setting or the app.
 */
class BridgeActions(
    val onUnpair: () -> Unit = {},
    val onFetchNow: () -> Unit = {},
    val onFix: (ReadinessItem) -> Unit = {},
)

/**
 * The one screen of the bridge (smart-sunrise#88): the state of the last contact with what to do, the pairing, the
 * readiness of the phone, and the last commands. Nothing but the title while [state] is still loading.
 */
@Composable
fun BridgeScreen(state: BridgeUiState?, actions: BridgeActions, modifier: Modifier = Modifier) {
    Surface(color = MaterialTheme.colorScheme.surface, modifier = modifier.fillMaxSize()) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(BridgeDimens.cardSpacing),
                modifier = Modifier
                    .widthIn(max = BridgeDimens.maxContentWidth)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(BridgeDimens.screenMargin),
            ) {
                Text(
                    stringResource(R.string.bridge_name),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier
                        .padding(vertical = 8.dp)
                        .semantics { heading() },
                )
                if (state != null) {
                    StatusCard(state, onFetchNow = actions.onFetchNow)
                    PairingCard(state.pairedHost, onUnpair = actions.onUnpair)
                    ReadinessCard(state.checks, onFix = actions.onFix)
                    CommandsCard(state.commands, now = state.now)
                }
            }
        }
    }
}

/** A card as in the app: surface container, a thin outline, 24 dp corners. */
@Composable
private fun SectionCard(
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.surfaceContainer,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = MaterialTheme.shapes.medium
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(container)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        content = content,
    )
}

@Composable
private fun CardTitle(text: String, color: Color = Color.Unspecified) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = color,
        modifier = Modifier.semantics { heading() },
    )
}

/** The state of the last contact in plain words, with what to do, the times and "Fetch now". */
@Composable
private fun StatusCard(state: BridgeUiState, onFetchNow: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val look = state.status.look()
    val (container, onContainer) = when (look.tone) {
        Tone.GOOD -> LocalStatusColors.current.let { it.good to it.onGood }
        Tone.NEUTRAL -> scheme.secondaryContainer to scheme.onSecondaryContainer
        Tone.BAD -> scheme.errorContainer to scheme.onErrorContainer
    }
    SectionCard(container = container) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(painterResource(look.icon), contentDescription = null, tint = onContainer, modifier = Modifier.size(28.dp))
            val since = state.lastContact ?: state.statusAt
            val title = if (state.status == StatusView.STALE && since != null) {
                stringResource(look.title, formatTime(since, state.now))
            } else {
                stringResource(look.title)
            }
            CardTitle(title, color = onContainer)
        }
        Text(stringResource(look.text), style = MaterialTheme.typography.bodyMedium, color = onContainer)
        Column {
            state.statusAt?.let {
                Text(
                    stringResource(R.string.status_checked_at, formatTime(it, state.now)),
                    style = MaterialTheme.typography.bodySmall,
                    color = onContainer,
                )
            }
            Text(
                state.lastContact?.let { stringResource(R.string.last_contact, formatTime(it, state.now)) }
                    ?: stringResource(R.string.last_contact_never),
                style = MaterialTheme.typography.bodySmall,
                color = onContainer,
            )
        }
        if (state.canFetchNow) {
            // A tint of the text color of the card, so the button fits the green, neutral and red card alike.
            FilledTonalButton(
                onClick = onFetchNow,
                enabled = !state.isFetching,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = onContainer.copy(alpha = 0.14f),
                    contentColor = onContainer,
                    disabledContainerColor = onContainer.copy(alpha = 0.08f),
                    disabledContentColor = onContainer.copy(alpha = 0.7f),
                ),
            ) {
                Text(stringResource(if (state.isFetching) R.string.fetch_running else R.string.fetch_now))
            }
        }
    }
}

private enum class Tone { GOOD, NEUTRAL, BAD }

private class StatusLook(@StringRes val title: Int, @StringRes val text: Int, @DrawableRes val icon: Int, val tone: Tone)

private fun StatusView.look(): StatusLook = when (this) {
    StatusView.OK -> StatusLook(R.string.status_ok_title, R.string.status_ok_text, R.drawable.ic_check, Tone.GOOD)
    StatusView.STALE ->
        StatusLook(R.string.status_stale_title, R.string.status_stale_text, R.drawable.ic_info, Tone.NEUTRAL)
    StatusView.WAITING ->
        StatusLook(R.string.status_waiting_title, R.string.status_waiting_text, R.drawable.ic_info, Tone.NEUTRAL)
    StatusView.NOT_PAIRED ->
        StatusLook(R.string.status_not_paired_title, R.string.status_not_paired_text, R.drawable.ic_info, Tone.NEUTRAL)
    StatusView.LOCAL_NETWORK_DENIED ->
        StatusLook(R.string.status_local_network_title, R.string.status_local_network_text, R.drawable.ic_warning, Tone.BAD)
    StatusView.UNAUTHORIZED ->
        StatusLook(R.string.status_unauthorized_title, R.string.status_unauthorized_text, R.drawable.ic_warning, Tone.BAD)
    StatusView.SERVER_UNREACHABLE ->
        StatusLook(R.string.status_server_title, R.string.status_server_text, R.drawable.ic_warning, Tone.BAD)
    StatusView.APP_UNREACHABLE ->
        StatusLook(R.string.status_app_title, R.string.status_app_text, R.drawable.ic_warning, Tone.BAD)
}

/** The paired server, how to pair, and "Unpair" with a question first. */
@Composable
private fun PairingCard(pairedHost: String?, onUnpair: () -> Unit) {
    var asksUnpair by rememberSaveable { mutableStateOf(false) }
    SectionCard {
        CardTitle(stringResource(R.string.pairing_title))
        if (pairedHost != null) {
            Text(
                stringResource(R.string.pairing_paired, pairedHost),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
            Text(
                stringResource(R.string.pairing_replace),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = { asksUnpair = true }) {
                Text(stringResource(R.string.unpair), color = MaterialTheme.colorScheme.error)
            }
        } else {
            Text(stringResource(R.string.pairing_not_paired), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(
                stringResource(R.string.pairing_how),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (asksUnpair && pairedHost != null) {
        UnpairDialog(pairedHost, onConfirm = {
            asksUnpair = false
            onUnpair()
        }, onDismiss = { asksUnpair = false })
    }
}

/** The question before unpairing. */
@Composable
internal fun UnpairDialog(host: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.unpair_title)) },
        text = { Text(stringResource(R.string.unpair_message, host)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.unpair), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) } },
    )
}

/** What the phone needs for the remote control to work at night, one line each, open ones with what to do. */
@Composable
private fun ReadinessCard(checks: List<ReadinessCheck>, onFix: (ReadinessItem) -> Unit) {
    val open = checks.count { it.isDone != true }
    SectionCard {
        CardTitle(stringResource(R.string.readiness_title))
        Text(
            if (open == 0) stringResource(R.string.readiness_all_done) else stringResource(R.string.readiness_open, open, checks.size),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        checks.forEach { check -> CheckRow(check, onFix = { onFix(check.item) }) }
    }
}

@Composable
private fun CheckRow(check: ReadinessCheck, onFix: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val done = check.isDone == true
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(
                painterResource(if (done) R.drawable.ic_check else R.drawable.ic_warning),
                contentDescription = stringResource(if (done) R.string.check_done else R.string.check_open),
                tint = when {
                    done -> scheme.primary
                    check.isDone == false -> scheme.error
                    else -> scheme.onSurfaceVariant
                },
                modifier = Modifier.size(22.dp),
            )
            Text(stringResource(check.item.label), style = MaterialTheme.typography.bodyLarge)
        }
        if (!done) {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(start = 34.dp),
            ) {
                check.hint()?.let {
                    Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
                check.item.fixLabel?.let { label ->
                    FilledTonalButton(onClick = onFix) { Text(stringResource(label)) }
                }
            }
        }
    }
}

private val ReadinessItem.label: Int
    @StringRes get() = when (this) {
        ReadinessItem.APP_INSTALLED -> R.string.check_app
        ReadinessItem.REMOTE_CONTROL -> R.string.check_remote
        ReadinessItem.APP_ACCEPTS_BRIDGE -> R.string.check_accepts
        ReadinessItem.LOCAL_NETWORK -> R.string.check_network
        ReadinessItem.BATTERY -> R.string.check_battery
        ReadinessItem.AUTOSTART -> R.string.check_autostart
    }

/** The text under an open line: what is wrong and what to do; another one when the bridge cannot tell. */
@StringRes
private fun ReadinessCheck.hint(): Int? = when (item) {
    ReadinessItem.APP_INSTALLED -> R.string.check_app_open
    ReadinessItem.REMOTE_CONTROL -> if (isDone == null) R.string.check_remote_unknown else R.string.check_remote_open
    ReadinessItem.APP_ACCEPTS_BRIDGE -> R.string.check_accepts_open
    ReadinessItem.LOCAL_NETWORK -> R.string.check_network_open
    ReadinessItem.BATTERY -> R.string.check_battery_open
    ReadinessItem.AUTOSTART -> if (isDone == null) R.string.check_autostart_unknown else R.string.check_autostart_open
}

/** The button of an open line, or null where the bridge can open nothing that helps. */
private val ReadinessItem.fixLabel: Int?
    @StringRes get() = when (this) {
        ReadinessItem.LOCAL_NETWORK -> R.string.fix_allow
        ReadinessItem.REMOTE_CONTROL, ReadinessItem.BATTERY, ReadinessItem.AUTOSTART -> R.string.fix_open
        ReadinessItem.APP_INSTALLED, ReadinessItem.APP_ACCEPTS_BRIDGE -> null
    }

/** The last commands, newest first: time and sender, the command and its result in plain words. */
@Composable
private fun CommandsCard(commands: List<CommandLogEntry>, now: Long) {
    val scheme = MaterialTheme.colorScheme
    SectionCard {
        CardTitle(stringResource(R.string.commands_title))
        if (commands.isEmpty()) {
            Text(stringResource(R.string.commands_empty), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        }
        commands.forEachIndexed { index, entry ->
            if (index > 0) HorizontalDivider(color = scheme.outlineVariant)
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                Text(
                    "${formatTime(entry.at, now)} · ${entry.client ?: stringResource(R.string.client_unknown)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                Text(stringResource(opLabel(entry.op)), style = MaterialTheme.typography.titleSmall)
                val failed = entry.reason != null || entry.status == "failed" || entry.status == null
                Text(
                    stringResource(outcomeLabel(entry.status, entry.reason)),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (failed) scheme.error else scheme.onSurfaceVariant,
                )
                if (!entry.delivered) {
                    Text(stringResource(R.string.command_not_delivered), style = MaterialTheme.typography.bodySmall, color = scheme.error)
                }
            }
        }
    }
}

/** The operation [op] of the contract in plain words. */
@StringRes
internal fun opLabel(op: String?): Int = when (op) {
    "state.snapshot" -> R.string.op_state_snapshot
    "command.status" -> R.string.op_command_status
    "alarm.enable" -> R.string.op_alarm_enable
    "alarm.disable" -> R.string.op_alarm_disable
    "alarm.skip_next" -> R.string.op_alarm_skip_next
    "alarm.cancel_skip" -> R.string.op_alarm_cancel_skip
    "alarm.create" -> R.string.op_alarm_create
    "alarm.update" -> R.string.op_alarm_update
    "alarm.delete" -> R.string.op_alarm_delete
    "run.snooze" -> R.string.op_run_snooze
    "run.end_light" -> R.string.op_run_end_light
    "run.stop" -> R.string.op_run_stop
    else -> R.string.op_unknown
}

/** The result in plain words: the reason of a refusal where there is one, else the status. */
@StringRes
internal fun outcomeLabel(status: String?, reason: String?): Int = when (reason) {
    "group_disabled" -> R.string.reason_group_disabled
    "locked" -> R.string.reason_locked
    "expired" -> R.string.reason_expired
    "replay" -> R.string.reason_replay
    "rate_limited" -> R.string.reason_rate_limited
    "invalid" -> R.string.reason_invalid
    "unknown_alarm" -> R.string.reason_unknown_alarm
    "not_running" -> R.string.reason_not_running
    "run_passed" -> R.string.reason_run_passed
    "alarm_off" -> R.string.reason_alarm_off
    "one_time" -> R.string.reason_one_time
    "clock_skew" -> R.string.reason_clock_skew
    "cannot_snooze" -> R.string.reason_cannot_snooze
    "already_snoozing" -> R.string.reason_already_snoozing
    "no_light" -> R.string.reason_no_light
    "rejected" -> R.string.reason_rejected
    "approval_timeout" -> R.string.reason_approval_timeout
    "unknown_command" -> R.string.reason_unknown_command
    else -> when (status) {
        "done" -> R.string.result_done
        "refused" -> R.string.result_refused
        "waiting_for_phone" -> R.string.result_waiting
        "task_on_phone" -> R.string.result_task_on_phone
        "failed" -> R.string.result_failed
        "not_reached" -> R.string.result_not_reached
        "expired" -> R.string.result_expired
        else -> R.string.result_unknown
    }
}

/** [at] as a short local time, "today, 21:30" for today, else with the date. */
@Composable
private fun formatTime(at: Long, now: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    val zone = ZoneId.systemDefault()
    val time = Instant.ofEpochMilli(at).atZone(zone)
    return if (time.toLocalDate() == Instant.ofEpochMilli(now).atZone(zone).toLocalDate()) {
        stringResource(R.string.time_today, DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(time))
    } else {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(locale).format(time)
    }
}
