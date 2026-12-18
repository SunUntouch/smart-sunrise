package de.sununtouch.smartsunrise.remote

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.domain.AppSettings
import kotlinx.coroutines.CancellationException

/**
 * The way back to the bridge app of the remote control: an explicit broadcast to [BRIDGE_PACKAGE] when an alarm or the
 * run changed ([ACTION_CHANGED]) and when a waiting command was approved or rejected on the phone ([ACTION_CONFIRMED],
 * with the ID of the command in [EXTRA_COMMAND_ID]). The broadcasts carry no state: the bridge asks the app for it with
 * `execute`. Only a receiver that holds [PERMISSION_REMOTE_CONTROL] gets them.
 *
 * Nothing is sent while group 1 (reading) of the remote control is off or the bridge is not installed. A failure is
 * logged and not repeated, as the bridge asks again by itself.
 *
 * @param send Sends the broadcast with the receiver permission; tests replace it.
 */
class RemoteBridgeNotifier(
    private val context: Context,
    private val settings: suspend () -> AppSettings,
    private val send: (Intent, String) -> Unit = { intent, permission -> context.sendBroadcast(intent, permission) },
) {
    /** Tells the bridge that an alarm or the run changed. */
    suspend fun notifyChanged() = notify(Intent(ACTION_CHANGED))

    /** Tells the bridge that the waiting command [commandId] was approved or rejected on the phone. */
    suspend fun notifyConfirmed(commandId: String) = notify(Intent(ACTION_CONFIRMED).putExtra(EXTRA_COMMAND_ID, commandId))

    private suspend fun notify(intent: Intent) {
        try {
            if (!settings().remoteGroup1Enabled || !isBridgeInstalled()) return
            send(intent.setPackage(BRIDGE_PACKAGE), PERMISSION_REMOTE_CONTROL)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Could not tell the bridge about ${intent.action}", e)
        }
    }

    private fun isBridgeInstalled(): Boolean = try {
        context.packageManager.getPackageInfo(BRIDGE_PACKAGE, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    /** Names shared with the bridge app. */
    companion object {
        private const val TAG = "RemoteBridgeNotifier"

        /** The package of the bridge app. */
        const val BRIDGE_PACKAGE = "de.sununtouch.smartsunrise.bridge"

        /** The permission of the remote control, protection level `signature`, declared in the manifest. */
        const val PERMISSION_REMOTE_CONTROL = "de.sununtouch.smartsunrise.permission.REMOTE_CONTROL"

        /** An alarm or the run changed. */
        const val ACTION_CHANGED = "de.sununtouch.smartsunrise.bridge.action.CHANGED"

        /** A waiting command was approved or rejected on the phone, see [EXTRA_COMMAND_ID]. */
        const val ACTION_CONFIRMED = "de.sununtouch.smartsunrise.bridge.action.CONFIRMED"

        /** The ID of the command of [ACTION_CONFIRMED], a String. */
        const val EXTRA_COMMAND_ID = "commandId"
    }
}
