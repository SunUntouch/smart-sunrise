package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimeEntryTest {

    @Test
    fun `the dial stays the start up to 130 percent`() {
        listOf(0.85f, 1f, 1.15f, 1.3f, 1.49f).forEach { assertFalse("font $it", TimeEntry.startsTyped(it)) }
    }

    @Test
    fun `typing is the start from 150 percent on`() {
        listOf(1.5f, 1.8f, 2f).forEach { assertTrue("font $it", TimeEntry.startsTyped(it)) }
    }
}
