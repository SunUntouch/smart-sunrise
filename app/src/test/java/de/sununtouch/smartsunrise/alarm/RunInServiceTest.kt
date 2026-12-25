package de.sununtouch.smartsunrise.alarm

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.SmartSunriseApplication
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.DismissTask
import de.sununtouch.smartsunrise.domain.DismissTaskKind
import de.sununtouch.smartsunrise.domain.NextAlarmCalculator
import de.sununtouch.smartsunrise.domain.ScheduledRun
import de.sununtouch.smartsunrise.domain.ScheduledWake
import de.sununtouch.smartsunrise.domain.ScreenLight
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZonedDateTime

/** What a run in the real service leaves planned, with the real database and system alarms (smart-sunrise#145, smart-sunrise#150). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RunInServiceTest {
    private val app = ApplicationProvider.getApplicationContext<SmartSunriseApplication>()
    private val alarmManager = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    private val store get() = app.container.alarmRunStore
    private var service: ServiceController<SunriseService>? = null

    @After
    fun tearDown() {
        service?.destroy()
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
            service = Robolectric.buildService(SunriseService::class.java, intent).create().startCommand(0, 1)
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

    private companion object {
        const val HALF_AN_HOUR = 30L
        const val STEP_MILLIS = 20L
        const val TIMEOUT_NANOS = 8_000_000_000L
    }
}
