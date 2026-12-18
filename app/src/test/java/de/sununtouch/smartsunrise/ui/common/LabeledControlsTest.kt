package de.sununtouch.smartsunrise.ui.common

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Checks what a screen reader gets from the controls of the editor. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class LabeledControlsTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `slider announces its name and value`() {
        compose.setContent {
            LabeledSlider(label = "Volume", value = 40, range = 0..100, valueText = "40 %", onValueChange = {})
        }

        compose.onNodeWithContentDescription("Volume").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "40 %"),
        )
    }

    @Test
    fun `tapping the label of a switch toggles it`() {
        var checked by mutableStateOf(false)
        compose.setContent {
            LabeledSwitch(label = "Vibration", checked = checked, onCheckedChange = { checked = it })
        }

        val node = compose.onNodeWithText("Vibration")
        node.assertIsOff()

        node.performClick()

        node.assertIsOn()
    }
}
