package de.sununtouch.smartsunrise.ui.alarm

import android.app.Activity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Hides the system bars until they are swiped in. Their white icons would be the brightest thing on the screen in a
 * dark room. The first time an app does this, Android shows its own "full screen" hint once.
 */
internal fun Activity.hideAlarmSystemBars() {
    WindowCompat.getInsetsController(window, window.decorView).apply {
        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        hide(WindowInsetsCompat.Type.systemBars())
    }
}

/** Dark icons on a bright light, white ones on a dark light, for when the system bars are swiped in (AL5). */
internal fun Activity.setAlarmBarIconsDark(isDark: Boolean) {
    WindowCompat.getInsetsController(window, window.decorView).apply {
        isAppearanceLightStatusBars = isDark
        isAppearanceLightNavigationBars = isDark
    }
}

/** Sets the brightness of this window only, so the system brightness is back once the screen closes. */
internal fun Activity.setAlarmScreenBrightness(brightness: Float) {
    window.attributes = window.attributes.apply { screenBrightness = brightness }
}
