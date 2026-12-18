package de.sununtouch.smartsunrise.alarm

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.domain.ScheduledRun
import de.sununtouch.smartsunrise.domain.ScheduledWake
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

/**
 * What the service tells the alarm screen when one alarm takes over from another (smart-sunrise#71), and what its alert
 * does while the screen is in view (smart-sunrise#60).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class AlarmHandoverTest {

    private val now = Instant.parse("2026-12-17T06:00:00Z")
    private val store = AlarmRunStore()

    private fun active(id: Long) = ActiveRun(id, "Alarm $id", RunPhase.RINGING, canSnooze = true, timeline = null)

    @Test
    fun `a new process does not know yet whether a run comes`() {
        assertEquals(NextRun.UNKNOWN, store.nextRun.value)
    }

    @Test
    fun `the next run is announced until it is published`() {
        store.publish(active(1))
        assertEquals(NextRun.NONE, store.nextRun.value)

        store.publish(null, isNextComing = true)
        assertNull(store.activeRun.value)
        assertEquals(NextRun.COMING, store.nextRun.value)

        store.publish(active(2))
        assertEquals(NextRun.NONE, store.nextRun.value)
    }

    @Test
    fun `the end of the last run announces nothing`() {
        store.publish(active(1))
        store.publish(null)

        assertEquals(NextRun.NONE, store.nextRun.value)
    }

    @Test
    fun `a task asked for the ended run is not asked for the next one`() {
        store.publish(active(1))
        store.requestTask()
        store.publish(null, isNextComing = true)
        store.publish(active(2))

        assertFalse(store.isTaskRequested.value)
    }

    @Test
    fun `the screen is due from the start of its light on`() {
        val run = ScheduledRun(1, ScheduledWake(wakeAt = now.plusSeconds(600), screenStartAt = now, ledStartAt = now.minusSeconds(600)))

        assertFalse(run.isScreenDue(now.minusSeconds(1)))
        assertTrue(run.isScreenDue(now))
    }

    @Test
    fun `without a screen light the screen is due at the wake-up time`() {
        val run = ScheduledRun(1, ScheduledWake(wakeAt = now, ledStartAt = now.minusSeconds(600)))

        assertFalse(run.isScreenDue(now.minusSeconds(1)))
        assertTrue(run.isScreenDue(now))
    }

    private fun alert(isSilent: Boolean): Notification = AlarmNotifications(ApplicationProvider.getApplicationContext())
        .alert("Alarm", canSnooze = true, needsTask = false, status = null, isSilent = isSilent)

    /** Android shows no heads-up for a notification of a group in which only the summary alerts. */
    @Test
    fun `only a silent alert is kept from showing as a heads-up`() {
        assertEquals(NotificationCompat.GROUP_ALERT_SUMMARY, NotificationCompat.getGroupAlertBehavior(alert(isSilent = true)))
        assertEquals(NotificationCompat.GROUP_ALERT_ALL, NotificationCompat.getGroupAlertBehavior(alert(isSilent = false)))
        assertNull(alert(isSilent = false).group)
        assertEquals(alert(isSilent = false).channelId, alert(isSilent = true).channelId)
    }

    /** Android 8 ignores the group for the heads-up, seen on the emulator. */
    @Test
    @Config(sdk = [26])
    fun `on Android 8 a silent alert uses a less important channel`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        AlarmNotifications(context).createChannels()
        fun importance(isSilent: Boolean) = context.getSystemService(NotificationManager::class.java)
            .getNotificationChannel(alert(isSilent).channelId).importance

        assertEquals(NotificationManager.IMPORTANCE_HIGH, importance(isSilent = false))
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, importance(isSilent = true))
    }
}
