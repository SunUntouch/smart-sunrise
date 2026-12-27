package de.sununtouch.smartsunrise.alarm

import android.os.Looper
import de.sununtouch.smartsunrise.SmartSunriseApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.robolectric.Shadows.shadowOf

private const val ROUNDS = 3
private const val STEP_MILLIS = 5L
private const val TIMEOUT_NANOS = 8_000_000_000L

/**
 * Waits until no change of an alarm runs any more. Call it at the end of every test that runs [SunriseService], after
 * destroying the service.
 *
 * The service plans on the main thread and goes on with that after its end. Robolectric empties the queue of that thread
 * after a test, which never happens on a device. A change that still waits there then never goes on and keeps the lock of
 * [AlarmController], which is one for the whole process: every later test that plans waits for it in vain
 * (smart-sunrise#197).
 */
internal fun SmartSunriseApplication.finishPlanning() {
    val end = System.nanoTime() + TIMEOUT_NANOS
    // The lock goes to the waiting changes in turn. The further rounds are for one that only asks for it after another.
    repeat(ROUNDS) {
        val turn = CoroutineScope(Dispatchers.Main).launch { container.alarmController.withoutOtherChanges { } }
        while (!turn.isCompleted) {
            if (System.nanoTime() > end) throw AssertionError("A change of an alarm does not end, or an earlier test left one behind")
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(STEP_MILLIS)
        }
    }
}
