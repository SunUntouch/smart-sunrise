package de.sununtouch.smartsunrise.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LogFileTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `lines come back in the order they were written`() {
        val log = LogFile(folder.root)

        log.append("first")
        log.append("second")

        assertEquals("first\nsecond\n", log.read())
    }

    @Test
    fun `reading without any line gives an empty text`() {
        assertEquals("", LogFile(folder.root).read())
    }

    @Test
    fun `a missing directory is created`() {
        val log = LogFile(File(folder.root, "logs"))

        log.append("line")

        assertEquals("line\n", log.read())
    }

    @Test
    fun `the newest lines survive and the size stays limited`() {
        val log = LogFile(folder.root, maxBytes = 100)

        repeat(1_000) { log.append("line number $it") }

        val text = log.read()
        assertTrue(text.endsWith("line number 999\n"))
        assertFalse(text.contains("line number 1\n"))
        assertTrue(text.length <= 2 * 100 + 40)
    }

    @Test
    fun `the old part comes before the new part`() {
        val log = LogFile(folder.root, maxBytes = 10)

        log.append("older line")
        log.append("newer line")

        assertEquals("older line\nnewer line\n", log.read())
    }
}
