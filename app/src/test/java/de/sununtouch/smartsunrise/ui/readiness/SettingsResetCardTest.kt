package de.sununtouch.smartsunrise.ui.readiness

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The card about settings reset after a damaged file (smart-sunrise#75). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en")
class SettingsResetCardTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `without the mark there is no card`() {
        compose.setContent { SettingsResetCardContent(isReset = false, onOpenBackup = {}, onConfirm = {}) }

        compose.onNodeWithText("Settings reset").assertDoesNotExist()
    }

    @Test
    fun `the backup button opens the backup`() {
        var opened = 0
        compose.setContent { SettingsResetCardContent(isReset = true, onOpenBackup = { opened++ }, onConfirm = {}) }

        compose.onNodeWithText("Settings reset").assertIsDisplayed()
        compose.onNodeWithText("Go to backup").performClick()

        assertEquals(1, opened)
    }

    @Test
    fun `got it hides the card`() {
        var isReset by mutableStateOf(true)
        compose.setContent { SettingsResetCardContent(isReset = isReset, onOpenBackup = {}, onConfirm = { isReset = false }) }

        compose.onNodeWithText("Got it").performClick()

        compose.onNodeWithText("Settings reset").assertDoesNotExist()
    }
}
