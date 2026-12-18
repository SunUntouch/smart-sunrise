package de.sununtouch.smartsunrise.ui.games

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A name that changes on screen gets its own kept value, as for the two modes of the rooster game. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class RememberKeptTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun aNewNameIsKeptUnderThatName() {
        val visit = GameVisit()
        var name by mutableStateOf("match.false")
        var shown = ""
        compose.setContent {
            CompositionLocalProvider(LocalGameVisit provides visit) {
                val current = name
                shown = rememberKept(current, 0) { "made for $current" }
            }
        }
        compose.runOnIdle { name = "match.true" }
        compose.runOnIdle {
            assertEquals("made for match.true", shown)
            assertEquals("made for match.true", visit.keep("match.true", 0) { "lost" })
        }
    }
}
