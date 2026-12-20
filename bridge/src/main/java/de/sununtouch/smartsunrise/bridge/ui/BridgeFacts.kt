package de.sununtouch.smartsunrise.bridge.ui

import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import de.sununtouch.smartsunrise.bridge.AppGateway
import de.sununtouch.smartsunrise.bridge.BridgeLog
import de.sununtouch.smartsunrise.bridge.BridgeNames
import de.sununtouch.smartsunrise.bridge.BridgeRuntime
import de.sununtouch.smartsunrise.bridge.BridgeState
import de.sununtouch.smartsunrise.bridge.CommandLogEntry
import de.sununtouch.smartsunrise.bridge.ContentResolverAppGateway
import de.sununtouch.smartsunrise.bridge.KeystoreTokenStore
import de.sununtouch.smartsunrise.bridge.LocalNetwork
import de.sununtouch.smartsunrise.bridge.PrefsStatusStore
import de.sununtouch.smartsunrise.bridge.ResultJson

/** Whether the remote control is switched on in Smart Sunrise, as `call("snapshot")` tells. */
enum class RemoteControlCheck {
    /** Reading (group 1) is on: the snapshot came back. */
    ON,

    /** Reading is off in the app: `refused` with `group_disabled`. */
    OFF,

    /** The app refused the bridge itself: permission or signing certificate not accepted. */
    NOT_ALLOWED,

    /** The app gave no usable answer (not installed, failed to read its state). */
    UNKNOWN,
}

/** The runtime permission `ACCESS_LOCAL_NETWORK` of Android 17. */
enum class LocalNetworkAccess {
    /** Below Android 17: the home network is open. */
    NOT_NEEDED,
    GRANTED,

    /** Not granted, or revoked: the bridge makes no request at all. */
    DENIED,
}

/** The autostart switch of Xiaomi (HyperOS, MIUI), which no public API offers. */
enum class AutostartCheck {
    /** Not a Xiaomi phone. */
    NOT_APPLICABLE,
    ALLOWED,
    BLOCKED,

    /** A Xiaomi phone whose switch could not be read; the user checks it. */
    UNKNOWN,
}

/**
 * Everything the screen of the bridge shows, read in one go off the main thread.
 *
 * @property pairedHost the host of the paired server, or null without a pairing.
 * @property lastState the outcome of the last fetch or report, and [lastStateAt] its time, or null before the first.
 * @property lastContact when the server last took a request, or null.
 * @property commands the last commands, newest first.
 * @property now epoch milliseconds when the facts were read, for "today" in the times.
 */
data class BridgeFacts(
    val pairedHost: String?,
    val localNetwork: LocalNetworkAccess,
    val batteryUnrestricted: Boolean,
    val autostart: AutostartCheck,
    val appInstalled: Boolean,
    val remoteControl: RemoteControlCheck,
    val lastState: BridgeState?,
    val lastStateAt: Long?,
    val lastContact: Long?,
    val commands: List<CommandLogEntry>,
    val now: Long,
) {
    /** These facts with the fresher [progress] of the bridge. */
    fun with(progress: BridgeProgress): BridgeFacts = copy(
        lastState = progress.lastState,
        lastStateAt = progress.lastStateAt,
        lastContact = progress.lastContact,
        commands = progress.commands,
        now = progress.now,
    )
}

/**
 * The part of [BridgeFacts] a fetch or report changes, cheap to read: no Keystore, no call into the app.
 *
 * @property now epoch milliseconds when it was read.
 */
data class BridgeProgress(
    val lastState: BridgeState?,
    val lastStateAt: Long?,
    val lastContact: Long?,
    val commands: List<CommandLogEntry>,
    val now: Long,
)

/** Where the screen gets its [BridgeFacts] from and what it can do; the real one is [AndroidBridgeFacts]. */
interface BridgeFactsSource {
    /** Reads all facts. Blocking (it asks the provider of the app): call it off the main thread. Never throws. */
    fun read(): BridgeFacts

    /** Reads only what a fetch or report changes. Blocking (files), call it off the main thread. Never throws. */
    fun readProgress(): BridgeProgress

    /** Forgets server and token, the state of the last contact and the command log. The alarms stay as they are. */
    fun unpair()

    /** Fetches the waiting commands now, through the same throttled job as a poke of the server. */
    fun requestPoll()

    /** Calls [onChange] on the main thread whenever a fetch or report ended, until the result is closed. */
    fun observe(onChange: () -> Unit): AutoCloseable
}

