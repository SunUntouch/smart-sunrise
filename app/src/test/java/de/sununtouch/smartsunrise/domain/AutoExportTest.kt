package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

class AutoExportTest {

    private val berlin = ZoneId.of("Europe/Berlin")

    private fun at(text: String): Instant = LocalDateTime.parse(text).atZone(berlin).toInstant()

    private fun savedAt(text: String) = AutoExport(folder = "content://tree", lastSavedAt = at(text))

    @Test
    fun `nothing is due without a folder`() {
        assertFalse(AutoExport().isDue(at("2026-12-17T12:00"), berlin))
    }

    @Test
    fun `the first backup is due right away`() {
        assertTrue(AutoExport(folder = "content://tree").isDue(at("2026-12-17T12:00"), berlin))
    }

    @Test
    fun `one backup is enough for a calendar day`() {
        assertFalse(savedAt("2026-12-17T00:01").isDue(at("2026-12-17T23:59"), berlin))
    }

    @Test
    fun `the next calendar day is due, however short the time between`() {
        assertTrue(savedAt("2026-12-17T23:59").isDue(at("2026-12-18T00:01"), berlin))
    }

    @Test
    fun `the day is that of the time zone`() {
        val auto = savedAt("2026-12-17T23:30")
        val now = at("2026-12-18T00:30")

        assertTrue(auto.isDue(now, berlin))
        // Both moments are on the 17th in UTC.
        assertFalse(auto.isDue(now, ZoneId.of("UTC")))
    }

    @Test
    fun `a backup from the future does not hold back those of today`() {
        assertTrue(savedAt("2030-01-01T12:00").isDue(at("2026-12-17T12:00"), berlin))
    }

    @Test
    fun `failures are reported after three days and only once`() {
        val failing = savedAt("2026-12-17T12:00").copy(failedSince = at("2026-12-18T12:00"))

        assertFalse(savedAt("2026-12-17T12:00").needsReport(at("2027-01-31T12:00")))
        assertFalse(failing.needsReport(at("2026-12-21T11:59")))
        assertTrue(failing.needsReport(at("2026-12-21T12:00")))
        assertFalse(failing.copy(isFailureReported = true).needsReport(at("2026-12-21T12:00")))
    }

    @Test
    fun `file names sort by time`() {
        val names = listOf("2026-12-17T09:05:07", "2026-12-17T14:00:00", "2027-01-02T00:00:00")
            .map { AutoExport.fileName(at(it), berlin) }

        assertEquals("smart-sunrise-auto-2026-12-17_09-05-07.json", names.first())
        assertEquals(names.sorted(), names)
    }

    @Test
    fun `seven files stay and the oldest go`() {
        val files = (1..9).map { "file$it" }

        assertEquals(emptyList<String>(), AutoExport.outdated(files.take(7)))
        assertEquals(listOf("file1", "file2"), AutoExport.outdated(files))
    }

    @Test
    fun `the newest file with alarms stays while all newer ones have none`() {
        val files = (1..9).map { "file$it" }

        assertEquals(listOf("file1"), AutoExport.outdated(files, withoutAlarms = files.drop(2).toSet()))
        assertEquals(listOf("file2"), AutoExport.outdated(files, withoutAlarms = files.drop(1).toSet()))
        assertEquals("one with alarms among the seven", listOf("file1", "file2"), AutoExport.outdated(files, withoutAlarms = files.drop(3).toSet()))
        assertEquals("never any alarms", listOf("file1", "file2"), AutoExport.outdated(files, withoutAlarms = files.toSet()))
    }
}
