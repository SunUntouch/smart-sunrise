package de.sununtouch.smartsunrise.alarm

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.data.AlarmDao
import de.sununtouch.smartsunrise.data.AlarmDatabase
import de.sununtouch.smartsunrise.data.AlarmEntity
import de.sununtouch.smartsunrise.data.AlarmRepository
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.ScheduledRun
import de.sununtouch.smartsunrise.domain.ScreenLight
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** A caller that is cancelled while its change of an alarm is being written (smart-sunrise#142). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class AlarmCancellationTest {

    private class FakeScheduler : AlarmScheduler {
        val planned = mutableMapOf<Long, ScheduledRun>()

        override fun schedule(run: ScheduledRun) {
            planned[run.alarmId] = run
        }

        override fun cancel(alarmId: Long) {
            planned.remove(alarmId)
        }
    }

    private class FakeRunControl : RunControl {
        val abandoned = mutableListOf<Long>()

        override fun isRunning(alarmId: Long) = false

        override fun stop(alarmId: Long) = Unit

        override fun abandonSnooze(alarmId: Long) {
            abandoned += alarmId
        }
    }

    private enum class Moment { BEFORE_WRITE, AFTER_WRITE }

    /**
     * Cancels [caller] right before or after its next write. The write runs in a [withContext] on another dispatcher, as
     * in Room: with a cancelled caller, that throws instead of starting, or instead of returning after the write.
     */
    private class CancellingDao(private val real: AlarmDao) : AlarmDao by real {
        var caller: Job? = null
        var moment = Moment.AFTER_WRITE

        /** Runs within the next write, to hold a change in the middle of it. */
        var duringWrite: (suspend () -> Unit)? = null

        private suspend fun <T> write(block: suspend () -> T): T {
            val cancelled = caller
            caller = null
            val during = duringWrite
            duringWrite = null
            if (moment == Moment.BEFORE_WRITE) cancelled?.cancel()
            return withContext(Dispatchers.IO) {
                during?.invoke()
                block().also { if (moment == Moment.AFTER_WRITE) cancelled?.cancel() }
            }
        }

        override suspend fun insert(alarm: AlarmEntity): Long = write { real.insert(alarm) }

        override suspend fun update(alarm: AlarmEntity) = write { real.update(alarm) }

        override suspend fun deleteById(id: Long) = write { real.deleteById(id) }
    }

    /** A Monday. */
    private val now = ZonedDateTime.of(2026, 6, 1, 6, 0, 0, 0, ZoneId.of("Europe/Berlin"))
    private val scheduler = FakeScheduler()
    private val runControl = FakeRunControl()
    private lateinit var database: AlarmDatabase
    private lateinit var dao: CancellingDao
    private lateinit var repository: AlarmRepository
    private lateinit var controller: AlarmController

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Application>(),
            AlarmDatabase::class.java,
        ).build()
        dao = CancellingDao(database.alarmDao())
        repository = AlarmRepository(dao)
        controller = AlarmController(repository, scheduler, runControl) { now }
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun alarm(enabled: Boolean = true) = Alarm(
        time = LocalTime.of(7, 0),
        repeatDays = DayOfWeek.entries.toSet(),
        enabled = enabled,
        screenLight = ScreenLight(enabled = false),
    )

    private fun create(alarm: Alarm = alarm()) = runBlocking { controller.create(alarm) }

    private fun stored(id: Long) = runBlocking { repository.get(id) }

    /** Runs [change] in a coroutine that is cancelled at [moment], and checks the alarms after it. */
    private fun cancelled(moment: Moment = Moment.AFTER_WRITE, change: suspend AlarmController.() -> Unit) {
        var wentOn = false
        runBlocking {
            val caller = launch(Dispatchers.Default, CoroutineStart.LAZY) {
                controller.change()
                wentOn = true
            }
            dao.moment = moment
            dao.caller = caller
            withTimeout(TIMEOUT_MILLIS) { caller.join() }
            assertTrue("The caller was never cancelled", caller.isCancelled)
        }
        assertAlarmsMatch()
        assertFalse("The caller went on although it was cancelled", wentOn)
    }

    /** Every alarm that is on has a system alarm at its stored time, and nothing else has one. */
    private fun assertAlarmsMatch() {
        val stored = runBlocking { repository.alarms.first() }.filter { it.enabled }.associate { it.id to it.plannedWakeAt }
        assertEquals("Stored alarms and system alarms", stored, scheduler.planned.mapValues { it.value.wake.wakeAt })
    }

    @Test
    fun `a new alarm gets its system alarm`() {
        cancelled { create(alarm()) }

        assertEquals(1, scheduler.planned.size)
    }

    @Test
    fun `a changed alarm moves its system alarm`() {
        val id = create()

        cancelled { update(id) { it.copy(time = LocalTime.of(9, 0)) } }

        assertEquals(now.withHour(9).toInstant(), scheduler.planned.getValue(id).wake.wakeAt)
    }

    @Test
    fun `an alarm switched on gets its system alarm`() {
        val id = create(alarm(enabled = false))

        cancelled { setEnabled(id, true) }

        assertEquals(setOf(id), scheduler.planned.keys)
    }

    @Test
    fun `an alarm switched off loses its system alarm`() {
        val id = create()

        cancelled { setEnabled(id, false) }

        assertEquals(false, stored(id)?.enabled)
    }

    @Test
    fun `a skipped run moves the system alarm on`() {
        val id = create()

        cancelled { skipNextRun(id) }

        assertEquals(now.withHour(7).plusDays(1).toInstant(), scheduler.planned.getValue(id).wake.wakeAt)
    }

    @Test
    fun `a skipped run taken back moves the system alarm back`() {
        val id = create()
        runBlocking { controller.skipNextRun(id) }

        cancelled { cancelSkip(id) }

        assertEquals(now.withHour(7).toInstant(), scheduler.planned.getValue(id).wake.wakeAt)
    }

    /** Deleting takes the system alarm back first, so here the gap lies before the write. */
    @Test
    fun `an alarm is deleted together with its system alarm`() {
        val id = create()

        cancelled(Moment.BEFORE_WRITE) { delete(id) }

        assertNull(stored(id))
    }

    @Test
    fun `a deleted alarm also drops its waiting snooze`() {
        val id = create()

        cancelled { delete(id) }

        assertNull(stored(id))
        assertEquals(listOf(id), runControl.abandoned)
    }

    @Test
    fun `a deleted alarm that is restored gets its system alarm`() {
        val id = create()
        val before = stored(id)!!
        runBlocking { controller.delete(id) }

        cancelled { restore(before) }

        assertEquals(before, stored(id))
    }

    @Test
    fun `a changed alarm that is restored gets its old system alarm`() {
        val id = create()
        val before = stored(id)!!
        runBlocking { controller.update(id) { it.copy(time = LocalTime.of(9, 0)) } }

        cancelled { restore(before) }

        // The old time counts as set by this.
        assertEquals(before.copy(wakeAtAfterRun = before.plannedWakeAt), stored(id))
    }

    @Test
    fun `a change within another one is finished as well`() {
        val id = create()

        cancelled { dropNextRun(id) }

        assertEquals(now.withHour(7).plusDays(1).toInstant(), scheduler.planned.getValue(id).wake.wakeAt)
        assertEquals(listOf(id), runControl.abandoned)
    }

    @Test
    fun `a change that still waits for another one can be cancelled`() {
        val id = create()
        runBlocking {
            val isWriting = CompletableDeferred<Unit>()
            val goOn = CompletableDeferred<Unit>()
            dao.duringWrite = {
                isWriting.complete(Unit)
                goOn.await()
            }
            val first = launch(Dispatchers.Default) { controller.update(id) { it.copy(time = LocalTime.of(9, 0)) } }
            withTimeout(TIMEOUT_MILLIS) { isWriting.await() }

            // Undispatched, so that it already waits for the lock when launch returns.
            val waiting = launch(start = CoroutineStart.UNDISPATCHED) { controller.setEnabled(id, false) }
            assertFalse("The change did not wait", waiting.isCompleted)
            try {
                withTimeout(TIMEOUT_MILLIS) { waiting.cancelAndJoin() }
            } finally {
                goOn.complete(Unit)
            }
            first.join()
        }

        assertEquals(true, stored(id)?.enabled)
        assertEquals(now.withHour(9).toInstant(), scheduler.planned.getValue(id).wake.wakeAt)
        assertAlarmsMatch()
    }

    private companion object {
        const val TIMEOUT_MILLIS = 10_000L
    }
}
