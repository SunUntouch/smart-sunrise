package de.sununtouch.smartsunrise.remote

import android.content.Context
import androidx.annotation.StringRes
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.ui.common.dayList
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * The text of a notification.
 *
 * @property line What the folded notification shows, which has room for about one line and cuts the rest.
 * @property full What the unfolded one shows.
 */
data class RemoteText(val line: String, val full: String = line)

/**
 * The plain texts of the remote control, for its log and its notifications, in German and English. The names in them come
 * from outside, so they are shortened and cleaned, see [plain].
 */
object RemoteTexts {
    /** How much of a name or a sender a text shows where it is not the news, so that the values after it stay in view. */
    private const val MAX_SHOWN_NAME = 30

    /** Characters that turn the direction of the text around them, which could swap an old and a new value. */
    private val DIRECTION_MARKS = Regex("[\\u061C\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]")
    private val SPACES = Regex("[\\s\\p{Cntrl}\\u0085\\u2028\\u2029]+")
    private val QUOTES = Regex("[\"“”„«»]")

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

    /**
     * The notification about [change], which names the old and the new value of each changed field and the day of a
     * skipped run (smart-sunrise#159); null for operations that change no alarm.
     */
    fun changedText(context: Context, change: RemoteChange, today: LocalDate): RemoteText? {
        val textRes = changed(change.op) ?: return null
        val client = client(context, change.client)
        val after = change.after
        if (change.op == RemoteOp.ALARM_UPDATE && after != null) {
            val fields = AlarmFields(after.time, after.repeatDays, after.name, after.screenLight.enabled, after.screenLight.leadMinutes)
            updateText(context, R.string.remote_changed_alarm_update_to, client, change.before, fields)?.let { return it }
        }
        val alarm = alarm(context, change.before ?: after)
        return RemoteText(
            if (change.op == RemoteOp.ALARM_SKIP_NEXT) {
                context.getString(textRes, client, alarm, day(context, after?.skippedDate ?: today, today))
            } else {
                context.getString(textRes, client, alarm)
            },
        )
    }

    /**
     * The question whether [approval] may run on [alarm], which names what it would change like [changedText]; null for
     * operations that never ask.
     *
     * @param alarm The alarm as it is now, or null for a new one or if it could not be read. Then only the new values show.
     */
    fun waitingText(context: Context, approval: PendingApproval, alarm: Alarm?, today: LocalDate): RemoteText? {
        val command = approval.command
        val textRes = waiting(command.op) ?: return null
        val client = client(context, command.client)
        if (command.op == RemoteOp.ALARM_UPDATE) {
            updateText(context, R.string.remote_waiting_alarm_update_to, client, alarm, command.fields)?.let { return it }
        }
        val shown = alarm ?: command.fields.takeIf { command.op == RemoteOp.ALARM_CREATE && it.time != null }?.let(RemoteCommandExecutor::created)
        return RemoteText(
            if (command.op == RemoteOp.ALARM_SKIP_NEXT) {
                // Without a day, it means the run in progress.
                context.getString(textRes, client, alarm(context, shown), day(context, approval.runDate ?: today, today))
            } else {
                context.getString(textRes, client, alarm(context, shown))
            },
        )
    }

    /** The text for giving [fields] to the alarm [before], or null when they change nothing. */
    private fun updateText(context: Context, @StringRes textRes: Int, client: String, before: Alarm?, fields: AlarmFields): RemoteText? {
        val changes = changes(context, before, fields).ifEmpty { return null }.joinToString(", ")
        // A new time stands right behind it, otherwise the time helps to tell which alarm it is.
        val hasNewTime = fields.time != null && fields.time != before?.time
        val alarm = if (hasNewTime || before == null) name(context, before) else alarm(context, before)
        return RemoteText(
            line = context.getString(R.string.remote_update_line, changes, alarm, client),
            full = context.getString(textRes, client, alarm, changes),
        )
    }

