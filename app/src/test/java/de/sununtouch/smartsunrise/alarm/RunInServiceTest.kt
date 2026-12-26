package de.sununtouch.smartsunrise.alarm

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDiskIOException
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.AppContainer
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
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime

/**
 * What a run in the real service leaves planned, with the real database and system alarms (smart-sunrise#145,
 * smart-sunrise#150), that it rings when its alarm or the settings cannot be read (smart-sunrise#147, smart-sunrise#171), and
 * that it rings on time when the clock is set during its light (smart-sunrise#148). Also what the remote control sees of
 * the run (smart-sunrise#161).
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
        app.container.alarmLoss.close()
    }

    private fun waitUntil(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + TIMEOUT_NANOS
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

    private fun moveBy(id: Long, minutes: Long) =
        runBlocking { app.container.alarmController.update(id) { it.copy(time = it.time.plusMinutes(minutes)) } }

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

        runBlocking { app.container.alarmController.update(id) { it.copy(name = "Job") } }

        assertTrue(stored(id).canSnooze)
        assertEquals(CurrentRun(id, CurrentRun.RINGING, canEndLight = false, canSnooze = false, needsTask = false), port.currentRun())
    }

    @Test
    fun `the remote control sees the task that the run began with although the stored alarm has changed`() {
        val id = startLight(alarm(minutesAhead = 10).copy(dismissTask = DismissTask(DismissTaskKind.MATH)))
        waitForStatus(RunStatusKind.LIGHT)
        runBlocking { app.container.alarmController.update(id) { it.copy(dismissTask = DismissTask()) } }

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

    @Test
    fun `the system alarm at the wake-up time rings a run still in its light`() {
        val id = startLight(alarm(minutesAhead = 20))
        // The clock went forward, so the stored run and its system alarm are due while the service still waits.
        val due = Instant.now()
        runBlocking { app.container.alarmRepository.update(stored(id).copy(plannedWakeAt = due)) }

        run(id, ScheduledWake(due))

        waitForPhase(RunPhase.RINGING)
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

    @Test
    fun `deleting a ringing alarm while a loss is open plans no further run`() {
        val id = startRinging()
        app.container.alarmLoss.report()

        runBlocking { app.container.alarmController.delete(id) }

        waitUntil("the end of the run") { store.runningAlarmId.value == null }
        waitUntil("the system alarms to go") { alarmManager.nextAlarmClock == null }
    }

    @Test
    fun `an alarm with light starts after a backup with an impossible day`() {
        runBlocking { app.container.settingsRepository.replaceBackupValues(mapOf("game_records" to "SUN_HOPPER=1|1|5@99999999999999")) }

        startLight(alarm(minutesAhead = 10))
    }

    private companion object {
        const val UNREAD_ID = 77L
        const val HALF_AN_HOUR = 30L
        const val STEP_MILLIS = 20L
        const val TIMEOUT_NANOS = 8_000_000_000L
    }
}
