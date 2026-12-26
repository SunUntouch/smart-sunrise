package de.sununtouch.smartsunrise.ui.readiness

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.sununtouch.smartsunrise.backup.RestoreMark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** The card about a backup whose restoring was cut off by the end of the app (smart-sunrise#173). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en")
class RestoreInterruptedCardTest {

    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private var opened = 0

    /** As after a start of the process. */
    private fun startedMark() = RestoreMark(File(folder.root, "restore.running"))

    private fun show(mark: RestoreMark) = compose.setContent { RestoreInterruptedCard(mark, onOpenBackup = { opened++ }) }

    @Test
    fun `an import in progress shows no card`() {
        val mark = startedMark()
        mark.begin()
        show(mark)

        compose.onNodeWithText("Restoring was interrupted").assertDoesNotExist()
    }

    @Test
    fun `the next start shows the card until it is confirmed`() {
        startedMark().begin()
        val mark = startedMark()
        show(mark)

        compose.onNodeWithText("Restoring was interrupted").assertIsDisplayed()
        compose.onNodeWithText("Go to backup").performClick()
        assertEquals(1, opened)
        compose.onNodeWithText("Restoring was interrupted").assertIsDisplayed()

        compose.onNodeWithText("Got it").performClick()

        compose.onNodeWithText("Restoring was interrupted").assertDoesNotExist()
        assertFalse("and none after another start", startedMark().isInterrupted.value)
    }
}
