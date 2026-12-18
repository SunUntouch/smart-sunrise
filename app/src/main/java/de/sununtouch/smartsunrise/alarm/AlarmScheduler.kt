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
    /** Plans [run], replacing any run already planned for the same alarm. */
    fun schedule(run: ScheduledRun)

    /** Removes the planned run of the alarm with the given ID. */
    fun cancel(alarmId: Long)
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
 */
class SystemAlarmScheduler(private val context: Context) : AlarmScheduler {

    private val alarmManager = context.getSystemService(AlarmManager::class.java)

    override fun schedule(run: ScheduledRun) {
        cancel(run.alarmId)
        AppLog.i("AlarmScheduler", "Planned alarm ${run.alarmId} for ${run.wake.wakeAt}, starting at ${run.wake.triggerAt}")

        setAlarmClock(run.wake.wakeAt.toEpochMilli(), triggerIntent(run, KIND_WAKE))
        if (run.wake.triggerAt != run.wake.wakeAt) {
            setExactWhileIdle(run.wake.triggerAt.toEpochMilli(), triggerIntent(run, KIND_START))
        }
    }

    override fun cancel(alarmId: Long) {
        for (kind in listOf(KIND_START, KIND_WAKE)) {
            val intent = PendingIntent.getBroadcast(
                context,
                0,
                baseIntent(alarmId, kind),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            ) ?: continue
            alarmManager.cancel(intent)
            intent.cancel()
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
    }
}
