package de.sununtouch.smartsunrise.alarm

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class StopIntentTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `a stop names its alarm`() {
        val intent = SunriseService.stopIntent(context, 7)

        assertEquals(SunriseService.ACTION_STOP, intent.action)
        assertEquals(7L, intent.getLongExtra("alarm_id", -1))
    }

    @Test
    fun `stops of different alarms stay apart as pending intents`() {
        // Pending intents only tell intents apart by what filterEquals compares, never by their extras.
        assertFalse(SunriseService.stopIntent(context, 1).filterEquals(SunriseService.stopIntent(context, 2)))
        assertTrue(SunriseService.stopIntent(context, 1).filterEquals(SunriseService.stopIntent(context, 1)))
    }

    @Test
    fun `a snooze names its alarm and stays apart from that of another alarm`() {
        val snooze = SunriseService.snoozeIntent(context, 1)

        assertEquals(SunriseService.ACTION_SNOOZE, snooze.action)
        assertEquals(1L, snooze.getLongExtra("alarm_id", -1))
        assertFalse(snooze.filterEquals(SunriseService.snoozeIntent(context, 2)))
        assertNull(SunriseService.snoozeIntent(context, null).data)
    }

    @Test
    fun `an end of the light names its alarm and stays apart from that of another alarm`() {
        val endLight = SunriseService.endLightIntent(context, 3)

        assertEquals(SunriseService.ACTION_END_LIGHT, endLight.action)
        assertEquals(3L, endLight.getLongExtra("alarm_id", -1))
        assertFalse(endLight.filterEquals(SunriseService.endLightIntent(context, 4)))
        assertFalse(endLight.filterEquals(SunriseService.stopIntent(context, 3)))
        assertNull(SunriseService.endLightIntent(context, null).data)
        assertFalse(SunriseService.endLightIntent(context, null).hasExtra("alarm_id"))
    }

    @Test
    fun `a stop without an alarm stays as before`() {
        val intent = SunriseService.stopIntent(context, null)

        assertFalse(intent.hasExtra("alarm_id"))
        assertNull(intent.data)
    }
}
