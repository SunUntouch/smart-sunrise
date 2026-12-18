package de.sununtouch.smartsunrise.ui.screenshot

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.ui.editor.AlarmEditorLayout
import de.sununtouch.smartsunrise.ui.editor.EditorSection
import de.sununtouch.smartsunrise.ui.editor.LocalOpenEditorSections
import java.time.DayOfWeek
import java.time.LocalTime
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The alarm editor of the redesign (#54) in the screenshot matrix, in German like the draft: the simple editor, and the
 * detailed one with the three sections open that the draft shows open (sunrise, sound, ringing).
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditorScreenshotTest(variant: ScreenshotVariant) {

    @get:Rule
    val rule = ScreenshotRule(variant, locale = "de")

    private val alarm = Alarm(
        id = 1,
        name = "Arbeit",
        time = LocalTime.of(6, 30),
        repeatDays = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY),
        snoozeMinutes = 9,
    )

    @Test
    fun simple() {
        rule.capture("editor-simple") { Editor(simple = true) }
    }

    @Test
    fun detailed() {
        rule.capture("editor-detailed") {
            CompositionLocalProvider(
                LocalOpenEditorSections provides setOf(EditorSection.SUNRISE, EditorSection.SOUND, EditorSection.RINGING),
            ) {
                Editor(simple = false)
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun Editor(simple: Boolean) {
        AlarmEditorLayout(
            alarm = alarm,
            title = "Bearbeiten",
            simpleEditor = simple,
            themeColor = null,
            opensTimePicker = false,
            onEdit = {},
            onBack = {},
            onDelete = {},
            onSave = {},
        )
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants() = ScreenshotVariant.matrix()
    }
}
