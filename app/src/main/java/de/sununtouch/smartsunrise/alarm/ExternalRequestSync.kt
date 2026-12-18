package de.sununtouch.smartsunrise.alarm

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import de.sununtouch.smartsunrise.domain.ExternalRequests

/**
 * Switches the entries for the requests of other apps on and off with their settings. A switched off entry is unknown
 * to Android, so it does not offer the app for that kind of request at all, instead of offering it and then refusing.
 */
object ExternalRequestSync {

    fun apply(context: Context, requests: ExternalRequests) {
        mapOf(
            "SetAlarmRequest" to requests.setsAlarms,
            "SetTimerRequest" to requests.setsTimers,
            "ShowRequest" to requests.shows,
            "RingingRequest" to requests.stopsRinging,
        ).forEach { (alias, isOn) ->
            val component = ComponentName(context, "${context.packageName}.alarm.$alias")
            val state = if (isOn) {
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            if (context.packageManager.getComponentEnabledSetting(component) != state) {
                context.packageManager.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
            }
        }
    }
}
