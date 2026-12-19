package de.sununtouch.smartsunrise.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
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
 * fit at a space ("Anfragen an-" + "derer Apps"), so it stays off. Screen readers and tests get the [text] as it is,
 * without the invisible break.
 *
 * @param text The title.
 * @param style The text style; the default is the one the top app bar provides.
 * @param maxLines More lines end in "…"; two lines still fit beside the back arrow at 200 %.
 */
@Composable
fun TopBarTitle(text: String, modifier: Modifier = Modifier, style: TextStyle = LocalTextStyle.current, maxLines: Int = 2) {
    val shown = remember(text) { breakableAtHyphens(text) }
    Box(modifier.clearAndSetSemantics { this.text = AnnotatedString(text) }) {
        Text(
            shown,
            style = style.copy(lineBreak = LineBreak.Heading),
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A zero-width space: an invisible place where a line may break. Screen readers skip it. */
private const val BREAK_OPPORTUNITY = "\u200B"

private val HYPHEN_IN_WORD = Regex("(?<=\\p{L})-(?=[\\p{L}\\p{N}])")

/**
 * [text] with a break opportunity after every hyphen that follows a letter, such as in "Stoppuhr-Einstellungen",
 * "Uhr-Widgets" or "Sonnen-2048"; a minus before a number and a dash between spaces stay as they are.
 */
internal fun breakableAtHyphens(text: String): String = text.replace(HYPHEN_IN_WORD, "-$BREAK_OPPORTUNITY")
