package de.sununtouch.smartsunrise.alarm

import android.content.Context
import de.sununtouch.smartsunrise.data.AppLog
import java.time.Instant

/** Lets the [AlarmController] end a run that is in progress when its alarm is called off. */
interface RunControl {
    /**
     * Whether a run of the alarm is in progress right now. A snooze in the dark does not count, as calling the alarm
     * off ends it without asking for the task, see [abandonSnooze].
     */
    fun isRunning(alarmId: Long): Boolean

    /** Asks the run in progress to stop. An alarm with a dismiss task still asks for it first. */
    fun stop(alarmId: Long)

    /**
     * Drops a snooze of the alarm that waits in the service, without settling it, as the alarm was changed and its
     * stored state already tells what comes next. Does nothing for a run that does not snooze.
     */
    fun abandonSnooze(alarmId: Long) = Unit

    /**
     * Tells the run of the alarm that its time or days were changed and that it now rings at [nextWakeAt]. A run still
     * before its ringing ends, after the task if the alarm has one. A ringing one goes on, and so does the run of
     * [nextWakeAt] itself. Does nothing for an alarm without a run.
     */
    fun alarmMoved(alarmId: Long, nextWakeAt: Instant) = Unit

    companion object {
        /** For places without a running service, such as tests. */
        val NONE = object : RunControl {
            override fun isRunning(alarmId: Long) = false

            override fun stop(alarmId: Long) = Unit
        }
    }
}

/** Reaches the run of the [SunriseService] by its published state. */
internal class SunriseRunControl(private val context: Context, private val runStore: AlarmRunStore) : RunControl {
    override fun isRunning(alarmId: Long) =
        runStore.runningAlarmId.value == alarmId && runStore.darkSnoozeAlarmId != alarmId

    override fun stop(alarmId: Long) {
        try {
            SunriseService.stop(context, alarmId)
        } catch (e: IllegalStateException) {
            // Not allowed from the background, but then the service is not running either.
            AppLog.w("RunControl", "Could not stop the run of alarm $alarmId", e)
        }
    }

    override fun abandonSnooze(alarmId: Long) {
        if (runStore.runningAlarmId.value != alarmId) return
        try {
            SunriseService.abandonSnooze(context, alarmId)
        } catch (e: IllegalStateException) {
            // The service checks the stored alarm again before it rings, so this only comes later.
            AppLog.w("RunControl", "Could not drop the snooze of alarm $alarmId", e)
        }
    }

    override fun alarmMoved(alarmId: Long, nextWakeAt: Instant) {
        // The run of this alarm may also wait behind another one, which only the service knows.
        if (runStore.runningAlarmId.value == null) return
        try {
            SunriseService.alarmMoved(context, alarmId, nextWakeAt)
        } catch (e: IllegalStateException) {
            // The run then rings at the old time as well, and the new time stays planned.
            AppLog.w("RunControl", "Could not tell the run of alarm $alarmId about its new time", e)
        }
    }
}
