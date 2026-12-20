package de.sununtouch.smartsunrise.ui.settings

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import de.sununtouch.smartsunrise.data.SettingsRepository
import de.sununtouch.smartsunrise.domain.AppSettings
import de.sununtouch.smartsunrise.remote.RefusalReason
import de.sununtouch.smartsunrise.remote.RemoteLogEntry
import de.sununtouch.smartsunrise.remote.RemoteStatus
import de.sununtouch.smartsunrise.ui.theme.SmartSunriseTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.text.DateFormat
import java.util.Date
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The page "Remote control" as drawn: switches off, the warning at "Off" only, and the log in plain words (smart-sunrise#85). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class RemoteControlPageTest {

    @get:Rule
    val compose = createComposeRule()

    private val saved = mutableListOf<suspend SettingsRepository.() -> Unit>()

    private fun show(
        settings: AppSettings,
        log: List<RemoteLogEntry> = emptyList(),
        showsLog: Boolean = false,
        bridgeInstalled: Boolean = false,
    ) {
        compose.setContent {
            SmartSunriseTheme(darkTheme = true) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    RemoteControlPage(settings, { saved += it }, { log }, initiallyShowsLog = showsLog, bridgeInstalled = bridgeInstalled)
                }
            }
        }
    }

    @Test
    fun `the switches start off and a tap saves a change`() {
        show(AppSettings())
        compose.onNodeWithText("Read").assertIsOff()
        compose.onNodeWithText("Control the running alarm (stop, snooze, light off)").assertIsOff()
        compose.onNodeWithText("Read").performClick()
        assertEquals(1, saved.size)
    }

    @Test
    fun `the warning shows at off`() {
        show(AppSettings(remoteGuardHours = 0))
        compose.onNodeWithText(WARNING, substring = true).performScrollTo()
        compose.onNodeWithText("Off", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `no warning with a guard window`() {
        show(AppSettings(remoteGuardHours = 12))
        assertTrue(compose.onAllNodesWithText(WARNING, substring = true).fetchSemanticsNodes().isEmpty())
        compose.onNodeWithText("12 h", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `the log shows the newest first in plain words`() {
        val log = listOf(
            RemoteLogEntry(1_000, "a", "claude", "alarm.disable", RemoteStatus.REFUSED, RefusalReason.REJECTED),
            RemoteLogEntry(2_000, "b", "claude", "command.status", RemoteStatus.DONE, null),
        )
        show(AppSettings(), log, showsLog = true)
        compose.waitUntil(WAIT_MILLIS) { compose.onAllNodesWithText("Query status").fetchSemanticsNodes().isNotEmpty() }
        val status = compose.onNodeWithText("Query status").fetchSemanticsNode().positionInRoot.y
        val disabled = compose.onNodeWithText("Switch alarm off").fetchSemanticsNode().positionInRoot.y
        compose.onNodeWithText("Rejected on the phone").assertExists()
        assertTrue("newest first", status < disabled)
    }

    @Test
    fun `an empty log says so`() {
        show(AppSettings())
        compose.onNodeWithText("View log").performScrollTo().performClick()
        compose.waitUntil(WAIT_MILLIS) { compose.onAllNodesWithText("No commands yet.").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun `the page tells whether the bridge is installed and when the last command came`() {
        val log = listOf(
            RemoteLogEntry(1_000, "a", "claude", "alarm.disable", RemoteStatus.DONE, null),
            RemoteLogEntry(LAST_AT, "b", "claude", "state.snapshot", RemoteStatus.DONE, null),
        )
        show(AppSettings(), log, bridgeInstalled = true)
        compose.onNodeWithText("Bridge installed").performScrollTo()
        compose.onNodeWithText("Yes").assertExists()
        val newest = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(LAST_AT))
        compose.waitUntil(WAIT_MILLIS) { compose.onAllNodesWithText(newest).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun `without bridge and commands the page says so`() {
        show(AppSettings())
        compose.onNodeWithText("Bridge installed").performScrollTo()
        compose.onNodeWithText("No").assertExists()
        compose.waitUntil(WAIT_MILLIS) { compose.onAllNodesWithText("None yet").fetchSemanticsNodes().isNotEmpty() }
    }

    private companion object {
        const val LAST_AT = 1_797_780_000_000L
        const val WARNING = "Without a guard window"
        const val WAIT_MILLIS = 5_000L
    }
}
