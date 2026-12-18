package de.sununtouch.smartsunrise.ui.screenshot

import android.app.Application
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.ClockWidgetStyle
import de.sununtouch.smartsunrise.ui.widget.WidgetPreview
import de.sununtouch.smartsunrise.ui.widget.clockWidgetViews
import de.sununtouch.smartsunrise.ui.widget.nextAlarmViews
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * The widgets of #58 on the light and the dark wallpaper of the draft: the clock widget with its default look (0 %
 * background, text shadow, WM1), the Next alarm widget at the size of the draft and at its smallest (WM2), and the preview of the clock widget settings (#45 F6).
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetsScreenshotTest(variant: ScreenshotVariant) {

    @get:Rule
    val rule = ScreenshotRule(variant, locale = "de")

    @Test
    fun widgetsOnDarkWallpaper() {
        rule.capture("widgets_wallpaper_dark") { HomeScreen(DARK_WALLPAPER) }
    }

    @Test
    fun widgetsOnLightWallpaper() {
        rule.capture("widgets_wallpaper_light") { HomeScreen(LIGHT_WALLPAPER) }
    }

    @Composable
    private fun HomeScreen(wallpaper: List<Color>) {
        val zone = ZoneId.systemDefault()
        val now = LocalDate.of(2026, 12, 15).atTime(23, 18).atZone(zone).toInstant()
        val alarm = Alarm(
            id = 1,
            name = "Arbeit",
            time = LocalTime.of(6, 30),
            enabled = true,
            plannedWakeAt = LocalDate.of(2026, 12, 16).atTime(6, 30).atZone(zone).toInstant(),
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.linearGradient(wallpaper))
                .padding(horizontal = 16.dp, vertical = 40.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Widget(clockWidgetViews(RuntimeEnvironment.getApplication(), 328f, 150f, ClockWidgetStyle()), 150)
            Widget(nextAlarmViews(RuntimeEnvironment.getApplication(), alarm, now, 328f, 150f), 150)
            // The smallest placement the widget allows, which it fits itself into.
            Widget(nextAlarmViews(RuntimeEnvironment.getApplication(), alarm, now, 328f, 90f), 90)
            Widget(nextAlarmViews(RuntimeEnvironment.getApplication(), null, now, 328f, 90f), 90)
            WidgetPreview(ClockWidgetStyle(), note = "", zones = emptyList())
        }
    }

    @Composable
    private fun Widget(views: RemoteViews, heightDp: Int) {
        AndroidView(
            factory = { context -> FrameLayout(context).also { it.addView(views.apply(context, it)) } },
            modifier = Modifier.fillMaxWidth().height(heightDp.dp),
        )
    }

    companion object {
        /** The wallpapers of the draft (`teil2.html`, `WP`). */
        private val DARK_WALLPAPER = listOf(Color(0xFF101A2E), Color(0xFF3A2A50), Color(0xFF1B1230))
        private val LIGHT_WALLPAPER = listOf(Color(0xFFBFE3FF), Color(0xFFFFF3D6), Color(0xFFFFD9C2))

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants() = ScreenshotVariant.matrix(devices = listOf(ScreenshotDevice.PHONE_PORTRAIT))
    }
}
