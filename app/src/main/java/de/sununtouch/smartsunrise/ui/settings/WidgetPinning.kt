package de.sununtouch.smartsunrise.ui.settings

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.widget.Toast
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.ui.widget.ClockWidget
import de.sununtouch.smartsunrise.ui.widget.NextAlarmWidget

/** The widgets of the app that the settings offer to put on the home screen (WM4). */
internal enum class PinnableWidget(val provider: Class<*>) {
    CLOCK(ClockWidget::class.java),
    NEXT_ALARM(NextAlarmWidget::class.java),
}

/**
 * Whether the launcher lets an app put a widget on the home screen. Many launchers do, some do not; the entries are
 * hidden then, as the user can still add the widgets in the usual way.
 */
internal fun canPinWidgets(context: Context): Boolean =
    AppWidgetManager.getInstance(context)?.isRequestPinAppWidgetSupported == true

/**
 * Asks the launcher to put [widget] on the home screen. The launcher shows its own dialog for it, so there is nothing to
 * wait for here; only a refusal gets a short message.
 */
internal fun pinWidget(context: Context, widget: PinnableWidget) {
    // A launcher may refuse even after it said it supports it, which must not take the app down.
    val isAsked = try {
        AppWidgetManager.getInstance(context)
            ?.requestPinAppWidget(ComponentName(context, widget.provider), null, null) == true
    } catch (e: IllegalStateException) {
        AppLog.w("WidgetPinning", "The launcher refused to add the widget", e)
        false
    }
    if (!isAsked) Toast.makeText(context, R.string.settings_pin_widget_failed, Toast.LENGTH_SHORT).show()
}
