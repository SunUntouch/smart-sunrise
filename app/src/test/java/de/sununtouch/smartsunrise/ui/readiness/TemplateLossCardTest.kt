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

/** The card about templates lost with a damaged database (smart-sunrise#187). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en")
class TemplateLossCardTest {

    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val loss by lazy { DatabaseLoss(File(folder.root, "templates.lost"), "templates") }
    private val opened = mutableListOf<String?>()

    private fun show(lastBackup: String?) =
        compose.setContent { TemplateLossCard(loss, findBackup = { lastBackup }, onOpenBackup = { opened += it }) }

    @Test
    fun `the card comes when the loss is found while the list is open`() {
        show(lastBackup = "file")
        compose.onNodeWithText("Templates lost").assertDoesNotExist()

        loss.report()

        compose.onNodeWithText("Templates lost").assertIsDisplayed()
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
    fun `got it settles the loss for good`() {
        loss.report()
        show(lastBackup = "file")

        compose.onNodeWithText("Got it").performClick()

        compose.onNodeWithText("Templates lost").assertDoesNotExist()
        assertFalse(DatabaseLoss(File(folder.root, "templates.lost"), "templates").isOpen.value)
    }
}
