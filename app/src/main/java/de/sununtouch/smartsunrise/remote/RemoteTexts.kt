package de.sununtouch.smartsunrise.remote

import android.content.Context
import androidx.annotation.StringRes
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.domain.Alarm
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** The plain texts of the remote control, for its log and its notifications, in German and English. */
object RemoteTexts {

    /** What the operation called [wire] did, in the past form, such as "Status queried"; unknown or empty wires get a text too. */
    @StringRes
    fun op(wire: String): Int = when (RemoteOp.fromWire(wire)) {
        RemoteOp.STATE_SNAPSHOT -> R.string.remote_op_state_snapshot
        RemoteOp.COMMAND_STATUS -> R.string.remote_op_command_status
        RemoteOp.ALARM_ENABLE -> R.string.remote_op_alarm_enable
        RemoteOp.ALARM_DISABLE -> R.string.remote_op_alarm_disable
        RemoteOp.ALARM_SKIP_NEXT -> R.string.remote_op_alarm_skip_next
        RemoteOp.ALARM_CANCEL_SKIP -> R.string.remote_op_alarm_cancel_skip
        RemoteOp.ALARM_CREATE -> R.string.remote_op_alarm_create
        RemoteOp.ALARM_UPDATE -> R.string.remote_op_alarm_update
        RemoteOp.ALARM_DELETE -> R.string.remote_op_alarm_delete
        RemoteOp.RUN_SNOOZE -> R.string.remote_op_run_snooze
        RemoteOp.RUN_END_LIGHT -> R.string.remote_op_run_end_light
        RemoteOp.RUN_STOP -> R.string.remote_op_run_stop
        null -> R.string.remote_op_unknown
    }

    /** The outcome of a command: the [reason] of a refusal where there is one, else the [status]. */
    @StringRes
    fun outcome(status: RemoteStatus, reason: RefusalReason?): Int = if (reason != null) reason(reason) else status(status)

    /** The [status] in plain words. */
    @StringRes
    fun status(status: RemoteStatus): Int = when (status) {
        RemoteStatus.DONE -> R.string.remote_status_done
        RemoteStatus.REFUSED -> R.string.remote_status_refused
        RemoteStatus.WAITING_FOR_PHONE -> R.string.remote_status_waiting
        RemoteStatus.TASK_ON_PHONE -> R.string.remote_status_task_on_phone
        RemoteStatus.FAILED -> R.string.remote_status_failed
        RemoteStatus.NOT_REACHED -> R.string.remote_status_not_reached
        RemoteStatus.EXPIRED -> R.string.remote_status_expired
    }

    /** Why a command was refused, in plain words. */
    @StringRes
    fun reason(reason: RefusalReason): Int = when (reason) {
        RefusalReason.GROUP_DISABLED -> R.string.remote_reason_group_disabled
        RefusalReason.LOCKED -> R.string.remote_reason_locked
        RefusalReason.EXPIRED -> R.string.remote_reason_expired
        RefusalReason.REPLAY -> R.string.remote_reason_replay
        RefusalReason.RATE_LIMITED -> R.string.remote_reason_rate_limited
        RefusalReason.INVALID -> R.string.remote_reason_invalid
        RefusalReason.UNKNOWN_ALARM -> R.string.remote_reason_unknown_alarm
        RefusalReason.NOT_RUNNING -> R.string.remote_reason_not_running
        RefusalReason.RUN_PASSED -> R.string.remote_reason_run_passed
        RefusalReason.ALARM_OFF -> R.string.remote_reason_alarm_off
        RefusalReason.ONE_TIME -> R.string.remote_reason_one_time
        RefusalReason.CLOCK_SKEW -> R.string.remote_reason_clock_skew
        RefusalReason.CANNOT_SNOOZE -> R.string.remote_reason_cannot_snooze
        RefusalReason.ALREADY_SNOOZING -> R.string.remote_reason_already_snoozing
        RefusalReason.NO_LIGHT -> R.string.remote_reason_no_light
        RefusalReason.REJECTED -> R.string.remote_reason_rejected
        RefusalReason.APPROVAL_TIMEOUT -> R.string.remote_reason_approval_timeout
        RefusalReason.UNKNOWN_COMMAND -> R.string.remote_reason_unknown_command
    }

    /**
     * The text of the notification about a change that went through, such as "Claude skipped “Alarm 6:30” for tomorrow";
     * null for operations that change no alarm.
     */
    @StringRes
    fun changed(op: RemoteOp): Int? = when (op) {
        RemoteOp.ALARM_ENABLE -> R.string.remote_changed_alarm_enable
        RemoteOp.ALARM_DISABLE -> R.string.remote_changed_alarm_disable
        RemoteOp.ALARM_SKIP_NEXT -> R.string.remote_changed_alarm_skip_next
        RemoteOp.ALARM_CANCEL_SKIP -> R.string.remote_changed_alarm_cancel_skip
        RemoteOp.ALARM_CREATE -> R.string.remote_changed_alarm_create
        RemoteOp.ALARM_UPDATE -> R.string.remote_changed_alarm_update
        RemoteOp.ALARM_DELETE -> R.string.remote_changed_alarm_delete
        else -> null
    }

    /** The text of the notification that asks for a tap, such as "Claude wants to switch off “Alarm 6:30”"; null if never asked. */
    @StringRes
    fun waiting(op: RemoteOp): Int? = when (op) {
        RemoteOp.ALARM_ENABLE -> R.string.remote_waiting_alarm_enable
        RemoteOp.ALARM_DISABLE -> R.string.remote_waiting_alarm_disable
        RemoteOp.ALARM_SKIP_NEXT -> R.string.remote_waiting_alarm_skip_next
        RemoteOp.ALARM_CANCEL_SKIP -> R.string.remote_waiting_alarm_cancel_skip
        RemoteOp.ALARM_CREATE -> R.string.remote_waiting_alarm_create
        RemoteOp.ALARM_UPDATE -> R.string.remote_waiting_alarm_update
        RemoteOp.ALARM_DELETE -> R.string.remote_waiting_alarm_delete
        RemoteOp.RUN_STOP -> R.string.remote_waiting_run_stop
        else -> null
    }

    /** The sender for a text, such as `claude` shown as "Claude"; "Someone" when it gave no name. */
    fun client(context: Context, client: String): String =
        client.trim().ifEmpty { return context.getString(R.string.remote_client_unknown) }
            .replaceFirstChar { it.titlecase(Locale.getDefault()) }

    /** The alarm for a text, such as "Alarm 6:30" without a name or "Work 6:30" with one. */
    fun alarm(context: Context, alarm: Alarm?): String {
        if (alarm == null) return context.getString(R.string.remote_alarm_unnamed, "")
        val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale(context)).format(alarm.time)
        return if (alarm.name.isBlank()) {
            context.getString(R.string.remote_alarm_unnamed, time)
        } else {
            context.getString(R.string.remote_alarm_named, alarm.name.trim(), time)
        }
    }

    /** [date] as "today", "tomorrow" or a short date, seen from [today]. */
    fun day(context: Context, date: LocalDate, today: LocalDate): String = when (date) {
        today -> context.getString(R.string.remote_today)
        today.plusDays(1) -> context.getString(R.string.remote_tomorrow)
        else -> DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale(context)).format(date)
    }

    private fun locale(context: Context): Locale = context.resources.configuration.locales[0] ?: Locale.getDefault()
}
