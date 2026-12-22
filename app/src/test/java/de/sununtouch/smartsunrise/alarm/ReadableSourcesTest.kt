package de.sununtouch.smartsunrise.alarm

import org.junit.Assert.assertEquals
import org.junit.Test

class ReadableSourcesTest {

    private val chosen = "content://0@media/external_primary/audio/media/23"

    @Test
    fun `the default alarm sound is read from the system copy first, then from the sound it points to`() {
        assertEquals(
            listOf(
                "content://settings/system/alarm_alert_cache",
                chosen,
                "content://settings/system/alarm_alert",
            ),
            readableSources("content://settings/system/alarm_alert") { chosen }.toList(),
        )
    }

    @Test
    fun `a settings address with a user is a default sound too`() {
        assertEquals(
            listOf("content://0@settings/system/ringtone_cache", "content://0@settings/system/ringtone"),
            readableSources("content://0@settings/system/ringtone") { null }.toList(),
        )
    }

    @Test
    fun `the default is not asked for while the system copy can be read`() {
        val sources = readableSources("content://settings/system/alarm_alert") { error("asked too early") }
        assertEquals("content://settings/system/alarm_alert_cache", sources.first())
    }

    @Test
    fun `a default that cannot be found out only skips that source`() {
        assertEquals(
            listOf("content://settings/system/alarm_alert_cache", "content://settings/system/alarm_alert"),
            readableSources("content://settings/system/alarm_alert") { throw SecurityException("not allowed") }.toList(),
        )
    }

    @Test
    fun `any other sound is read directly, without asking for a default`() {
        val asked = mutableListOf<String>()
        listOf(chosen, "android.resource://de.sununtouch.smartsunrise/raw/bird_forest", "file:///data/x.ogg").forEach {
            assertEquals(listOf(it), readableSources(it) { asked += it; null }.toList())
        }
        assertEquals(emptyList<String>(), asked)
    }
}
