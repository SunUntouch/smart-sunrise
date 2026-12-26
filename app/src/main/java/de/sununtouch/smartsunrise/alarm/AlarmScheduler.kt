package de.sununtouch.smartsunrise.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.MainActivity
import de.sununtouch.smartsunrise.domain.ScheduledRun

/** Plans runs with the system. An interface, so that the tests of the alarm logic can do without the system. */
interface AlarmScheduler {
    /** Plans [run], replacing any run already planned for the same alarm, with its follow-up. */
    fun schedule(run: ScheduledRun)

    /** Removes the planned run of the alarm with the given ID, with its follow-up. */
    fun cancel(alarmId: Long)

    /**
     * Plans [run] beside the planned run of the same alarm, as the one that comes after it. It is the safety net for a
     * run whose process dies before it could plan the next one, see [AlarmController.onRunStarted].
     */
    fun scheduleFollowUp(run: ScheduledRun) = Unit
}

/**
 * Plans runs with the system [AlarmManager].
 *
 * A run with a light phase uses two system alarms of different kinds:
 * - The wake-up time is an alarm clock ([AlarmManager.setAlarmClock]). Only this one is the "next alarm"
 *   that the lock screen, quick settings, clock widgets and apps such as the Home Assistant companion
 *   see, so they show when the user really wakes up and not when the light starts.
 * - The start of the light phase is an exact alarm allowed while idle
 *   ([AlarmManager.setExactAndAllowWhileIdle]). It fires in Doze too but does not count as an alarm clock.
 *
 * The wake-up alarm is also the backstop: if the start alarm comes late in Doze, or the system killed the
 * service during the light phase, it starts or restarts the run at the wake-up time at the latest.
 * A run without a light phase starts at its wake-up time and uses only the alarm clock.
 *
 * The follow-up of a run in progress uses the same two kinds with pending intents of its own, so that it can stand
 * beside the system alarms of that run.
 *
 * Each alarm and kind has exactly one pending intent, which the system keeps for as long as a system alarm holds it,
 * so that setting a system alarm again replaces the one before. Two rules keep it that way (smart-sunrise#103):
 * - Planning and cancelling run one at a time. The app plans from several threads at once, such as the replanning
 *   after an update in the background and the one of the app start on the main thread.
 * - Cancelling only takes back the system alarm and leaves the pending intent alive. A cancelled pending intent is
 *   gone for every later lookup, but a system alarm that another planning set with it a moment later stays, and no
 *   cancel can reach it any more. Seen on a phone as a second light start of the same run, and reproduced on an
 *   emulator by planning on two threads at once.
 *
 * Planning again sets the new wake-up time first and takes back what is left of the old plan after that. Setting replaces
 * the system alarm of the same kind in one step, so the alarm has one at any moment, even if the process dies in between.
 * Restoring a backup plans up to 200 alarms in a row, where that was seen on an emulator (smart-sunrise#173).
 */
class SystemAlarmScheduler(private val context: Context) : AlarmScheduler {

    private val alarmManager = context.getSystemService(AlarmManager::class.java)

    override fun schedule(run: ScheduledRun) {
        synchronized(LOCK) {
            AppLog.i("AlarmScheduler", "Planned alarm ${run.alarmId} for ${run.wake.wakeAt}, starting at ${run.wake.triggerAt}")

            val kept = setLocked(run, startKind = KIND_START, wakeKind = KIND_WAKE)
            cancelLocked(run.alarmId, PLANNED_KINDS + FOLLOW_UP_KINDS - kept)
        }
    }

    override fun scheduleFollowUp(run: ScheduledRun) {
        synchronized(LOCK) {
            AppLog.i("AlarmScheduler", "Planned the follow-up of alarm ${run.alarmId} for ${run.wake.wakeAt}")
            val kept = setLocked(run, startKind = KIND_NEXT_START, wakeKind = KIND_NEXT_WAKE)
            cancelLocked(run.alarmId, FOLLOW_UP_KINDS - kept)
        }
    }

    /**
     * On Android 12 the user can take away the permission for exact alarms, and setting one then throws. That must neither
     * end the app nor keep the alarm from being stored: the alarm list and [ExactAlarmNotification] warn, and getting the
     * permission back plans everything again, see [RescheduleReceiver] (smart-sunrise#146). An inexact alarm would be no
     * help, as Android 12 does not let one start the service that rings.
     *
     * @return The kinds that were set, so that whatever else is planned is out of date.
     */
    private fun setLocked(run: ScheduledRun, startKind: String, wakeKind: String): Set<String> {
        val kept = mutableSetOf<String>()
        try {
            setAlarmClock(run.wake.wakeAt.toEpochMilli(), triggerIntent(run, wakeKind))
            kept += wakeKind
            if (run.wake.triggerAt != run.wake.wakeAt) {
                setExactWhileIdle(run.wake.triggerAt.toEpochMilli(), triggerIntent(run, startKind))
                kept += startKind
            }
        } catch (e: SecurityException) {
            AppLog.e("AlarmScheduler", "Exact alarms are not allowed, alarm ${run.alarmId} cannot ring", e)
        }
        return kept
    }

    override fun cancel(alarmId: Long) {
        synchronized(LOCK) { cancelLocked(alarmId) }
    }

    private fun cancelLocked(alarmId: Long, kinds: List<String> = PLANNED_KINDS + FOLLOW_UP_KINDS) {
        for (kind in kinds) {
            val intent = PendingIntent.getBroadcast(
                context,
                0,
                baseIntent(alarmId, kind),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            ) ?: continue
            // Not intent.cancel(), see the class description.
            alarmManager.cancel(intent)
        }
    }

    /**
     * Alarm clocks are the most reliable kind of system alarm: the system leaves Doze for them and
     * does not limit how often they fire. The system shows the earliest of them as the next alarm,
     * so only the wake-up time uses one.
     */
    private fun setAlarmClock(triggerAtMillis: Long, operation: PendingIntent) {
        alarmManager.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAtMillis, showIntent()), operation)
    }

    /**
     * Exact alarms allowed while idle fire in Doze too, but the system may limit how often an app gets
     * them there (about once every nine minutes), which is no problem for one light start per run. They
     * are not alarm clocks, so the system does not show them as the next alarm. Should the start still
     * come late, the alarm clock at the wake-up time starts the run.
     */
    private fun setExactWhileIdle(triggerAtMillis: Long, operation: PendingIntent) {
        alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, operation)
    }

    private fun triggerIntent(run: ScheduledRun, kind: String): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        baseIntent(run.alarmId, kind).putRun(run),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** The data URI keeps the pending intents of different alarms and kinds apart. */
    private fun baseIntent(alarmId: Long, kind: String) = Intent(context, AlarmReceiver::class.java)
        .setData("smartsunrise://alarm/$alarmId/$kind".toUri())

    /** Opens the app when the user taps the alarm in the system UI. It must not trigger the alarm. */
    private fun showIntent(): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private companion object {
        const val KIND_START = "start"
        const val KIND_WAKE = "wake"
        const val KIND_NEXT_START = "next-start"
        const val KIND_NEXT_WAKE = "next-wake"
        val PLANNED_KINDS = listOf(KIND_START, KIND_WAKE)
        val FOLLOW_UP_KINDS = listOf(KIND_NEXT_START, KIND_NEXT_WAKE)

        /** One for the whole process, as every instance plans with the same system alarms. */
        val LOCK = Any()
    }
}
