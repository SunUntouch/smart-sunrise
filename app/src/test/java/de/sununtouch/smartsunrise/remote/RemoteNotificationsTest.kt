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
import java.time.LocalDate
import java.time.LocalTime

/**
 * The notifications of the remote control and their buttons (smart-sunrise#85): "Undo" after a change, "Allow" and
 * "Reject" for a waiting command, each running the real executor on a real database.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class RemoteNotificationsTest {
    private val harness = RemoteHarness(reachesRun = true)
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

    /** The end of the text about skipping the next run of the alarm [id]. */
    private suspend fun skippedDay(id: Long): String {
        executor.execute(harness.command("alarm.skip_next", mapOf("alarmId" to id), id = "skip-$id"))
        return shown(NotificationIds.REMOTE_CHANGE, "skip-$id")!!.text().substringAfterLast(" for ")
    }

    @Test
    fun aSkipNamesTheDayOfTheRunAndNotOneSkippedBefore() = runTest {
        val lastWeek = LocalDate.of(2026, 5, 25)
        val friday = LocalDate.of(2026, 6, 5)
        for (skippedBefore in listOf(null, lastWeek, friday)) {
            suspend fun addSkipping() = addAlarm().also { harness.repository.update(harness.repository.get(it)!!.copy(skippedDate = skippedBefore)) }

            harness.now = harness.now.withHour(6)
            assertEquals("the next run", "today", skippedDay(addSkipping()))

            val inLight = addSkipping()
            harness.runPort.running = CurrentRun(inLight, CurrentRun.LIGHT)
            assertEquals("a run in progress, skipped before: $skippedBefore", "today", skippedDay(inLight))
            harness.runPort.running = null

            val snoozing = addSkipping()
            harness.now = harness.now.withHour(7)
            harness.controller.onRunSnoozed(snoozing)
            assertEquals("a snooze, skipped before: $skippedBefore", "today", skippedDay(snoozing))
        }

        harness.now = harness.now.withHour(6)
        val skippedAlready = addAlarm()
        harness.controller.skipNextRun(skippedAlready)
        assertEquals("skipped again", "today", skippedDay(skippedAlready))
    }

    @Test
    fun aSkipInALightBeforeMidnightNamesTheDayOfTheRun() = runTest {
        val id = harness.controller.create(Alarm(time = LocalTime.of(0, 10), repeatDays = DayOfWeek.entries.toSet(), enabled = true))
        harness.now = harness.now.withHour(23).withMinute(50)
        harness.runPort.running = CurrentRun(id, CurrentRun.LIGHT)

        assertEquals("tomorrow", skippedDay(id))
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

    // ---- What a change changes (smart-sunrise#159) ----

    /** The text folded and unfolded, with plain spaces in place of the narrow ones that a time may contain. */
    private fun Notification.texts(): List<String> =
        listOf(NotificationCompat.EXTRA_TEXT, NotificationCompat.EXTRA_BIG_TEXT)
            .map { extras.getCharSequence(it).toString().replace(Regex("[\\u00a0\\u202f]"), " ") }

    private suspend fun change(id: Long, vararg fields: Pair<String, Any?>): List<String> {
        val command = "change-${shadowOf(manager).size()}"
        val result = executor.execute(harness.command("alarm.update", mapOf("alarmId" to id, *fields), id = command))
        assertEquals(RemoteStatus.DONE, result.status)
        return shown(NotificationIds.REMOTE_CHANGE, command)!!.texts()
    }

    private suspend fun question(op: String, id: Long, vararg fields: Pair<String, Any?>, alarmOf: suspend (Long) -> Alarm? = { harness.repository.get(it) }): List<String> {
        harness.settings = harness.settings.copy(remoteGuardHours = 12)
        val result = executor.execute(harness.command(op, mapOf("alarmId" to id, *fields), id = "question-$id"))
        assertEquals(RemoteStatus.WAITING_FOR_PHONE, result.status)
        notifications.syncApprovals(executor.pendingApprovals.value, alarmOf)
        return shown(NotificationIds.REMOTE_APPROVAL, "question-$id")!!.texts()
    }

    @Test
    fun aQuestionNamesTheOldAndTheNewValues() = runTest {
        val texts = question("alarm.update", addAlarm(), "time" to "11:45", "days" to listOf(1))

        // Folded, there is room for one line, so the time comes first.
        assertEquals("7:00 AM → 11:45 AM, Mon–Fri → only Mon · “Work” (Test)", texts[0])
        assertEquals("Test wants to change “Work”: 7:00 AM → 11:45 AM, Mon–Fri → only Mon", texts[1])
    }

    @Test
    fun aQuestionNamesTheOldAndTheNewValuesInGerman() = runTest {
        RuntimeEnvironment.setQualifiers("de")
        val texts = question("alarm.update", addAlarm(), "time" to "11:45", "days" to listOf(1))

        assertEquals("07:00 → 11:45, Mo–Fr → nur noch Mo · „Work“ (Test)", texts[0])
        assertEquals("Test möchte „Work“ ändern: 07:00 → 11:45, Mo–Fr → nur noch Mo", texts[1])
    }

    @Test
    fun aChangeNamesTheOldAndTheNewValues() = runTest {
        val id = addAlarm()
        assertEquals("Test changed “Work”: 7:00 AM → 6:45 AM", change(id, "time" to "06:45")[1])
        // Without a new time, the time tells which alarm it is.
        assertEquals("Test changed “Work 6:45 AM”: Mon–Fri → Every day", change(id, "days" to listOf(1, 2, 3, 4, 5, 6, 7))[1])
        assertEquals("Test changed “Work 6:45 AM”: Every day → Once", change(id, "days" to emptyList<Int>())[1])
        assertEquals("Test changed “Work 6:45 AM”: Once → Sun, Sat", change(id, "days" to listOf(6, 7))[1])
        assertEquals("Test changed “Work 6:45 AM”: light on → off, light lead time 20 → 5 min", change(id, "light" to false, "leadMinutes" to 5)[1])
        assertEquals("Test changed “Work 6:45 AM”: name “Work” → “Job”", change(id, "name" to "Job")[1])
        assertEquals("Test changed “Job 6:45 AM”: name “Job” removed", change(id, "name" to "")[1])
        assertEquals("Test changed “Alarm”: 6:45 AM → 6:30 AM, new name “Work”", change(id, "name" to "Work", "time" to "06:30")[1])
        assertEquals("nothing is new", "Test changed “Work 6:30 AM”", change(id, "time" to "06:30")[1])
    }

    @Test
    fun aChangeNamesTheOldAndTheNewValuesInGerman() = runTest {
        RuntimeEnvironment.setQualifiers("de")
        val id = addAlarm()
        assertEquals("Test hat „Work“ geändert: 07:00 → 06:45, Mo–Fr → Täglich", change(id, "time" to "06:45", "days" to listOf(1, 2, 3, 4, 5, 6, 7))[1])
        assertEquals("Test hat „Work 06:45“ geändert: Licht an → aus, Lichtvorlauf 20 → 5 Min.", change(id, "light" to false, "leadMinutes" to 5)[1])
        assertEquals("Test hat „Work 06:45“ geändert: Name „Work“ → „Job“", change(id, "name" to "Job")[1])
        assertEquals("Test hat „Job 06:45“ geändert: Name „Job“ entfernt", change(id, "name" to "")[1])
        assertEquals("Test hat „Wecker“ geändert: 06:45 → 06:30, neuer Name „Work“", change(id, "name" to "Work", "time" to "06:30")[1])
    }

    @Test
    fun aQuestionToSkipNamesTheDay() = runTest {
        val id = addAlarm()
        assertEquals("Test wants to skip “Work 7:00 AM” for today", question("alarm.skip_next", id)[1])

        harness.now = harness.now.withHour(22)
        RuntimeEnvironment.setQualifiers("de")
        assertEquals("Test möchte „Work 07:00“ für morgen aussetzen", question("alarm.skip_next", addAlarm())[1])
    }

    /** About ten lines of 40 characters fit into an unfolded notification. */
    private val unfoldedRoom = 400

    /** What a sender may add to the texts here, which come from "Test". */
    private val longestSender = 26

    private val longNames = "Früh aufstehen für den langen Weg ins Büro ".repeat(3).take(RemoteJson.MAX_NAME_LENGTH - 1) to
        "Ausschlafen und erst spät zu Hause arbeiten ".repeat(3).take(RemoteJson.MAX_NAME_LENGTH - 1)

    /** All five fields change and both names are as long as they may be. */
    private suspend fun longestQuestion(): List<String> {
        val id = addAlarm()
        harness.controller.update(id) { it.copy(name = longNames.first + "X", repeatDays = DayOfWeek.entries.toSet() - DayOfWeek.THURSDAY) }
        return question(
            "alarm.update", id,
            "time" to "11:45", "days" to listOf(1, 3, 5, 7), "name" to longNames.second + "Y", "light" to false, "leadMinutes" to 120,
        )
    }

    @Test
    fun theTimeSurvivesTheLongestText() = runTest {
        val (line, full) = longestQuestion()
        println("Longest English texts:\n$line\n$full")

        assertTrue(line, line.startsWith("7:00 AM → 11:45 AM, Sun–Wed, Fri, Sat → only Sun, Mon, Wed, Fri, light on → off"))
        assertTrue(full, full.startsWith("Test wants to change “Früh aufstehen für den langen…”: 7:00 AM → 11:45 AM, "))
        assertTrue("the new name is told in full at the end", full.endsWith("→ “${longNames.second}Y”"))
        assertTrue("${full.length} characters", full.length + longestSender < unfoldedRoom)
    }

    @Test
    fun theTimeSurvivesTheLongestTextInGerman() = runTest {
        RuntimeEnvironment.setQualifiers("de-rDE")
        val (line, full) = longestQuestion()
        println("Longest German texts:\n$line\n$full")

        assertTrue(line, line.startsWith("07:00 → 11:45, Mo–Mi, Fr–So → nur noch Mo, Mi, Fr, So, Licht an → aus"))
        assertTrue(full, full.startsWith("Test möchte „Früh aufstehen für den langen…“ ändern: 07:00 → 11:45, "))
        assertTrue("${full.length} characters", full.length + longestSender < unfoldedRoom)
    }

    @Test
    fun aNameCannotImitateOrHideThePartsOfTheText() = runTest {
        val id = addAlarm()
        harness.controller.update(id) { it.copy(name = "A”: 7:00\n\n\u202e%1\$s<b>") }

        val texts = question("alarm.update", id, "time" to "11:45")

        assertEquals("Test wants to change “A': 7:00 %1\$s<b>”: 7:00 AM → 11:45 AM", texts[1])
        assertTrue(texts[0], texts[0].startsWith("7:00 AM → 11:45 AM · "))
    }

    @Test
    fun aQuestionWithoutAReadableAlarmStillNamesTheNewValues() = runTest {
        val texts = question("alarm.update", addAlarm(), "time" to "11:45", "light" to false) { error("disk") }

        assertEquals("Test wants to change “Alarm”: 11:45 AM, light off", texts[1])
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
