package de.sununtouch.smartsunrise.alarm

import android.content.Intent
import android.database.sqlite.SQLiteException
import android.os.Bundle
import android.provider.AlarmClock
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

/**
 * Takes the requests of other apps and voice assistants through the [AlarmClock] intents, as Android has no role for a
 * default alarm app. It shows nothing of its own: it acts, tells what it did in a short message, and opens the app where
 * that is asked for.
 *
 * Stopping and snoozing only reach an alarm or timer that rings already, so that a request can never switch off one
 * that is still to come.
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
            AlarmClock.ACTION_DISMISS_ALARM -> commandRingingAlarm(container, SunriseService.ACTION_STOP)
            AlarmClock.ACTION_SNOOZE_ALARM -> commandRingingAlarm(container, SunriseService.ACTION_SNOOZE)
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
     * Stops or snoozes the alarm that runs. The request names that alarm, so that it does nothing to the next run if the
     * running one has just ended (smart-sunrise#63).
     */
    private fun commandRingingAlarm(container: AppContainer, action: String) {
        // Also a snooze in the dark, which has no alarm screen but still runs.
        val alarmId = container.alarmRunStore.runningAlarmId.value
        if (alarmId == null) {
            say(getString(R.string.external_nothing_ringing))
            return
        }
        if (action == SunriseService.ACTION_STOP) SunriseService.stop(this, alarmId) else SunriseService.snooze(this, alarmId)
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
