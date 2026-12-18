package de.sununtouch.smartsunrise.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Receives the system alarm of a run and hands it to the foreground service. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val run = intent.getRun() ?: return
        SunriseService.startRun(context, run)
    }
}
