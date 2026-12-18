package de.sununtouch.smartsunrise.ui.widget

import androidx.annotation.IdRes
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.domain.ClockWidgetNotePosition

/** A text with the four copies behind it that make up its outline, as a widget cannot give a text a real one. */
internal class TextViews(@param:IdRes val main: Int, vararg outlines: Int) {
    val outlines = outlines.toList()
    val all = this.outlines + main
}

internal val TIME_VIEWS = TextViews(
    R.id.widget_clock_time,
    R.id.widget_clock_time_outline1,
    R.id.widget_clock_time_outline2,
    R.id.widget_clock_time_outline3,
    R.id.widget_clock_time_outline4,
)
internal val DATE_VIEWS = TextViews(
    R.id.widget_clock_date,
    R.id.widget_clock_date_outline1,
    R.id.widget_clock_date_outline2,
    R.id.widget_clock_date_outline3,
    R.id.widget_clock_date_outline4,
)
internal val NOTE_VIEWS = mapOf(
    ClockWidgetNotePosition.ABOVE to TextViews(
        R.id.widget_clock_note_above,
        R.id.widget_clock_note_above_outline1,
        R.id.widget_clock_note_above_outline2,
        R.id.widget_clock_note_above_outline3,
        R.id.widget_clock_note_above_outline4,
    ),
    ClockWidgetNotePosition.BELOW to TextViews(
        R.id.widget_clock_note_below,
        R.id.widget_clock_note_below_outline1,
        R.id.widget_clock_note_below_outline2,
        R.id.widget_clock_note_below_outline3,
        R.id.widget_clock_note_below_outline4,
    ),
    ClockWidgetNotePosition.LEFT to TextViews(
        R.id.widget_clock_note_left,
        R.id.widget_clock_note_left_outline1,
        R.id.widget_clock_note_left_outline2,
        R.id.widget_clock_note_left_outline3,
        R.id.widget_clock_note_left_outline4,
    ),
    ClockWidgetNotePosition.RIGHT to TextViews(
        R.id.widget_clock_note_right,
        R.id.widget_clock_note_right_outline1,
        R.id.widget_clock_note_right_outline2,
        R.id.widget_clock_note_right_outline3,
        R.id.widget_clock_note_right_outline4,
    ),
)

/** The empty places that the world clocks get added to, as many as fit. */
internal val WORLD_CONTAINERS = mapOf(
    ClockWidgetNotePosition.ABOVE to R.id.widget_clock_worlds_above,
    ClockWidgetNotePosition.BELOW to R.id.widget_clock_worlds_below,
    ClockWidgetNotePosition.LEFT to R.id.widget_clock_worlds_left,
    ClockWidgetNotePosition.RIGHT to R.id.widget_clock_worlds_right,
)

/** The views of one world clock, which are the same in each of them, as each is a widget view of its own. */
internal val WORLD_ITEM_VIEWS = TextViews(
    R.id.widget_clock_world,
    R.id.widget_clock_world_outline1,
    R.id.widget_clock_world_outline2,
    R.id.widget_clock_world_outline3,
    R.id.widget_clock_world_outline4,
)
