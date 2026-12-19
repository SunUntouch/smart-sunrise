package de.sununtouch.smartsunrise.ui.common

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow

/**
 * The title of a top app bar that stays readable at a large font (#93): a long title such as
 * "Stoppuhr-Einstellungen" moves to a second line at its hyphen instead of breaking in the middle of a word, and
 * [LineBreak.Heading] balances both lines, the way the game titles do since #45.
 *
 * Android's text layout keeps a word with a hyphen together and then cuts it anywhere once it is too wide (at 200 %
 * "Stoppuhr-Einstellunge" + "n", or "Stoppuhr-Ei" + "nstellungen" when balanced), so [breakableAtHyphens] adds a
 * break opportunity after the hyphen. Automatic hyphenation would allow that break too, but it also split titles that
 * fit at a space ("Anfragen an-" + "derer Apps"), so it stays off.
 *
 * @param text The title.
 * @param style The text style; the default is the one the top app bar provides.
 * @param maxLines More lines end in "…"; two lines still fit beside the back arrow at 200 %.
 */
@Composable
fun TopBarTitle(text: String, modifier: Modifier = Modifier, style: TextStyle = LocalTextStyle.current, maxLines: Int = 2) {
    val shown = remember(text) { breakableAtHyphens(text) }
    Text(
        shown,
        modifier = modifier,
        style = style.copy(lineBreak = LineBreak.Heading),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

/** A zero-width space: an invisible place where a line may break. Screen readers skip it. */
private const val BREAK_OPPORTUNITY = "\u200B"

private val HYPHEN_IN_WORD = Regex("(?<=\\p{L})-(?=\\p{L})")

/**
 * [text] with a break opportunity after every hyphen between two letters, such as in "Stoppuhr-Einstellungen" or
 * "Uhr-Widgets"; a minus before a number or a dash between spaces stays as it is.
 */
internal fun breakableAtHyphens(text: String): String = text.replace(HYPHEN_IN_WORD, "-$BREAK_OPPORTUNITY")
