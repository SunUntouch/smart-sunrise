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
            readableSources("content://settings/system/alarm_alert") { chosen },
        )
    }

    @Test
    fun `a settings address with a user is a default sound too`() {
        assertEquals(
            listOf("content://0@settings/system/ringtone_cache", "content://0@settings/system/ringtone"),
            readableSources("content://0@settings/system/ringtone") { null },
        )
    }

    @Test
    fun `any other sound is read directly, without asking for a default`() {
        val asked = mutableListOf<String>()
        listOf(chosen, "android.resource://de.sununtouch.smartsunrise/raw/bird_forest", "file:///data/x.ogg").forEach {
            assertEquals(listOf(it), readableSources(it) { asked += it; null })
        }
        assertEquals(emptyList<String>(), asked)
    }
}
