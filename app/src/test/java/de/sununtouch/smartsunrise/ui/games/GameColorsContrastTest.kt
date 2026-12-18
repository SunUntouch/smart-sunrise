package de.sununtouch.smartsunrise.ui.games

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import de.sununtouch.smartsunrise.domain.MiniGame
import de.sununtouch.smartsunrise.domain.ReadableColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Rule B2 of the design base (#52) for the fixed colors of the games (#10): text at least 4.5:1, large bold text and the
 * things needed to play at least 3:1, each against both ends of the gradient it stands on.
 */
class GameColorsContrastTest {

    private fun contrast(first: Color, second: Color) = ReadableColor.contrast(first.toArgb(), second.toArgb())

    @Test
    fun allFixedPairsReachTheirContrast() {
        val failures = gameContrastChecks().mapNotNull { check ->
            val best = check.colors.maxOf { contrast(it, check.background) }
            if (best >= check.need.minimum) null else "${check.name}: %.2f < ${check.need.minimum}".format(best)
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun everyGameHasItsFieldText() {
        val names = gameContrastChecks().map { it.name }
        MiniGame.entries.forEach { game -> assertTrue(game.name, "${game.name} field text" in names) }
    }

    @Test
    fun allElevenTilesOf2048AreChecked() {
        val tiles = gameContrastChecks().filter { it.name.startsWith("2048 tile") }
        assertEquals(11 * 3, tiles.size)
    }

    @Test
    fun tileTextReachesTextContrastOnTheMiddleOfEveryTile() {
        for (level in 1..11) {
            val (from, to) = sun2048TileColors(level)
            val ratio = contrast(sun2048TileText(level), middleOf(from, to))
            assertTrue("level $level: $ratio", ratio >= 4.5)
        }
    }

    @Test
    fun tileTextIsWhiteOnNightAndBlackOnTheSun() {
        assertEquals(Color.White, sun2048TileText(1))
        assertEquals(Color.Black, sun2048TileText(11))
    }

    @Test
    fun tileColorsFollowTheDraft() {
        assertEquals(Color(0xFF2B2350) to Color(0xFF3B2D6B), sun2048TileColors(1))
        assertEquals(Color(0xFFFFE68A) to Color(0xFFFFF6C8), sun2048TileColors(11))
        // Levels above the sun keep its colors.
        assertEquals(sun2048TileColors(11), sun2048TileColors(12))
    }

    @Test
    fun gamePairsFollowTheDraft() {
        assertEquals(GameColors(Color(0xFF1B1C4A), Color(0xFFFF8A5C)), gameColors(MiniGame.SUN_HOPPER))
        assertEquals(GameColors(Color(0xFF241A4A), Color(0xFFFFD25A)), gameColors(MiniGame.SUN_2048))
        assertEquals(GameColors(Color(0xFF2A0F3A), Color(0xFFFFD9A0)), gameColors(MiniGame.LIGHT_BEAM))
    }
}
