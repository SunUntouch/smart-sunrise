package de.sununtouch.smartsunrise.ui.common

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class DateFormatTest {

    private val today = LocalDate.of(2026, 12, 16)

    @Test
    fun `a date in the current year leaves out the year`() {
        assertEquals("EEEdM", dateSkeleton(LocalDate.of(2026, 12, 18), today))
        assertEquals("EEEdM", dateSkeleton(LocalDate.of(2026, 1, 1), today))
    }

    @Test
    fun `a date in another year names it`() {
        assertEquals("EEEdMy", dateSkeleton(LocalDate.of(2027, 1, 4), today))
        assertEquals("EEEdMy", dateSkeleton(LocalDate.of(2025, 12, 31), today))
    }
}
