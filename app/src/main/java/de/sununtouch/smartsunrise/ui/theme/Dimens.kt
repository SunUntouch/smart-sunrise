package de.sununtouch.smartsunrise.ui.theme

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The measures of the design base (B7), the same on every screen. */
object AppDimens {
    /** The margin between the content and the edges of the screen. */
    val screenMargin: Dp = 16.dp

    /** The space between two cards in a list. */
    val cardSpacing: Dp = 12.dp

    /** The widest a column of content gets, so that lines stay readable on a tablet or in landscape. */
    val maxContentWidth: Dp = 560.dp

    /** The free space below the last item of a list, so that the floating action button covers nothing. */
    val fabClearance: Dp = 96.dp

    /** From this window width on, the navigation is a rail at the start instead of a bar at the bottom (B5). */
    val railMinWidth: Dp = 600.dp
}

/**
 * The look without a gradient (design base B6), for places with a foreign background such as widgets and
 * notifications: a calm surface, a sun icon in the start color of the alarm (limited with
 * `SkyColors.limit`), and large type.
 */
object PlainLook {
    /** The size of the sun icon. */
    val iconSize: Dp = 36.dp

    /** The size of the time, in dp so that it can also be used in a widget. */
    val timeSize: Dp = 30.dp

    /** The space between the icon and the text. */
    val iconSpacing: Dp = 12.dp

    /** The inner margin of the surface. */
    val padding: Dp = 14.dp

    /** The corner radius of the surface. */
    val cornerRadius: Dp = 16.dp
}
