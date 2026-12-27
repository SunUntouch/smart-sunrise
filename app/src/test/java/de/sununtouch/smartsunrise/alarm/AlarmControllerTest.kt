package de.sununtouch.smartsunrise.alarm

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.data.AlarmDatabase
import de.sununtouch.smartsunrise.data.AlarmRepository
import de.sununtouch.smartsunrise.domain.AlarmLock
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.RingBehavior
import de.sununtouch.smartsunrise.domain.RunQueue
import de.sununtouch.smartsunrise.domain.ScheduledRun
import de.sununtouch.smartsunrise.domain.ScreenLight
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class AlarmControllerTest {

    private class FakeScheduler : AlarmScheduler {
        val planned = mutableMapOf<Long, ScheduledRun>()
        val followUps = mutableMapOf<Long, ScheduledRun>()

        /** An alarm that the system refuses to plan. */
        var refused: Long? = null

        override fun schedule(run: ScheduledRun) {
            cancel(run.alarmId)
            check(run.alarmId != refused) { "Refused" }
            planned[run.alarmId] = run
        }

        override fun cancel(alarmId: Long) {
            planned.remove(alarmId)
            followUps.remove(alarmId)
        }

        override fun scheduleFollowUp(run: ScheduledRun) {
            followUps[run.alarmId] = run
        }
    }

    private class FakeRunControl : RunControl {
        var running: Long? = null
        val stopped = mutableListOf<Long>()

        override fun isRunning(alarmId: Long) = running == alarmId

        override fun stop(alarmId: Long) {
            stopped += alarmId
        }

        val abandoned = mutableListOf<Long>()

        override fun abandonSnooze(alarmId: Long) {
            abandoned += alarmId
        }

        val moved = mutableListOf<Pair<Long, Instant>>()

        override fun alarmMoved(alarmId: Long, nextWakeAt: Instant) {
            moved += alarmId to nextWakeAt
        }
    }

    private val berlin = ZoneId.of("Europe/Berlin")

    /** A Monday. */
    private var now = ZonedDateTime.of(2026, 6, 1, 6, 0, 0, 0, berlin)

    private lateinit var database: AlarmDatabase
    private lateinit var repository: AlarmRepository
    private val scheduler = FakeScheduler()
    private val runControl = FakeRunControl()
    private lateinit var controller: AlarmController

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Application>(),
            AlarmDatabase::class.java,
        ).build()
        repository = AlarmRepository(database.alarmDao())
        controller = AlarmController(repository, scheduler, runControl) { now }
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `an alarm that cannot be planned does not keep the others from being planned again`() = runBlocking {
        val ids = List(3) { controller.create(alarm()) }
        scheduler.planned.clear()
        scheduler.refused = ids[1]

        controller.rescheduleAll()

        assertEquals(setOf(ids[0], ids[2]), scheduler.planned.keys)
    }

    private fun alarm(repeatDays: Set<DayOfWeek> = emptySet(), enabled: Boolean = true) = Alarm(
        time = LocalTime.of(7, 0),
        repeatDays = repeatDays,
        enabled = enabled,
        screenLight = ScreenLight(enabled = false),
    )

    private fun at(hour: Int, minute: Int = 0, day: Int = 1) =
        ZonedDateTime.of(2026, 6, day, hour, minute, 0, 0, berlin)

    /** Creates [alarm] at 6:00, begins its run at 7:00 and returns its ID with the alarm as the run knows it. */
    private suspend fun ringing(alarm: Alarm): Pair<Long, Alarm> {
        val id = controller.create(alarm)
        val startedAs = repository.get(id)!!
        now = at(7, 1)
        controller.onRunStarted(id, at(7).toInstant())
        return id to startedAs
    }

    private suspend fun assertPlanned(id: Long, moment: ZonedDateTime) {
        assertEquals(true, repository.get(id)?.enabled)
        assertEquals(moment.toInstant(), repository.get(id)?.plannedWakeAt)
        assertEquals(moment.toInstant(), scheduler.planned[id]?.wake?.wakeAt)
    }

    @Test
    fun `a one-time alarm moved while it rings stays on for the new time after a stop`() = runTest {
        val (id, startedAs) = ringing(alarm().copy(deleteAfterRinging = true))

        controller.update(id) { it.copy(time = LocalTime.of(7, 30)) }
        controller.onRunDismissed(id, at(7).toInstant(), startedAs)

        assertPlanned(id, at(7, 30))
    }

    @Test
    fun `a one-time alarm moved during its light stays on for the new time after a stop`() = runTest {
        val id = controller.create(alarm())
        val startedAs = repository.get(id)!!
        now = at(6, 45)
        runControl.running = id

        controller.update(id) { it.copy(time = LocalTime.of(7, 30)) }
        controller.onRunDismissed(id, at(7).toInstant(), startedAs)

        assertEquals(listOf(id to at(7, 30).toInstant()), runControl.moved)
        assertPlanned(id, at(7, 30))
    }

    @Test
    fun `a repeating alarm moved during its light or while it rings also rings today at the new time`() = runTest {
        val id = controller.create(alarm(repeatDays = DayOfWeek.entries.toSet()))
        val startedAs = repository.get(id)!!
        runControl.running = id
        for (moment in listOf(at(6, 45), at(7, 1))) {
            now = moment
            controller.update(id) { it.copy(time = LocalTime.of(7, 30)) }
            controller.onRunDismissed(id, at(7).toInstant(), startedAs)

            assertPlanned(id, at(7, 30))
        }
    }

    @Test
    fun `a one-time alarm renamed while it rings still switches off after a stop`() = runTest {
        val (id, startedAs) = ringing(alarm())

        controller.update(id) { it.copy(name = "Work") }
        controller.onRunDismissed(id, at(7).toInstant(), startedAs)

        assertEquals(emptyList<Pair<Long, Instant>>(), runControl.moved)
        assertEquals(false, repository.get(id)?.enabled)
        assertNull(scheduler.planned[id])
    }

    @Test
    fun `a new time that passed while the alarm rang on counts as rung`() = runTest {
        val (id, startedAs) = ringing(alarm())
        controller.update(id) { it.copy(time = LocalTime.of(7, 5)) }
        now = at(7, 6)

        controller.onRunDismissed(id, at(7).toInstant(), startedAs)

        assertEquals(false, repository.get(id)?.enabled)
    }

    @Test
    fun `new days during the light that keep the run do not bring it back after a stop`() = runTest {
        val id = controller.create(alarm(repeatDays = setOf(DayOfWeek.MONDAY)))
        val startedAs = repository.get(id)!!
        now = at(6, 45)
        runControl.running = id

        controller.update(id) { it.copy(repeatDays = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY)) }
        controller.onRunDismissed(id, at(7).toInstant(), startedAs)

        assertPlanned(id, at(7, day = 2))
    }

    @Test
    fun `a snooze and the ring time keep the new time of a one-time alarm`() = runTest {
        val (id, startedAs) = ringing(alarm().copy(snoozeMinutes = 10))
        controller.update(id) { it.copy(time = LocalTime.of(7, 30)) }

        controller.onRunSnoozed(id, startedAs)
        assertPlanned(id, at(7, 11))
        now = at(7, 12)
        controller.onRunDismissed(id, at(7, 11).toInstant(), startedAs)
        assertPlanned(id, at(7, 30))
    }

    @Test
    fun `a new time that comes before the end of the snooze rings instead, also when nobody reacts`() = runTest {
        val (id, startedAs) = ringing(alarm().copy(snoozeMinutes = 10))
        controller.update(id) { it.copy(time = LocalTime.of(7, 30)) }
        now = at(7, 25)

        controller.onRunSnoozed(id, startedAs)
        assertPlanned(id, at(7, 30))

        assertTrue(controller.onRunUnanswered(id, at(7).toInstant(), startedAs))
        assertPlanned(id, at(7, 30))
    }

    @Test
    fun `a repeating alarm moved into its pause rings at the new time instead of after the pause`() = runTest {
        val (id, startedAs) = ringing(alarm(setOf(DayOfWeek.MONDAY)).copy(ringing = ringing(repeats = 2)))
        controller.update(id) { it.copy(time = LocalTime.of(7, 8)) }
        now = at(7, 5)

        assertTrue(controller.onRunUnanswered(id, at(7).toInstant(), startedAs))

        assertPlanned(id, at(7, 8))
    }

    @Test
    fun `a repeating alarm moved behind its pause rings after the pause and at the new time`() = runTest {
        val (id, startedAs) = ringing(alarm(setOf(DayOfWeek.MONDAY)).copy(ringing = ringing(repeats = 2)))
        controller.update(id) { it.copy(time = LocalTime.of(7, 30)) }
        now = at(7, 5)

        assertTrue(controller.onRunUnanswered(id, at(7).toInstant(), startedAs))
        assertPlanned(id, at(7, 10))
        now = at(7, 11)
        controller.onRunDismissed(id, at(7, 10).toInstant(), startedAs)

        assertPlanned(id, at(7, 30))
    }

    @Test
    fun `a one-time alarm renamed while it rings is not planned for the next day`() = runTest {
        val (id, startedAs) = ringing(alarm())
        runControl.running = id

        controller.update(id) { it.copy(name = "Job") }

        assertEquals("Job", repository.get(id)?.name)
        // The run in progress, so that Android brings it back after ending the app, and a backup knows that it began.
        assertPlanned(id, at(7))
        controller.onRunDismissed(id, at(7).toInstant(), startedAs)
        assertOver(id)
    }

    @Test
    fun `a one-time alarm renamed while it rings goes on ringing when the app was ended`() = runTest {
        val (id, _) = ringing(alarm())
        runControl.running = id
        controller.update(id) { it.copy(name = "Job") }
        runControl.running = null
        now = at(7, 5)

        controller.rescheduleAll()

        assertPlanned(id, at(7, 5).plusSeconds(5))
    }

    @Test
    fun `a moved one-time alarm renamed while it rings keeps the new time`() = runTest {
        val (id, startedAs) = ringing(alarm())
        runControl.running = id
        controller.update(id) { it.copy(time = LocalTime.of(7, 30)) }
        controller.update(id) { it.copy(name = "Job") }

        controller.onRunDismissed(id, at(7).toInstant(), startedAs)

        assertPlanned(id, at(7, 30))
    }

    /** The end of the run at [wakeAt] after Android ended the app, so that all the run knows is the alarm as stored now. */
    private suspend fun dismissRestarted(id: Long, wakeAt: ZonedDateTime) =
        controller.onRunDismissed(id, wakeAt.toInstant(), repository.get(id))

    private suspend fun assertOver(id: Long) {
        assertEquals(false, repository.get(id)?.enabled)
        assertNull(scheduler.planned[id])
    }

    @Test
    fun `a one-time alarm set again for the same time while it rings stays on for the next day`() = runTest {
        for (isAfresh in listOf(true, false)) {
            now = at(6)
            val (id, startedAs) = ringing(alarm().copy(deleteAfterRinging = true))

            controller.setEnabled(id, true, afresh = isAfresh)
            assertPlanned(id, at(7, day = 2))
            controller.onRunDismissed(id, at(7).toInstant(), startedAs)

            assertPlanned(id, at(7, day = 2))
            now = at(7, 1, day = 2)
            dismissRestarted(id, at(7, day = 2))
            assertNull("the next day it goes away as set", repository.get(id))
        }
    }

    @Test
    fun `a one-time alarm set again during its light is over once it has rung`() = runTest {
        val id = controller.create(alarm())
        val startedAs = repository.get(id)!!
        now = at(6, 45)
        runControl.running = id

        controller.setEnabled(id, true, afresh = true)
        assertPlanned(id, at(7))
        controller.onRunDismissed(id, at(7).toInstant(), startedAs)

        assertOver(id)
    }

    @Test
    fun `a one-time alarm switched off and on while it rings stays on for the next day`() = runTest {
        val (id, startedAs) = ringing(alarm())
        runControl.running = id

        controller.setEnabled(id, false)
        controller.setEnabled(id, true)
        controller.onRunDismissed(id, at(7).toInstant(), startedAs)

        assertPlanned(id, at(7, day = 2))
    }

    @Test
    fun `a one-time alarm switched off while it rings on for its task stays off`() = runTest {
        val (id, startedAs) = ringing(alarm())
        runControl.running = id
        controller.update(id) { it.copy(time = LocalTime.of(9, 0)) }

        controller.setEnabled(id, false)
        controller.onRunDismissed(id, at(7).toInstant(), startedAs)

        assertOver(id)
    }

    @Test
    fun `a new time survives the end of the app during the snooze`() = runTest {
        val (id, startedAs) = ringing(alarm().copy(snoozeMinutes = 10))
        controller.update(id) { it.copy(time = LocalTime.of(8, 0)) }
        controller.update(id) { it.copy(time = LocalTime.of(9, 0)) }
        controller.onRunSnoozed(id, startedAs)

        // Snoozed once more by the restarted run, and the app is opened meanwhile.
        now = at(7, 12)
        controller.onRunSnoozed(id, repository.get(id))
        controller.rescheduleAll()
        assertPlanned(id, at(7, 22))
        now = at(7, 23)
        dismissRestarted(id, at(7, 22))
        assertPlanned(id, at(9))

        // Its own run is an ordinary one, also through a snooze.
        now = at(9, 1)
        controller.onRunStarted(id, at(9).toInstant())
        controller.onRunSnoozed(id, repository.get(id))
        assertPlanned(id, at(9, 11))
        now = at(9, 12)
        dismissRestarted(id, at(9, 11))
        assertOver(id)
    }

    @Test
    fun `a restarted run rings at a new time that comes before the end of its snooze, and ends unanswered for one after it`() = runTest {
        val (id, startedAs) = ringing(alarm().copy(snoozeMinutes = 10))
        controller.update(id) { it.copy(time = LocalTime.of(7, 20)) }
        controller.onRunSnoozed(id, startedAs)

        now = at(7, 12)
        controller.onRunSnoozed(id, repository.get(id))
        assertPlanned(id, at(7, 20))

        controller.onRunSnoozed(id, repository.get(id))
        assertTrue(controller.onRunUnanswered(id, at(7, 11).toInstant(), repository.get(id)))
        assertPlanned(id, at(7, 20))
    }

    @Test
    fun `moving a ringing one-time alarm back to its old time keeps it on for the next day`() = runTest {
        val (id, startedAs) = ringing(alarm())
        controller.update(id) { it.copy(time = LocalTime.of(9, 0)) }
        controller.update(id) { it.copy(time = LocalTime.of(7, 0)) }

        controller.onRunDismissed(id, at(7).toInstant(), startedAs)

        assertPlanned(id, at(7, day = 2))
    }

    @Test
    fun `a time left behind by a run that never ended does not outlast its own run`() = runTest {
        val (id, _) = ringing(alarm().copy(snoozeMinutes = 10))
        controller.update(id) { it.copy(time = LocalTime.of(9, 0)) }
        // Android ends the app here and never brings the run back, and the alarm rings at its new time.
        now = at(9)
        controller.onRunStarted(id, at(9).toInstant())
        // The clock is set back while it rings, so that nine lies ahead once more.
        now = at(8, 55)
        controller.onRunSnoozed(id, repository.get(id), at(9).toInstant())
        assertPlanned(id, at(9, 5))

        dismissRestarted(id, at(9, 5))

        assertOver(id)
    }

    @Test
    fun `a new time is kept when the phone was off through the snooze`() = runTest {
        val (id, startedAs) = ringing(alarm().copy(snoozeMinutes = 10))
        controller.update(id) { it.copy(time = LocalTime.of(9, 0)) }
        controller.onRunSnoozed(id, startedAs)

        now = at(8)
        controller.rescheduleAll()

        assertPlanned(id, at(9))
    }

    @Test
    fun `a new time follows the time zone during the snooze`() = runTest {
        val (id, startedAs) = ringing(alarm().copy(snoozeMinutes = 10))
        controller.update(id) { it.copy(time = LocalTime.of(7, 15)) }
        controller.onRunSnoozed(id, startedAs)
        assertPlanned(id, at(7, 11))

        // An hour behind, 07:15 comes an hour later. The moment stored first has passed when the run ends.
        now = at(7, 5).withZoneSameInstant(ZoneId.of("Europe/London"))
        controller.rescheduleAll(keepPlannedRuns = false)
        now = now.plusMinutes(12)
        dismissRestarted(id, at(7, 11))

        assertPlanned(id, at(8, 15))
    }

    @Test
    fun `calling off the snooze of a moved one-time alarm keeps the new time`() = runTest {
        val (id, startedAs) = ringing(alarm().copy(snoozeMinutes = 10, deleteAfterRinging = true))
        controller.update(id) { it.copy(time = LocalTime.of(9, 0)) }
        controller.onRunSnoozed(id, startedAs)
        runControl.abandoned.clear()

        controller.dropNextRun(id)

        assertPlanned(id, at(9))
        assertNull(repository.get(id)?.snoozedUntil)
        assertEquals(listOf(id), runControl.abandoned)
        controller.dropNextRun(id)
        assertNull("the new time itself can be called off", repository.get(id))
    }

    @Test
    fun `undoing a new time set while it rings leaves nothing on after a stop`() = runTest {
        val (id, startedAs) = ringing(alarm())
        val before = repository.get(id)!!
        controller.update(id) { it.copy(time = LocalTime.of(9, 0)) }

        controller.restore(before)
        controller.onRunDismissed(id, at(7).toInstant(), startedAs)

        assertOver(id)
    }

    @Test
    fun `undoing a later change keeps the new time set while it rings`() = runTest {
        val (id, startedAs) = ringing(alarm())
        controller.update(id) { it.copy(time = LocalTime.of(9, 0)) }
        val before = repository.get(id)!!
        controller.update(id) { it.copy(time = LocalTime.of(10, 0)) }

        controller.restore(before)
        controller.onRunDismissed(id, at(7).toInstant(), startedAs)

        assertPlanned(id, at(9))
    }

    /** Moves an alarm of [before] to [during], undoes that at [undoneAt] in the run of [during], and ends the run. */
    private suspend fun undoneDuringTheRun(repeatDays: Set<DayOfWeek>, before: LocalTime, during: LocalTime, undoneAt: ZonedDateTime): Long {
        now = at(6)
        val id = controller.create(alarm(repeatDays).copy(time = before))
        val previous = repository.get(id)!!
        controller.update(id) { it.copy(time = during) }
        val startedAs = repository.get(id)!!
        now = undoneAt
        runControl.running = id
        controller.onRunStarted(id, startedAs.plannedWakeAt!!)

        controller.restore(previous)
        controller.onRunDismissed(id, startedAs.plannedWakeAt, startedAs)
        return id
    }

    @Test
    fun `undoing a new time during its light or while it rings keeps the old one that is still to come`() = runTest {
        for (repeatDays in listOf(emptySet(), DayOfWeek.entries.toSet())) {
            for (undoneAt in listOf(at(6, 45), at(7, 1))) {
                val id = undoneDuringTheRun(repeatDays, before = LocalTime.of(8, 0), during = LocalTime.of(7, 0), undoneAt)
                assertPlanned(id, at(8))
            }
            val earlier = undoneDuringTheRun(repeatDays, before = LocalTime.of(7, 50), during = LocalTime.of(8, 0), at(7, 45))
            assertPlanned(earlier, at(7, 50))
        }
    }

    @Test
    fun `undoing a new time during the snooze of its run keeps the old one as well`() = runTest {
        val id = controller.create(alarm().copy(time = LocalTime.of(8, 0), snoozeMinutes = 10))
        val previous = repository.get(id)!!
        controller.update(id) { it.copy(time = LocalTime.of(7, 0)) }
        now = at(7, 1)
        controller.onRunSnoozed(id, repository.get(id))

        // An undo leaves the snooze as it is.
        controller.restore(previous.copy(snoozedUntil = repository.get(id)?.snoozedUntil))
        assertPlanned(id, at(7, 11))
        now = at(7, 12)
        dismissRestarted(id, at(7, 11))

        assertPlanned(id, at(8))
    }

    @Test
    fun `an alarm put back during its snooze is over after that`() = runTest {
        val (id, startedAs) = ringing(alarm().copy(snoozeMinutes = 10))
        controller.onRunSnoozed(id, startedAs)
        val previous = repository.get(id)!!
        controller.setEnabled(id, false)

        controller.restore(previous)
        assertPlanned(id, at(7, 11))
        now = at(7, 12)
        dismissRestarted(id, at(7, 11))

        assertOver(id)
    }

    @Test
    fun `a new time stays when the light of the old one begins in that very moment`() = runTest {
        val id = controller.create(alarm())
        now = at(6, 45)
        // The service has not told of the run yet, and the light started before the wake-up time that is stored.
        runControl.running = null

        controller.update(id) { it.copy(time = LocalTime.of(7, 30)) }
        controller.onRunDismissed(id, at(7).toInstant(), repository.get(id))

        assertPlanned(id, at(7, 30))
    }

    /** A one-time alarm that rang at 07:00, was moved to 09:00 and snoozes. */
    private suspend fun movedAndSnoozing(): Long {
        now = at(6)
        val (id, startedAs) = ringing(alarm().copy(snoozeMinutes = 10))
        controller.update(id) { it.copy(time = LocalTime.of(9, 0)) }
        controller.onRunSnoozed(id, startedAs)
        assertPlanned(id, at(7, 11))
        assertEquals(at(9).toInstant(), scheduler.followUps[id]?.wake?.wakeAt)
        return id
    }

    @Test
    fun `a new time of a one-time alarm is planned beside the snooze`() = runTest {
        val id = movedAndSnoozing()

        // The snooze rings, and Android ends the app and never brings it back.
        now = at(7, 11)
        controller.onRunStarted(id, at(7, 11).toInstant())
        assertEquals(at(9).toInstant(), scheduler.followUps[id]?.wake?.wakeAt)

        // The run of the new time has none of its own, and leaves nothing behind.
        now = at(9)
        controller.onRunStarted(id, at(9).toInstant())
        dismissRestarted(id, at(9))
        assertOver(id)
        assertNull(scheduler.followUps[id])
    }

    @Test
    fun `the new time planned beside a snooze goes with every change of the alarm`() = runTest {
        val changes = mapOf<String, suspend (Long) -> Unit>(
            "off" to { controller.setEnabled(it, false) },
            "deleted" to { controller.delete(it) },
            "moved again" to { id -> controller.update(id) { it.copy(time = LocalTime.of(10, 0)) } },
            "stopped" to { controller.onRunDismissed(it, at(7, 11).toInstant()) },
            "snooze called off" to { controller.dropNextRun(it) },
            "replaced by a backup" to { assertTrue(controller.import(listOf(alarm()), replaces = true) { false }) },
        )
        changes.forEach { (what, change) ->
            val id = movedAndSnoozing()
            change(id)
            assertNull(what, scheduler.followUps[id])
        }
    }

    @Test
    fun `undoing a new time tells the run as well`() = runTest {
        val id = controller.create(alarm())
        val before = repository.get(id)!!
        controller.update(id) { it.copy(time = LocalTime.of(8, 0)) }

        controller.restore(before)

        assertEquals(listOf(id to at(8).toInstant(), id to at(7).toInstant()), runControl.moved)
    }

    @Test
    fun `a run that begins has the next regular run planned beside it until it ends`() = runTest {
        val (id, startedAs) = ringing(alarm(repeatDays = DayOfWeek.entries.toSet()))

        assertEquals(at(7, day = 2).toInstant(), scheduler.followUps[id]?.wake?.wakeAt)
        // The stored plan stays, or the run would count as outdated when Android brings it back.
        assertPlanned(id, at(7))

        // Opening the app while it rings, and a snooze, plan a run in place of this one.
        controller.rescheduleAll()
        assertEquals(at(7, day = 2).toInstant(), scheduler.followUps[id]?.wake?.wakeAt)
        controller.onRunSnoozed(id, startedAs)
        assertEquals(at(7, day = 2).toInstant(), scheduler.followUps[id]?.wake?.wakeAt)

        controller.onRunDismissed(id, at(7).toInstant(), startedAs)
        assertPlanned(id, at(7, day = 2))
        assertNull(scheduler.followUps[id])
        // One that comes in late, after the run has ended already.
        controller.onRunStarted(id, at(7).toInstant())
        assertNull(scheduler.followUps[id])
    }

    @Test
    fun `the follow-up leaves out a skipped day, and a one-time alarm has none`() = runTest {
        val (id, _) = ringing(alarm(repeatDays = DayOfWeek.entries.toSet()).copy(skippedDate = at(7, day = 2).toLocalDate()))
        assertEquals(at(7, day = 3).toInstant(), scheduler.followUps[id]?.wake?.wakeAt)

        now = at(6)
        val (oneTime, _) = ringing(alarm())
        assertNull(scheduler.followUps[oneTime])
    }

    @Test
    fun `changing or switching on a snoozed alarm drops the snooze waiting in the service`() = runTest {
        val id = controller.create(alarm())
        runControl.running = id

        controller.update(id) { it.copy(time = LocalTime.of(8, 0)) }
        controller.setEnabled(id, true)

        assertEquals(listOf(id, id), runControl.abandoned)
        assertEquals(emptyList<Long>(), runControl.stopped)
    }

    @Test
    fun `calling off an alarm that snoozes in the dark drops the snooze without the task`() = runTest {
        // A snooze in the dark does not count as running, as before smart-sunrise#49 it had ended its run.
        val repeating = controller.create(alarm(repeatDays = setOf(DayOfWeek.MONDAY)))
        val oneTime = controller.create(alarm())
        val deleted = controller.create(alarm())

        controller.skipNextRun(repeating)
        controller.setEnabled(oneTime, false)
        controller.delete(deleted)

        assertEquals(listOf(repeating, oneTime, deleted), runControl.abandoned)
        assertEquals(emptyList<Long>(), runControl.stopped)
        assertEquals(false, repository.get(oneTime)?.enabled)
    }

    @Test
    fun `switching off a running alarm stops it instead of dropping it`() = runTest {
        val id = controller.create(alarm())
        runControl.running = id

        controller.setEnabled(id, false)

        assertEquals(listOf(id), runControl.stopped)
        assertEquals(emptyList<Long>(), runControl.abandoned)
    }

    @Test
    fun `dropping the next run of a one-time alarm switches it off`() = runTest {
        val id = controller.create(alarm())

        controller.dropNextRun(id)

        assertEquals(false, repository.get(id)?.enabled)
        assertNull(scheduler.planned[id])
    }

    @Test
    fun `dropping the next run of a one-time alarm set to delete itself deletes it`() = runTest {
        val id = controller.create(alarm().copy(deleteAfterRinging = true))

        controller.dropNextRun(id)

        assertNull(repository.get(id))
        assertNull(scheduler.planned[id])
    }

    @Test
    fun `dropping the next run of a repeating alarm only skips it`() = runTest {
        val id = controller.create(alarm(repeatDays = DayOfWeek.entries.toSet()).copy(deleteAfterRinging = true))
        val planned = repository.get(id)?.plannedWakeAt

        controller.dropNextRun(id)

        val stored = repository.get(id)
        assertEquals(true, stored?.enabled)
        assertEquals(planned?.plus(java.time.Duration.ofDays(1)), stored?.plannedWakeAt)
    }

    @Test
    fun `switching an alarm clears a skipped run`() = runTest {
        val id = controller.create(alarm(repeatDays = DayOfWeek.entries.toSet()))
        controller.skipNextRun(id)

        controller.setEnabled(id, true)

        assertNull(repository.get(id)?.skippedDate)
    }

    @Test
    fun `the snooze limit ends the snoozing until the next run`() = runTest {
        val id = controller.create(alarm(repeatDays = DayOfWeek.entries.toSet()).copy(snoozeLimit = 2))

        controller.onRunSnoozed(id)
        assertEquals(true, repository.get(id)?.canSnooze)
        controller.onRunSnoozed(id)
        assertEquals(false, repository.get(id)?.canSnooze)

        controller.onRunDismissed(id, at(7).toInstant())
        assertEquals(true, repository.get(id)?.canSnooze)
    }

    @Test
    fun `enabling plans the alarm and disabling removes it`() = runTest {
        val id = repository.add(alarm(enabled = false))

        controller.setEnabled(id, true)
        assertTrue(repository.get(id)!!.enabled)
        assertEquals(at(7).toInstant(), scheduler.planned[id]?.wake?.wakeAt)

        controller.setEnabled(id, false)
        assertFalse(repository.get(id)!!.enabled)
        assertNull(scheduler.planned[id])
    }

    /** Legacy bug: a deleted alarm stayed planned and fired with the ID of a different alarm. */
    @Test
    fun `deleting removes the planned alarm`() = runTest {
        val id = repository.add(alarm())
        controller.setEnabled(id, true)

        controller.delete(id)

        assertNull(scheduler.planned[id])
        assertNull(repository.get(id))
    }

    @Test
    fun `updating replans an enabled alarm`() = runTest {
        val id = repository.add(alarm())
        controller.setEnabled(id, true)

        controller.update(id) { it.copy(time = LocalTime.of(8, 0)) }

        assertEquals(at(8).toInstant(), scheduler.planned[id]?.wake?.wakeAt)
    }

    @Test
    fun `dismissing a one-shot alarm turns it off`() = runTest {
        val id = repository.add(alarm())
        controller.setEnabled(id, true)
        now = at(7, 1)

        controller.onRunDismissed(id, at(7).toInstant())

        assertFalse(repository.get(id)!!.enabled)
        assertNull(scheduler.planned[id])
    }

    @Test
    fun `dismissing a repeating alarm plans its next day`() = runTest {
        val id = repository.add(alarm(repeatDays = setOf(DayOfWeek.MONDAY)))
        controller.setEnabled(id, true)
        now = at(7, 1)

        controller.onRunDismissed(id, at(7).toInstant())

        assertTrue(repository.get(id)!!.enabled)
        assertEquals(at(7, day = 8).toInstant(), scheduler.planned[id]?.wake?.wakeAt)
    }

    @Test
    fun `dismissing during the light phase does not plan the same wake-up time again`() = runTest {
        val id = repository.add(
            alarm(repeatDays = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY))
                .copy(screenLight = ScreenLight(enabled = true, leadMinutes = 30)),
        )
        controller.setEnabled(id, true)
        now = at(6, 45)

        controller.onRunDismissed(id, at(7).toInstant())

        assertEquals(at(7, day = 2).toInstant(), scheduler.planned[id]?.wake?.wakeAt)
    }

    @Test
    fun `opening the app after stopping during the light does not bring the run back`() = runTest {
        // As seen on 2026-11-04: stopped at 06:50 for 07:00, and the app opened at 06:56 planned 07:00 again.
        val id = repository.add(
            alarm(repeatDays = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY))
                .copy(screenLight = ScreenLight(enabled = true, leadMinutes = 10)),
        )
        controller.setEnabled(id, true)
        now = at(6, 50)
        controller.onRunDismissed(id, at(7).toInstant())
        now = at(6, 56)

        controller.rescheduleAll()

        assertEquals(at(7, day = 2).toInstant(), scheduler.planned[id]?.wake?.wakeAt)
    }

    @Test
    fun `a kept run keeps its whole light`() = runTest {
        // The kept run is planned from just before its wake-up time, which must not shorten the light to that moment.
        val id = repository.add(alarm().copy(screenLight = ScreenLight(enabled = true, leadMinutes = 10)))
        controller.setEnabled(id, true)
        now = at(6, 30)

        controller.rescheduleAll()

        assertEquals(at(7).toInstant(), scheduler.planned[id]?.wake?.wakeAt)
        assertEquals(at(6, 50).toInstant(), scheduler.planned[id]?.wake?.screenStartAt)
    }

    // ---- Changes after a run stopped during its light (smart-sunrise#99) ----

    /** A weekday alarm at 07:00 with 20 minutes of light, its run stopped at 06:50, and the clock at 06:55. */
    private suspend fun stoppedDuringTheLight(): Long {
        val weekdays = DayOfWeek.entries.toSet() - DayOfWeek.SATURDAY - DayOfWeek.SUNDAY
        val id = controller.create(alarm(repeatDays = weekdays).copy(screenLight = ScreenLight(enabled = true, leadMinutes = 20)))
        now = at(6, 50)
        controller.onRunDismissed(id, at(7).toInstant())
        now = at(6, 55)
        return id
    }

    private fun plannedWake(id: Long) = scheduler.planned[id]?.wake?.wakeAt

    @Test
    fun `renaming after a run stopped during its light keeps the next day`() = runTest {
        val id = stoppedDuringTheLight()

        controller.update(id) { it.copy(name = "Renamed") }

        assertEquals(at(7, day = 2).toInstant(), plannedWake(id))
        assertEquals(at(6, 40, day = 2).toInstant(), scheduler.planned[id]?.wake?.screenStartAt)
        assertEquals(at(7, day = 2).toInstant(), repository.get(id)?.plannedWakeAt)
    }

    @Test
    fun `renaming before the run keeps the run of today`() = runTest {
        val id = controller.create(alarm(repeatDays = DayOfWeek.entries.toSet()))
        now = at(6, 55)

        controller.update(id) { it.copy(name = "Renamed") }

        assertEquals(at(7).toInstant(), plannedWake(id))
    }

    @Test
    fun `a new time after a run stopped during its light plans from now`() = runTest {
        val id = stoppedDuringTheLight()

        controller.update(id) { it.copy(time = LocalTime.of(7, 30)) }

        assertEquals(at(7, 30).toInstant(), plannedWake(id))
    }

    @Test
    fun `new days after a run stopped during its light plan from now`() = runTest {
        val id = stoppedDuringTheLight()

        controller.update(id) { it.copy(repeatDays = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY)) }

        assertEquals(at(7).toInstant(), plannedWake(id))
    }

    @Test
    fun `switching on again after a run stopped during its light keeps the next day`() = runTest {
        val id = stoppedDuringTheLight()

        controller.setEnabled(id, true)

        assertEquals(at(7, day = 2).toInstant(), plannedWake(id))
    }

    @Test
    fun `switching off and on after a run stopped during its light plans afresh from now`() = runTest {
        val id = stoppedDuringTheLight()

        controller.setEnabled(id, false)
        controller.setEnabled(id, true)

        assertEquals(at(7).toInstant(), plannedWake(id))
    }

    @Test
    fun `skipping after a run stopped during its light skips the next day`() = runTest {
        val id = stoppedDuringTheLight()

        controller.skipNextRun(id)

        assertEquals(java.time.LocalDate.of(2026, 6, 2), repository.get(id)?.skippedDate)
        assertEquals(at(7, day = 3).toInstant(), plannedWake(id))
    }

    @Test
    fun `taking back a skip after a run stopped during its light keeps that run ended`() = runTest {
        val id = stoppedDuringTheLight()
        controller.skipNextRun(id)

        controller.cancelSkip(id)

        assertNull(repository.get(id)?.skippedDate)
        assertEquals(at(7, day = 2).toInstant(), plannedWake(id))
    }

    @Test
    fun `restoring after a run stopped during its light keeps the next day`() = runTest {
        val id = stoppedDuringTheLight()
        val previous = repository.get(id)!!
        controller.setEnabled(id, false)

        controller.restore(previous)

        assertEquals(at(7, day = 2).toInstant(), plannedWake(id))
    }

    @Test
    fun `undoing a change made before a run stopped during its light keeps the next day`() = runTest {
        // #101: renamed by the remote control the evening before, stopped at 06:50 for 07:00, undone at 06:55.
        val weekdays = DayOfWeek.entries.toSet() - DayOfWeek.SATURDAY - DayOfWeek.SUNDAY
        val id = controller.create(alarm(repeatDays = weekdays).copy(screenLight = ScreenLight(enabled = true, leadMinutes = 20)))
        val beforeRemoteChange = repository.get(id)!!
        controller.update(id) { it.copy(name = "Renamed") }
        now = at(6, 50)
        controller.onRunDismissed(id, at(7).toInstant())
        now = at(6, 55)

        controller.restore(beforeRemoteChange)

        assertEquals(at(7, day = 2).toInstant(), plannedWake(id))
        assertEquals(at(7, day = 2).toInstant(), repository.get(id)?.plannedWakeAt)
        assertEquals(beforeRemoteChange.name, repository.get(id)?.name)
    }

    @Test
    fun `undoing a change of the time after a run stopped during its light plans the old time from now`() = runTest {
        // Moved to 07:30 by the remote control, that run stopped at 07:20, undone at 07:25: 07:00 of today has passed.
        val weekdays = DayOfWeek.entries.toSet() - DayOfWeek.SATURDAY - DayOfWeek.SUNDAY
        val id = controller.create(alarm(repeatDays = weekdays).copy(screenLight = ScreenLight(enabled = true, leadMinutes = 20)))
        val beforeRemoteChange = repository.get(id)!!
        controller.update(id) { it.copy(time = LocalTime.of(7, 30)) }
        now = at(7, 20)
        controller.onRunDismissed(id, at(7, 30).toInstant())
        now = at(7, 25)

        controller.restore(beforeRemoteChange)

        assertEquals(at(7, day = 2).toInstant(), plannedWake(id))
    }

    @Test
    fun `changes after shortening the light of a stopped run keep the next day`() = runTest {
        // #101: stopped at 06:50 for 07:00 with 30 minutes of light, shortened to 5 minutes at 06:52, renamed at 06:53.
        val id = controller.create(alarm(repeatDays = DayOfWeek.entries.toSet()).copy(screenLight = ScreenLight(enabled = true, leadMinutes = 30)))
        now = at(6, 50)
        controller.onRunDismissed(id, at(7).toInstant())
        now = at(6, 52)
        controller.update(id) { it.copy(screenLight = it.screenLight.copy(leadMinutes = 5)) }
        assertEquals(at(7, day = 2).toInstant(), plannedWake(id))
        now = at(6, 53)

        controller.update(id) { it.copy(name = "Renamed") }

        assertEquals(at(7, day = 2).toInstant(), plannedWake(id))
        assertEquals(at(6, 55, day = 2).toInstant(), scheduler.planned[id]?.wake?.screenStartAt)
    }

    @Test
    fun `switching on afresh after a run stopped during its light plans from now`() = runTest {
        // As for "set an alarm for 07:00" from another app.
        val id = stoppedDuringTheLight()

        controller.setEnabled(id, true, afresh = true)

        assertEquals(at(7).toInstant(), plannedWake(id))
    }

    @Test
    fun `renaming during the light before the run is stopped keeps the run of today`() = runTest {
        val id = controller.create(alarm(repeatDays = DayOfWeek.entries.toSet()).copy(screenLight = ScreenLight(enabled = true, leadMinutes = 20)))
        now = at(6, 50)

        controller.update(id) { it.copy(name = "Renamed") }

        assertEquals(at(7).toInstant(), plannedWake(id))
        assertEquals(at(6, 50).toInstant(), scheduler.planned[id]?.wake?.screenStartAt)
    }

    @Test
    fun `renaming a one-shot alarm stopped during its light leaves it off`() = runTest {
        val id = controller.create(alarm().copy(screenLight = ScreenLight(enabled = true, leadMinutes = 20)))
        now = at(6, 50)
        controller.onRunDismissed(id, at(7).toInstant())
        now = at(6, 55)

        controller.update(id) { it.copy(name = "Renamed") }

        assertFalse(repository.get(id)!!.enabled)
        assertNull(plannedWake(id))
    }

    @Test
    fun `taking back a skip from before a run stopped during its light brings back only the skipped day`() = runTest {
        val id = controller.create(alarm(repeatDays = DayOfWeek.entries.toSet()).copy(screenLight = ScreenLight(enabled = true, leadMinutes = 20)))
        controller.update(id) { it.copy(skippedDate = java.time.LocalDate.of(2026, 6, 2)) }
        assertEquals(at(7).toInstant(), plannedWake(id))
        now = at(6, 50)
        controller.onRunDismissed(id, at(7).toInstant())
        assertEquals(at(7, day = 3).toInstant(), plannedWake(id))
        now = at(6, 55)

        controller.cancelSkip(id)

        assertEquals(at(7, day = 2).toInstant(), plannedWake(id))
    }

    @Test
    fun `a stored run from before a change of the time zone is not trusted`() = runTest {
        // Planned for 07:00 in Berlin, then the phone moved to Tokyo without replanning: 05:00 there is 20:00 UTC.
        val tokyo = ZoneId.of("Asia/Tokyo")
        now = ZonedDateTime.of(2026, 5, 31, 21, 0, 0, 0, berlin)
        val id = controller.create(alarm(repeatDays = DayOfWeek.entries.toSet()).copy(screenLight = ScreenLight(enabled = true, leadMinutes = 20)))
        assertEquals(at(7).toInstant(), plannedWake(id))
        now = ZonedDateTime.of(2026, 6, 1, 5, 0, 0, 0, tokyo)

        controller.update(id) { it.copy(name = "Renamed") }

        assertEquals(ZonedDateTime.of(2026, 6, 1, 7, 0, 0, 0, tokyo).toInstant(), plannedWake(id))
    }

    @Test
    fun `renaming a snoozed alarm still plans from now`() = runTest {
        val id = controller.create(alarm(repeatDays = DayOfWeek.entries.toSet()))
        now = at(7, 1)
        controller.onRunSnoozed(id)

        controller.update(id) { it.copy(name = "Renamed") }

        assertNull(repository.get(id)?.snoozedUntil)
        assertEquals(at(7, day = 2).toInstant(), plannedWake(id))
    }

    @Test
    fun `a change of the clock plans from now again`() = runTest {
        val id = repository.add(alarm(repeatDays = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY)))
        controller.setEnabled(id, true)
        now = at(6, 50)
        controller.onRunDismissed(id, at(7).toInstant())
        now = at(6, 56)

        controller.rescheduleAll(keepPlannedRuns = false)

        assertEquals(at(7).toInstant(), scheduler.planned[id]?.wake?.wakeAt)
    }

    @Test
    fun `snoozing plans the full snooze time and dismissing clears it`() = runTest {
        val id = repository.add(alarm(repeatDays = setOf(DayOfWeek.MONDAY)))
        controller.setEnabled(id, true)
        now = at(7)

        controller.onRunSnoozed(id)

        val snoozeEnd = at(7, 10).toInstant()
        assertEquals(snoozeEnd, repository.get(id)!!.snoozedUntil)
        assertEquals(snoozeEnd, scheduler.planned[id]?.wake?.wakeAt)

        now = at(7, 10)
        controller.onRunDismissed(id, snoozeEnd)

        assertNull(repository.get(id)!!.snoozedUntil)
        assertEquals(at(7, day = 8).toInstant(), scheduler.planned[id]?.wake?.wakeAt)
    }

    @Test
    fun `snoozing is ignored when the alarm does not allow it`() = runTest {
        val id = repository.add(alarm().copy(snoozeMinutes = 0))
        controller.setEnabled(id, true)

        controller.onRunSnoozed(id)

        assertNull(repository.get(id)!!.snoozedUntil)
    }

    private fun ringing(repeats: Int) = RingBehavior(ringMinutes = 10, repeatCount = repeats, pauseMinutes = 5)

    @Test
    fun `unanswered run rings again after the pause and counts the repeat`() = runTest {
        val id = repository.add(alarm().copy(ringing = ringing(repeats = 2)))
        controller.setEnabled(id, true)
        now = at(7, 10)

        assertTrue(controller.onRunUnanswered(id, at(7).toInstant()))

        assertEquals(at(7, 15).toInstant(), scheduler.planned[id]?.wake?.wakeAt)
        assertEquals(1, repository.get(id)!!.unansweredRuns)
        assertTrue(repository.get(id)!!.enabled)
    }

    @Test
    fun `last repeat of a one-shot alarm ends it as missed`() = runTest {
        val id = repository.add(alarm().copy(ringing = ringing(repeats = 1)))
        controller.setEnabled(id, true)
        now = at(7, 10)
        assertTrue(controller.onRunUnanswered(id, at(7).toInstant()))
        now = at(7, 25)

        assertFalse(controller.onRunUnanswered(id, at(7, 15).toInstant()))

        val alarm = repository.get(id)!!
        assertFalse(alarm.enabled)
        assertEquals(0, alarm.unansweredRuns)
        assertNull(alarm.snoozedUntil)
        assertNull(scheduler.planned[id])
    }

    @Test
    fun `alarm without repeats is missed after its first run`() = runTest {
        val id = repository.add(alarm().copy(ringing = ringing(repeats = 0)))
        controller.setEnabled(id, true)
        now = at(7, 10)

        assertFalse(controller.onRunUnanswered(id, at(7).toInstant()))
    }

    @Test
    fun `missed repeating alarm returns to its next day`() = runTest {
        val id = repository.add(
            alarm(repeatDays = setOf(DayOfWeek.MONDAY)).copy(ringing = ringing(repeats = 0)),
        )
        controller.setEnabled(id, true)
        now = at(7, 10)

        assertFalse(controller.onRunUnanswered(id, at(7).toInstant()))

        assertTrue(repository.get(id)!!.enabled)
        assertEquals(at(7, day = 8).toInstant(), scheduler.planned[id]?.wake?.wakeAt)
    }

    @Test
    fun `alarm repeating until stopped never runs out of repeats`() = runTest {
        val id = repository.add(alarm().copy(ringing = ringing(repeats = RingBehavior.UNTIL_STOPPED)))
        controller.setEnabled(id, true)

        repeat(50) { assertTrue(controller.onRunUnanswered(id, at(7).toInstant())) }
    }

    @Test
    fun `stopping and snoozing give back all repeats`() = runTest {
        val id = repository.add(
            alarm(repeatDays = setOf(DayOfWeek.MONDAY)).copy(ringing = ringing(repeats = 2)),
        )
        controller.setEnabled(id, true)
        now = at(7, 10)
        controller.onRunUnanswered(id, at(7).toInstant())
        assertEquals(1, repository.get(id)!!.unansweredRuns)

        controller.onRunSnoozed(id)
        assertEquals(0, repository.get(id)!!.unansweredRuns)

        controller.onRunUnanswered(id, at(7).toInstant())
        controller.onRunDismissed(id, at(7).toInstant())
        assertEquals(0, repository.get(id)!!.unansweredRuns)
    }

    @Test
    fun `repeat count survives a restart during the pause`() = runTest {
        val id = repository.add(alarm().copy(ringing = ringing(repeats = 2)))
        controller.setEnabled(id, true)
        now = at(7, 10)
        controller.onRunUnanswered(id, at(7).toInstant())

        controller.rescheduleAll()

        assertEquals(at(7, 15).toInstant(), scheduler.planned[id]?.wake?.wakeAt)
        assertEquals(1, repository.get(id)!!.unansweredRuns)
    }

    @Test
    fun `a locked alarm stays, even when it is set to delete itself or asked to go`() = runTest {
        val id = repository.add(alarm().copy(deleteAfterRinging = true, lock = AlarmLock.DELETE))
        controller.setEnabled(id, true)
        now = at(7, 1)

        controller.onRunDismissed(id, at(7).toInstant())
        controller.delete(id)

        assertEquals(false, repository.get(id)?.enabled)
    }

    @Test
    fun `alarm set to delete itself goes away after stopping`() = runTest {
        val id = repository.add(alarm().copy(deleteAfterRinging = true))
        controller.setEnabled(id, true)
        now = at(7, 1)

        controller.onRunDismissed(id, at(7).toInstant())

        assertNull(repository.get(id))
        assertNull(scheduler.planned[id])
    }

    @Test
    fun `repeating alarm stays after stopping even if set to delete itself`() = runTest {
        val id = repository.add(
            alarm(repeatDays = setOf(DayOfWeek.MONDAY)).copy(deleteAfterRinging = true),
        )
        controller.setEnabled(id, true)
        now = at(7, 1)

        controller.onRunDismissed(id, at(7).toInstant())

        assertEquals(true, repository.get(id)?.enabled)
        assertNotNull(scheduler.planned[id])
    }

    @Test
    fun `alarm set to delete itself stays while snoozed and goes away after stopping then`() = runTest {
        val id = repository.add(alarm().copy(deleteAfterRinging = true))
        controller.setEnabled(id, true)
        now = at(7)

        controller.onRunSnoozed(id)
        assertTrue(repository.get(id)!!.enabled)
        assertEquals(at(7, 10).toInstant(), scheduler.planned[id]?.wake?.wakeAt)

        now = at(7, 10)
        controller.onRunDismissed(id, at(7, 10).toInstant())
        assertNull(repository.get(id))
    }

    @Test
    fun `alarm set to delete itself goes away only after its last unanswered run`() = runTest {
        val id = repository.add(
            alarm().copy(deleteAfterRinging = true, ringing = ringing(repeats = 1)),
        )
        controller.setEnabled(id, true)
        now = at(7, 10)

        assertTrue(controller.onRunUnanswered(id, at(7).toInstant()))
        assertTrue(repository.get(id)!!.enabled)

        now = at(7, 25)
        assertFalse(controller.onRunUnanswered(id, at(7, 15).toInstant()))
        assertNull(repository.get(id))
        assertNull(scheduler.planned[id])
    }

    @Test
    fun `rescheduling plans only enabled alarms`() = runTest {
        val enabled = repository.add(alarm())
        val disabled = repository.add(alarm(enabled = false))

        controller.rescheduleAll()

        assertEquals(at(7).toInstant(), scheduler.planned[enabled]?.wake?.wakeAt)
        assertNull(scheduler.planned[disabled])
    }

    @Test
    fun `rescheduling keeps a pending snooze`() = runTest {
        val id = repository.add(alarm())
        controller.setEnabled(id, true)
        controller.onRunSnoozed(id)

        controller.rescheduleAll()

        assertEquals(at(6, 10).toInstant(), scheduler.planned[id]?.wake?.wakeAt)
    }

    @Test
    fun `rescheduling keeps a planned run that is still ahead`() = runTest {
        val id = repository.add(alarm())
        controller.setEnabled(id, true)
        now = at(6, 30)

        controller.rescheduleAll()

        assertEquals(at(7).toInstant(), scheduler.planned[id]?.wake?.wakeAt)
    }

    @Test
    fun `regular run missed recently while the device was off rings right away`() = runTest {
        val id = repository.add(alarm(repeatDays = setOf(DayOfWeek.MONDAY)))
        controller.setEnabled(id, true)
        now = at(7, 10)

        controller.rescheduleAll()

        assertEquals(at(7, 10).toInstant().plusSeconds(5), scheduler.planned[id]?.wake?.wakeAt)
        assertEquals(at(7, 10).toInstant().plusSeconds(5), repository.get(id)!!.plannedWakeAt)
    }

    /** Whether the stored planning outdates [run] at [now], as the service checks a run delivered again. */
    private suspend fun isOutdated(id: Long, run: ScheduledRun): Boolean {
        val alarm = repository.get(id)!!
        return RunQueue.isOutdatedBySnooze(run, alarm.snoozedUntil, now.toInstant()) ||
            RunQueue.isOutdatedByPlanning(run, alarm.enabled, alarm.plannedWakeAt, now.toInstant())
    }

    @Test
    fun `a run delivered again after a stop of the repeating alarm is outdated`() = runTest {
        val id = controller.create(alarm(repeatDays = DayOfWeek.entries.toSet()))
        val run = scheduler.planned[id]!!
        now = at(7, 2)

        controller.onRunDismissed(id, run.wake.wakeAt)

        assertTrue(isOutdated(id, run))
    }

    @Test
    fun `a run delivered again during its light or ringing still counts after the app was opened`() = runTest {
        val id = controller.create(alarm(repeatDays = DayOfWeek.entries.toSet()))
        val run = scheduler.planned[id]!!

        // Opened during the light: the planned run stays.
        now = at(6, 50)
        controller.rescheduleAll()
        assertFalse(isOutdated(id, run))

        // Opened while it rings: planned again as a missed run a few seconds later, which is over by the kill.
        now = at(7, 2)
        controller.rescheduleAll()
        now = at(7, 5)
        assertFalse(isOutdated(id, run))

        // The same after a change of the clock, which plans from now.
        now = at(7, 6)
        controller.rescheduleAll(keepPlannedRuns = false)
        now = at(7, 8)
        assertFalse(isOutdated(id, run))
    }

    /**
     * A light start that a system alarm brings for an old planning, such as one left behind by two plannings at once
     * (smart-sunrise#103), takes the same check as a run delivered again, and must not start the light at the old time.
     */
    @Test
    fun `a light start left from before a change or a skip is outdated`() = runTest {
        val light = ScreenLight(enabled = true, leadMinutes = 20)
        val id = controller.create(alarm(repeatDays = DayOfWeek.entries.toSet()).copy(screenLight = light))
        val oldStart = scheduler.planned[id]!!
        assertEquals(at(6, 40).toInstant(), oldStart.wake.screenStartAt)

        // Moved to 07:30, a light start of 06:40 for 07:00 comes in.
        controller.update(id) { it.copy(time = LocalTime.of(7, 30)) }
        now = at(6, 40)
        assertTrue(isOutdated(id, oldStart))

        // Moved to an earlier time that has rung already, so the next run is the one of tomorrow.
        now = at(6, 0)
        controller.update(id) { it.copy(time = LocalTime.of(6, 30)) }
        now = at(6, 40)
        controller.onRunDismissed(id, at(6, 30).toInstant())
        assertTrue(isOutdated(id, oldStart))

        // Back to 07:00, but the run of the day skipped: the next run is the one of tomorrow.
        now = at(6, 0)
        controller.update(id) { it.copy(time = LocalTime.of(7, 0)) }
        controller.skipNextRun(id)
        now = at(6, 40)
        assertTrue(isOutdated(id, oldStart))

        // The light start of the run still planned counts.
        controller.cancelSkip(id)
        assertFalse(isOutdated(id, scheduler.planned[id]!!))
    }

    @Test
    fun `dismissing a recovered run returns to the regular schedule`() = runTest {
        val id = repository.add(alarm(repeatDays = setOf(DayOfWeek.MONDAY)))
        controller.setEnabled(id, true)
        now = at(7, 10)
        controller.rescheduleAll()
        val recoveredWake = scheduler.planned[id]!!.wake.wakeAt

        now = at(7, 11)
        controller.onRunDismissed(id, recoveredWake)

        assertNull(repository.get(id)!!.snoozedUntil)
        assertEquals(at(7, day = 8).toInstant(), scheduler.planned[id]?.wake?.wakeAt)
    }

    @Test
    fun `rescheduling twice does not delay a recovered run further than its own delay`() = runTest {
        val id = repository.add(alarm())
        controller.setEnabled(id, true)
        now = at(7, 10)
        controller.rescheduleAll()
        val recoveredWake = scheduler.planned[id]!!.wake.wakeAt

        controller.rescheduleAll()

        assertEquals(recoveredWake, scheduler.planned[id]?.wake?.wakeAt)
    }

    @Test
    fun `a run missed by exactly the grace period still rings, and a moment later no more`() = runTest {
        val id = controller.create(alarm(repeatDays = setOf(DayOfWeek.MONDAY)))
        now = at(7, 30)
        controller.rescheduleAll()
        assertEquals(at(7, 30).plusSeconds(5).toInstant(), plannedWake(id))

        val late = controller.create(alarm(repeatDays = setOf(DayOfWeek.MONDAY)).copy(time = LocalTime.of(8, 0)))
        now = at(8, 30).plusNanos(1_000_000)
        controller.rescheduleAll()
        assertEquals(at(8, day = 8).toInstant(), plannedWake(late))
    }

    @Test
    fun `skipping during a snooze ends the snooze`() = runTest {
        val id = controller.create(alarm(repeatDays = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY)))
        now = at(7)
        controller.onRunSnoozed(id)
        assertNotNull(repository.get(id)?.snoozedUntil)

        now = at(7, 1)
        controller.skipNextRun(id)

        assertNull(repository.get(id)?.snoozedUntil)
        assertEquals(at(7, day = 3).toInstant(), plannedWake(id))
    }

    @Test
    fun `repeating run missed long ago returns to the regular schedule`() = runTest {
        val id = repository.add(alarm(repeatDays = setOf(DayOfWeek.MONDAY)))
        controller.setEnabled(id, true)
        now = at(9)

        controller.rescheduleAll()

        assertTrue(repository.get(id)!!.enabled)
        assertEquals(at(7, day = 8).toInstant(), scheduler.planned[id]?.wake?.wakeAt)
    }

    @Test
    fun `one-shot run missed long ago turns off`() = runTest {
        val id = repository.add(alarm())
        controller.setEnabled(id, true)
        now = at(9)

        controller.rescheduleAll()

        assertFalse(repository.get(id)!!.enabled)
        assertNull(repository.get(id)!!.plannedWakeAt)
        assertNull(scheduler.planned[id])
    }

    @Test
    fun `snooze that expired recently while the device was off rings right away`() = runTest {
        val id = repository.add(alarm())
        controller.setEnabled(id, true)
        controller.onRunSnoozed(id)
        now = at(6, 30)

        controller.rescheduleAll()

        assertEquals(at(6, 30).toInstant().plusSeconds(5), scheduler.planned[id]?.wake?.wakeAt)
    }

    @Test
    fun `snooze that expired long ago returns to the regular schedule`() = runTest {
        val id = repository.add(alarm(repeatDays = setOf(DayOfWeek.MONDAY)))
        controller.setEnabled(id, true)
        now = at(7)
        controller.onRunSnoozed(id)
        now = at(9)

        controller.rescheduleAll()

        assertNull(repository.get(id)!!.snoozedUntil)
        assertEquals(at(7, day = 8).toInstant(), scheduler.planned[id]?.wake?.wakeAt)
    }

    @Test
    fun `skipping during the run stops it instead of skipping the next day`() = runTest {
        val id = controller.create(alarm(repeatDays = DayOfWeek.entries.toSet()))
        val planned = repository.get(id)?.plannedWakeAt
        runControl.running = id

        controller.skipNextRun(id)

        assertEquals(listOf(id), runControl.stopped)
        assertNull(repository.get(id)?.skippedDate)
        assertEquals(planned, repository.get(id)?.plannedWakeAt)
    }

    @Test
    fun `switching off a running alarm stops its run`() = runTest {
        val id = controller.create(alarm())
        runControl.running = id

        controller.setEnabled(id, false)

        assertEquals(listOf(id), runControl.stopped)
        assertEquals(false, repository.get(id)?.enabled)
    }

    @Test
    fun `deleting a running alarm stops its run`() = runTest {
        val id = controller.create(alarm())
        runControl.running = id

        controller.delete(id)

        assertEquals(listOf(id), runControl.stopped)
        assertNull(repository.get(id))
    }

    @Test
    fun `deleting a locked running alarm leaves the run alone`() = runTest {
        val id = repository.add(alarm().copy(lock = AlarmLock.DELETE))
        runControl.running = id

        controller.delete(id)

        assertTrue(runControl.stopped.isEmpty())
        assertNotNull(repository.get(id))
    }

    @Test
    fun `changing alarms that are not running stops nothing`() = runTest {
        val id = controller.create(alarm(repeatDays = DayOfWeek.entries.toSet()))
        runControl.running = id + 1

        controller.skipNextRun(id)
        controller.setEnabled(id, false)
        controller.delete(id)

        assertTrue(runControl.stopped.isEmpty())
    }

    /**
     * Holds the first planning of [gatedThread] until [release], so that a test can let another planning run in
     * between. Like the system, it keeps one planned run per alarm, which every planning replaces.
     */
    private class GatedScheduler : AlarmScheduler {
        val planned = ConcurrentHashMap<Long, ScheduledRun>()

        @Volatile
        var gatedThread: Thread? = null
        val reached = CountDownLatch(1)
        val release = CountDownLatch(1)

        override fun schedule(run: ScheduledRun) {
            if (Thread.currentThread() == gatedThread) {
                gatedThread = null
                reached.countDown()
                release.await(RACE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            }
            planned[run.alarmId] = run
        }

        override fun cancel(alarmId: Long) {
            planned.remove(alarmId)
        }
    }

    /**
     * Lets a replanning of all alarms work out its plan of [id] and stop right before it sets the system alarm, runs
     * [change] on another thread meanwhile and lets the replanning go on after it (smart-sunrise#108). Without one
     * planning at a time, the change finishes in between and the replanning then sets its old plan.
     *
     * @return The stored alarm and its planned run after both.
     */
    private fun raceReplanningWith(gated: GatedScheduler, change: suspend AlarmController.() -> Unit): Pair<Alarm, ScheduledRun> {
        val controller = AlarmController(repository, gated, runControl) { now }
        val replanning = Thread { runBlocking { controller.rescheduleAll() } }
        gated.gatedThread = replanning
        replanning.start()
        assertTrue("The replanning never planned", gated.reached.await(RACE_TIMEOUT_SECONDS, TimeUnit.SECONDS))

        val changing = Thread { runBlocking { controller.change() } }.apply { start() }
        // Done by now unless it waits for the replanning, which goes on only after this.
        changing.join(CHANGE_CHANCE_MILLIS)
        gated.release.countDown()
        replanning.join(RACE_TIMEOUT_SECONDS * 1000)
        changing.join(RACE_TIMEOUT_SECONDS * 1000)
        assertFalse("The replanning hangs", replanning.isAlive)
        assertFalse("The change hangs", changing.isAlive)

        val id = gated.planned.keys.single()
        return runBlocking { repository.get(id)!! } to gated.planned.getValue(id)
    }

    @Test
    fun `a replanning that overlaps a new time cannot plan the old time over it`() {
        val id = runBlocking { repository.add(alarm(repeatDays = DayOfWeek.entries.toSet())) }
        val gated = GatedScheduler()

        val (stored, planned) = raceReplanningWith(gated) {
            update(id) { it.copy(time = LocalTime.of(8, 0)) }
        }

        assertEquals(at(8).toInstant(), stored.plannedWakeAt)
        assertEquals(stored.plannedWakeAt, planned.wake.wakeAt)
        // A system alarm with the old plan would be dropped as outdated at 07:00, and none would be left for 08:00.
        assertFalse(RunQueue.isOutdatedByPlanning(planned, stored.enabled, stored.plannedWakeAt, now.toInstant()))
    }

    @Test
    fun `a replanning that overlaps a new light lead cannot plan the old lead over it`() {
        val light = ScreenLight(enabled = true, leadMinutes = 30)
        val id = runBlocking { repository.add(alarm(repeatDays = DayOfWeek.entries.toSet()).copy(screenLight = light)) }
        val gated = GatedScheduler()

        val (stored, planned) = raceReplanningWith(gated) {
            update(id) { it.copy(screenLight = light.copy(leadMinutes = 45)) }
        }

        // The same wake-up time, so the check for outdated runs could not catch a light at the old lead.
        assertEquals(at(7).toInstant(), stored.plannedWakeAt)
        assertEquals(at(6, 15).toInstant(), planned.wake.screenStartAt)
    }

    private companion object {
        /** How long the race tests wait for a thread at most, far beyond what each step takes. */
        const val RACE_TIMEOUT_SECONDS = 10L

        /** How long the change gets to finish while the replanning waits, plenty for a few database writes. */
        const val CHANGE_CHANCE_MILLIS = 1000L
    }
}
