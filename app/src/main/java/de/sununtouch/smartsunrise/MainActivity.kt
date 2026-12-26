package de.sununtouch.smartsunrise

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import de.sununtouch.smartsunrise.alarm.shielded
import de.sununtouch.smartsunrise.domain.AppSettings
import de.sununtouch.smartsunrise.domain.ThemeMode
import de.sununtouch.smartsunrise.ui.SmartSunriseApp
import de.sununtouch.smartsunrise.ui.theme.LocalThemeColorTrial
import de.sununtouch.smartsunrise.ui.theme.SmartSunriseTheme
import kotlinx.coroutines.launch

/** The one screen of the app apart from the alarm screen. Compose takes it from here, see `SmartSunriseApp`. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = (application as SmartSunriseApplication).container

        // A vendor may have blocked the system events that normally replan the alarms.
        lifecycleScope.launch {
            shielded("MainActivity", "Could not replan the alarms") { container.alarmController.rescheduleAll() }
        }

        setContent {
            val settings by container.settingsRepository.settings
                .collectAsStateWithLifecycle(initialValue = AppSettings())
            val darkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // Follows the setting of the app, as the icons of the system bars would otherwise go by the system and could
            // end up dark on a dark screen.
            LaunchedEffect(darkTheme) {
                val style = if (darkTheme) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            // A color tried out on the wheel of the settings wins until it is saved or dropped.
            val themeColorTrial = remember { mutableStateOf<Int?>(null) }
            CompositionLocalProvider(LocalThemeColorTrial provides themeColorTrial) {
                SmartSunriseTheme(darkTheme = darkTheme, seedColor = themeColorTrial.value ?: settings.themeColor) {
                    SmartSunriseApp(container, openRoute = intent.getStringExtra(EXTRA_OPEN_ROUTE))
                }
            }
        }
    }

    companion object {
        /**
         * Set by the notifications of stopwatch and timer, to open the app right at their screen, and by the bridge app
         * to open the page "Remote control" (`settings?page=remote`, smart-sunrise#102): the name must stay.
         */
        const val EXTRA_OPEN_ROUTE = "open_route"
    }
}
