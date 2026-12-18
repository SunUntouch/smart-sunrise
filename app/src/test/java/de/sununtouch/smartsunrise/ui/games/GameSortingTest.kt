package de.sununtouch.smartsunrise.ui.games

import de.sununtouch.smartsunrise.domain.GameRecord
import de.sununtouch.smartsunrise.domain.GameSort
import de.sununtouch.smartsunrise.domain.GameSortKey
import de.sununtouch.smartsunrise.domain.MiniGame
import java.text.Collator
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The order of the game tiles in the overview (SP1): by name, by the last round and by the number of rounds. */
class GameSortingTest {

    private val collator = Collator.getInstance(Locale.ENGLISH)
    private val titleOf: (MiniGame) -> String = { it.name }

    @Test
    fun byNameLeavesOutTheTrainings() {
        val games = sortedGames(GameSort(GameSortKey.NAME), emptyMap(), titleOf, collator)
        assertEquals(9, games.size)
        assertFalse(games.any { it.isTraining })
        assertEquals(MiniGame.EARLY_BIRD, games.first())
    }

    @Test
    fun choosingTheOrderAgainTurnsItAround() {
        val up = sortedGames(GameSort(GameSortKey.NAME), emptyMap(), titleOf, collator)
        val down = sortedGames(GameSort(GameSortKey.NAME, isDescending = true), emptyMap(), titleOf, collator)
        assertEquals(up.reversed(), down)
    }

    @Test
    fun recentFirstAndNeverPlayedLast() {
        val records = mapOf(
            MiniGame.SUN_2048 to GameRecord(plays = 1, lastPlayedMillis = 100),
            MiniGame.STAR_SIGNS to GameRecord(plays = 5, lastPlayedMillis = 300),
        )
        val games = sortedGames(GameSort(GameSortKey.LAST_PLAYED), records, titleOf, collator)
        assertEquals(listOf(MiniGame.STAR_SIGNS, MiniGame.SUN_2048), games.take(2))
    }

    @Test
    fun mostPlayedFirst() {
        val records = mapOf(
            MiniGame.SUN_2048 to GameRecord(plays = 7),
            MiniGame.STAR_SIGNS to GameRecord(plays = 2),
        )
        val games = sortedGames(GameSort(GameSortKey.PLAYS), records, titleOf, collator)
        assertEquals(listOf(MiniGame.SUN_2048, MiniGame.STAR_SIGNS), games.take(2))
    }

    @Test
    fun arrowShowsWhetherTheLargestIsOnTop() {
        assertFalse(GameSort(GameSortKey.NAME).isLargestFirst)
        assertTrue(GameSort(GameSortKey.LAST_PLAYED).isLargestFirst)
        assertTrue(GameSort(GameSortKey.PLAYS).isLargestFirst)
        assertFalse(GameSort(GameSortKey.PLAYS, isDescending = true).isLargestFirst)
    }
}
