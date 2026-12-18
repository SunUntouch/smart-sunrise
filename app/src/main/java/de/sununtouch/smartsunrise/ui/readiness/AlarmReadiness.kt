package de.sununtouch.smartsunrise.ui.readiness

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import de.sununtouch.smartsunrise.data.AppLog
import androidx.core.content.ContextCompat
import androidx.core.net.toUri

private const val TAG = "AlarmReadiness"
private const val XIAOMI_OP_AUTO_START = 10008
private const val ACTION_XIAOMI_AUTOSTART = "miui.intent.action.OP_AUTO_START"

/** Something on the device that keeps alarms from working reliably. */
enum class ReadinessIssue(val isRequired: Boolean) {
    /** Without it the alarm screen and its buttons cannot appear. */
    NOTIFICATIONS_BLOCKED(isRequired = true),
    EXACT_ALARMS_BLOCKED(isRequired = true),
    FULL_SCREEN_BLOCKED(isRequired = true),

    /** The vendor keeps the app from starting for system events such as an app update. */
    AUTOSTART_BLOCKED(isRequired = true),

    /** The system may delay or stop the app to save power. */
    BATTERY_RESTRICTED(isRequired = false),
}

/** The device state relevant for alarms, separate from Android so its evaluation can be tested. */
data class ReadinessFacts(
    val notificationsAllowed: Boolean,
    val exactAlarmsAllowed: Boolean,
    val fullScreenAllowed: Boolean,
    val batteryUnrestricted: Boolean,
    val autostartAllowed: Boolean = true,
)

/** Returns the open issues, required ones first. */
fun ReadinessFacts.issues(): List<ReadinessIssue> = buildList {
    if (!notificationsAllowed) add(ReadinessIssue.NOTIFICATIONS_BLOCKED)
    if (!exactAlarmsAllowed) add(ReadinessIssue.EXACT_ALARMS_BLOCKED)
    if (!fullScreenAllowed) add(ReadinessIssue.FULL_SCREEN_BLOCKED)
    if (!autostartAllowed) add(ReadinessIssue.AUTOSTART_BLOCKED)
    if (!batteryUnrestricted) add(ReadinessIssue.BATTERY_RESTRICTED)
}

/** A step of the setup card (Ü4), one for each thing an alarm depends on that can be off on this device. */
enum class SetupStepKind { NOTIFICATIONS, EXACT_ALARMS, FULL_SCREEN, AUTOSTART, BATTERY, VENDOR_SETTINGS }

/** A step of the setup card and whether it is done already. */
data class SetupStep(val kind: SetupStepKind, val isDone: Boolean)

/**
 * The steps of the setup card that apply to this device, in a fixed order, each with whether it is done. A step stays in
 * the list when it is done, so that the card can count "2 of 5" and show the done ones on request.
 *
 * @param applicable The issues this device can have at all, see [applicableIssues].
 * @param vendorHintDismissed Whether the hint about the settings of the vendor was marked done, or null on a device
 * without such settings.
 */
fun ReadinessFacts.setupSteps(applicable: Set<ReadinessIssue>, vendorHintDismissed: Boolean?): List<SetupStep> {
    val open = issues()
    val steps = ReadinessIssue.entries.filter { it in applicable }.map { SetupStep(it.stepKind, isDone = it !in open) }
    return steps + listOfNotNull(vendorHintDismissed?.let { SetupStep(SetupStepKind.VENDOR_SETTINGS, isDone = it) })
}

private val ReadinessIssue.stepKind: SetupStepKind
    get() = when (this) {
        ReadinessIssue.NOTIFICATIONS_BLOCKED -> SetupStepKind.NOTIFICATIONS
        ReadinessIssue.EXACT_ALARMS_BLOCKED -> SetupStepKind.EXACT_ALARMS
        ReadinessIssue.FULL_SCREEN_BLOCKED -> SetupStepKind.FULL_SCREEN
        ReadinessIssue.AUTOSTART_BLOCKED -> SetupStepKind.AUTOSTART
        ReadinessIssue.BATTERY_RESTRICTED -> SetupStepKind.BATTERY
    }

