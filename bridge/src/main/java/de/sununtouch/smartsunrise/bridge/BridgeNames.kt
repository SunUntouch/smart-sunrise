package de.sununtouch.smartsunrise.bridge

/**
 * Names shared with the Smart Sunrise app and the server, see `docs/remote-protocol.md`.
 *
 * Everything that belongs to the app is built from [targetAppId], the app package of the same build type
 * (`BuildConfig.TARGET_APP_ID`), never from the package of the bridge itself: a debug bridge then reaches only the debug
 * app (smart-sunrise#82). The action names are fixed strings, as the app and the server send them unchanged in every
 * build.
 */
object BridgeNames {
    /** The package of the app this bridge serves. */
    val targetAppId: String get() = BuildConfig.TARGET_APP_ID

    /** The authority of the provider of the app with the package [appId]. */
    fun authority(appId: String = targetAppId): String = "$appId.remote"

    /** The signature permission of the remote control of the app with the package [appId]. */
    fun remoteControlPermission(appId: String = targetAppId): String = "$appId.permission.REMOTE_CONTROL"

    /** The poke of the server (through Home Assistant): fetch the waiting commands. Carries no command. */
    const val ACTION_POLL = "de.sununtouch.smartsunrise.bridge.action.POLL"

    /** From the app: an alarm or the run changed. */
    const val ACTION_CHANGED = "de.sununtouch.smartsunrise.bridge.action.CHANGED"

    /** From the app: a waiting command was approved or rejected on the phone, see [EXTRA_COMMAND_ID]. */
    const val ACTION_CONFIRMED = "de.sununtouch.smartsunrise.bridge.action.CONFIRMED"

    /** The ID of the command of [ACTION_CONFIRMED], a String. */
    const val EXTRA_COMMAND_ID = "commandId"

    /** Provider method: run the command JSON given as `arg`. */
    const val METHOD_EXECUTE = "execute"

    /** Provider method: read the state of all alarms. */
    const val METHOD_SNAPSHOT = "snapshot"

    /** The bundle key of the result JSON in the answer of the provider. */
    const val KEY_RESULT = "result"
}
