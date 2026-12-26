package de.sununtouch.smartsunrise.remote

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.alarm.NotificationIds
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.ScreenLight
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalTime

/**
 * The notifications of the remote control and their buttons (smart-sunrise#85): "Undo" after a change, "Allow" and
 * "Reject" for a waiting command, each running the real executor on a real database.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class RemoteNotificationsTest {
    private val harness = RemoteHarness()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val notifications = RemoteNotifications(context) { harness.now }
    private val executor = RemoteCommandExecutor(
        harness.controller,
        harness.repository,
        harness.runPort,
        RemoteStateStore(harness.directory),
        { harness.settings },
        onChanged = { notifications.showChange(it) },
    ) { harness.now }

    @After
    fun tearDown() = harness.close()

    /** "Work" at 7:00 on weekdays: one hour after the Monday 6:00 of the harness. */
    private suspend fun addAlarm(): Long = harness.controller.create(
        Alarm(
            name = "Work",
            time = LocalTime.of(7, 0),
            repeatDays = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY),
            enabled = true,
            screenLight = ScreenLight(leadMinutes = 20),
        ),
    )

    private fun shown(id: Int, tag: String): Notification? = shadowOf(manager).getNotification(tag, id)

    private fun Notification.text(): String = extras.getCharSequence(NotificationCompat.EXTRA_TEXT).toString()

    private fun Notification.actionTitles(): List<String> = actions.orEmpty().map { it.title.toString() }

    /** Taps the button [title] of [notification]: the intent it would send goes to [RemoteNotifications.handle]. */
    private suspend fun tap(notification: Notification, title: String) {
        val action = notification.actions.first { it.title.toString() == title }
        val intent: Intent = shadowOf(action.actionIntent).savedIntent
        assertEquals(RemoteActionReceiver::class.java.name, intent.component?.className)
        notifications.handle(intent, executor)
    }

    @Test
    fun aChangeFromOutsideNamesClientAndAlarmAndOffersUndo() = runTest {
        val id = addAlarm()
        executor.execute(harness.command("alarm.skip_next", mapOf("alarmId" to id), id = "skip"))

        val notification = shown(NotificationIds.REMOTE_CHANGE, "skip")!!
        assertEquals(RemoteNotifications.CHANNEL, notification.channelId)
        assertTrue(notification.text(), notification.text().startsWith("Test skipped “Work 7:00"))
        assertTrue(notification.text(), notification.text().endsWith("” for today"))
        assertEquals(listOf("Undo"), notification.actionTitles())
        // Valid until the run of 7:00, which comes before the 24 hours.
        assertEquals(Duration.ofHours(1).toMillis(), notification.timeoutAfter)
    }

    @Test
    fun undoPutsTheAlarmBackAndTakesTheNotificationAway() = runTest {
        val id = addAlarm()
        val before = harness.fingerprint()
        executor.execute(harness.command("alarm.disable", mapOf("alarmId" to id), id = "off"))
        assertFalse(harness.repository.get(id)!!.enabled)

        tap(shown(NotificationIds.REMOTE_CHANGE, "off")!!, "Undo")

        assertEquals(before, harness.fingerprint())
        assertNull(shown(NotificationIds.REMOTE_CHANGE, "off"))
    }

    @Test
    fun anUndoThatFailsLeavesTheAlarmAndSaysSo() = runTest {
        val id = addAlarm()
        executor.execute(harness.command("alarm.disable", mapOf("alarmId" to id), id = "off"))
        val notification = shown(NotificationIds.REMOTE_CHANGE, "off")!!
        // Undone once already, by an earlier tap.
        assertEquals(UndoResult.UNDONE, executor.undo("off"))
        val after = harness.fingerprint()

        tap(notification, "Undo")

        assertEquals(after, harness.fingerprint())
        val failed = shown(NotificationIds.REMOTE_CHANGE, "off")!!
        assertEquals("Could not undo, the alarm stays as it is.", failed.text())
        assertTrue(failed.actionTitles().isEmpty())
    }

    /** The text in place of the button after an undo of a rename, with the alarm moved on the phone in between. */
    private suspend fun textAfterUndoOfAChangedAlarm(undo: String): String {
        val id = addAlarm()
        executor.execute(harness.command("alarm.update", mapOf("alarmId" to id, "name" to "Job"), id = "rename"))
        harness.controller.update(id) { it.copy(time = LocalTime.of(6, 45)) }
        val before = harness.fingerprint()

        tap(shown(NotificationIds.REMOTE_CHANGE, "rename")!!, undo)

        assertEquals(before, harness.fingerprint())
        val answer = shown(NotificationIds.REMOTE_CHANGE, "rename")!!
        assertTrue(answer.actionTitles().isEmpty())
        return answer.text()
    }

    @Test
    fun anUndoOfAnAlarmChangedSinceSaysWhyNothingWasUndone() = runTest {
        assertEquals("Nothing undone: the alarm was changed or deleted since then.", textAfterUndoOfAChangedAlarm("Undo"))
    }

    @Test
    fun anUndoOfAnAlarmChangedSinceSaysWhyInGerman() = runTest {
        RuntimeEnvironment.setQualifiers("de")
        assertEquals("Nichts zurückgenommen: Der Wecker wurde seitdem geändert oder gelöscht.", textAfterUndoOfAChangedAlarm("Rückgängig"))
    }

    @Test
    fun aWaitingCommandAsksWithAllowAndRejectAndExpiresByItself() = runTest {
        val id = addAlarm()
        harness.settings = harness.settings.copy(remoteGuardHours = 12)
        val result = executor.execute(harness.command("alarm.disable", mapOf("alarmId" to id), id = "close"))
        assertEquals(RemoteStatus.WAITING_FOR_PHONE, result.status)

        notifications.syncApprovals(executor.pendingApprovals.value) { harness.repository.get(it) }

        val notification = shown(NotificationIds.REMOTE_APPROVAL, "close")!!
        assertTrue(notification.text(), notification.text().startsWith("Test wants to switch off “Work 7:00"))
        assertEquals(listOf("Allow", "Reject"), notification.actionTitles())
        assertEquals(RemoteCommandExecutor.APPROVAL_VALIDITY.toMillis(), notification.timeoutAfter)
    }

    @Test
    fun rejectLeavesTheAlarmAndTakesTheQuestionAway() = runTest {
        val id = addAlarm()
        harness.settings = harness.settings.copy(remoteGuardHours = 12)
        executor.execute(harness.command("alarm.disable", mapOf("alarmId" to id), id = "close"))
        notifications.syncApprovals(executor.pendingApprovals.value) { harness.repository.get(it) }
        val before = harness.fingerprint()

        tap(shown(NotificationIds.REMOTE_APPROVAL, "close")!!, "Reject")

        assertEquals(before, harness.fingerprint())
        assertNull(shown(NotificationIds.REMOTE_APPROVAL, "close"))
        assertEquals(RefusalReason.REJECTED, executor.log().last().reason)
        assertTrue(executor.pendingApprovals.value.isEmpty())
    }

    @Test
    fun allowRunsTheCommandAndOffersUndo() = runTest {
        val id = addAlarm()
        harness.settings = harness.settings.copy(remoteGuardHours = 12)
        executor.execute(harness.command("alarm.disable", mapOf("alarmId" to id), id = "close"))
        notifications.syncApprovals(executor.pendingApprovals.value) { harness.repository.get(it) }

        tap(shown(NotificationIds.REMOTE_APPROVAL, "close")!!, "Allow")

        assertFalse(harness.repository.get(id)!!.enabled)
        assertNull(shown(NotificationIds.REMOTE_APPROVAL, "close"))
        assertEquals(listOf("Undo"), shown(NotificationIds.REMOTE_CHANGE, "close")!!.actionTitles())
    }

    @Test
    fun aQuestionGoesAwayOnceTheCommandNoLongerWaits() = runTest {
        val id = addAlarm()
        harness.settings = harness.settings.copy(remoteGuardHours = 12)
        executor.execute(harness.command("alarm.disable", mapOf("alarmId" to id), id = "close"))
        notifications.syncApprovals(executor.pendingApprovals.value) { harness.repository.get(it) }

        notifications.syncApprovals(emptyList()) { harness.repository.get(it) }

        assertNull(shown(NotificationIds.REMOTE_APPROVAL, "close"))
    }

    @Test
    fun anExpiredQuestionIsNotShown() = runTest {
        val id = addAlarm()
        harness.settings = harness.settings.copy(remoteGuardHours = 12)
        executor.execute(harness.command("alarm.disable", mapOf("alarmId" to id), id = "close"))
        val pending = executor.pendingApprovals.value
        harness.now = harness.now.plus(RemoteCommandExecutor.APPROVAL_VALIDITY)

        notifications.syncApprovals(pending) { harness.repository.get(it) }

        assertNull(shown(NotificationIds.REMOTE_APPROVAL, "close"))
    }

    @Test
    fun theTextsAreGermanOnAGermanPhone() = runTest {
        RuntimeEnvironment.setQualifiers("de")
        val skipped = addAlarm()
        executor.execute(harness.command("alarm.skip_next", mapOf("alarmId" to skipped), id = "skip"))
        harness.settings = harness.settings.copy(remoteGuardHours = 12)
        val other = addAlarm()
        executor.execute(harness.command("alarm.disable", mapOf("alarmId" to other), id = "close"))
        notifications.syncApprovals(executor.pendingApprovals.value) { harness.repository.get(it) }

        val change = shown(NotificationIds.REMOTE_CHANGE, "skip")!!
        assertTrue(change.text(), change.text().startsWith("Test hat „Work 07:00"))
        assertTrue(change.text(), change.text().endsWith("“ für heute ausgesetzt"))
        assertEquals(listOf("Rückgängig"), change.actionTitles())
        val question = shown(NotificationIds.REMOTE_APPROVAL, "close")!!
        assertTrue(question.text(), question.text().startsWith("Test möchte „Work 07:00"))
        assertTrue(question.text(), question.text().endsWith("“ ausschalten"))
        assertEquals(listOf("Erlauben", "Ablehnen"), question.actionTitles())
    }
}