/** The issue a step resolves, or null for the hint about the settings of the vendor, which the app cannot check. */
val SetupStepKind.issue: ReadinessIssue?
    get() = ReadinessIssue.entries.firstOrNull { it.stepKind == this }

/** The issues this device can have at all: older Android versions allow some things without asking. */
fun applicableIssues(context: Context): Set<ReadinessIssue> = buildSet {
    add(ReadinessIssue.NOTIFICATIONS_BLOCKED)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(ReadinessIssue.EXACT_ALARMS_BLOCKED)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) add(ReadinessIssue.FULL_SCREEN_BLOCKED)
    if (isVendorAutostartAllowed(context) != null) add(ReadinessIssue.AUTOSTART_BLOCKED)
    add(ReadinessIssue.BATTERY_RESTRICTED)
}

/** Asks the system for everything an alarm depends on. Cheap enough to do each time the app comes back. */
fun readReadinessFacts(context: Context): ReadinessFacts {
    val notifications = context.getSystemService(NotificationManager::class.java)
    return ReadinessFacts(
        notificationsAllowed = hasNotificationPermission(context) && notifications.areNotificationsEnabled(),
        exactAlarmsAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms(),
        fullScreenAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
            notifications.canUseFullScreenIntent(),
        batteryUnrestricted = context.getSystemService(PowerManager::class.java)
            .isIgnoringBatteryOptimizations(context.packageName),
        autostartAllowed = isVendorAutostartAllowed(context) ?: true,
    )
}

/**
 * Reads the Xiaomi autostart switch. No public API offers this, so it may stop working on any
 * update. Returns null if the state is unknown, which must not produce a false warning.
 */
@SuppressLint("DiscouragedPrivateApi")
private fun isVendorAutostartAllowed(context: Context): Boolean? {
    if (!hasVendorPowerControls()) return null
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
        mode == AppOpsManager.MODE_ALLOWED
    } catch (e: ReflectiveOperationException) {
        AppLog.w(TAG, "Could not read the autostart state", e)
        null
    }
}

/** Whether the runtime permission can still be requested by the system dialog. */
fun needsNotificationPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission(context)

private fun hasNotificationPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

/** Opens the screen that resolves [issue], or the app info if a device does not offer it. */
fun openFixScreen(context: Context, issue: ReadinessIssue) {
    try {
        context.startActivity(settingsIntent(context, issue))
    } catch (e: ActivityNotFoundException) {
        AppLog.w(TAG, "No screen for $issue", e)
        context.startActivity(appDetailsIntent(context))
    } catch (e: SecurityException) {
        AppLog.w(TAG, "No access to the screen for $issue", e)
        context.startActivity(appDetailsIntent(context))
    }
}

/** Returns the system screen that resolves [issue]. */
@SuppressLint("BatteryLife") // Alarm clocks are an accepted use of this request.
private fun settingsIntent(context: Context, issue: ReadinessIssue): Intent {
    val packageUri = "package:${context.packageName}".toUri()
    return when (issue) {
        ReadinessIssue.NOTIFICATIONS_BLOCKED ->
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        ReadinessIssue.EXACT_ALARMS_BLOCKED ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, packageUri)
            } else {
                appDetailsIntent(context)
            }
        ReadinessIssue.FULL_SCREEN_BLOCKED ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, packageUri)
            } else {
                appDetailsIntent(context)
            }
        ReadinessIssue.AUTOSTART_BLOCKED -> Intent(ACTION_XIAOMI_AUTOSTART)
        ReadinessIssue.BATTERY_RESTRICTED ->
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri)
    }
}

/** The page of this app in the system settings, which leads to most of its permissions. */
fun appDetailsIntent(context: Context): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())

/** Xiaomi has further power and lock screen controls that no public API can read. */
fun hasVendorPowerControls(): Boolean =
    Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true)
