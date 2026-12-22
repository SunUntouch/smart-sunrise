package de.sununtouch.smartsunrise.alarm

import android.app.Application
import android.content.Context
import android.os.PowerManager
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.ui.alarm.AlarmActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings

/** The optional start of the light without a bright moment (smart-sunrise#132). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class DarkStartTest {

    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val darkStart = DarkStart(application)

    @After
    fun tearDown() {
        DarkStart.brokenStep = null
        ShadowSettings.setCanDrawOverlays(false)
    }

    private fun setDisplay(isOn: Boolean) =
        shadowOf(application.getSystemService(Context.POWER_SERVICE) as PowerManager).turnScreenOn(isOn)

    @Test
    fun `it needs the permission and a dark display`() {
        setDisplay(isOn = false)
        assertFalse("not allowed", darkStart.isPossible())
        ShadowSettings.setCanDrawOverlays(true)
        assertTrue(darkStart.isPossible())
        setDisplay(isOn = true)
        assertFalse("someone uses the device", darkStart.isPossible())
    }

    @Test
    fun `the screen opens behind the dark display before that turns on`() {
        assertTrue(darkStart.openScreen())
        assertTrue(shadowOf(application).nextStartedActivity.getBooleanExtra(AlarmActivity.EXTRA_KEEPS_DISPLAY_OFF, false))
        assertTrue(darkStart.turnDisplayOn())
        val second = shadowOf(application).nextStartedActivity
        assertEquals(AlarmActivity::class.java.name, second.component?.className)
        assertFalse(second.getBooleanExtra(AlarmActivity.EXTRA_KEEPS_DISPLAY_OFF, false))
    }

    @Test
    fun `a broken step opens nothing`() {
        DarkStart.brokenStep = DarkStart.Step.OPEN
        assertFalse(darkStart.openScreen())
        assertNull(shadowOf(application).nextStartedActivity)
    }
}