    /**
     * What [fields] change in [before], one text for each field with its old and its new value, such as "6:30 → 11:45" and
     * "Mo–Fr → only Mo". The time comes first and the name last, as only the end of a long text gets cut.
     */
    private fun changes(context: Context, before: Alarm?, fields: AlarmFields): List<String> {
        fun fromTo(old: String?, new: String) = fromTo(context, old, new)
        fun onOff(isOn: Boolean) = context.getString(if (isOn) R.string.remote_change_on else R.string.remote_change_off)
        val light = before?.screenLight
        return listOfNotNull(
            fields.time?.takeIf { it != before?.time }?.let { fromTo(before?.let { old -> time(context, old.time) }, time(context, it)) },
            fields.days?.takeIf { it != before?.repeatDays }?.let { daysChange(context, before?.repeatDays, it) },
            fields.light?.takeIf { it != light?.enabled }?.let {
                context.getString(R.string.remote_change_light, fromTo(light?.enabled?.let(::onOff), onOff(it)))
            },
            fields.leadMinutes?.takeIf { it != light?.leadMinutes }?.let {
                context.getString(R.string.remote_change_lead, fromTo(light?.leadMinutes?.toString(), it.toString()))
            },
            fields.name?.takeIf { it != before?.name }?.let { nameChange(context, before?.name.orEmpty(), it) },
        )
    }

    private fun fromTo(context: Context, old: String?, new: String): String =
        if (old == null) new else context.getString(R.string.remote_change_from_to, old, new)

    /** Fewer days get an "only", as the days that no longer ring are easy to miss. */
    private fun daysChange(context: Context, old: Set<DayOfWeek>?, new: Set<DayOfWeek>): String {
        val isFewer = old != null && new.isNotEmpty() && old.containsAll(new)
        val text = days(context, new)
        return fromTo(context, old?.let { days(context, it) }, if (isFewer) context.getString(R.string.remote_change_only, text) else text)
    }

    /** The new name is the news here, so it shows in full. */
    private fun nameChange(context: Context, old: String, new: String): String {
        val (from, to) = short(old) to plain(new)
        return when {
            to.isEmpty() -> context.getString(R.string.remote_change_name_removed, from)
            from.isEmpty() -> context.getString(R.string.remote_change_name_new, to)
            else -> context.getString(R.string.remote_change_name, from, to)
        }
    }

    private fun days(context: Context, days: Set<DayOfWeek>): String = when (days.size) {
        0 -> context.getString(R.string.alarm_repeat_once)
        DayOfWeek.entries.size -> context.getString(R.string.alarm_repeat_daily)
        else -> dayList(days)
    }

    /** The sender for a text, such as `claude` shown as "Claude"; "Someone" when it gave no name. */
    fun client(context: Context, client: String): String =
        short(client).ifEmpty { return context.getString(R.string.remote_client_unknown) }
            .replaceFirstChar { it.titlecase(Locale.getDefault()) }

    /** The alarm for a text, such as "Alarm 6:30" without a name or "Work 6:30" with one. */
    fun alarm(context: Context, alarm: Alarm?): String {
        if (alarm == null) return name(context, null)
        val name = short(alarm.name)
        val time = time(context, alarm.time)
        return if (name.isEmpty()) {
            context.getString(R.string.remote_alarm_unnamed, time)
        } else {
            context.getString(R.string.remote_alarm_named, name, time)
        }
    }

    /** The name of [alarm] for a text, or just "Alarm" without one. */
    private fun name(context: Context, alarm: Alarm?): String =
        short(alarm?.name.orEmpty()).ifEmpty { context.getString(R.string.remote_alarm_unnamed, "").trim() }

    private fun time(context: Context, time: LocalTime): String =
        DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale(context)).format(time)

    /**
     * [text] from outside as one plain line. It could otherwise push the values out of view with line breaks, swap them
     * by turning the direction of the text, or close its quotes and go on like the text of the app.
     */
    private fun plain(text: String): String = text.replace(DIRECTION_MARKS, "").replace(SPACES, " ").replace(QUOTES, "'").trim()

    /** [text] as [plain] and no longer than [MAX_SHOWN_NAME], cut between whole characters. */
    private fun short(text: String): String {
        val plain = plain(text)
        if (plain.codePointCount(0, plain.length) <= MAX_SHOWN_NAME) return plain
        return plain.substring(0, plain.offsetByCodePoints(0, MAX_SHOWN_NAME - 1)).trimEnd() + "…"
    }

    /** [date] as "today", "tomorrow" or a short date, seen from [today]. */
    fun day(context: Context, date: LocalDate, today: LocalDate): String = when (date) {
        today -> context.getString(R.string.remote_today)
        today.plusDays(1) -> context.getString(R.string.remote_tomorrow)
        else -> DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale(context)).format(date)
    }

    private fun locale(context: Context): Locale = context.resources.configuration.locales[0] ?: Locale.getDefault()
}
