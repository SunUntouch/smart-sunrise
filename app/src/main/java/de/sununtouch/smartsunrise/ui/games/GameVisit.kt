package de.sununtouch.smartsunrise.ui.games

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel

/**
 * One visit of a game, kept across the activity being recreated, as on a rotation (#66): the [session] with its cards
 * and the state of the game, such as the board of Sun 2048 or the clouds of the hopper. It belongs to the navigation
 * entry of the game, so leaving the game with back ends it and the next visit starts fresh.
 *
 * It holds only plain game objects and Compose state, never a context, sounds or resources.
 */
internal class GameVisit : ViewModel() {
    val session = GameSession()

    private class Kept(val round: Int?, val value: Any?)

    private val kept = mutableMapOf<String, Kept>()

    /**
     * The value kept under [name] for [round], made by [create] the first time. A value of a new round drops those of
     * the rounds before; a value without a round is kept for the whole visit.
     */
    fun <T> keep(name: String, round: Int?, create: () -> T): T {
        val key = if (round == null) name else "$name@$round"
        kept[key]?.let {
            @Suppress("UNCHECKED_CAST")
            return it.value as T
        }
        if (round != null) kept.values.removeAll { it.round != null && it.round < round }
        return create().also { kept[key] = Kept(round, it) }
    }

    /** How many values are kept now, for the tests. */
    val size: Int get() = kept.size
}

/** The visit of the game on screen, or null where a game is shown without one, as in the screenshots. */
internal val LocalGameVisit: ProvidableCompositionLocal<GameVisit?> = staticCompositionLocalOf { null }

/**
 * Like `remember(round)`, but kept in the [GameVisit] of the game, so that it survives a rotation. [name] tells the
 * values of one game apart and must be unique within it.
 */
@Composable
internal fun <T> rememberKept(name: String, round: Int?, create: () -> T): T {
    val visit = LocalGameVisit.current
    // The name is a key too: a screen that switches it, such as the rooster game between its modes, gets the value
    // kept under the new name and not the one it already holds.
    return remember(visit, name, round) { if (visit != null) visit.keep(name, round, create) else create() }
}
