package de.sununtouch.smartsunrise.ui.settings

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * Who installed or last updated the app, so that the about page can say where updates come from. Read at runtime, as
 * the same APK goes to all ways of installing it. Not a security check: adb can claim any name.
 */
internal enum class InstallSource {
    F_DROID,
    PLAY,
    OBTAINIUM,

    /** An APK opened by hand, adb, or anything unknown. These see the way to the releases, so nobody is left without. */
    BY_HAND,
}

private val FDROID_CLIENTS = setOf(
    "org.fdroid.fdroid",
    "org.fdroid.basic",
    "com.looker.droidify",
    "com.machiav3lli.fdroid",
)
private val OBTAINIUM_PACKAGES = setOf("dev.imranr.obtainium", "dev.imranr.obtainium.fdroid")
private const val PLAY_PACKAGE = "com.android.vending"

/** The source behind an installer's package name, which is null after adb and on some systems. */
internal fun installSourceOf(installer: String?): InstallSource = when (installer) {
    in FDROID_CLIENTS -> InstallSource.F_DROID
    PLAY_PACKAGE -> InstallSource.PLAY
    in OBTAINIUM_PACKAGES -> InstallSource.OBTAINIUM
    else -> InstallSource.BY_HAND
}

/** The source of this installation. A system that refuses to tell counts as installed by hand. */
internal fun Context.installSource(): InstallSource {
    val installer = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            packageManager.getInstallSourceInfo(packageName).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            packageManager.getInstallerPackageName(packageName)
        }
    } catch (_: PackageManager.NameNotFoundException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
    return installSourceOf(installer)
}
