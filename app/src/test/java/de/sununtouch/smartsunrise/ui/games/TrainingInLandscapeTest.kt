package de.sununtouch.smartsunrise.ui.games

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import de.sununtouch.smartsunrise.data.SettingsRepository
import de.sununtouch.smartsunrise.domain.MiniGame
import de.sununtouch.smartsunrise.ui.alarm.SUN_FIELD_TAG
import de.sununtouch.smartsunrise.ui.theme.SmartSunriseTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The trainings on a low phone in landscape, below the app bar: the task is in view as a whole without scrolling
 * (smart-sunrise#67). The height is that of a phone of 360 dp without its status bar, which Robolectric leaves out.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w800dp-h336dp-land")
class TrainingInLandscapeTest(private val fontScale: Float) {

    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.IO + Job())

    @After
    fun tearDown() {
        // Waits for the work in the scope to end, so that none of it fails on the files the test leaves behind (smart-sunrise#77).
        runBlocking { scope.coroutineContext.job.cancelAndJoin() }
    }

    private fun show(game: MiniGame) {
        val repository = SettingsRepository(
            PreferenceDataStoreFactory.create(scope = scope) {
                folder.newFile("settings.preferences_pb").also { it.delete() }
            },
        )
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                SmartSunriseTheme(darkTheme = true) {
                    GameScreen(game, repository, onClose = {}, session = GameSession(GamePhase.PLAYING))
                }
            }
        }
    }

    /** Displayed as a whole inside the screen, at least [minHeight] high. */
    private fun SemanticsNodeInteraction.assertInView(minHeight: Dp = 48.dp) {
        assertIsDisplayed()
        assertHeightIsAtLeast(minHeight)
        val screen = compose.onRoot().fetchSemanticsNode().size
        val node = fetchSemanticsNode()
        // The bounds in the root are clipped, so a cut off node only shows in its place and full size.
        val top = node.positionInRoot.y
        assertTrue("$top + ${node.size} lies outside of $screen at $fontScale", top >= 0 && top + node.size.height <= screen.height + 1)
    }

    @Test
    fun `the sum and all keys are in view together`() {
        show(MiniGame.TRAIN_MATH)
        compose.onNodeWithText("= ?", substring = true).assertInView(minHeight = 0.dp)
        compose.onNodeWithText("1").assertInView()
        compose.onNodeWithText("OK").assertInView()
        compose.onNodeWithContentDescription("Delete").assertInView()
    }

    @Test
    fun `all tiles are in view while the sequence plays`() {
        show(MiniGame.TRAIN_MEMORY)
        for (tile in 1..9) compose.onNodeWithContentDescription("Tile $tile").assertInView(minHeight = MIN_TILE)
    }

    @Test
    fun `the field with the sun at its bottom is in view`() {
        show(MiniGame.TRAIN_SUN)
        compose.onNodeWithTag(SUN_FIELD_TAG).assertInView(minHeight = 120.dp)
    }

    companion object {
        private val MIN_TILE = 40.dp

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun scales(): List<Array<Any>> = listOf(arrayOf<Any>(1f), arrayOf<Any>(2f))
    }
}
