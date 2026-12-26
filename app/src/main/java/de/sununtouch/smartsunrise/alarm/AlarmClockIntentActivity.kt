package de.sununtouch.smartsunrise.alarm

import android.content.Intent
import android.database.sqlite.SQLiteException
import android.os.Bundle
import android.provider.AlarmClock
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import de.sununtouch.smartsunrise.AppContainer
import de.sununtouch.smartsunrise.MainActivity
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.SmartSunriseApplication
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.domain.AlarmRequest
import de.sununtouch.smartsunrise.domain.CountdownTimer
import de.sununtouch.smartsunrise.ui.ROUTE_LIST
import de.sununtouch.smartsunrise.ui.ROUTE_TIMER
import de.sununtouch.smartsunrise.ui.newAlarmRoute
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.io.IOException
import java.util.Date

/**
 * Takes the requests of other apps and voice assistants through the [AlarmClock] intents, as Android has no role for a
 * default alarm app. It shows nothing of its own: it acts, tells what it did in a short message, and opens the app where
 * that is asked for.
 *
 * Stopping and snoozing only reach an alarm or timer that rings already or snoozes, so that a request can never switch off
 * one that is still to come. During the light, a stop ends only the light, like its button, and the alarm still rings
 * (smart-sunrise#168).
 */
class AlarmClockIntentActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as SmartSunriseApplication).container
        val request = intent
        AppLog.i(TAG, "Received ${request.action}")
        lifecycleScope.launch {
            try {
                handle(container, request)
            } catch (e: IOException) {
                AppLog.e(TAG, "Could not handle ${request.action}", e)
            } catch (e: SQLiteException) {
                AppLog.e(TAG, "Could not handle ${request.action}", e)
                say(getString(R.string.save_failed))
            } catch (e: RuntimeException) {
                AppLog.e(TAG, "Could not handle ${request.action}", e)
            }
            finish()
        }
    }

    private suspend fun handle(container: AppContainer, request: Intent) {
        when (request.action) {
            AlarmClock.ACTION_SET_ALARM -> setAlarm(container, request)
            AlarmClock.ACTION_SHOW_ALARMS -> open(ROUTE_LIST)
            AlarmClock.ACTION_SET_TIMER -> setTimer(container, request)
            AlarmClock.ACTION_SHOW_TIMERS -> open(ROUTE_TIMER)
            AlarmClock.ACTION_DISMISS_ALARM -> dismissAlarm(container.alarmRunStore)
            AlarmClock.ACTION_SNOOZE_ALARM -> snoozeAlarm(container.alarmRunStore)
            AlarmClock.ACTION_DISMISS_TIMER -> dismissTimer(container)
        }
    }

    /** Switches on an alarm that is already what is asked for, as asking twice should not make two alarms. */
    private suspend fun setAlarm(container: AppContainer, request: Intent) {
        val behavior = container.settingsRepository.settings.first().externalRequests
        val alarmRequest = AlarmRequest.of(
            hour = request.intExtraOrNull(AlarmClock.EXTRA_HOUR),
            minutes = request.intExtraOrNull(AlarmClock.EXTRA_MINUTES),
            message = request.getStringExtra(AlarmClock.EXTRA_MESSAGE),
            calendarDays = request.getIntegerArrayListExtra(AlarmClock.EXTRA_DAYS),
            withLight = behavior.alarmsWithLight,
        )
        if (alarmRequest == null || !behavior.skipsEditor || !request.getBooleanExtra(AlarmClock.EXTRA_SKIP_UI, false)) {
            open(newAlarmRoute(alarmRequest))
            return
        }
        val existing = container.alarmRepository.alarms.first().firstOrNull(alarmRequest::matches)
        val time = alarmRequest.time.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
        if (existing != null) {
            // Asked for this time explicitly, so it rings at the next such time, even after a run stopped during its light.
            container.alarmController.setEnabled(existing.id, true, afresh = true)
            say(getString(R.string.external_alarm_on, time))
        } else {
            container.alarmController.create(alarmRequest.toAlarm())
            say(getString(R.string.external_alarm_set, time))
        }
    }

    /**
     * The app shows one timer for now, so a running one is never replaced by a request. A message, such as "Pizza" from
     * a voice assistant, becomes its label (smart-sunrise#94).
     */
    private suspend fun setTimer(container: AppContainer, request: Intent) {
        val seconds = request.intExtraOrNull(AlarmClock.EXTRA_LENGTH)?.takeIf { it in 1..MAX_TIMER_SECONDS }
        val skipsUi = request.getBooleanExtra(AlarmClock.EXTRA_SKIP_UI, false)
        if (seconds == null) {
            open(ROUTE_TIMER)
            return
        }
        val repository = container.settingsRepository
        val settings = repository.settings.first()
        val now = System.currentTimeMillis()
        if (settings.timers.any { !it.isTooLateAt(now) }) {
            say(getString(R.string.external_timer_busy))
            open(ROUTE_TIMER)
            return
        }
        val millis = seconds * MILLIS_PER_SECOND
        repository.setTimers(listOf(CountdownTimer.start(now, millis, now, request.getStringExtra(AlarmClock.EXTRA_MESSAGE))))
        repository.setTimerRecents(CountdownTimer.withRecent(settings.timerRecents, millis))
        say(getString(R.string.external_timer_set, DateUtils.formatElapsedTime(seconds.toLong())))
        if (!skipsUi) open(ROUTE_TIMER)
    }

    /**
     * Stops the alarm that rings or snoozes, after its task if it has one. Before the ringing, it only ends the light. The
     * request names the alarm, so that it does nothing to the next run if the running one has just ended (smart-sunrise#63).
     */
    private fun dismissAlarm(runStore: AlarmRunStore) {
        // Also a snooze in the dark, which has no alarm screen but still runs.
        val alarmId = runStore.runningAlarmId.value
        val status = runStore.runningAlarm.value?.takeIf { it.alarmId == alarmId }?.status
        when {
            alarmId != null && runStore.hasRung(alarmId) -> SunriseService.stop(this, alarmId)
            // Between two steps of a run, such as right after its end, there is neither a light nor a time to tell.
            alarmId == null || status == null -> say(getString(R.string.external_nothing_ringing))
            else -> {
                // Also with the light off already, as a sound before the alarm may still play.
                SunriseService.endLight(this, alarmId)
                val time = DateFormat.getTimeFormat(this).format(Date.from(status.countsTo))
                say(getString(R.string.notification_run_light_ended, time))
            }
        }
    }

    /** Snoozes the alarm that rings. One that has not rung yet stays as it is, with its light. */
    private fun snoozeAlarm(runStore: AlarmRunStore) {
        val alarmId = runStore.runningAlarmId.value
        if (alarmId != null && runStore.hasRung(alarmId)) {
            SunriseService.snooze(this, alarmId)
        } else {
            say(getString(R.string.external_nothing_ringing))
        }
    }

    private suspend fun dismissTimer(container: AppContainer) {
        val now = System.currentTimeMillis()
        if (container.settingsRepository.settings.first().timers.none { it.hasEndedAt(now) && !it.isTooLateAt(now) }) {
            say(getString(R.string.external_no_timer_ringing))
            return
        }
        startService(TimerRingService.stopIntent(this))
    }

    private fun open(route: String) {
        startActivity(
            Intent(this, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_OPEN_ROUTE, route)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        )
    }

    private fun say(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }

    private fun Intent.intExtraOrNull(name: String): Int? = if (hasExtra(name)) getIntExtra(name, 0) else null

    private companion object {
        const val TAG = "AlarmClockIntent"
        const val MILLIS_PER_SECOND = 1000L
        const val MAX_TIMER_SECONDS = 24 * 60 * 60
    }
}
