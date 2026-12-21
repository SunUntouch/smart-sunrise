package de.sununtouch.smartsunrise.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LicenseTextTest {

    @Test
    fun `the lines of a paragraph are joined`() {
        val text = "  Title\r\n\r\nFirst line\r\nsecond line\r\n  \r\n\r\nLast\r\n"
        assertEquals(listOf("Title", "First line second line", "Last"), licenseParagraphs(text))
    }

    @Test
    fun `each point of a list is a paragraph of its own`() {
        val text = "Conditions:\n\n    * First\npoint\n    * Second\n\nEnd"
        assertEquals(listOf("Conditions:", "* First point", "* Second", "End"), licenseParagraphs(text))
    }

    /** The app shows its own license from a copy, which must not drift from the one of the repository. */
    @Test
    fun `the bundled GPL is the license of the repository`() {
        assertEquals(File("../LICENSE").readText().lines(), raw("license_gpl_3").lines())
    }

    @Test
    fun `every third-party license text is complete`() {
        assertTrue(raw("license_apache_2").contains("END OF TERMS AND CONDITIONS"))
        assertTrue(raw("license_protobuf").startsWith("Copyright 2008 Google Inc."))
        assertTrue(raw("license_mit_webgl_noise").contains("Stefan Gustavson"))
    }

    private fun raw(name: String) = File("src/main/res/raw/$name.txt").readText()
}
