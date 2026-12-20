package de.sununtouch.smartsunrise.bridge

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * The poke of the server (Home Assistant `command_broadcast_intent`, see `server/sunrise_mcp/notify.py`). Anyone may
 * send it, which is why it carries nothing and does nothing but ask for a fetch: the commands come from the paired
 * server only, and the fetches are throttled to one per 5 s.
 */
class PollReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != BridgeNames.ACTION_POLL) return
        BridgeRuntime.requestPoll(context)
    }
}

/**
 * Broadcasts of the app (`RemoteBridgeNotifier`): [BridgeNames.ACTION_CHANGED] after any change of an alarm or of the
 * run, [BridgeNames.ACTION_CONFIRMED] after an approval on the phone. The manifest lets only senders holding the
 * signature permission of the app through. Both lead to one bundled report.
 */
class AppEventReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            BridgeNames.ACTION_CHANGED -> Unit
            BridgeNames.ACTION_CONFIRMED -> {
                val commandId = intent.getStringExtra(BridgeNames.EXTRA_COMMAND_ID) ?: return
                BridgeRuntime.engine(context).addConfirmation(commandId)
            }
            else -> return
        }
        BridgeRuntime.requestReport(context)
    }
}
