package de.sununtouch.smartsunrise.ui.settings

import android.app.Application
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import de.sununtouch.smartsunrise.backup.BackupFile
import de.sununtouch.smartsunrise.backup.BackupOutcome
import de.sununtouch.smartsunrise.backup.BackupState
import de.sununtouch.smartsunrise.backup.ImportMode
import de.sununtouch.smartsunrise.domain.Alarm
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalTime

/** The choice how to restore a backup, with "Only templates" (smart-sunrise#187). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en")
class ImportDialogTest {

    @get:Rule
    val compose = createComposeRule()

    private val chosen = mutableListOf<ImportMode>()

    private fun show(state: BackupState) = compose.setContent { BackupDialogs(BackupActions(state, onImport = { chosen += it })) }

    private fun choosing(templates: Int, suggestedMode: ImportMode = ImportMode.ADD): BackupState {
        val alarm = Alarm(time = LocalTime.of(7, 0))
        val file = BackupFile(null, null, listOf(alarm), List(templates) { alarm }, emptyMap(), emptyMap(), passedAlarms = 1)
        return BackupState.Choosing(file, ownAlarmCount = 2, suggestedMode)
    }

    @Test
    fun `a file without templates does not offer only them`() {
        show(choosing(templates = 0))

        compose.onNodeWithText("Only templates").assertDoesNotExist()
        compose.onNodeWithText("Replace everything").assertExists()
    }

    @Test
    fun `only templates can be chosen, and the hints about alarms go`() {
        show(choosing(templates = 1))
        compose.onNodeWithText(PASSED, substring = true).assertExists()

        compose.onNodeWithText("Only templates").performScrollTo().performClick()

        compose.onNodeWithText(PASSED, substring = true).assertDoesNotExist()
        compose.onNode(hasText("Only templates") and !isSelectable()).performClick()
        assertEquals(listOf(ImportMode.TEMPLATES), chosen)
    }

    @Test
    fun `the suggested choice is marked at first`() {
        show(choosing(templates = 1, suggestedMode = ImportMode.TEMPLATES))

        compose.onNode(hasText("Only templates") and isSelectable()).assertIsSelected()
    }

    @Test
    fun `the outcome tells how many templates came back`() {
        show(BackupState.Finished(BackupOutcome.TemplatesImported(added = 2, known = 1)))

        compose.onNodeWithText("Backup restored").assertExists()
        compose.onNodeWithText("2 templates added. You already have the others in this file.").assertExists()
    }

    @Test
    fun `the outcome tells when all templates were there already`() {
        show(BackupState.Finished(BackupOutcome.TemplatesImported(added = 0, known = 1)))

        compose.onNodeWithText("Nothing was changed").assertExists()
    }

    private companion object {
        const val PASSED = "was due after this backup"
    }
}
