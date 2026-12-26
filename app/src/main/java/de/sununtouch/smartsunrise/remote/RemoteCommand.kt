package de.sununtouch.smartsunrise.remote

import de.sununtouch.smartsunrise.domain.Alarm
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

/**
 * The operations of the remote protocol, see `docs/remote-protocol.md`.
 *
 * @property wire The name in the JSON.
 * @property group The group that the user switches on or off as a whole, 1 to 4.
 */
enum class RemoteOp(val wire: String, val group: Int) {
    /** Reads the state of all alarms, changes nothing. */
    STATE_SNAPSHOT("state.snapshot", 1),

    /** Reads the latest outcome of an earlier command, such as one that waited for a tap on the phone. */
    COMMAND_STATUS("command.status", 1),

    /** Switches an alarm on. */
    ALARM_ENABLE("alarm.enable", 2),

    /** Switches an alarm off. */
    ALARM_DISABLE("alarm.disable", 2),

    /** Skips the next run of an alarm. */
    ALARM_SKIP_NEXT("alarm.skip_next", 2),

    /** Takes back a skipped run. */
    ALARM_CANCEL_SKIP("alarm.cancel_skip", 2),

    /** Creates a new alarm, switched on. */
    ALARM_CREATE("alarm.create", 3),

    /** Changes the given fields of an alarm, and only those. */
    ALARM_UPDATE("alarm.update", 3),

    /** Deletes an alarm. */
    ALARM_DELETE("alarm.delete", 3),

    /** Snoozes the alarm that runs. */
    RUN_SNOOZE("run.snooze", 4),

    /** Ends the light before the alarm rings, which still rings. */
    RUN_END_LIGHT("run.end_light", 4),

    /** Stops the alarm that runs. With a dismiss task, the task is requested on the phone instead. */
    RUN_STOP("run.stop", 4),
    ;

    /** Whether the operation changes something, which counts for the rate limit and is refused for locked alarms. */
    val isChanging: Boolean get() = group != 1

    /** Whether the operation names an existing alarm in `alarmId`. */
    val needsAlarmId: Boolean get() = group != 1 && this != ALARM_CREATE

    companion object {
        /** The operation called [wire] in the JSON, or null for an unknown one. */
        fun fromWire(wire: String): RemoteOp? = entries.firstOrNull { it.wire == wire }
    }
}

/**
 * The fields of an alarm that `alarm.create` sets and `alarm.update` changes. A null field is not given.
 *
 * @property time The wake-up time.
 * @property days The days the alarm repeats on; empty for a one-time alarm.
 * @property name The name of the alarm.
 * @property light Whether the screen light runs before the alarm.
 * @property leadMinutes How many minutes the light starts before the alarm.
 */
data class AlarmFields(
    val time: LocalTime? = null,
    val days: Set<DayOfWeek>? = null,
    val name: String? = null,
    val light: Boolean? = null,
    val leadMinutes: Int? = null,
) {
    /** Whether no field is given. */
    val isEmpty: Boolean get() = time == null && days == null && name == null && light == null && leadMinutes == null
}

/**
 * One command from the remote control, already checked for its form.
 *
 * @property id The ID the client chose, unique per command, used for replay protection, approval and undo.
 * @property op What to do.
 * @property alarmId The alarm the command is about, or null for the reading operations and [RemoteOp.ALARM_CREATE].
 * @property fields The alarm fields of [RemoteOp.ALARM_CREATE] and [RemoteOp.ALARM_UPDATE], otherwise empty.
 * @property issuedAt When the server issued the command, in epoch milliseconds.
 * @property expiresAt After when the command must not run any more, in epoch milliseconds.
 * @property client Who sent the command, such as `claude`.
 * @property targetId The command that [RemoteOp.COMMAND_STATUS] asks about, otherwise null.
 */
data class RemoteCommand(
    val id: String,
    val op: RemoteOp,
    val alarmId: Long?,
    val fields: AlarmFields,
    val issuedAt: Long,
    val expiresAt: Long,
    val client: String,
    val targetId: String? = null,
)

/** The outcome of a command, see `docs/remote-protocol.md`. */
enum class RemoteStatus(val wire: String) {
    /** The command ran. */
    DONE("done"),

    /** The command was refused, [RemoteResult.reason] tells why. Nothing changed. */
    REFUSED("refused"),

    /** The command waits for a tap on the phone, see [GuardWindow][de.sununtouch.smartsunrise.domain.GuardWindow]. */
    WAITING_FOR_PHONE("waiting_for_phone"),

    /** The alarm has a dismiss task, which is requested on the phone. The alarm rings until it is solved. */
    TASK_ON_PHONE("task_on_phone"),

    /** The command failed inside the app. The alarm stays as it was. */
    FAILED("failed"),

    /** Set only by the server: the phone did not fetch the command. */
    NOT_REACHED("not_reached"),

    /** Set only by the server: the command expired before the phone fetched it. */
    EXPIRED("expired"),
    ;

    companion object {
        /** The status called [wire], or null for an unknown one. */
        fun fromWire(wire: String): RemoteStatus? = entries.firstOrNull { it.wire == wire }
    }
}

/** Why a command was refused. */
enum class RefusalReason(val wire: String) {
    /** The group of the operation is switched off in the settings. */
    GROUP_DISABLED("group_disabled"),

    /** The alarm is locked against changes. */
    LOCKED("locked"),

    /** The command arrived after its `expiresAt`. */
    EXPIRED("expired"),

    /** A command with this ID was already seen. */
    REPLAY("replay"),

    /** Too many changing commands in the last hour. */
    RATE_LIMITED("rate_limited"),

    /** The command is not well-formed. */
    INVALID("invalid"),

    /** No alarm has the given ID. */
    UNKNOWN_ALARM("unknown_alarm"),

