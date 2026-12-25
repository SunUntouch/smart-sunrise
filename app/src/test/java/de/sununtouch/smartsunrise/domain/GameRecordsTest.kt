package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class GameRecordsTest {
    private val day = LocalDate.of(2026, 11, 4)

    private fun play(scores: List<Int>, game: MiniGame = MiniGame.SUN_HOPPER): Pair<GameRecord, Int?> =
        scores.fold(GameRecord() to null as Int?) { (record, _), score -> GameRecords.add(record, game, score, day, 1L) }

    @Test
    fun `the best five are kept best first, and a worse result does not get in`() {
        val (record, place) = play(listOf(3, 9, 1, 7, 5, 8, 2))

        assertEquals(listOf(9, 8, 7, 5, 3), record.top.map { it.score })
        assertEquals(7, record.plays)
        assertNull(place)
    }

    @Test
    fun `a new best is place 0, and an equal result goes after the older one`() {
        val (first, _) = play(listOf(5))
        val (better, place) = GameRecords.add(first, MiniGame.SUN_HOPPER, 6, day, 2L)
        assertEquals(0, place)

        val (equal, equalPlace) = GameRecords.add(better, MiniGame.SUN_HOPPER, 6, day.plusDays(1), 3L)
        assertEquals(1, equalPlace)
        assertEquals(day, equal.top[0].day)
        assertEquals(3L, equal.lastPlayedMillis)
    }

    @Test
    fun `a round without points counts as played but does not get into the list`() {
        val (record, place) = play(listOf(0))

        assertEquals(emptyList<GameScore>(), record.top)
        assertEquals(1, record.plays)
        assertNull(place)
    }

    @Test
    fun `for a reaction time the lower one is the better one`() {
        val (record, _) = play(listOf(300, 250, 400), MiniGame.ROOSTER_DUEL)

        assertEquals(listOf(250, 300, 400), record.top.map { it.score })
    }

    @Test
    fun `records survive being stored as text, and broken parts are left out`() {
        val records = mapOf(
            MiniGame.SUN_2048 to GameRecord(listOf(GameScore(120, day), GameScore(80, null)), plays = 4, lastPlayedMillis = 99L),
            MiniGame.EARLY_BIRD to GameRecord(),
        )

        assertEquals(records, GameRecords.fromText(GameRecords.toText(records)))
        assertEquals(emptyMap<MiniGame, GameRecord>(), GameRecords.fromText("GONE=1|2|3@4;SUN_HOPPER=broken"))
    }

    @Test
    fun `a day outside the calendar costs only the day`() {
        val records = GameRecords.fromText("SUN_HOPPER=1|1|5@99999999999999,4@${day.toEpochDay()}")

        assertEquals(listOf(GameScore(5, null), GameScore(4, day)), records[MiniGame.SUN_HOPPER]?.top)
    }

    @Test
    fun `each level of a training keeps its own best times, stored by its key`() {
        val easy = GameRecords.trainingKey(MiniGame.TRAIN_MATH, DismissTaskLevel.EASY)
        val hard = GameRecords.trainingKey(MiniGame.TRAIN_MATH, DismissTaskLevel.HARD)
        val records = mapOf(
            easy to GameRecord(listOf(GameScore(4_000, day)), plays = 1),
            hard to GameRecord(listOf(GameScore(9_000, day)), plays = 2),
        )

        assertEquals("TRAIN_MATH/EASY", easy)
        assertEquals(records, GameRecords.keyedFromText(GameRecords.keyedToText(records)))
    }

    @Test
    fun `the best score of an older version becomes the first result without a day`() {
        val records = GameRecords.fromBestScores(mapOf(MiniGame.SNOOZE_HUNT to 12))

        assertEquals(GameRecord(top = listOf(GameScore(12, null))), records[MiniGame.SNOOZE_HUNT])
    }
}
