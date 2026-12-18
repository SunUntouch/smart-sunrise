package de.sununtouch.smartsunrise.ui.screenshot

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import de.sununtouch.smartsunrise.domain.AppSettings
import de.sununtouch.smartsunrise.domain.GuardWindow
import de.sununtouch.smartsunrise.domain.SettingsPage
import de.sununtouch.smartsunrise.remote.RefusalReason
import de.sununtouch.smartsunrise.remote.RemoteLogEntry
import de.sununtouch.smartsunrise.remote.RemoteStatus
import de.sununtouch.smartsunrise.ui.settings.RemoteControlPage
import de.sununtouch.smartsunrise.ui.settings.SettingsLayout
import de.sununtouch.smartsunrise.ui.settings.SettingsNavigation
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * The page "Remote control" (smart-sunrise#85) on the phone, dark and light, in German and English: as it starts, with
 * the warning of a guard window at "Off", and with its log open.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RemoteControlScreenshotTest(variant: ScreenshotVariant, language: String) {

    @get:Rule
    val rule = ScreenshotRule(variant, locale = language.takeIf { it != ENGLISH })

    @Test
    fun page() = capturePage("remote-control", AppSettings())

    @Test
    fun warningAtOff() = capturePage(
        "remote-control-guard-off",
        AppSettings(remoteGroup1Enabled = true, remoteGroup2Enabled = true, remoteGuardHours = GuardWindow.OFF),
    )

    @Test
    fun log() {
        rule.capture("remote-control-log", beforeCapture = {
            rule.compose.onNode(hasScrollAction()).performTouchInput { repeat(3) { swipeUp() } }
        }) {
            Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                ) {
                    RemoteControlPage(AppSettings(remoteGroup1Enabled = true), save = {}, readLog = { LOG }, initiallyShowsLog = true)
                }
            }
        }
    }

    private fun capturePage(name: String, settings: AppSettings) {
        rule.capture(name) {
            SettingsLayout(
                settings = settings,
                page = SettingsPage.REMOTE_CONTROL,
                onPageChange = {},
                save = {},
                navigation = SettingsNavigation(),
                onClose = {},
            )
        }
    }

    companion object {
        private const val ENGLISH = "en"

        private val start = ZonedDateTime.of(2026, 12, 18, 21, 30, 0, 0, ZoneId.systemDefault()).toInstant().toEpochMilli()

        /** A few commands of an evening, oldest first as the executor keeps them. */
        private val LOG = listOf(
            RemoteLogEntry(start, "c1", "claude", "state.snapshot", RemoteStatus.DONE, null),
            RemoteLogEntry(start + 60_000, "c2", "claude", "alarm.skip_next", RemoteStatus.WAITING_FOR_PHONE, null),
            RemoteLogEntry(start + 120_000, "c2", "claude", "alarm.skip_next", RemoteStatus.REFUSED, RefusalReason.REJECTED),
            RemoteLogEntry(start + 180_000, "c3", "claude", "alarm.disable", RemoteStatus.REFUSED, RefusalReason.GROUP_DISABLED),
            RemoteLogEntry(start + 240_000, "c4", "claude", "command.status", RemoteStatus.DONE, null),
        )

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun variants(): List<Array<Any>> = listOf(true, false).flatMap { dark ->
            listOf("de", ENGLISH).map { language ->
                arrayOf<Any>(ScreenshotVariant(ScreenshotDevice.PHONE_PORTRAIT, 1f, dark), language)
            }
        }
    }
}