    /** The named alarm does not run (any more). */
    NOT_RUNNING("not_running"),

    /** `alarm.skip_next`: the run that was the next one when the command was sent is over. */
    RUN_PASSED("run_passed"),

    /** `alarm.skip_next` of an alarm that is switched off, so there is no run to skip. */
    ALARM_OFF("alarm_off"),

    /** `alarm.skip_next` of a one-time alarm, which has no run after the next one: `alarm.disable` calls it off. */
    ONE_TIME("one_time"),

    /** `issuedAt` lies too far ahead of the clock of the phone, see [RemoteCommandExecutor.MAX_CLOCK_SKEW]. */
    CLOCK_SKEW("clock_skew"),

    /** `run.snooze` of an alarm that cannot snooze (any more), or that has not rung yet. */
    CANNOT_SNOOZE("cannot_snooze"),

    /** `run.snooze` of an alarm that snoozes already. The snooze is not moved on. */
    ALREADY_SNOOZING("already_snoozing"),

    /** `run.end_light` while the run has no light on, or none any more. */
    NO_LIGHT("no_light"),

    /** A command that waited for a tap on the phone was rejected there. */
    REJECTED("rejected"),

    /** A command that waited for a tap on the phone got none within [RemoteCommandExecutor.APPROVAL_VALIDITY]. */
    APPROVAL_TIMEOUT("approval_timeout"),

    /** `command.status` asks about a command the log does not know (any more). */
    UNKNOWN_COMMAND("unknown_command"),
    ;

    companion object {
        /** The reason called [wire], or null for an unknown one. */
        fun fromWire(wire: String): RefusalReason? = entries.firstOrNull { it.wire == wire }
    }
}

/**
 * The answer to one command.
 *
 * @property id The ID of the command, or an empty string when it could not be read.
 * @property reason Why the command was refused, only for [RemoteStatus.REFUSED].
 * @property snapshot The state after the command, or null when it could not be read.
 * @property outcome For `command.status`: the latest outcome of the command it asks about, otherwise null.
 */
data class RemoteResult(
    val id: String,
    val status: RemoteStatus,
    val reason: RefusalReason? = null,
    val snapshot: RemoteSnapshot? = null,
    val outcome: CommandOutcome? = null,
)

/**
 * The latest outcome of an earlier command, as `command.status` reports it.
 *
 * @property commandId The ID of the command asked about.
 * @property status Its latest status: `waiting_for_phone` while it waits, then the outcome of the tap or the timeout.
 * @property reason Why it was refused, only for [RemoteStatus.REFUSED].
 * @property at When that outcome came about, in epoch milliseconds.
 */
data class CommandOutcome(
    val commandId: String,
    val status: RemoteStatus,
    val reason: RefusalReason?,
    val at: Long,
)

/**
 * The next run of an alarm in a snapshot, in epoch milliseconds.
 *
 * @property lightStart When the screen light starts, or null without one.
 * @property alarmTime When the alarm rings.
 */
data class SnapshotNextRun(val lightStart: Long?, val alarmTime: Long)

/**
 * One alarm in a snapshot.
 *
 * @property time The wake-up time as `HH:MM`.
 * @property days The repeat days, Monday = 1.
 * @property skippedDate The skipped day as `YYYY-MM-DD`, or null.
 * @property lock `NONE`, `DELETE` or `FULL`.
 * @property nextRun The next run, or null when the alarm is off.
 */
data class SnapshotAlarm(
    val id: Long,
    val name: String,
    val time: String,
    val days: List<Int>,
    val enabled: Boolean,
    val skippedDate: String?,
    val lock: String,
    val leadMinutes: Int,
    val light: Boolean,
    val hasTask: Boolean,
    val nextRun: SnapshotNextRun?,
)

/**
 * The run in progress in a snapshot.
 *
 * @property phase `LIGHT`, `RINGING` or `SNOOZED`.
 * @property snoozeUntil Until when it snoozes, in epoch milliseconds, or null.
 * @property taskRequired Whether stopping needs the dismiss task.
 */
data class SnapshotRun(
    val alarmId: Long,
    val phase: String,
    val snoozeCount: Int,
    val snoozeUntil: Long?,
    val taskRequired: Boolean,
)

/**
 * The state of all alarms at [takenAt], in epoch milliseconds.
 *
 * @property run The run in progress, or null.
 */
data class RemoteSnapshot(
    val alarms: List<SnapshotAlarm>,
    val run: SnapshotRun?,
    val takenAt: Long,
)

/** What came of [RemoteCommandExecutor.undo]. */
enum class UndoResult {
    /** The alarm is back as it was before the command. */
    UNDONE,

    /** The alarm was changed or deleted after the command, so nothing was undone, as that change would be lost. */
    CHANGED_SINCE,

    /** Nothing was undone: the command can no longer be undone, or an error came up. */
    FAILED,
}

/**
 * A change by the remote control that went through and can be undone, for the notification that tells about it.
 *
 * @property commandId The command, which [RemoteCommandExecutor.undo] takes.
 * @property client Who sent it, such as `claude`.
 * @property before The alarm before the change; null for a created alarm.
 * @property after The alarm after the change; null for a deleted one.
 * @property undoUntil Until when, in milliseconds since 1970, the change can be undone.
 * @property runDate For [RemoteOp.ALARM_SKIP_NEXT]: the day of the run that no longer rings. [after] alone cannot tell it, as
 *   stopping a run or a snooze leaves an earlier or later skipped day as it is.
 */
data class RemoteChange(
    val commandId: String,
    val client: String,
    val op: RemoteOp,
    val before: Alarm?,
    val after: Alarm?,
    val undoUntil: Long,
    val runDate: LocalDate? = null,
)
