package de.sununtouch.smartsunrise.ui.screenshot

import android.graphics.Bitmap
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import de.sununtouch.smartsunrise.ui.theme.SmartSunriseTheme
import java.io.File
import org.junit.Assume
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import org.robolectric.RuntimeEnvironment

/**
 * A screen size of the screenshot matrix, in real dp, as in the design draft.
 *
 * @property id The part of the file name.
 * @property qualifiers The Robolectric resource qualifiers for size and orientation; night mode and the xhdpi
 * density are added after them, in the order Android wants.
 */
enum class ScreenshotDevice(val id: String, val qualifiers: String) {
    PHONE_PORTRAIT("phone", "w360dp-h780dp-port"),
    PHONE_LANDSCAPE("phoneland", "w800dp-h360dp-land"),
    TABLET("tablet", "w1280dp-h800dp-land"),

    /** A small phone, for checking that nothing important ends up below the fold. Not in the default matrix. */
    PHONE_SMALL("phonesmall", "w360dp-h640dp-port"),
}

/**
 * One cell of the screenshot matrix.
 *
 * @property fontScale The font size of the system, 1 for 100 % and 2 for 200 %.
 */
data class ScreenshotVariant(val device: ScreenshotDevice, val fontScale: Float, val dark: Boolean) {

    /** The file name without extension, such as `phone-dark-200`, and the name of the test in the report. */
    override fun toString(): String = "${device.id}-${if (dark) "dark" else "light"}-${(fontScale * 100).toInt()}"

    companion object {
        /**
         * All combinations, in the form the parameters of a `ParameterizedRobolectricTestRunner` take. The default is
         * the full matrix of 3 sizes x 2 font scales x 2 themes = 12 images per test.
         */
        fun matrix(
            devices: List<ScreenshotDevice> = listOf(
                ScreenshotDevice.PHONE_PORTRAIT,
                ScreenshotDevice.PHONE_LANDSCAPE,
                ScreenshotDevice.TABLET,
            ),
            fontScales: List<Float> = listOf(1f, 2f),
            darkThemes: List<Boolean> = listOf(true, false),
        ): List<Array<Any>> = devices.flatMap { device ->
            darkThemes.flatMap { dark ->
                fontScales.map { scale -> arrayOf<Any>(ScreenshotVariant(device, scale, dark)) }
            }
        }
    }
}

/**
 * Renders composables into PNG files under `app/build/screenshots/`, for one [variant] of the matrix. The window gets
 * the size, night mode and font scale of the variant before the activity starts, so `LocalConfiguration`,
 * `isSystemInDarkTheme()` and `sp` behave as on a device with these settings.
 *
 * Runs only with `./gradlew testDebugUnitTest -Pscreenshots` (classes named `*ScreenshotTest` are left out otherwise),
 * and needs `@GraphicsMode(GraphicsMode.Mode.NATIVE)` on the test class so that text and shapes are really drawn.
 *
 * @param locale A language such as `de` for the texts of the app, or null for English. It becomes part of the file
 * name, such as `phone-dark-200-de.png`.
 */
class ScreenshotRule(private val variant: ScreenshotVariant, private val locale: String? = null) : TestRule {

    /** The compose rule inside, for finding nodes or advancing the clock before [capture]. */
    val compose: ComposeContentTestRule = createComposeRule()

    override fun apply(base: Statement, description: Description): Statement {
        val inner = compose.apply(base, description)
        return object : Statement() {
            override fun evaluate() {
                Assume.assumeTrue("screenshots are off, run with -Pscreenshots", isEnabled)
                val night = if (variant.dark) "night" else "notnight"
                val language = locale?.let { "$it-" }.orEmpty()
                RuntimeEnvironment.setQualifiers("$language${variant.device.qualifiers}-$night-xhdpi")
                RuntimeEnvironment.setFontScale(variant.fontScale)
                inner.evaluate()
            }
        }
    }

    /**
     * Shows [content] in the app theme and saves the whole window as `<name>/<variant>.png`.
     *
     * @param seedColor The theme color; the system colors of Robolectric are not the ones of a phone, so a fixed seed
     * keeps the images comparable.
     * @param themed False to leave the theme to [content] itself.
     * @param settleMillis Real time to wait before the capture, for pictures computed on a background thread such as
     * `EffectStill`, which the compose rule does not wait for.
     * @param beforeCapture Runs once the content is shown, for example to step a stopped clock by a few frames.
     */
    fun capture(
        name: String,
        seedColor: Int? = DEFAULT_SEED,
        themed: Boolean = true,
        settleMillis: Long = 0,
        beforeCapture: () -> Unit = {},
        content: @Composable () -> Unit,
    ): File {
        compose.setContent {
            if (themed) {
                SmartSunriseTheme(darkTheme = isSystemInDarkTheme(), seedColor = seedColor, content = content)
            } else {
                content()
            }
        }
        compose.waitForIdle()
        beforeCapture()
        if (settleMillis > 0) {
            Thread.sleep(settleMillis)
            compose.waitForIdle()
        }
        return save(name, compose.onRoot())
    }

    /** Like [capture], but saves only the window of the dialog that [content] opens, without the screen behind it. */
    fun captureDialog(name: String, beforeCapture: () -> Unit = {}, content: @Composable () -> Unit): File {
        compose.setContent {
            SmartSunriseTheme(darkTheme = isSystemInDarkTheme(), seedColor = DEFAULT_SEED, content = content)
        }
        compose.waitForIdle()
        beforeCapture()
        compose.waitForIdle()
        return save(name, compose.onNode(isDialog()))
    }

    private fun save(name: String, node: SemanticsNodeInteraction): File {
        val bitmap = node.captureToImage().asAndroidBitmap()
        val suffix = locale?.let { "-$it" }.orEmpty()
        val file = File(outputDir, "$name/$variant$suffix.png").apply { parentFile?.mkdirs() }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return file
    }

    companion object {
        /** A warm orange, close to the colors of the design draft. */
        const val DEFAULT_SEED: Int = 0xFFE0703C.toInt()

        private val isEnabled: Boolean get() = System.getProperty("screenshots") == "true"
        private val outputDir: File get() = File(System.getProperty("screenshotDir") ?: "build/screenshots")
    }
}
