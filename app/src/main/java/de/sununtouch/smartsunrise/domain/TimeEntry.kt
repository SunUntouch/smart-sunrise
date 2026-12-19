package de.sununtouch.smartsunrise.domain

/**
 * How the time dialog of the alarm editor starts (#93). The 24-hour dial of Material 3 puts its inner and outer ring of
 * numbers on top of each other at a large font, so from [TYPED_FROM_FONT_SCALE] on the dialog starts with the fields for
 * typing the time. The switch in the dialog still leads to the dial.
 */
object TimeEntry {
    /** The system font scale from which the dialog starts with typing: 150 %. */
    const val TYPED_FROM_FONT_SCALE = 1.5f

    /** Whether the time dialog starts with the fields for typing at the system [fontScale]. */
    fun startsTyped(fontScale: Float): Boolean = fontScale >= TYPED_FROM_FONT_SCALE
}
