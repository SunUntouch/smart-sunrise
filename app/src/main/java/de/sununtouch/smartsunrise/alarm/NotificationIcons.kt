package de.sununtouch.smartsunrise.alarm

import android.app.Notification
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat

/** Android 17, from which a notification card shows the launcher icon of the app unless it asks for its small icon. */
private const val SDK_PREFERS_APP_ICON = 37

/**
 * Asks for the small icon of the kind (alarm, timer, stopwatch) on the notification card instead of the colorful
 * launcher icon, which made all of them look alike (smart-sunrise#58 WM3, finding N5). Older versions show the small
 * icon anyway, and the status bar always does.
 */
internal fun NotificationCompat.Builder.preferSmallIcon(): NotificationCompat.Builder = apply {
    if (Build.VERSION.SDK_INT >= SDK_PREFERS_APP_ICON) {
        addExtras(Bundle().apply { putBoolean(Notification.EXTRA_PREFER_SMALL_ICON, true) })
    }
}
