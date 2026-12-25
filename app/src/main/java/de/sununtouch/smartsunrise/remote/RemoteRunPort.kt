package de.sununtouch.smartsunrise.remote

import android.content.Context
import de.sununtouch.smartsunrise.alarm.AlarmRunStore
import de.sununtouch.smartsunrise.alarm.SunriseService
import de.sununtouch.smartsunrise.data.AppLog

/**
 * The run in progress as the remote control sees it.
 *
 * @property phase [LIGHT], [RINGING] or [SNOOZED]. A snooze that keeps its light on may show as [LIGHT], as only the
 *   stored alarm tells it apart.
 */
data class CurrentRun(val alarmId: Long, val phase: String) {
    companion object {
        /** Before the ringing, also when the light has been ended or there is only a sound. */
        const val LIGHT = "LIGHT"

        /** The alarm rings. */
        const val RINGING = "RINGING"

        /** The alarm rang and rings again after the snooze. */
        const val SNOOZED = "SNOOZED"
    }
}

/** The narrow way of the remote control to the run in progress, which tests replace. */
interface RemoteRunPort {
    /** The run in progress, or null when no alarm runs. A snooze in the dark counts as running. */
    fun currentRun(): CurrentRun?

    /** Snoozes the run of [alarmId], like [SunriseService.ACTION_SNOOZE]. */
    fun snooze(alarmId: Long)

    /**
     * Ends the light of the run of [alarmId], like [SunriseService.ACTION_END_LIGHT]; the alarm still rings. Nothing
     * happens if another alarm runs by then.
     */
    fun endLight(alarmId: Long)

    /**
     * Stops the run of [alarmId], like [SunriseService.ACTION_STOP]. An alarm with a dismiss task opens the task instead,
     * as `ACTION_DISMISS_ALARM` does in `AlarmClockIntentActivity`.
     */
    fun stop(alarmId: Long)
}

/** Reaches the [SunriseService] through its actions, with the state that [runStore] publishes. */
class SunriseRemoteRunPort(private val context: Context, private val runStore: AlarmRunStore) : RemoteRunPort {
    override fun currentRun(): CurrentRun? {
        val alarmId = runStore.runningAlarmId.value ?: return null
        val active = runStore.activeRun.value?.takeIf { it.alarmId == alarmId }
        val phase = when {
            runStore.darkSnoozeAlarmId == alarmId -> CurrentRun.SNOOZED
            // Nothing is published once the light has been ended, but the alarm still has to ring (smart-sunrise#160).
            active == null -> CurrentRun.LIGHT
            else -> active.phase.name
        }
        return CurrentRun(alarmId, phase)
    }

    override fun snooze(alarmId: Long) = send { SunriseService.snooze(context, alarmId) }

    override fun endLight(alarmId: Long) = send { SunriseService.endLight(context, alarmId) }

    override fun stop(alarmId: Long) = send { SunriseService.stop(context, alarmId) }

    private fun send(action: () -> Unit) {
        try {
            action()
        } catch (e: IllegalStateException) {
            // Not allowed from the background, but then the service is not running either.
            AppLog.w("RemoteRunPort", "Could not reach the run", e)
        }
    }
}
