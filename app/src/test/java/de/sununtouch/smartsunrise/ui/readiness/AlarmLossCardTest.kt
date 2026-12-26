package de.sununtouch.smartsunrise.ui.readiness

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.sununtouch.smartsunrise.data.DatabaseLoss
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** The card about alarms lost with a damaged database (smart-sunrise#151). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en")
class AlarmLossCardTest {

    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val loss by lazy { DatabaseLoss(File(folder.root, "alarms.lost"), "alarms") }
    private val opened = mutableListOf<String?>()

    private fun show(lastBackup: String?) =
        compose.setContent { AlarmLossCard(loss, findBackup = { lastBackup }, onOpenBackup = { opened += it }) }

    @Test
    fun `without a loss there is no card`() {
        show(lastBackup = "file")

        compose.onNodeWithText("Alarms lost").assertDoesNotExist()
    }

    @Test
    fun `the button opens the last backup with alarms`() {
        loss.report()
        show(lastBackup = "file")

        compose.onNodeWithText("Alarms lost").assertIsDisplayed()
        compose.onNodeWithText("View last backup").performClick()

        assertEquals(listOf<String?>("file"), opened)
    }

    @Test
    fun `without a daily backup the button leads to the backup page`() {
        loss.report()
        show(lastBackup = null)

        compose.onNodeWithText("Go to backup").performClick()

        assertEquals(listOf<String?>(null), opened)
    }

    @Test
    fun `got it settles the loss`() {
        loss.report()
        show(lastBackup = null)

        compose.onNodeWithText("Got it").performClick()

        compose.onNodeWithText("Alarms lost").assertDoesNotExist()
        assertFalse(loss.isOpen.value)
    }
}
