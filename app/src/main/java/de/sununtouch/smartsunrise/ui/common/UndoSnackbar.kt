package de.sununtouch.smartsunrise.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.sununtouch.smartsunrise.R
import kotlinx.coroutines.withTimeoutOrNull

private val MIN_WIDTH_BESIDE_BUTTON = 340.dp
private const val MILLIS_PER_SECOND = 1_000L

/**
 * Offers to undo a deletion, and replaces the offer of an earlier one, which then stays deleted. Returns whether the
 * user took the offer.
 */
suspend fun SnackbarHostState.offerUndo(message: String, undoLabel: String, seconds: Int): Boolean {
    currentSnackbarData?.dismiss()
    // Indefinite with a timeout, as the snackbar itself only knows its two fixed durations.
    val result = withTimeoutOrNull(seconds * MILLIS_PER_SECOND) {
        showSnackbar(message = message, actionLabel = undoLabel, duration = SnackbarDuration.Indefinite)
    }
    return result == SnackbarResult.ActionPerformed
}

/**
 * Goes over the content of a Scaffold, for offers to undo and for plain messages. With [hasAddButton] it sits next to
 * that button if both fit and above it otherwise, and without one it takes the whole width.
 *
 * @param bottomClearance Room to keep free at the bottom, for buttons that must stay reachable below it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UndoSnackbarHost(
    state: SnackbarHostState,
    padding: PaddingValues,
    hasAddButton: Boolean = true,
    bottomClearance: Dp = 0.dp,
) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
        val fitsBeside = maxWidth >= MIN_WIDTH_BESIDE_BUTTON
        val endPadding = if (hasAddButton && fitsBeside) 76.dp else 4.dp
        val bottomPadding = (if (hasAddButton && !fitsBeside) 76.dp else 8.dp) + bottomClearance
        SnackbarHost(
            hostState = state,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 4.dp, end = endPadding, bottom = bottomPadding),
        ) { data ->
            // Wiping it away only ends the offer, like letting it run out.
            key(data) {
                val swipe = rememberSwipeToDismissBoxState()
                LaunchedEffect(swipe.currentValue) {
                    if (swipe.currentValue != SwipeToDismissBoxValue.Settled) data.dismiss()
                }
                val isUndo = data.visuals.actionLabel != null
                SwipeToDismissBox(state = swipe, backgroundContent = {}) {
                    Snackbar(
                        shape = RoundedCornerShape(16.dp),
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(12.dp),
                        // Only an offer to undo has an action, a plain message such as a hint has none.
                        action = if (isUndo) {
                            {
                                TextButton(onClick = data::performAction) {
                                    Text(stringResource(R.string.action_undo), fontWeight = FontWeight.Bold)
                                }
                            }
                        } else {
                            null
                        },
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            // Decorative, as the message next to it says the same.
                            if (isUndo) Icon(painterResource(R.drawable.ic_delete), contentDescription = null)
                            // At 200 % font size, a long German word is wider than the room beside the button.
                            Text(data.visuals.message, style = LocalTextStyle.current.copy(hyphens = Hyphens.Auto))
                        }
                    }
                }
            }
        }
    }
}
