package de.sununtouch.smartsunrise.ui.screenshot

import android.app.Application
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performTouchInput
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import de.sununtouch.smartsunrise.data.SettingsRepository
import de.sununtouch.smartsunrise.domain.MiniGame
import de.sununtouch.smartsunrise.ui.games.GamePhase
import de.sununtouch.smartsunrise.ui.games.GameScreen
import de.sununtouch.smartsunrise.ui.games.GameSession
import de.sununtouch.smartsunrise.ui.games.GamesScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The games of the redesign (#10) in the screenshot matrix, in German like the draft: the overview with both tabs, the
 * start cards, Sun 2048 in the middle of a game, and the field of every game while it runs. The clock of the compose
 * rule stands still, so a running game shows its first frame.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GamesScreenshotTest(variant: ScreenshotVariant) {

    @get:Rule
    val rule = ScreenshotRule(variant, locale = "de")

    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.IO + Job())

    private val repository by lazy {
        SettingsRepository(
            PreferenceDataStoreFactory.create(scope = scope) {
                folder.newFile("settings.preferences_pb").also { it.delete() }
            },
        )
    }

    @After
    fun tearDown() {
        // Waits for the work in the scope to end, so that none of it fails on the files the test leaves behind (smart-sunrise#77).
        runBlocking { scope.coroutineContext.job.cancelAndJoin() }
    }

    /** Some results as after a few days of playing, so that the tiles show bests and "no result yet" side by side. */
    private fun seedResults() = runBlocking {
        repository.recordGameScore(MiniGame.SUN_HOPPER, 42)
        repository.recordGameScore(MiniGame.SNOOZE_HUNT, 18)
        repository.recordGameScore(MiniGame.ROOSTER_DUEL, 312)
        repository.recordGameScore(MiniGame.SUN_2048, 2048)
        repository.recordGameScore(MiniGame.STAR_SIGNS, 6)
        repository.recordGameScore(MiniGame.SHEEP_COUNT, 31)
        repository.recordGameScore(MiniGame.LIGHT_BEAM, 4)
    }

    /**
     * A game in [phase]. A running game asks for frames without end, so the clock of the compose rule stands still and
     * moves on by a few frames only, enough to read the stored results and to lay out the field.
     */
    private fun game(game: MiniGame, name: String, phase: GamePhase, startBoard: IntArray? = null) {
        val clock = rule.compose.mainClock
        clock.autoAdvance = phase != GamePhase.PLAYING
        rule.capture(name, settleMillis = SETTLE, beforeCapture = {
            if (!clock.autoAdvance) {
                // The stored results arrive from another thread; then a few frames show them.
                Thread.sleep(SETTLE)
                repeat(FRAMES) { clock.advanceTimeByFrame() }
            }
        }) {
            GameScreen(game, repository, onClose = {}, session = GameSession(phase), startBoard = startBoard)
        }
    }

    @Test
    fun overviewGames() {
        seedResults()
        rule.capture("overview-games", settleMillis = SETTLE) { GamesScreen(repository, {}, {}, startsWithTraining = false) }
    }

    @Test
    fun overviewTraining() {
        rule.capture("overview-training", settleMillis = SETTLE) { GamesScreen(repository, {}, {}, startsWithTraining = true) }
    }

    @Test
    fun startCard2048() = game(MiniGame.SUN_2048, "start-2048", GamePhase.READY)

    @Test
    fun startCardHopperWithBest() {
        seedResults()
        game(MiniGame.SUN_HOPPER, "start-hopper", GamePhase.READY)
    }

    @Test
    fun startCardTraining() = game(MiniGame.TRAIN_MATH, "start-training", GamePhase.READY)

    @Test
    fun pauseCard() = game(MiniGame.SNOOZE_HUNT, "pause-hunt", GamePhase.PAUSED)

    @Test
    fun sun2048InTheMiddleOfAGame() {
        seedResults()
        game(MiniGame.SUN_2048, "play-2048", GamePhase.PLAYING, startBoard = DRAFT_BOARD)
    }

    @Test
    fun playHopper() = game(MiniGame.SUN_HOPPER, "play-hopper", GamePhase.PLAYING)

    @Test
    fun playSnoozeHunt() = game(MiniGame.SNOOZE_HUNT, "play-hunt", GamePhase.PLAYING)

    @Test
    fun playEarlyBird() = game(MiniGame.EARLY_BIRD, "play-bird", GamePhase.PLAYING)

    @Test
    fun playRoosterDuel() = game(MiniGame.ROOSTER_DUEL, "play-rooster", GamePhase.PLAYING)

    @Test
    fun playTimeSense() = game(MiniGame.TIME_SENSE, "play-time", GamePhase.PLAYING)

    @Test
    fun playStarSigns() = game(MiniGame.STAR_SIGNS, "play-stars", GamePhase.PLAYING)

    @Test
    fun playSheepCount() = game(MiniGame.SHEEP_COUNT, "play-sheep", GamePhase.PLAYING)

    @Test
    fun playLightBeam() = game(MiniGame.LIGHT_BEAM, "play-beam", GamePhase.PLAYING)

    @Test
    fun endCardWithBestList() {
        seedResults()
        runBlocking {
            listOf(15, 12, 9, 7).forEach { repository.recordGameScore(MiniGame.SNOOZE_HUNT, it) }
        }
        game(MiniGame.SNOOZE_HUNT, "end-hunt", GamePhase.OVER)
    }

    /**
     * The rooster duel alone at the moment its clock rings. The duel waits a random time in real time, so the test taps
     * to start a round, sleeps past the longest wait and then lets a few frames run. (The same for two players did not
     * get its tap through to a half under Robolectric; that one was checked on the emulator.)
     */
    @Test
    fun roosterRinging() {
        val clock = rule.compose.mainClock
        clock.autoAdvance = false
        fun frames() = repeat(FRAMES) { clock.advanceTimeByFrame() }
        rule.capture("ringing-rooster", beforeCapture = {
            Thread.sleep(SETTLE)
            frames()
            // A tap on the field starts the round.
            rule.compose.onAllNodesWithText("Tippen zum Starten", substring = true).onFirst().performTouchInput { click() }
            frames()
            Thread.sleep(LONGEST_ROOSTER_WAIT)
            frames()
        }) {
            GameScreen(MiniGame.ROOSTER_DUEL, repository, onClose = {}, session = GameSession(GamePhase.PLAYING))
        }
    }

    companion object {
        private const val SETTLE = 300L
        private const val FRAMES = 3

        /** Longer than the longest wait of the rooster duel before its clock rings (1.5 s + up to 3.5 s). */
        private const val LONGEST_ROOSTER_WAIT = 5_200L

        /** The board of the draft: the sun, 512, 128, 32 / 256, 64, 16, 8 / -, 4, 8, 2 / -, -, 2, 4, as levels. */
        private val DRAFT_BOARD = intArrayOf(11, 9, 7, 5, 8, 6, 4, 3, 0, 2, 3, 1, 0, 0, 1, 2)

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants() = ScreenshotVariant.matrix()
    }
}
