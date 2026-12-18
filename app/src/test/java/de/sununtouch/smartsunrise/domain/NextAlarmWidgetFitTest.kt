package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NextAlarmWidgetFitTest {

    @Test
    fun `a widget of the usual size keeps the look of the draft`() {
        assertEquals(NextAlarmWidgetFit.STEPS.first(), NextAlarmWidgetFit.choose(150f, 1f, 2))
    }

    @Test
    fun `the smallest placement keeps the whole line at normal font size`() {
        val fit = NextAlarmWidgetFit.choose(90f, 1f, 1)
        assertEquals(NextAlarmWidgetFit.Line.FULL, fit.line)
        assertTrue(fit.heightDp(1f, 1) <= 90f)
    }

    @Test
    fun `less room gives up the sunrise start before the remaining time`() {
        val fits = listOf(150f, 120f, 100f, 90f, 75f, 60f).map { NextAlarmWidgetFit.choose(it, 2f, 2).line }
        // Once a part is gone, it does not come back on a smaller widget.
        assertEquals(fits, fits.sortedBy { it.ordinal })
        assertEquals(NextAlarmWidgetFit.Line.NONE, NextAlarmWidgetFit.choose(60f, 2f, 2).line)
    }

    @Test
    fun `the chosen step fits wherever one does`() {
        listOf(1f, 1.3f, 2f).forEach { scale ->
            (60..200 step 5).forEach { height ->
                val fit = NextAlarmWidgetFit.choose(height.toFloat(), scale, 2)
                val anyFits = NextAlarmWidgetFit.STEPS.any { it.heightDp(scale, 2) <= height }
                if (anyFits) assertTrue("$height dp at $scale", fit.heightDp(scale, 2) <= height)
            }
        }
    }

    @Test
    fun `without an alarm the room around shrinks on a small widget with a large font`() {
        assertEquals(16, NextAlarmWidgetFit.paddingWithoutAlarm(150f, 1f))
        assertEquals(8, NextAlarmWidgetFit.paddingWithoutAlarm(90f, 2f))
    }
}
