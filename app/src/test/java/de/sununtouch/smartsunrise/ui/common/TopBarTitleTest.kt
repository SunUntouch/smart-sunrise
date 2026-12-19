package de.sununtouch.smartsunrise.ui.common

import android.app.Application
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class TopBarTitleTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `a hyphen after a letter gets a break opportunity after it`() {
        assertEquals("Stoppuhr-\u200BEinstellungen", breakableAtHyphens("Stoppuhr-Einstellungen"))
        assertEquals("Aussehen des Uhr-\u200BWidgets", breakableAtHyphens("Aussehen des Uhr-Widgets"))
        assertEquals("Sonnenaufgang-\u200BHüpfer", breakableAtHyphens("Sonnenaufgang-Hüpfer"))
        assertEquals("Sonnen-\u200B2048", breakableAtHyphens("Sonnen-2048"))
    }

    @Test
    fun `titles without a hyphen after a letter stay as they are`() {
        listOf("Anfragen anderer Apps", "Timer - 5 min", "-5", "Stopwatch settings").forEach {
            assertEquals(it, breakableAtHyphens(it))
        }
    }

    @Test
    fun `screen readers and tests get the title without the invisible break`() {
        compose.setContent { TopBarTitle("Stoppuhr-Einstellungen") }

        compose.onNodeWithText("Stoppuhr-Einstellungen").assertIsDisplayed()
        // The tree that screen readers get; the unmerged tree of tests still holds the drawn text below.
        compose.onAllNodesWithText("\u200B", substring = true).assertCountEquals(0)
    }
}
