package de.sununtouch.smartsunrise.alarm

import android.app.Application
import android.database.sqlite.SQLiteDiskIOException
import android.database.sqlite.SQLiteFullException
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.data.AlarmDao
import de.sununtouch.smartsunrise.data.AlarmDatabase
import de.sununtouch.smartsunrise.data.AlarmEntity
import de.sununtouch.smartsunrise.data.AlarmRepository
import de.sununtouch.smartsunrise.data.TemplateRepository
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.RingBehavior
import de.sununtouch.smartsunrise.domain.ScheduledRun
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.ui.editor.AlarmEditorViewModel
import de.sununtouch.smartsunrise.ui.list.AlarmListViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** A full storage while alarms are written (smart-sunrise#81), and one that cannot be read at the end of a run (smart-sunrise#147). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class AlarmSaveErrorTest {

    private class FakeScheduler : AlarmScheduler {
        val planned = mutableMapOf<Long, ScheduledRun>()

        override fun schedule(run: ScheduledRun) {
            planned[run.alarmId] = run
        }

        override fun cancel(alarmId: Long) {
            planned.remove(alarmId)
        }
    }

    /** Reads as usual and, once [isFull], fails every write like a full storage does. */
    private class FullDao(private val real: AlarmDao) : AlarmDao by real {
        var isFull = false
        var isUnreadable = false

        override suspend fun findById(id: Long): AlarmEntity? {
            if (isUnreadable) throw SQLiteDiskIOException("disk I/O error")
            return real.findById(id)
        }

        private fun check() {
            if (isFull) throw SQLiteFullException("database or disk is full")
        }

        override suspend fun insert(alarm: AlarmEntity): Long {
            check()
            return real.insert(alarm)
        }

        override suspend fun update(alarm: AlarmEntity) {
            check()
            real.update(alarm)
        }

        override suspend fun deleteById(id: Long) {
            check()
            real.deleteById(id)
        }
    }

    private var now = ZonedDateTime.of(2026, 6, 1, 6, 0, 0, 0, ZoneId.of("Europe/Berlin"))
    private val scheduler = FakeScheduler()
    private lateinit var database: AlarmDatabase
    private lateinit var dao: FullDao
    private lateinit var repository: AlarmRepository
    private lateinit var controller: AlarmController

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Application>(),
            AlarmDatabase::class.java,
        ).build()
        dao = FullDao(database.alarmDao())
        repository = AlarmRepository(dao)
        controller = AlarmController(repository, scheduler) { now }
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun alarm(repeatDays: Set<DayOfWeek> = DayOfWeek.entries.toSet()) = Alarm(
        time = LocalTime.of(7, 0),
        repeatDays = repeatDays,
        enabled = true,
        screenLight = ScreenLight(enabled = false),
    )

    /** Runs [block] while the main looper keeps working, as view model coroutines need it. */
    private fun <T> onMain(block: suspend () -> T): T {
        val result = CoroutineScope(Dispatchers.Default).async { block() }
        while (!result.isCompleted) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(5)
        }
        return runBlocking { result.await() }
    }

    private fun create(alarm: Alarm = alarm()) = onMain { controller.create(alarm) }

    private fun stored(id: Long) = onMain { repository.get(id) }!!

    private fun assertFails(change: suspend () -> Unit) {
        assertThrows(SQLiteFullException::class.java) { onMain(change) }
    }

    @Test
    fun `a failed change by hand leaves the alarm and its system alarm as they were`() {
        val id = create()
        val before = stored(id)
        val run = scheduler.planned[id]
        dao.isFull = true

        assertFails { controller.create(alarm()) }
        assertFails { controller.update(id) { it.copy(time = LocalTime.of(9, 0)) } }
        assertFails { controller.setEnabled(id, false) }
        assertFails { controller.skipNextRun(id) }
        assertFails { controller.delete(id) }

        assertEquals(before, stored(id))
        assertEquals(mapOf(id to run), scheduler.planned)
    }

    @Test
    fun `a stopped run is planned again even if that cannot be stored`() {
        val id = create()
        val wakeAt = scheduler.planned.getValue(id).wake.wakeAt
        now = now.withHour(7)
        scheduler.planned.clear()
        dao.isFull = true

        onMain { controller.onRunDismissed(id, wakeAt) }

        assertEquals(now.plusDays(1).toInstant(), scheduler.planned.getValue(id).wake.wakeAt)
    }

    @Test
    fun `a snooze that cannot be stored is planned and told to the caller`() {
        val id = create()
        now = now.withHour(7)
        dao.isFull = true

        val until = onMain { controller.onRunSnoozed(id) }

        assertNotNull(until)
        assertEquals(until, scheduler.planned.getValue(id).wake.wakeAt)
    }

    @Test
    fun `a stored snooze is read from the alarm`() {
        val id = create()
        now = now.withHour(7)

        assertNull(onMain { controller.onRunSnoozed(id) })
        assertNotNull(stored(id).snoozedUntil)
    }

    @Test
    fun `an unanswered run rings again even if that cannot be stored`() {
        val id = create(alarm().copy(ringing = RingBehavior(repeatCount = 2)))
        val wakeAt = scheduler.planned.getValue(id).wake.wakeAt
        now = now.withHour(7)
        scheduler.planned.clear()
        dao.isFull = true

        assertTrue(onMain { controller.onRunUnanswered(id, wakeAt) })
        assertNotNull(scheduler.planned[id])
    }

    @Test
    fun `an alarm that cannot delete itself after ringing does not end the app`() {
        val id = create(alarm(repeatDays = emptySet()).copy(deleteAfterRinging = true))
        val wakeAt = scheduler.planned.getValue(id).wake.wakeAt
        now = now.withHour(7)
        dao.isFull = true

        onMain { controller.onRunDismissed(id, wakeAt) }

        assertNotNull(onMain { repository.get(id) })
    }

    @Test
    fun `replanning sets every system alarm although nothing can be stored`() {
        val ids = setOf(create(), create())
        scheduler.planned.clear()
        dao.isFull = true

        onMain { controller.rescheduleAll() }

        assertEquals(ids, scheduler.planned.keys)
    }

    @Test
    fun `the end of a run that cannot be read plans the next day and stores nothing`() {
        val weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY)
        val id = create(alarm(repeatDays = weekdays))
        val before = stored(id)
        val wakeAt = before.plannedWakeAt!!
        now = now.withHour(7)
        dao.isUnreadable = true

        onMain { controller.onRunDismissed(id, wakeAt, before) }
        assertEquals("by the days known", now.plusDays(3).toInstant(), scheduler.planned.getValue(id).wake.wakeAt)
        onMain { controller.onRunDismissed(id, wakeAt) }
        assertEquals("the next day at the latest", now.plusDays(1).toInstant(), scheduler.planned.getValue(id).wake.wakeAt)

        dao.isUnreadable = false
        assertEquals(before, stored(id))
    }

    @Test
    fun `a run stopped in its light does not come back the same day when it cannot be read`() {
        val id = create()
        val wakeAt = stored(id).plannedWakeAt!!
        now = now.withHour(6).withMinute(50)
        dao.isUnreadable = true

        onMain { controller.onRunDismissed(id, wakeAt) }

        assertEquals(wakeAt.atZone(now.zone).plusDays(1).toInstant(), scheduler.planned.getValue(id).wake.wakeAt)
    }

    @Test
    fun `a stopped one-time alarm that cannot be read is done`() {
        val id = create(alarm(repeatDays = emptySet()))
        val before = stored(id)
        dao.isUnreadable = true

        onMain { controller.onRunDismissed(id, before.plannedWakeAt!!, before) }

        assertNull(scheduler.planned[id])
    }

    @Test
    fun `a new time set during a run that cannot be read at its end still rings`() {
        for (isRestarted in listOf(false, true)) {
            now = now.withHour(6)
            val id = create(alarm(repeatDays = emptySet()).copy(snoozeMinutes = 10))
            val before = stored(id)
            now = now.withHour(7)
            onMain { controller.update(id) { it.copy(time = LocalTime.of(9, 0)) } }
            if (isRestarted) onMain { controller.onRunSnoozed(id, before) }
            val startedAs = if (isRestarted) stored(id) else before
            dao.isUnreadable = true

            onMain { controller.onRunDismissed(id, startedAs.plannedWakeAt!!, startedAs) }

            assertEquals("restarted: $isRestarted", now.withHour(9).toInstant(), scheduler.planned[id]?.wake?.wakeAt)
            dao.isUnreadable = false
        }
    }

    @Test
    fun `a snooze and a pause that cannot be read ring again`() {
        val id = create(alarm().copy(snoozeMinutes = 7, ringing = RingBehavior(repeatCount = 1, pauseMinutes = 4)))
        val before = stored(id)
        now = now.withHour(7)
        dao.isUnreadable = true

        val until = onMain { controller.onRunSnoozed(id, before) }
        assertEquals(now.plusMinutes(7).toInstant(), until)
        assertEquals(until, scheduler.planned.getValue(id).wake.wakeAt)
        assertNotNull("also without knowing the alarm", onMain { controller.onRunSnoozed(id) })

        assertTrue(onMain { controller.onRunUnanswered(id, before.plannedWakeAt!!, before) })
        assertEquals(now.plusMinutes(4).toInstant(), scheduler.planned.getValue(id).wake.wakeAt)
        assertTrue(onMain { controller.onRunUnanswered(id, before.plannedWakeAt!!) })
    }

    @Test
    fun `the editor stays open and reports a failed save`() {
        val id = create()
        val viewModel = AlarmEditorViewModel(id, repository, controller)
        onMain { viewModel.draft.filterNotNull().first() }
        dao.isFull = true
        var isDone = false

        viewModel.save(enabled = true) { isDone = true }
        onMain { viewModel.hasSaveFailed.first { it } }
        viewModel.saveFailureShown()
        viewModel.delete { isDone = true }
        onMain { viewModel.hasSaveFailed.first { it } }

        assertFalse(isDone)
        onMain { viewModel.viewModelScope.coroutineContext.job.cancelAndJoin() }
    }

    @Test
    fun `the list reports a failed change and offers no undo for it`() {
        val id = create()
        val templates = TemplateRepository(dao)
        val viewModel = AlarmListViewModel(repository, controller, templates, AlarmRunStore())
        dao.isFull = true
        var isDone = false

        viewModel.delete(id) { isDone = true }
        onMain { viewModel.hasSaveFailed.first { it } }
        viewModel.saveFailureShown()
        viewModel.saveTemplate(alarm()) { isDone = true }
        onMain { viewModel.hasSaveFailed.first { it } }

        assertFalse(isDone)
        onMain { viewModel.viewModelScope.coroutineContext.job.cancelAndJoin() }
    }
}
