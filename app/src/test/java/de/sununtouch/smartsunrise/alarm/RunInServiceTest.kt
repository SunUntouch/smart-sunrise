package de.sununtouch.smartsunrise.alarm

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDiskIOException
import android.os.Looper
import android.provider.AlarmClock
import android.text.format.DateFormat
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.AppContainer
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.SmartSunriseApplication
import de.sununtouch.smartsunrise.data.AlarmDao
import de.sununtouch.smartsunrise.data.AlarmDatabase
import de.sununtouch.smartsunrise.data.AlarmEntity
import de.sununtouch.smartsunrise.data.AlarmRepository
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.DismissTask
import de.sununtouch.smartsunrise.domain.DismissTaskKind
import de.sununtouch.smartsunrise.domain.LeadSound
import de.sununtouch.smartsunrise.domain.NextAlarmCalculator
import de.sununtouch.smartsunrise.domain.RunStatusKind
import de.sununtouch.smartsunrise.domain.ScheduledRun
import de.sununtouch.smartsunrise.domain.ScheduledWake
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.remote.CurrentRun
import de.sununtouch.smartsunrise.remote.SunriseRemoteRunPort
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Date

/**
 * What a run in the real service leaves planned, with the real database and system alarms (smart-sunrise#145,
 * smart-sunrise#150), that it rings when its alarm or the settings cannot be read (smart-sunrise#147, smart-sunrise#171), and
 * that it rings on time when the clock is set during its light (smart-sunrise#148) or a backup replaces it (smart-sunrise#174).
 * Also what the requests of other apps do to it (smart-sunrise#168), and what the remote control sees of it (smart-sunrise#161).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RunInServiceTest {
    private val app = ApplicationProvider.getApplicationContext<SmartSunriseApplication>()
    private val alarmManager = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    private val store get() = app.container.alarmRunStore
    private var service: ServiceController<SunriseService>? = null
    private var isUnreadable = false

    /** How far the clock was set forward during the test, or back if negative. */
    private var clockJump = Duration.ZERO

    @After
    fun tearDown() {
        service?.destroy()
        app.finishPlanning()
        app.container.alarmLoss.close()
    }

    private fun waitUntil(what: String, timeoutNanos: Long = TIMEOUT_NANOS, condition: () -> Boolean) {
        val end = System.nanoTime() + timeoutNanos
        while (System.nanoTime() < end) {
            deliverStartedIntents()
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(STEP_MILLIS)
        }
        throw AssertionError("Not reached: $what; the run is ${store.activeRun.value}")
    }

    private fun send(intent: Intent) {
        val current = service
        if (current == null) {
            service = Robolectric.buildService(SunriseService::class.java, intent)
                .also { it.get().useLooperClock { clockJump } }
                .create()
                .startCommand(0, 1)
        } else {
            current.get().onStartCommand(intent, 0, 2)
        }
    }

    /** Robolectric only records what the app sends to its service, so the test hands it over. */
    private fun deliverStartedIntents() {
        generateSequence { shadowOf(app).nextStartedService }
            .filter { it.component?.className == SunriseService::class.java.name && service != null }
            .forEach(::send)
    }

    private fun run(id: Long, wake: ScheduledWake) =
        send(Intent(app, SunriseService::class.java).setAction(SunriseService.ACTION_RUN).putRun(ScheduledRun(id, wake)))

    private fun stored(id: Long) = runBlocking { app.container.alarmRepository.get(id) }!!

    private fun alarm(minutesAhead: Long) = Alarm(
        time = ZonedDateTime.now().plusMinutes(minutesAhead).toLocalTime().withSecond(0).withNano(0),
        enabled = true,
        screenLight = ScreenLight(enabled = true, leadMinutes = 30),
    )

    private fun startLight(alarm: Alarm): Long {
        val id = runBlocking { app.container.alarmController.create(alarm) }
        run(id, NextAlarmCalculator.next(stored(id), ZonedDateTime.now()))
        waitUntil("light") { store.activeRun.value?.phase == RunPhase.LIGHT }
        return id
    }

    /**
     * Changes alarms on the main thread like the app does. `runBlocking` would hold that thread, and hang for good if the
     * service is planning at that moment and needs the thread to go on.
     */
    private fun change(block: suspend AlarmController.() -> Unit) {
        val change = CoroutineScope(Dispatchers.Main).async { app.container.alarmController.block() }
        waitUntil("the change") { change.isCompleted }
        runBlocking { change.await() }
    }

    private fun moveBy(id: Long, minutes: Long) = change { update(id) { it.copy(time = it.time.plusMinutes(minutes)) } }

    private fun assertRingsAt(id: Long, wakeAt: Instant) {
        assertEquals(true, stored(id).enabled)
        assertEquals(wakeAt, stored(id).plannedWakeAt)
        assertEquals(wakeAt.toEpochMilli(), alarmManager.nextAlarmClock?.triggerTime)
    }

    // ---- What the remote control sees of a run, and what its commands then do (smart-sunrise#161) ----

    private val port by lazy { SunriseRemoteRunPort(app, store) }

    private fun assertRemoteSees(id: Long, phase: String, canEndLight: Boolean) = assertEquals(
        CurrentRun(id, phase, canEndLight, needsTask = false),
        port.currentRun(),
    )

    private fun waitForStatus(kind: RunStatusKind) = waitUntil("$kind") { store.runningAlarm.value?.status?.kind == kind }

    /** Snoozes past the minutes that the clock of the service, but not the one of the controller, goes forward below. */
    private fun startLightWithLongSnooze() = startLight(alarm(minutesAhead = 10).copy(snoozeMinutes = 60))

    @Test
    fun `the remote control can end the light once and not while ringing`() {
        val id = startLightWithLongSnooze()
        waitForStatus(RunStatusKind.LIGHT)
        assertRemoteSees(id, CurrentRun.LIGHT, canEndLight = true)

        assertTrue(port.endLight(id))
        waitForStatus(RunStatusKind.LIGHT_ENDED)
        assertRemoteSees(id, CurrentRun.LIGHT, canEndLight = false)

        pass(Duration.ofMinutes(11))
        waitForStatus(RunStatusKind.RINGING)
        assertRemoteSees(id, CurrentRun.RINGING, canEndLight = false)

        // The light was ended, so the snooze has none to keep.
        assertTrue(port.snooze(id))
        waitForStatus(RunStatusKind.SNOOZED)
        assertRemoteSees(id, CurrentRun.SNOOZED, canEndLight = false)
    }

    @Test
    fun `the remote control can end the light that a snooze keeps on`() {
        val id = startLightWithLongSnooze()
        pass(Duration.ofMinutes(11))
        waitForStatus(RunStatusKind.RINGING)

        assertTrue(port.snooze(id))
        waitForStatus(RunStatusKind.SNOOZED_WITH_LIGHT)
        assertRemoteSees(id, CurrentRun.SNOOZED, canEndLight = true)

        assertTrue(port.endLight(id))
        waitForStatus(RunStatusKind.SNOOZED)
        assertEquals(null, store.activeRun.value)
        assertRemoteSees(id, CurrentRun.SNOOZED, canEndLight = false)
    }

    @Test
    fun `the remote control can end the sound before the alarm like a light`() {
        val quiet = alarm(minutesAhead = 10).copy(screenLight = ScreenLight(enabled = false), leadSound = LeadSound(enabled = true, leadMinutes = 30))
        val id = startLight(quiet)
        waitForStatus(RunStatusKind.WAITING)
        assertRemoteSees(id, CurrentRun.LIGHT, canEndLight = true)

        assertTrue(port.endLight(id))
        waitForStatus(RunStatusKind.LIGHT_ENDED)
        assertRemoteSees(id, CurrentRun.LIGHT, canEndLight = false)
    }

    @Test
    fun `the remote control sees that the last snooze is used up although the stored alarm has changed`() {
        val id = runBlocking { app.container.alarmRepository.add(alarm(minutesAhead = 0).copy(snoozeLimit = 1, snoozeCount = 1)) }
        run(id, ScheduledWake(Instant.now()))
        waitForStatus(RunStatusKind.RINGING)

        change { update(id) { it.copy(name = "Job") } }

        assertTrue(stored(id).canSnooze)
        assertEquals(CurrentRun(id, CurrentRun.RINGING, canEndLight = false, canSnooze = false, needsTask = false), port.currentRun())
    }

    @Test
    fun `the remote control sees the task that the run began with although the stored alarm has changed`() {
        val id = startLight(alarm(minutesAhead = 10).copy(dismissTask = DismissTask(DismissTaskKind.MATH)))
        waitForStatus(RunStatusKind.LIGHT)
        change { update(id) { it.copy(dismissTask = DismissTask()) } }

        assertEquals(true, port.currentRun()?.needsTask)
        // Nothing but the status is left once the light has ended.
        assertTrue(port.endLight(id))
        waitForStatus(RunStatusKind.LIGHT_ENDED)
        assertEquals(true, port.currentRun()?.needsTask)

        assertTrue(port.stop(id))
        waitUntil("the task") { store.activeRun.value?.dismissTask?.isEnabled == true }
        assertEquals("the run goes on", id, store.runningAlarmId.value)
    }

    @Test
    fun `a new time ends the light and rings`() {
        val id = startLight(alarm(minutesAhead = 10))
        val old = stored(id).plannedWakeAt!!

        moveBy(id, HALF_AN_HOUR)

        waitUntil("the end of the run") { store.runningAlarmId.value == null }
        assertRingsAt(id, old.plusSeconds(HALF_AN_HOUR * 60))
    }

    @Test
    fun `a new time during the light asks for the task and stays when it is solved`() {
        val id = startLight(alarm(minutesAhead = 10).copy(dismissTask = DismissTask(DismissTaskKind.MATH)))
        val old = stored(id).plannedWakeAt!!

        moveBy(id, HALF_AN_HOUR)
        repeat(20) {
            deliverStartedIntents()
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(STEP_MILLIS)
        }
        assertEquals("the run goes on until the task is solved", id, store.runningAlarmId.value)

        SunriseService.stopAfterTask(app, id)
        waitUntil("the end of the run") { store.runningAlarmId.value == null }
        assertRingsAt(id, old.plusSeconds(HALF_AN_HOUR * 60))
    }

    @Test
    fun `a new time while ringing rings on and stays after the stop`() {
        val id = runBlocking { app.container.alarmRepository.add(alarm(minutesAhead = 0)) }
        run(id, ScheduledWake(Instant.now()))
        waitUntil("ringing") { store.activeRun.value?.phase == RunPhase.RINGING }

        moveBy(id, HALF_AN_HOUR)
        val planned = stored(id).plannedWakeAt!!
        waitUntil("the change to arrive") { shadowOf(app).peekNextStartedService() == null }
        assertEquals(RunPhase.RINGING, store.activeRun.value?.phase)

        SunriseService.stop(app, id)
        waitUntil("the end of the run") { store.runningAlarmId.value == null }
        assertRingsAt(id, planned)
    }

    /** The system alarm at the start of the light of the new time comes in, which is due at once if that time is near. */
    private fun newLightComesIn(id: Long) {
        val oldRun = store.activeRun.value
        run(id, NextAlarmCalculator.next(stored(id), ZonedDateTime.now()))
        repeat(20) {
            deliverStartedIntents()
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(STEP_MILLIS)
        }
        assertEquals("the old run goes on", oldRun, store.activeRun.value)
    }

    private fun ringThenMove(snoozeMinutes: Int = 10): Long {
        val id = runBlocking { app.container.alarmRepository.add(alarm(minutesAhead = 0).copy(snoozeMinutes = snoozeMinutes)) }
        run(id, ScheduledWake(Instant.now()))
        waitForPhase(RunPhase.RINGING)
        moveBy(id, HALF_AN_HOUR)
        return id
    }

    @Test
    fun `a new time stays after a stop when its light was due while the old run still rang`() {
        val id = ringThenMove()
        val moved = stored(id).plannedWakeAt!!

        newLightComesIn(id)
        SunriseService.stop(app, id)

        waitUntil("the end of the run") { store.runningAlarmId.value == null }
        assertRingsAt(id, moved)
    }

    @Test
    fun `a new time stays after a snooze when its light was due while the old run still rang`() {
        val id = ringThenMove()
        val moved = stored(id).plannedWakeAt!!

        newLightComesIn(id)
        SunriseService.snooze(app, id)
        waitUntil("the snooze") { store.runningAlarm.value?.status?.isSnoozed == true }
        SunriseService.stop(app, id)

        waitUntil("the end of the run") { store.runningAlarmId.value == null }
        assertRingsAt(id, moved)
    }

    @Test
    fun `a new time stays after the task when its light was due while the old light was still on`() {
        val id = startLight(alarm(minutesAhead = 10).copy(dismissTask = DismissTask(DismissTaskKind.MATH)))
        moveBy(id, 5)
        val moved = stored(id).plannedWakeAt!!
        waitUntil("the change to arrive") { shadowOf(app).peekNextStartedService() == null }

        newLightComesIn(id)
        SunriseService.stopAfterTask(app, id)

        waitUntil("the end of the run") { store.runningAlarmId.value == null }
        assertRingsAt(id, moved)
    }

    @Test
    fun `an alarm snoozes although the clock was set back while it rings`() {
        val id = runBlocking { app.container.alarmController.create(alarm(minutesAhead = 5).copy(snoozeMinutes = 10)) }
        // Set again, so that the alarm remembers its time.
        runBlocking { app.container.alarmController.setEnabled(id, true) }
        val wakeAt = stored(id).plannedWakeAt!!
        // Only the service has seen the clock at the wake-up time, which lies ahead for everything else.
        clockJump = Duration.ofMinutes(6)
        run(id, ScheduledWake(wakeAt))
        waitForPhase(RunPhase.RINGING)

        SunriseService.snooze(app, id)

        waitUntil("the snooze") { store.runningAlarm.value?.status?.isSnoozed == true }
        assertRingsAt(id, stored(id).snoozedUntil!!)
    }

    @Test
    fun `a new time set while ringing survives the end of the app during the snooze`() {
        val id = runBlocking { app.container.alarmRepository.add(alarm(minutesAhead = 0).copy(snoozeMinutes = 10)) }
        run(id, ScheduledWake(Instant.now()))
        waitForPhase(RunPhase.RINGING)
        moveBy(id, HALF_AN_HOUR)
        val moved = stored(id).plannedWakeAt!!
        SunriseService.snooze(app, id)
        waitUntil("the snooze") { store.runningAlarm.value?.status?.isSnoozed == true }

        service?.destroy()
        service = null
        clockJump = Duration.ofMinutes(10)
        run(id, ScheduledWake(stored(id).snoozedUntil!!))
        waitForPhase(RunPhase.RINGING)
        SunriseService.stop(app, id)

        waitUntil("the end of the run") { store.runningAlarmId.value == null }
        assertRingsAt(id, moved)
    }

    @Test
    fun `a ringing one-time alarm that another app sets again rings the next day as well`() {
        val id = runBlocking { app.container.alarmRepository.add(alarm(minutesAhead = 0)) }
        run(id, ScheduledWake(Instant.now()))
        waitForPhase(RunPhase.RINGING)

        val time = stored(id).time
        val request = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, time.hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, time.minute)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        Robolectric.buildActivity(AlarmClockIntentActivity::class.java, request).create()
        waitUntil("the new plan") { stored(id).plannedWakeAt != null }
        SunriseService.stop(app, id)

        waitUntil("the end of the run") { store.runningAlarmId.value == null }
        assertRingsAt(id, ZonedDateTime.now().toLocalDate().plusDays(1).atTime(time).atZone(ZoneId.systemDefault()).toInstant())
    }

    @Test
    fun `a ringing repeating alarm has its next day planned already`() {
        val everyDay = alarm(minutesAhead = 0).copy(repeatDays = DayOfWeek.entries.toSet())
        val id = runBlocking { app.container.alarmRepository.add(everyDay) }
        val before = stored(id).plannedWakeAt

        run(id, ScheduledWake(Instant.now()))

        waitUntil("ringing") { store.activeRun.value?.phase == RunPhase.RINGING }
        waitUntil("the follow-up") { alarmManager.nextAlarmClock != null }
        assertEquals("the stored plan stays", before, stored(id).plannedWakeAt)
        assertNotEquals(null, alarmManager.nextAlarmClock)
    }

    /** The clock went forward, so the stored run and its system alarm are due while the service still waits. */
    private fun ringNow(id: Long) {
        val due = Instant.now()
        runBlocking { app.container.alarmRepository.update(stored(id).copy(plannedWakeAt = due)) }
        run(id, ScheduledWake(due))
        waitForPhase(RunPhase.RINGING)
    }

    @Test
    fun `the system alarm at the wake-up time rings a run still in its light`() {
        val id = startLight(alarm(minutesAhead = 20))
        ringNow(id)

        SunriseService.stop(app, id)
        waitUntil("the end of the run") { store.runningAlarmId.value == null }
        assertEquals("a one-time alarm is done", false, stored(id).enabled)
    }

    @Test
    fun `the start of the light coming in once more does not ring it`() {
        val id = startLight(alarm(minutesAhead = 20))

        run(id, ScheduledWake(stored(id).plannedWakeAt!!, screenStartAt = Instant.now()))
        repeat(20) {
            pass(Duration.ofMillis(10))
            Thread.sleep(STEP_MILLIS)
        }

        assertEquals(RunPhase.LIGHT, store.activeRun.value?.phase)
    }

    @Test
    fun `a clock set forward past the wake-up time rings right away`() {
        startLight(alarm(minutesAhead = 20))

        clockJump = Duration.ofMinutes(25)
        pass(Duration.ofSeconds(11))

        waitForPhase(RunPhase.RINGING)
    }

    @Test
    fun `a clock set back rings when it shows the wake-up time`() {
        startLight(alarm(minutesAhead = 20))

        clockJump = Duration.ofMinutes(-10)
        pass(Duration.ofMinutes(21))
        waitUntil("the light still being on") { store.activeRun.value?.phase == RunPhase.LIGHT }

        pass(Duration.ofMinutes(10))
        waitForPhase(RunPhase.RINGING)
    }

    /** Puts a database in place whose alarms cannot be read while [isUnreadable] is set. Call it before anything else. */
    private fun useUnreliableDatabase() {
        val real = Room.inMemoryDatabaseBuilder(app, AlarmDatabase::class.java).build().alarmDao()
        val dao = object : AlarmDao by real {
            override suspend fun findById(id: Long): AlarmEntity? {
                if (isUnreadable) throw SQLiteDiskIOException("disk I/O error")
                return real.findById(id)
            }
        }
        AppContainer::class.java.getDeclaredField("alarmRepository\$delegate")
            .apply { isAccessible = true }
            .set(app.container, lazyOf(AlarmRepository(dao)))
    }

    private fun pass(time: Duration) = shadowOf(Looper.getMainLooper()).idleFor(time)

    private fun waitForPhase(phase: RunPhase) = waitUntil("$phase") { store.activeRun.value?.phase == phase }

    /** A daily alarm without light that rings right now. */
    private fun startRinging(): Long {
        val everyDay = alarm(minutesAhead = 0).copy(repeatDays = DayOfWeek.entries.toSet(), screenLight = ScreenLight(enabled = false))
        val id = runBlocking { app.container.alarmRepository.add(everyDay) }
        run(id, ScheduledWake(Instant.now()))
        waitForPhase(RunPhase.RINGING)
        waitUntil("the follow-up") { alarmManager.nextAlarmClock != null }
        return id
    }

    @Test
    fun `an alarm that cannot be read rings at its time without light`() {
        useUnreliableDatabase()
        isUnreadable = true
        val now = Instant.now()

        run(UNREAD_ID, ScheduledWake(now.plusSeconds(600), screenStartAt = now))
        waitForPhase(RunPhase.LIGHT)
        assertEquals(null, store.activeRun.value?.timeline)

        pass(Duration.ofMinutes(11))
        waitForPhase(RunPhase.RINGING)
    }

    @Test
    fun `stopping an alarm that can no longer be read ends it and plans the next day`() {
        useUnreliableDatabase()
        val id = startRinging()
        isUnreadable = true

        SunriseService.stop(app, id)

        waitUntil("the end of the run") { store.runningAlarmId.value == null }
        assertTrue(alarmManager.nextAlarmClock!!.triggerTime > Instant.now().toEpochMilli())
    }

    @Test
    fun `an alarm that can no longer be read rings again after a snooze`() {
        useUnreliableDatabase()
        val id = startRinging()
        isUnreadable = true

        SunriseService.snooze(app, id)
        waitUntil("the snooze") { store.runningAlarm.value?.status?.kind == RunStatusKind.SNOOZED }
        pass(Duration.ofMinutes(11))

        waitForPhase(RunPhase.RINGING)
    }

    @Test
    fun `an alarm that becomes unreadable during its snooze rings at the end`() {
        useUnreliableDatabase()
        val id = startRinging()

        SunriseService.snooze(app, id)
        waitUntil("the snooze") { store.runningAlarm.value?.status?.kind == RunStatusKind.SNOOZED }
        isUnreadable = true
        pass(Duration.ofMinutes(11))

        waitForPhase(RunPhase.RINGING)
    }

    @Test
    fun `an unanswered alarm that can no longer be read is planned again after its pause`() {
        useUnreliableDatabase()
        startRinging()
        isUnreadable = true

        pass(Duration.ofMinutes(11))

        waitUntil("the end of the run") { store.runningAlarmId.value == null }
        val pause = Duration.between(Instant.now(), Instant.ofEpochMilli(alarmManager.nextAlarmClock!!.triggerTime))
        assertTrue("rings again after $pause", pause <= Duration.ofMinutes(10))
    }

    @Test
    fun `a run planned before the alarms were lost still rings`() {
        app.container.alarmLoss.report()

        run(UNREAD_ID, ScheduledWake(Instant.now()))

        waitForPhase(RunPhase.RINGING)
    }

    @Test
    fun `without a loss a run of an alarm that is gone ends silently`() {
        run(UNREAD_ID, ScheduledWake(Instant.now()))

        waitUntil("the end of the service") { shadowOf(service!!.get()).isStoppedBySelf }
        assertEquals(null, store.activeRun.value)
    }

    /** A system alarm without a stored alarm can be left over from a backup that was cut off while it was restored. */
    @Test
    fun `a run of an alarm that is gone or off does not end a ringing one`() {
        val id = startRinging()
        val off = runBlocking { app.container.alarmRepository.add(alarm(minutesAhead = 0).copy(enabled = false)) }

        listOf(UNREAD_ID, off).forEach { other ->
            run(other, ScheduledWake(Instant.now()))
            pass(Duration.ofSeconds(1))
            assertThrows(AssertionError::class.java) { waitUntil("another run", timeoutNanos = SHORT_NANOS) { store.runningAlarmId.value != id } }

            assertEquals(RunPhase.RINGING, store.activeRun.value?.phase)
            assertEquals(0, stored(id).unansweredRuns)
        }
    }

    @Test
    fun `deleting a ringing alarm while a loss is open plans no further run`() {
        val id = startRinging()
        app.container.alarmLoss.report()

        change { delete(id) }

        waitUntil("the end of the run") { store.runningAlarmId.value == null }
        waitUntil("the system alarms to go") { alarmManager.nextAlarmClock == null }
    }

    @Test
    fun `an alarm with light starts after a backup with an impossible day`() {
        runBlocking { app.container.settingsRepository.replaceBackupValues(mapOf("game_records" to "SUN_HOPPER=1|1|5@99999999999999")) }

        startLight(alarm(minutesAhead = 10))
    }

    /** Exchanges all alarms for one of a backup, which is off. */
    private fun replaceAlarms() = runBlocking {
        val new = Alarm(name = "New", time = LocalTime.of(12, 0))
        assertTrue(app.container.alarmController.import(listOf(new), replaces = true) { store.runningAlarmId.value != null })
    }

    @Test
    fun `an alarm that goes off in the moment a backup replaces it still shows its light, rings and snoozes`() {
        // The clock of the service goes 11 minutes ahead of the one the snooze is planned with. A snooze no longer than that
        // is over at once, and the test can miss it (smart-sunrise#196).
        val old = alarm(minutesAhead = 10).copy(name = "Old", repeatDays = DayOfWeek.entries.toSet(), snoozeMinutes = 60)
        val id = runBlocking { app.container.alarmController.create(old) }
        val wake = NextAlarmCalculator.next(stored(id), ZonedDateTime.now())
        replaceAlarms()

        run(id, wake)
        waitForPhase(RunPhase.LIGHT)
        assertEquals("Old", store.activeRun.value?.name)
        assertNotEquals(null, store.activeRun.value?.timeline)

        clockJump = Duration.ofMinutes(11)
        pass(Duration.ofSeconds(11))
        waitForPhase(RunPhase.RINGING)
        SunriseService.snooze(app, id)
        waitUntil("the snooze") { store.runningAlarm.value?.status?.kind?.name.orEmpty().startsWith("SNOOZED") }
        clockJump = Duration.ofMinutes(80)
        pass(Duration.ofSeconds(11))
        waitForPhase(RunPhase.RINGING)

        SunriseService.stop(app, id)
        waitUntil("the end of the run") { store.runningAlarmId.value == null }
        waitUntil("the system alarms to go") { alarmManager.nextAlarmClock == null }
        assertEquals(listOf("New"), runBlocking { app.container.alarmRepository.alarms.first() }.map { it.name })
    }

    /** What another app or a voice assistant sends, and the message the app answers with. */
    private fun request(action: String): String? {
        ShadowToast.reset()
        Robolectric.buildActivity(AlarmClockIntentActivity::class.java, Intent(action)).create()
        return ShadowToast.getTextOfLatestToast()
    }

    private fun stillRingsAt(wakeAt: Instant): String =
        app.getString(R.string.notification_run_light_ended, DateFormat.getTimeFormat(app).format(Date.from(wakeAt)))

    @Test
    fun `another app that stops an alarm during its light ends only the light`() {
        val id = startLight(alarm(minutesAhead = 20).copy(dismissTask = DismissTask(DismissTaskKind.MATH)))
        val wakeAt = stored(id).plannedWakeAt!!

        assertEquals(stillRingsAt(wakeAt), request(AlarmClock.ACTION_DISMISS_ALARM))
        waitUntil("the end of the light") { store.runningAlarm.value?.status?.kind == RunStatusKind.LIGHT_ENDED }
        assertEquals(null, store.activeRun.value)

        // With the light off, nothing is published any more, but the alarm still has to ring.
        assertEquals(stillRingsAt(wakeAt), request(AlarmClock.ACTION_DISMISS_ALARM))
        pass(Duration.ofSeconds(1))
        assertEquals(id, store.runningAlarmId.value)
        assertRingsAt(id, wakeAt)
        clockJump = Duration.ofMinutes(21)
        pass(Duration.ofSeconds(11))
        waitForPhase(RunPhase.RINGING)
    }

    @Test
    fun `another app cannot snooze an alarm that has not rung yet`() {
        val id = startLight(alarm(minutesAhead = 20))
        val before = stored(id)

        assertEquals(app.getString(R.string.external_nothing_ringing), request(AlarmClock.ACTION_SNOOZE_ALARM))
        // A snooze that comes in all the same, such as one from a button of a run before.
        SunriseService.snooze(app, id)
        waitUntil("the snooze to arrive") { shadowOf(app).peekNextStartedService() == null }
        pass(Duration.ofSeconds(1))

        assertEquals(RunPhase.LIGHT, store.activeRun.value?.phase)
        assertEquals(before, stored(id))
    }

    @Test
    fun `another app stops an alarm that rings or snoozes, with its light on or in the dark`() {
        for (snooze in listOf(null, RunStatusKind.SNOOZED, RunStatusKind.SNOOZED_WITH_LIGHT)) {
            val id = startLight(alarm(minutesAhead = 10).copy(snoozeKeepsLight = snooze == RunStatusKind.SNOOZED_WITH_LIGHT))
            ringNow(id)
            if (snooze != null) {
                request(AlarmClock.ACTION_SNOOZE_ALARM)
                waitUntil("$snooze") { store.runningAlarm.value?.status?.kind == snooze }
            }

            request(AlarmClock.ACTION_DISMISS_ALARM)

            waitUntil("the end of the run after $snooze") { store.runningAlarmId.value == null }
            assertEquals("on after $snooze", false, stored(id).enabled)
            service?.destroy()
            service = null
        }
    }

    @Test
    fun `another app that stops an alarm between two runs hears that nothing rings`() {
        assertEquals(app.getString(R.string.external_nothing_ringing), request(AlarmClock.ACTION_DISMISS_ALARM))
    }

    private companion object {
        const val UNREAD_ID = 77L
        const val HALF_AN_HOUR = 30L
        const val STEP_MILLIS = 20L
        const val TIMEOUT_NANOS = 8_000_000_000L
        const val SHORT_NANOS = 1_000_000_000L
    }
}