/** The real [BridgeFactsSource] on the stores of the bridge and the system services. */
class AndroidBridgeFacts(
    context: Context,
    private val app: AppGateway = ContentResolverAppGateway(context.applicationContext.contentResolver),
) : BridgeFactsSource {
    private val context = context.applicationContext
    private val tokenStore by lazy { KeystoreTokenStore(this.context) }
    private val statusStore by lazy { PrefsStatusStore(this.context) }

    override fun read(): BridgeFacts {
        val installed = isAppInstalled()
        return BridgeFacts(
            pairedHost = safely(null) { tokenStore.load()?.host },
            localNetwork = when {
                Build.VERSION.SDK_INT < LocalNetwork.FIRST_API -> LocalNetworkAccess.NOT_NEEDED
                LocalNetwork.isAllowed(context) -> LocalNetworkAccess.GRANTED
                else -> LocalNetworkAccess.DENIED
            },
            batteryUnrestricted = context.getSystemService(PowerManager::class.java)
                ?.isIgnoringBatteryOptimizations(context.packageName) == true,
            autostart = readAutostart(context),
            appInstalled = installed,
            remoteControl = if (installed) remoteControlCheck(app) else RemoteControlCheck.UNKNOWN,
            lastState = null,
            lastStateAt = null,
            lastContact = null,
            commands = emptyList(),
            now = 0,
        ).with(readProgress())
    }

    override fun readProgress(): BridgeProgress {
        val last = statusStore.last()
        return BridgeProgress(
            lastState = last?.first,
            lastStateAt = last?.second,
            lastContact = statusStore.lastContact(),
            commands = BridgeRuntime.commandLog(context).entries(),
            now = System.currentTimeMillis(),
        )
    }

    override fun unpair() {
        tokenStore.clear()
        BridgeRuntime.forgetPairingState(context)
        BridgeLog.i(TAG, "Unpaired")
    }

    override fun requestPoll() = BridgeRuntime.requestPoll(context)

    override fun observe(onChange: () -> Unit): AutoCloseable {
        val prefs = context.getSharedPreferences(PrefsStatusStore.PREFS, Context.MODE_PRIVATE)
        // Held here: the preferences keep only a weak reference to it.
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> onChange() }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        return AutoCloseable { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    private fun isAppInstalled(): Boolean = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(BridgeNames.targetAppId, PackageManager.PackageInfoFlags.of(0))
        } else {
            context.packageManager.getPackageInfo(BridgeNames.targetAppId, 0)
        }
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    /** Facts read from Android, ready for the screen. */
    companion object {
        private const val TAG = "BridgeFacts"
        private const val XIAOMI_OP_AUTO_START = 10008

        /** The settings screen of the Xiaomi autostart switch. */
        const val ACTION_XIAOMI_AUTOSTART = "miui.intent.action.OP_AUTO_START"

        /**
         * The Xiaomi security center, the only app that answers [ACTION_XIAOMI_AUTOSTART] on HyperOS (checked on a
         * Xiaomi 25102PCBEG with Android 16 on 20.12.2026: `com.miui.permcenter.autostart.AutoStartManagementActivity`).
         */
        const val XIAOMI_SECURITY_CENTER = "com.miui.securitycenter"

        /**
         * The intent that opens the autostart screen. It is bound to [XIAOMI_SECURITY_CENTER], so that on another
         * phone no app that happens to declare the action can catch it; there it fails with an
         * `ActivityNotFoundException`, and the caller falls back to the app info.
         */
        fun xiaomiAutostartIntent(): Intent = Intent(ACTION_XIAOMI_AUTOSTART).setPackage(XIAOMI_SECURITY_CENTER)

        /** The extra of the app's `MainActivity` that opens a screen of the app right away. */
        const val EXTRA_OPEN_ROUTE = "open_route"

        /** The route of the app's settings page "Remote control" (`settings?page=<SettingsPage.key>`). */
        const val ROUTE_REMOTE_SETTINGS = "settings?page=remote"

        /**
         * Turns the [launch] intent of the app into one that opens its page "Remote control" (smart-sunrise#102).
         * `CLEAR_TOP` makes the app read the route also when it is already open on another screen, the way its own
         * notifications open a screen.
         */
        fun remoteSettingsIntent(launch: Intent): Intent = launch
            .putExtra(EXTRA_OPEN_ROUTE, ROUTE_REMOTE_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

        /**
         * Asks the app over [app] for its snapshot: the answer tells whether reading is on. Never throws: a refused
         * caller is [RemoteControlCheck.NOT_ALLOWED], anything else unusable [RemoteControlCheck.UNKNOWN].
         */
        fun remoteControlCheck(app: AppGateway): RemoteControlCheck {
            val answer = try {
                app.snapshot()
            } catch (e: SecurityException) {
                BridgeLog.w(TAG, "The app does not let the bridge in", e)
                return RemoteControlCheck.NOT_ALLOWED
            } catch (e: RuntimeException) {
                BridgeLog.w(TAG, "The app could not be asked", e)
                return RemoteControlCheck.UNKNOWN
            } ?: return RemoteControlCheck.UNKNOWN
            return when {
                ResultJson.statusOf(answer) == "done" -> RemoteControlCheck.ON
                ResultJson.reasonOf(answer) == "group_disabled" -> RemoteControlCheck.OFF
                else -> RemoteControlCheck.UNKNOWN
            }
        }

        /** Whether this is a Xiaomi phone, which has autostart and power switches of its own. */
        fun isXiaomi(): Boolean = Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true)

        /**
         * Reads the Xiaomi autostart switch as the app does (`AlarmReadiness.kt`), through a hidden app op. It may stop
         * working with any update, so an error means [AutostartCheck.UNKNOWN], never a false warning.
         */
        @SuppressLint("DiscouragedPrivateApi")
        private fun readAutostart(context: Context): AutostartCheck {
            if (!isXiaomi()) return AutostartCheck.NOT_APPLICABLE
            return try {
                val method = AppOpsManager::class.java.getMethod(
                    "checkOpNoThrow",
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    String::class.java,
                )
                val mode = method.invoke(
                    context.getSystemService(AppOpsManager::class.java),
                    XIAOMI_OP_AUTO_START,
                    context.applicationInfo.uid,
                    context.packageName,
                )
                if (mode == AppOpsManager.MODE_ALLOWED) AutostartCheck.ALLOWED else AutostartCheck.BLOCKED
            } catch (e: ReflectiveOperationException) {
                BridgeLog.w(TAG, "Could not read the autostart state", e)
                AutostartCheck.UNKNOWN
            }
        }

        private inline fun <T> safely(fallback: T, read: () -> T): T = try {
            read()
        } catch (e: RuntimeException) {
            BridgeLog.w(TAG, "Could not read a fact", e)
            fallback
        }
    }
}
