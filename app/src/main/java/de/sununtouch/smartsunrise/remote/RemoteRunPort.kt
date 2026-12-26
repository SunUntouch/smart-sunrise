package de.sununtouch.smartsunrise.remote

import android.content.Context
import de.sununtouch.smartsunrise.alarm.ActiveRun
import de.sununtouch.smartsunrise.alarm.AlarmRunStore
import de.sununtouch.smartsunrise.alarm.RunPhase
import de.sununtouch.smartsunrise.alarm.SunriseService
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.domain.RunStatusKind

/**
 * The run in progress as the remote control sees it.
 *
 * @property phase [LIGHT], [RINGING] or [SNOOZED]. For a moment, until a new snooze that keeps its light on is stored, it
 *   may show as [LIGHT].
 * @property canEndLight Whether ending the light would do something: a light is on or still to come, or only the sound
 *   before the alarm plays. False once that was ended, while the alarm rings, and for a snooze in the dark.
 * @property canSnooze Whether the ringing run takes a snooze. The stored alarm may say otherwise, as it may have changed
 *   since the run began.
 * @property needsTask Whether stopping the run needs its dismiss task, for the same reason not by the stored alarm. Null
 *   for a moment while the run is set up and nobody knows.
 */
data class CurrentRun(
    val alarmId: Long,
    val phase: String,
    val canEndLight: Boolean = phase == LIGHT,
    val canSnooze: Boolean = true,
    val needsTask: Boolean? = null,
) {
    companion object {
        /** Before the ringing, also when the light has been ended or there is only a sound. */
        const val LIGHT = "LIGHT"

        /** The alarm rings. */
        const val RINGING = "RINGING"

        /** The alarm rang and rings again after the snooze. */
        const val SNOOZED = "SNOOZED"
    }
}

/**
 * The narrow way of the remote control to the run in progress, which tests replace. The actions return whether the
 * service was reached; what it does then follows from [currentRun], which the caller checks before.
 */
interface RemoteRunPort {
    /** The run in progress, or null when no alarm runs. A snooze in the dark counts as running. */
    fun currentRun(): CurrentRun?

    /** Snoozes the run of [alarmId], like [SunriseService.ACTION_SNOOZE]. */
    fun snooze(alarmId: Long): Boolean

    /**
     * Ends the light of the run of [alarmId], like [SunriseService.ACTION_END_LIGHT]; the alarm still rings. Nothing
     * happens if another alarm runs by then.
     */
    fun endLight(alarmId: Long): Boolean

    /**
     * Stops the run of [alarmId], like [SunriseService.ACTION_STOP]. An alarm with a dismiss task opens the task instead,
     * as `ACTION_DISMISS_ALARM` does in `AlarmClockIntentActivity`.
     */
    fun stop(alarmId: Long): Boolean
}

/** Reaches the [SunriseService] through its actions, with the state that [runStore] publishes. */
class SunriseRemoteRunPort(private val context: Context, private val runStore: AlarmRunStore) : RemoteRunPort {
    override fun currentRun(): CurrentRun? {
        val alarmId = runStore.runningAlarmId.value ?: return null
        val active = runStore.activeRun.value?.takeIf { it.alarmId == alarmId }
        val status = runStore.runningAlarm.value?.takeIf { it.alarmId == alarmId }?.status
        val phase = when {
            // First, as the status follows a moment after the ringing.
            active?.phase == RunPhase.RINGING -> CurrentRun.RINGING
            runStore.snoozingAlarmId == alarmId || runStore.darkSnoozeAlarmId == alarmId || status?.isSnoozed == true ->
                CurrentRun.SNOOZED
            // Also with nothing published, as after an ended light: the alarm still has to ring (smart-sunrise#160).
            else -> CurrentRun.LIGHT
        }
        val canEndLight = phase != CurrentRun.RINGING && canEndLight(status?.kind, active)
        return CurrentRun(
            alarmId,
            phase,
            canEndLight,
            canSnooze = active?.phase != RunPhase.RINGING || active.canSnooze,
            // Both come from the service. In the dark, only the status is there.
            needsTask = active?.dismissTask?.isEnabled ?: runStore.runningAlarm.value?.takeIf { it.alarmId == alarmId }?.needsTask,
        )
    }

    /**
     * Whether `endLight` of [SunriseService] has something to end before the ringing, which its status tells. While a
     * snooze is being stored there is none, then only what the screen shows tells whether the light stays on.
     */
    private fun canEndLight(status: RunStatusKind?, active: ActiveRun?): Boolean = when (status) {
        RunStatusKind.WAITING, RunStatusKind.LIGHT, RunStatusKind.SNOOZED_WITH_LIGHT -> true
        RunStatusKind.LIGHT_ENDED, RunStatusKind.SNOOZED, RunStatusKind.RINGING -> false
        null -> active?.timeline != null
    }

    override fun snooze(alarmId: Long) = send { SunriseService.snooze(context, alarmId) }

    override fun endLight(alarmId: Long) = send { SunriseService.endLight(context, alarmId) }

    override fun stop(alarmId: Long) = send { SunriseService.stop(context, alarmId) }

    private fun send(action: () -> Unit): Boolean = try {
        action()
        true
    } catch (e: IllegalStateException) {
        // Not allowed from the background, but then the service is not running either.
        AppLog.w("RemoteRunPort", "Could not reach the run", e)
        false
    }
}
