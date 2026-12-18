package de.sununtouch.smartsunrise.domain

import java.time.LocalDate

/** One result in the list of the best, with the day it was reached, unknown for a best score of older versions. */
data class GameScore(val score: Int, val day: LocalDate?)

/**
 * What is kept of a game: the best results, best first, how many rounds were played, and when the last one ended,
 * for sorting the games.
 */
data class GameRecord(
    val top: List<GameScore> = emptyList(),
    val plays: Int = 0,
    val lastPlayedMillis: Long? = null,
) {
    val best: Int? get() = top.firstOrNull()?.score
}

/** Keeps the best results of the games and reads and writes them as text. */
object GameRecords {
    const val TOP_SIZE = 5

    /**
     * Adds a finished round. A result as good as an older one goes after it, so that the older one keeps its place. A
     * round without a single point only counts as played, as nothing was reached that a list of the best should show.
     *
     * @return The new record and the place of [score] in the list, from 0 for the best, or null if it did not get in.
     */
    fun add(record: GameRecord, game: MiniGame, score: Int, day: LocalDate, nowMillis: Long): Pair<GameRecord, Int?> {
        if (!game.lowerIsBetter && score <= 0) return record.copy(plays = record.plays + 1, lastPlayedMillis = nowMillis) to null
        val place = record.top.indexOfFirst { game.isBetter(score, it.score) }.let { if (it < 0) record.top.size else it }
        val top = (record.top.take(place) + GameScore(score, day) + record.top.drop(place)).take(TOP_SIZE)
        val updated = record.copy(top = top, plays = record.plays + 1, lastPlayedMillis = nowMillis)
        return updated to place.takeIf { it < TOP_SIZE }
    }

    private const val GAME_SEPARATOR = ";"
    private const val PART_SEPARATOR = "|"
    private const val SCORE_SEPARATOR = ","
    private const val DAY_SEPARATOR = "@"
    private const val LEVEL_SEPARATOR = "/"

    /** As `GAME=plays|last|score@day,score@day;...`, with an empty day for an unknown one. */
    fun toText(records: Map<MiniGame, GameRecord>): String = keyedToText(records.mapKeys { it.key.name })

    /** Reads what [toText] wrote. A game or a result it cannot read is left out, so that it does not cost the others. */
    fun fromText(text: String?): Map<MiniGame, GameRecord> = keyedFromText(text).mapNotNull { (key, record) ->
        MiniGame.entries.firstOrNull { it.name == key }?.let { it to record }
    }.toMap()

    /** The key of the records of a training at one level, such as `TRAIN_MATH/HARD`. */
    fun trainingKey(game: MiniGame, level: DismissTaskLevel): String = "${game.name}$LEVEL_SEPARATOR${level.name}"

    /** Like [toText], for records by any key without the separators, such as those of [trainingKey]. */
    fun keyedToText(records: Map<String, GameRecord>): String = records.entries.joinToString(GAME_SEPARATOR) { (key, record) ->
        val top = record.top.joinToString(SCORE_SEPARATOR) { "${it.score}$DAY_SEPARATOR${it.day?.toEpochDay() ?: ""}" }
        "$key=${record.plays}$PART_SEPARATOR${record.lastPlayedMillis ?: ""}$PART_SEPARATOR$top"
    }

    fun keyedFromText(text: String?): Map<String, GameRecord> = text.orEmpty().split(GAME_SEPARATOR).mapNotNull { entry ->
        val key = entry.substringBefore('=', "").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        val parts = entry.substringAfter('=', "").split(PART_SEPARATOR)
        if (parts.size != 3) return@mapNotNull null
        val top = parts[2].split(SCORE_SEPARATOR).mapNotNull { item ->
            val score = item.substringBefore(DAY_SEPARATOR).toIntOrNull() ?: return@mapNotNull null
            GameScore(score, item.substringAfter(DAY_SEPARATOR, "").toLongOrNull()?.let(LocalDate::ofEpochDay))
        }
        key to GameRecord(top, parts[0].toIntOrNull() ?: 0, parts[1].toLongOrNull())
    }.toMap()

    /** The best scores of older versions, each as the only result with an unknown day. */
    fun fromBestScores(scores: Map<MiniGame, Int>): Map<MiniGame, GameRecord> =
        scores.mapValues { (_, score) -> GameRecord(top = listOf(GameScore(score, null))) }
}
