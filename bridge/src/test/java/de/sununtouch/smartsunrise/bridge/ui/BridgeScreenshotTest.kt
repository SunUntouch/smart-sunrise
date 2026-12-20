package de.sununtouch.smartsunrise.bridge.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.core.content.ContextCompat
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import de.sununtouch.smartsunrise.bridge.R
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

    /** The launcher icon of the bridge (round mask) and its themed monochrome layer, once. */
    @Test
    fun icon() {
        Assume.assumeTrue(dark && language == "en")
        compose.setContent {
            Themed {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    modifier = Modifier.background(MaterialTheme.colorScheme.surface).padding(24.dp),
                ) {
                    Box(Modifier.size(140.dp).clip(CircleShape)) {
                        Image(painterResource(R.drawable.ic_launcher_background), null, Modifier.fillMaxSize())
                        Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.fillMaxSize())
                    }
                    Box(Modifier.size(140.dp).clip(CircleShape).background(Color(0xFF3A4A3F))) {
                        Image(
                            painterResource(R.drawable.ic_launcher_monochrome),
                            null,
                            Modifier.fillMaxSize(),
                            colorFilter = ColorFilter.tint(Color(0xFFC6F0CC)),
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        save("bridge-icon", compose.onRoot())
    }

    /**
     * The store icon of the bridge, 512 x 512 (`bridge/fastlane/metadata/android/<locale>/images/icon.png`): both layers
     * of the launcher icon, full-bleed and without a mask, cut to the visible 72 x 72 middle of their 108 x 108
     * drawing, as `tools/store_frames.py` draws the icon of the app. Copy the PNG into both locales after a change of
     * the launcher icon.
     */
    @Test
    fun storeIcon() {
        Assume.assumeTrue(dark && language == "en")
        val size = STORE_ICON_SIZE
        val inset = (size * 108 / 72 - size) / 2
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val context = RuntimeEnvironment.getApplication()
        for (layer in listOf(R.drawable.ic_launcher_background, R.drawable.ic_launcher_foreground)) {
            val drawable = checkNotNull(ContextCompat.getDrawable(context, layer))
            drawable.setBounds(-inset, -inset, size + inset, size + inset)
            drawable.draw(canvas)
        }
        write("bridge-store-icon", bitmap)
    }

    @Test
    fun stale() = capture("bridge-stale") {
        val day = BridgeUiState.STALE_AFTER_MS
        val facts = UiTestFacts.ready.copy(
            lastContact = UiTestFacts.now - day - 3_600_000,
            lastStateAt = UiTestFacts.now - day - 3_600_000,
            commands = emptyList(),
        )
        BridgeScreen(BridgeUiState.from(facts).copy(isFetching = true), BridgeActions())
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

    private fun save(name: String, node: SemanticsNodeInteraction) = write(name, node.captureToImage().asAndroidBitmap())

    private fun write(name: String, bitmap: Bitmap) {
        val dir = File(System.getProperty("screenshotDir") ?: "build/screenshots")
        val file = File(dir, "$name/$variant.png").apply { parentFile?.mkdirs() }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    companion object {
        /** The side of the store icon in pixels, as F-Droid and Google Play want it. */
        private const val STORE_ICON_SIZE = 512

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun variants(): List<Array<Any>> = listOf(true, false).flatMap { dark ->
            listOf("de", "en").map { language -> arrayOf<Any>(dark, language) }
        }
    }
}
