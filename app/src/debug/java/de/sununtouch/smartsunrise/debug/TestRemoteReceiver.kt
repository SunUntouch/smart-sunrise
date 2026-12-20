package de.sununtouch.smartsunrise.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import de.sununtouch.smartsunrise.SmartSunriseApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Runs one remote control command through the executor of the app, as the bridge would hand it over, for device tests
 * and the pictures of the manual without a bridge and a server (smart-sunrise#100):
 *
 * ```
 * adb shell am broadcast -n de.sununtouch.smartsunrise.debug/de.sununtouch.smartsunrise.debug.TestRemoteReceiver \
 *     --es op alarm.disable --ei alarmId 1 --es client claude
 * ```
 *
 * The receiver fills in a new ID and the times from the clock of the device, so the command goes through every check
 * of the executor like one from the server: the groups must be switched on, and the guard window, the notifications
 * with "Undo" and the log work as usual. Only operations whose arguments are just `alarmId` (or none) are offered.
 */
class TestRemoteReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val executor = (context.applicationContext as SmartSunriseApplication).container.remoteCommandExecutor
        val now = System.currentTimeMillis()
        val command = JSONObject()
            .put("id", "test-$now")
            .put("op", intent.getStringExtra("op") ?: "state.snapshot")
            .put("issuedAt", now)
            .put("expiresAt", now + COMMAND_TTL_MS)
            .put("client", intent.getStringExtra("client") ?: "claude")
        if (intent.hasExtra("alarmId")) {
            command.put("args", JSONObject().put("alarmId", intent.getIntExtra("alarmId", 0)))
        }
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val result = executor.execute(command.toString())
                Log.i(TAG, "Command ${result.id}: ${result.status} ${result.reason ?: ""}")
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        const val TAG = "TestRemoteReceiver"

        /** Well within the 90 s the protocol allows. */
        const val COMMAND_TTL_MS = 60_000L
    }
}
