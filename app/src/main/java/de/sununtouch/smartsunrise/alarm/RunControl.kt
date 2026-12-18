package de.sununtouch.smartsunrise.alarm

import android.content.Context
import de.sununtouch.smartsunrise.data.AppLog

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
}
