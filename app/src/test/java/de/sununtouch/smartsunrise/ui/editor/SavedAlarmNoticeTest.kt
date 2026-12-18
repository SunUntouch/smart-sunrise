package de.sununtouch.smartsunrise.ui.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.time.Instant

class SavedAlarmNoticeTest {

    private val now = Instant.parse("2026-12-16T21:00:00Z")
    private val wakeAt = Instant.parse("2026-12-17T06:00:00Z")

    @Before
    fun clear() {
        SavedAlarmNotice.take(now)
    }

    @Test
    fun `a fresh notice is taken once`() {
        SavedAlarmNotice.post(wakeAt, now)
        assertEquals(wakeAt, SavedAlarmNotice.take(now.plusSeconds(1)))
        assertNull(SavedAlarmNotice.take(now.plusSeconds(1)))
    }

    @Test
    fun `an old notice is dropped`() {
        SavedAlarmNotice.post(wakeAt, now)
        assertNull(SavedAlarmNotice.take(now.plus(SavedAlarmNotice.MAX_AGE).plusSeconds(1)))
    }

    @Test
    fun `nothing posted means nothing to show`() {
        assertNull(SavedAlarmNotice.take(now))
    }

    @Test
    fun `the latest save wins`() {
        SavedAlarmNotice.post(wakeAt, now)
        val later = wakeAt.plusSeconds(3600)
        SavedAlarmNotice.post(later, now)
        assertEquals(later, SavedAlarmNotice.take(now))
    }
}
