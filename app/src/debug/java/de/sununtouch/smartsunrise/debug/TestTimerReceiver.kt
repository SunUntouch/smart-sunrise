package de.sununtouch.smartsunrise.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import de.sununtouch.smartsunrise.SmartSunriseApplication
import de.sununtouch.smartsunrise.alarm.TimerRingService
import de.sununtouch.smartsunrise.domain.CountdownTimer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Sets a real timer within seconds, or stops a ringing one, for device tests that nobody has to attend:
 *
 * ```
 * adb shell am broadcast -n de.sununtouch.smartsunrise.debug/de.sununtouch.smartsunrise.debug.TestTimerReceiver --ei timerIn 20 --ei volume 0
 * adb shell am broadcast -n de.sununtouch.smartsunrise.debug/de.sununtouch.smartsunrise.debug.TestTimerReceiver --ez stop true --ei volume 70
 * ```
 *
 * The volume is the normal setting of the timers, so it stays until it is set again.
 */
class TestTimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val repository = (context.applicationContext as SmartSunriseApplication).container.settingsRepository
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (intent.hasExtra("volume")) repository.setTimerVolume(intent.getIntExtra("volume", 0))
                if (intent.getBooleanExtra("stop", false)) {
                    context.startService(TimerRingService.stopIntent(context))
                } else {
                    val now = System.currentTimeMillis()
                    val millis = intent.getIntExtra("timerIn", 30) * 1_000L
                    repository.setTimers(listOf(CountdownTimer.start(now, millis, now)))
                    Log.i(TAG, "Set test timer $now for $millis ms")
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        const val TAG = "TestTimerReceiver"
    }
}
