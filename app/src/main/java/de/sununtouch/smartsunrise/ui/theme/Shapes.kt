package de.sununtouch.smartsunrise.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The shape scale of the app (design base B4). Switches and buttons stay fully round, as in Material.
 *
 * @property card Cards, 24 dp.
 * @property hero The large card at the top, 28 dp.
 * @property field Input fields, 12 dp.
 * @property fab The floating action button, 16 dp.
 * @property full Fully round, for pills, switches and buttons.
 */
@Immutable
data class AppShapes(
    val card: Shape = RoundedCornerShape(CARD),
    val hero: Shape = RoundedCornerShape(HERO),
    val field: Shape = RoundedCornerShape(FIELD),
    val fab: Shape = RoundedCornerShape(FAB),
    val full: Shape = CircleShape,
) {
    /**
     * The shape of one segment in a connected button group such as the weekdays: the outer corners of the first and
     * the last segment are round (24 dp), all others small (6 dp).
     */
    fun groupSegment(index: Int, count: Int): Shape {
        val isFirst = index == 0
        val isLast = index == count - 1
        return RoundedCornerShape(
            topStart = if (isFirst) GROUP_OUTER else GROUP_INNER,
            bottomStart = if (isFirst) GROUP_OUTER else GROUP_INNER,
            topEnd = if (isLast) GROUP_OUTER else GROUP_INNER,
            bottomEnd = if (isLast) GROUP_OUTER else GROUP_INNER,
        )
    }

    /** The scale placed into the slots of Material: cards (medium), the FAB (large) and dialogs (extra large). */
    fun toMaterialShapes(base: Shapes = Shapes()): Shapes = base.copy(
        medium = RoundedCornerShape(CARD),
        large = RoundedCornerShape(FAB),
        extraLarge = RoundedCornerShape(HERO),
    )

    companion object {
        /** Corner radius of cards. */
        val CARD: Dp = 24.dp

        /** Corner radius of the hero card. */
        val HERO: Dp = 28.dp

        /** Corner radius of input fields. */
        val FIELD: Dp = 12.dp

        /** Corner radius of the floating action button. */
        val FAB: Dp = 16.dp

        /** Outer corner radius of a button group. */
        val GROUP_OUTER: Dp = 24.dp

        /** Inner corner radius between the segments of a button group. */
        val GROUP_INNER: Dp = 6.dp
    }
}
