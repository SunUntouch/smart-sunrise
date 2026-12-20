package de.sununtouch.smartsunrise.bridge

import android.content.ContentResolver
import androidx.core.net.toUri

/** The way into the Smart Sunrise app: its provider `RemoteControlProvider` (see `docs/remote-protocol.md`). */
interface AppGateway {
    /**
     * Hands the command JSON [command] to the app unchanged and returns its result JSON, or null when the app gave none.
     * Throws when the app cannot be reached (not installed, permission missing, certificate not allowed).
     */
    fun execute(command: String): String?

    /** Reads the state of all alarms: a result JSON with `id` `""`, or null. Throws like [execute]. */
    fun snapshot(): String?
}

/**
 * The real [AppGateway] over `ContentResolver.call()`. The provider runs in the process of the app, which Android
 * starts for the call if needed.
 *
 * @param appId the package of the app, `BuildConfig.TARGET_APP_ID` by default.
 */
class ContentResolverAppGateway(
    private val resolver: ContentResolver,
    appId: String = BridgeNames.targetAppId,
) : AppGateway {
    private val uri = "content://${BridgeNames.authority(appId)}".toUri()

    override fun execute(command: String): String? = call(BridgeNames.METHOD_EXECUTE, command)

    override fun snapshot(): String? = call(BridgeNames.METHOD_SNAPSHOT, null)

    private fun call(method: String, arg: String?): String? {
        // call(Uri, ...) exists from API 11, the overload with an authority only from API 29.
        val answer = resolver.call(uri, method, arg, null)
            ?: throw IllegalStateException("provider of the app not found")
        return answer.getString(BridgeNames.KEY_RESULT)
    }
}
