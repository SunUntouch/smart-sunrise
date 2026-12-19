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

    /**
     * The class name of the manifest entry [alias]: the namespace, which the manifest resolves `.alarm.<alias>` against.
     * It must not come from `Context.packageName`, which a debug build extends by `.debug`, nor from the package of this
     * class, which R8 renames in a release build (this object became `ho0` in the default package).
     */
    fun aliasClassName(alias: String): String = "de.sununtouch.smartsunrise.alarm.$alias"

    /** Enables the entries whose kind of request [requests] allows and disables the others, where that changes anything. */
    fun apply(context: Context, requests: ExternalRequests) {
        mapOf(
            "SetAlarmRequest" to requests.setsAlarms,
            "SetTimerRequest" to requests.setsTimers,
            "ShowRequest" to requests.shows,
            "RingingRequest" to requests.stopsRinging,
        ).forEach { (alias, isOn) ->
            val component = ComponentName(context, aliasClassName(alias))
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
