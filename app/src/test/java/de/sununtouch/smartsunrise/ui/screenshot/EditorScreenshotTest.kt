package de.sununtouch.smartsunrise.ui.screenshot

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.ExtendedEffects
import de.sununtouch.smartsunrise.domain.Landscape
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.SunriseEffect
import de.sununtouch.smartsunrise.domain.SunriseVariation
import de.sununtouch.smartsunrise.ui.editor.AlarmEditorLayout
import de.sununtouch.smartsunrise.ui.editor.EditorSection
import de.sununtouch.smartsunrise.ui.editor.LocalOpenEditorSections
import de.sununtouch.smartsunrise.ui.editor.SunriseControls
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.DayOfWeek
import java.time.LocalTime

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

    /** The settings of the effects as in the preview, extended (smart-sunrise#114). */
    @Test
    fun extendedEffect() = captureControls("editor-extended-effect", SunriseEffect.PLASMA_EXTENDED)

    @Test
    fun extendedFractal() = captureControls("editor-extended-fractal", SunriseEffect.MANDELBROT_EXTENDED)

    /** The landscape in front of the sun, without the motion for the simple one (smart-sunrise#126, #127). */
    @Test
    fun landscapeOfTheSimpleSun() =
        captureControls("editor-landscape-simple", SunriseEffect.RISING_SUN, ExtendedEffects(sunLandscape = Landscape.SEA))

    @Test
    fun landscapeOfTheExtendedSun() =
        captureControls("editor-landscape-extended", SunriseEffect.RISING_SUN_EXTENDED, ExtendedEffects(sunLandscape = Landscape.SEA))

    private fun captureControls(name: String, effect: SunriseEffect, extendedEffects: ExtendedEffects = ExtendedEffects()) {
        rule.capture(name) {
            var light by remember { mutableStateOf(ScreenLight(effect = effect, extendedEffects = extendedEffects)) }
            Surface {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SunriseControls(light, onChange = { light = it })
                }
            }
        }
    }

    /** The clouds of the extended gradient (smart-sunrise#120). */
    @Test
    fun extendedGradient() {
        rule.capture("editor-extended-gradient") {
            var light by remember { mutableStateOf(ScreenLight(effect = SunriseEffect.GRADIENT_EXTENDED)) }
            Surface {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SunriseControls(light, onChange = { light = it })
                }
            }
        }
    }

    /** The effects to rotate through, in their two groups. */
    @Test
    fun rotation() {
        // The last group of the chips, so that both are in the picture.
        val scroll = { rule.compose.onNodeWithText("Lichtspiel").performScrollTo(); Unit }
        rule.capture("editor-rotation", beforeCapture = scroll) {
            CompositionLocalProvider(LocalOpenEditorSections provides setOf(EditorSection.SUNRISE)) {
                Editor(
                    simple = false,
                    alarm = alarm.copy(
                        screenLight = ScreenLight(
                            effect = SunriseEffect.PLASMA_EXTENDED,
                            variation = SunriseVariation.ROTATE_EFFECTS,
                            rotationEffects = SunriseEffect.AUTOMATIC.toSet(),
                        ),
                    ),
                )
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun Editor(simple: Boolean, alarm: Alarm = this.alarm) {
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
