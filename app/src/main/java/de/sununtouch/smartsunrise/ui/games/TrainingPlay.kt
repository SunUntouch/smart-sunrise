package de.sununtouch.smartsunrise.ui.games

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.domain.DismissTask
import de.sununtouch.smartsunrise.domain.DismissTaskLevel
import de.sununtouch.smartsunrise.domain.MiniGame
import de.sununtouch.smartsunrise.ui.alarm.DismissTaskPanel

/**
 * The training of one task that can stop an alarm, at the level chosen on its start card, which keeps its own best
 * times, in the same card as on the alarm screen. The time
 * runs from the start card to the solved task. Leaving the app ends the attempt, and going on starts a new task, so
 * that a pause cannot help the time.
 */
@Composable
internal fun TrainingGame(game: MiniGame, context: GameContext) {
    val session = context.session
    val level = context.settings.trainingLevel
    // Only the settings of the task, so nothing to keep: the panel makes the question, and a rotation starts a new one.
    val task = remember(game, level) { DismissTask(kind = game.task ?: return@remember DismissTask(), level = level, count = MATH_COUNT) }
    var startedAt by rememberKept("TrainingGame.startedAt", session.round) { mutableStateOf<Long?>(null) }
    var attempt by rememberKept("TrainingGame.attempt", session.round) { mutableIntStateOf(0) }
    LaunchedEffect(session.phase) {
        when {
            session.isPlaying && startedAt == null -> startedAt = SystemClock.elapsedRealtime()
            !session.isPlaying && startedAt != null -> {
                startedAt = null
                attempt++
            }
        }
    }
    val startExtra = @Composable {
        SegmentGroup(
            options = DismissTaskLevel.entries,
            isSelected = { it == level },
            label = { stringResource(it.labelRes()) },
            onSelect = context.setTrainingLevel,
            role = Role.RadioButton,
        )
    }
    GameFrame(game, session, "", context.record, context.close, startExtra = startExtra) {
        Box(modifier = Modifier.fillMaxSize().background(gameColors(game).brush))
        if (session.isPlaying) {
            // A new attempt gets a new task, as the old one may have been seen during the pause.
            key(session.round, attempt) {
                TaskArea { modifier, availableHeight ->
                    DismissTaskPanel(
                        task = task,
                        themeColor = context.settings.themeColor,
                        onSolved = {
                            val started = startedAt
                            if (started != null) context.finish((SystemClock.elapsedRealtime() - started).toInt())
                        },
                        onBack = context.close,
                        modifier = modifier,
                        title = stringResource(R.string.training_card_title, stringResource(game.titleRes())),
                        availableHeight = availableHeight,
                    )
                }
            }
        }
    }
}

/**
 * Centers the card of a task and tells it the height it may take, so that the task is in view as a whole, as on the
 * alarm screen. Where the room is low, as on a phone in landscape, the card gets wide enough for its two columns and
 * keeps less distance above and below, since the app bar takes height the alarm screen has (smart-sunrise#67). It
 * scrolls, so that a large font cannot cut it off.
 */
@Composable
private fun TaskArea(card: @Composable (modifier: Modifier, availableHeight: Dp) -> Unit) {
    // The app bar keeps clear of a display cutout at the side by itself, the field of a game does not.
    val edges = WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)
    BoxWithConstraints(modifier = Modifier.fillMaxSize().windowInsetsPadding(edges)) {
        // A tablet in landscape has the height for one column, which a wide card would outgrow.
        val isLow = maxWidth > maxHeight && maxHeight < LOW_HEIGHT
        val verticalPadding = if (isLow) LOW_PADDING else CARD_PADDING
        val availableHeight = maxHeight - verticalPadding * 2
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = CARD_PADDING, vertical = verticalPadding),
        ) {
            card(Modifier.widthIn(max = if (isLow) WIDE_CARD_WIDTH else CARD_WIDTH), availableHeight)
        }
    }
}

private const val MATH_COUNT = 3
private val CARD_PADDING = 16.dp
private val LOW_PADDING = 4.dp
private val LOW_HEIGHT = 480.dp
private val CARD_WIDTH = 480.dp
private val WIDE_CARD_WIDTH = 720.dp

private fun DismissTaskLevel.labelRes(): Int = when (this) {
    DismissTaskLevel.EASY -> R.string.dismiss_task_easy
    DismissTaskLevel.MEDIUM -> R.string.dismiss_task_medium
    DismissTaskLevel.HARD -> R.string.dismiss_task_hard
}
