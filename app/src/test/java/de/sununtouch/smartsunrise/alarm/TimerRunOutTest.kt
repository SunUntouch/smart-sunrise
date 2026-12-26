package de.sununtouch.smartsunrise.alarm

import android.app.AlarmManager
import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.media.AudioAttributes
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.SmartSunriseApplication
import de.sununtouch.smartsunrise.domain.CountdownTimer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowContextImpl

/**
 * Android 12 without the permission for exact alarms: the inexact alarm at the end of a timer may not start the service
 * that rings, so a notification with a sound of its own tells that the time is up (smart-sunrise#188). The shadow refuses
 * the start as Android does, and the broadcasts go through the manifest, as on a device.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], shadows = [TimerRunOutTest.RefusingStarts::class])
class TimerRunOutTest {
    private val app = ApplicationProvider.getApplicationContext<SmartSunriseApplication>()
    private val manager = app.getSystemService(NotificationManager::class.java)
    private val repository get() = app.container.settingsRepository

    private fun timer(id: Long, endsIn: Long = 0) =
        CountdownTimer(id = id, durationMillis = 60_000, endsAt = System.currentTimeMillis() + endsIn)

    private fun save(vararg timers: CountdownTimer) = runBlocking { repository.setTimers(timers.toList()) }

    private fun savedIds() = runBlocking { repository.settings.first().timers.map { it.id } }

    private fun runOut(id: Long) = shadowOf(manager).getNotification(id.toString(), NotificationIds.TIMER_RUN_OUT)

    private fun fire(id: Long) {
        app.sendBroadcast(
            Intent(app, TimerReceiver::class.java)
                .setAction("de.sununtouch.smartsunrise.action.TIMER_FIRE")
                .putExtra("timer_id", id),
        )
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun waitUntil(what: String, condition: () -> Boolean) {
        val giveUpAt = System.nanoTime() + WAIT_NANOS
        while (!condition()) {
            assertTrue("Not reached: $what", System.nanoTime() < giveUpAt)
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(POLL_MILLIS)
        }
    }

    @Test
    fun `a timer that may not ring shows a notification with a sound of its own`() {
        save(timer(1))

        fire(1)
        waitUntil("the timer is gone") { savedIds().isEmpty() }

        val notification = runOut(1)
        assertNotNull(notification)
        assertEquals(app.getString(R.string.timer_finished), notification.extras.getString(Notification.EXTRA_TEXT))
        val channel = manager.getNotificationChannel(notification.channelId)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)
        assertNotNull(channel.sound)
        assertEquals(AudioAttributes.USAGE_ALARM, channel.audioAttributes.usage)
        assertEquals("can be swiped away", 0, notification.flags and Notification.FLAG_ONGOING_EVENT)
        assertNull("no buttons, as they belong to a ringing that is not there", notification.actions)
        // Nothing is left that would bring the timer back.
        waitUntil("no system alarm") { shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms.isEmpty() }
    }

    @Test
    fun `every timer gets its own notification`() {
        save(timer(1), timer(2))

        fire(1)
        waitUntil("the first timer") { savedIds() == listOf(2L) }
        fire(2)
        waitUntil("the second timer") { savedIds().isEmpty() }

        assertNotNull(runOut(1))
        assertNotNull(runOut(2))
    }

    @Test
    fun `an outdated system alarm stays silent`() {
        save(timer(1, endsIn = 600_000))

        fire(1)
        fire(2)
        settle()

        assertNull(runOut(1))
        assertNull(runOut(2))
        assertEquals(listOf(1L), savedIds())
    }

    @Test
    fun `a timer that ended long ago goes away silently, as when it could ring`() {
        save(timer(1, endsIn = -2 * 3_600_000L))

        fire(1)
        waitUntil("the timer is gone") { savedIds().isEmpty() }

        assertNull(runOut(1))
    }

    private fun settle() = repeat(20) {
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(POLL_MILLIS)
    }

    /** Refuses to start a foreground service from the background, as Android 12 does after an inexact alarm. */
    @Implements(className = "android.app.ContextImpl", isInAndroidSdk = false)
    class RefusingStarts : ShadowContextImpl() {
        @Implementation
        public override fun startForegroundService(service: Intent): ComponentName =
            throw ForegroundServiceStartNotAllowedException("Not allowed to start $service")
    }

    private companion object {
        const val WAIT_NANOS = 5_000_000_000L
        const val POLL_MILLIS = 20L
    }
}
