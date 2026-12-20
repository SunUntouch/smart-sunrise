package de.sununtouch.smartsunrise.bridge.ui

import android.graphics.Bitmap
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import de.sununtouch.smartsunrise.bridge.BridgeState
import org.junit.Assume
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The screen of the bridge (smart-sunrise#88), dark and light, in German and English, on a tall phone so that the whole
 * page fits: set up and working, freshly installed, with a problem, and the question before unpairing. Follows the
 * screenshot tests of the app (`app/src/test/.../ui/screenshot/Screenshots.kt`); runs only with `-Pscreenshots`, the
 * PNGs land in `bridge/build/screenshots/<name>/`.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BridgeScreenshotTest(private val dark: Boolean, private val language: String) {

    /** Size, language and night mode go to the window before the compose rule starts its activity. */
    @get:Rule(order = 0)
    val window = TestRule { base, _ ->
        object : Statement() {
            override fun evaluate() {
                Assume.assumeTrue("screenshots are off, run with -Pscreenshots", System.getProperty("screenshots") == "true")
                val night = if (dark) "night" else "notnight"
                RuntimeEnvironment.setQualifiers("$language-w360dp-h1500dp-port-$night-xhdpi")
                base.evaluate()
            }
        }
    }

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val variant get() = "phone-${if (dark) "dark" else "light"}-$language"

    @Test
    fun ready() = capture("bridge-ready") { BridgeScreen(BridgeUiState.from(UiTestFacts.ready), BridgeActions()) }

    @Test
    fun fresh() = capture("bridge-fresh") { BridgeScreen(BridgeUiState.from(UiTestFacts.fresh), BridgeActions()) }

    @Test
    fun problem() = capture("bridge-problem") {
        val facts = UiTestFacts.ready.copy(
            lastState = BridgeState.SERVER_UNREACHABLE,
            remoteControl = RemoteControlCheck.NOT_ALLOWED,
            batteryUnrestricted = false,
            autostart = AutostartCheck.BLOCKED,
            commands = UiTestFacts.commands.take(2),
        )
        BridgeScreen(BridgeUiState.from(facts), BridgeActions())
    }

    @Test
    fun unpairDialog() {
        compose.setContent { Themed { UnpairDialog("sunrise.example.org", onConfirm = {}, onDismiss = {}) } }
        compose.waitForIdle()
        save("bridge-unpair", compose.onNode(isDialog()))
    }

    private fun capture(name: String, content: @Composable () -> Unit) {
        compose.setContent { Themed(content) }
        compose.waitForIdle()
        save(name, compose.onRoot())
    }

    @Composable
    private fun Themed(content: @Composable () -> Unit) =
        BridgeTheme(darkTheme = isSystemInDarkTheme(), dynamicColor = false, content = content)

    private fun save(name: String, node: SemanticsNodeInteraction) {
        val bitmap = node.captureToImage().asAndroidBitmap()
        val dir = File(System.getProperty("screenshotDir") ?: "build/screenshots")
        val file = File(dir, "$name/$variant.png").apply { parentFile?.mkdirs() }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun variants(): List<Array<Any>> = listOf(true, false).flatMap { dark ->
            listOf("de", "en").map { language -> arrayOf<Any>(dark, language) }
        }
    }
}
