package de.sununtouch.smartsunrise.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A text on the left and buttons on the right that behaves like `flex-wrap` in the drafts: the [trailing] part moves to a
 * line of its own, end-aligned below the [lead], when the lead would get less than [leadBasis] or less than its longest
 * word. This keeps a large font from breaking words in the middle (#45) and buttons from being squeezed.
 *
 * @param keepsLeadOnOneLine Moves the trailing part down as soon as the lead no longer fits on one line, for a short
 * label beside a button. Words with a hyphen, such as "Akku-Optimierung", count as one word when the text is laid out
 * but as two when its narrowest width is asked, so only this keeps them whole.
 * @param gap The space between both parts on one line.
 * @param lineGap The space between both lines once the trailing part moved down.
 */
@Composable
fun WrapRow(
    lead: @Composable () -> Unit,
    trailing: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    leadBasis: Dp = 0.dp,
    gap: Dp = 8.dp,
    lineGap: Dp = 4.dp,
    keepsLeadOnOneLine: Boolean = false,
) {
    Layout(contents = listOf(lead, trailing), modifier = modifier) { (leadMeasurables, trailingMeasurables), constraints ->
        val space = gap.roundToPx()
        val leadMeasurable = leadMeasurables.first()
        val trailingPlaceable = trailingMeasurables.first().measure(constraints.copy(minWidth = 0, minHeight = 0))
        val width = constraints.maxWidth
        val leadWidth = if (keepsLeadOnOneLine) {
            leadMeasurable.maxIntrinsicWidth(Constraints.Infinity)
        } else {
            leadMeasurable.minIntrinsicWidth(Constraints.Infinity)
        }
        val basis = maxOf(leadBasis.roundToPx(), leadWidth)
        if (basis + space + trailingPlaceable.width <= width) {
            val leadPlaceable = leadMeasurable.measure(Constraints(maxWidth = width - space - trailingPlaceable.width))
            val height = maxOf(leadPlaceable.height, trailingPlaceable.height, constraints.minHeight)
            layout(width, height) {
                leadPlaceable.place(0, (height - leadPlaceable.height) / 2)
                trailingPlaceable.place(width - trailingPlaceable.width, (height - trailingPlaceable.height) / 2)
            }
        } else {
            val leadPlaceable = leadMeasurable.measure(Constraints(maxWidth = width))
            val top = leadPlaceable.height + lineGap.roundToPx()
            layout(width, maxOf(top + trailingPlaceable.height, constraints.minHeight)) {
                leadPlaceable.place(0, 0)
                trailingPlaceable.place(width - trailingPlaceable.width, top)
            }
        }
    }
}
