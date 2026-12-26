package de.sununtouch.smartsunrise.alarm

import android.app.Application
import android.app.NotificationManager
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

/** The warning that no alarm can ring, for Android 12 without the permission for exact alarms (smart-sunrise#146). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class ExactAlarmNotificationTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val shown
        get() = shadowOf(app.getSystemService(NotificationManager::class.java)).getNotification(NotificationIds.EXACT_ALARMS_MISSING)

    @After
    fun tearDown() = ShadowAlarmManager.setCanScheduleExactAlarms(true)

    private fun refresh(isAllowed: Boolean, hasEnabledAlarm: Boolean = true) {
        ShadowAlarmManager.setCanScheduleExactAlarms(isAllowed)
        ExactAlarmNotification.refresh(app, hasEnabledAlarm)
    }

    @Test
    fun `it shows without the permission and goes when it is back`() {
        refresh(isAllowed = false)
        assertNotNull(shown)

        refresh(isAllowed = true)
        assertNull(shown)
    }

    @Test
    fun `without an alarm that is on there is nothing to warn about`() {
        refresh(isAllowed = false, hasEnabledAlarm = false)

        assertNull(shown)
    }

    @Test
    fun `it makes a sound only once until the permission is back`() {
        refresh(isAllowed = false)
        assertEquals(false, isSilent())

        refresh(isAllowed = false)
        assertEquals(true, isSilent())

        refresh(isAllowed = true)
        refresh(isAllowed = false)
        assertEquals(false, isSilent())
    }

    /** A silent notification joins a group that only alerts with its summary, which it does not have. */
    private fun isSilent() = NotificationCompat.getGroupAlertBehavior(shown!!) == NotificationCompat.GROUP_ALERT_SUMMARY
}
