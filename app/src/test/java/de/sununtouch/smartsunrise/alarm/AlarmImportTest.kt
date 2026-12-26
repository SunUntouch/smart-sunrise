package de.sununtouch.smartsunrise.alarm

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.data.AlarmDatabase
import de.sununtouch.smartsunrise.data.AlarmRepository
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.ScheduledRun
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** Exchanging all alarms for those of a backup, step by step (smart-sunrise#173, smart-sunrise#174). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class AlarmImportTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val now = ZonedDateTime.of(2026, 6, 1, 6, 0, 0, 0, ZoneId.of("Europe/Berlin"))
    private val everyDay = DayOfWeek.entries.toSet()
    private lateinit var database: AlarmDatabase
    private lateinit var committed: SQLiteDatabase
    private lateinit var repository: AlarmRepository
    private lateinit var controller: AlarmController
    private val scheduler = WatchedScheduler()

    /** Keeps the system alarms like the system does, and looks at everything before and after each change of them. */
    private class WatchedScheduler : AlarmScheduler {
        val planned = mutableMapOf<Long, ScheduledRun>()
        var onChange: () -> Unit = {}
        val changes = mutableListOf<String>()

        override fun schedule(run: ScheduledRun) = change("schedule") { planned[run.alarmId] = run }

        override fun cancel(alarmId: Long) = change("cancel") { planned.remove(alarmId) }

        private fun change(what: String, block: () -> Unit) {
            onChange()
            block()
            changes += what
            onChange()
        }
    }

    @Before
    fun setUp() {
        val file = File(folder.root, "alarms.db")
        database = Room.databaseBuilder(ApplicationProvider.getApplicationContext<Application>(), AlarmDatabase::class.java, file.path)
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .build()
        repository = AlarmRepository(database.alarmDao())
        controller = AlarmController(repository, scheduler) { now }
        runBlocking { controller.create(alarm("Old", LocalTime.of(7, 0))) }
        runBlocking { controller.create(alarm("Old at eight", LocalTime.of(8, 0))) }
        // A connection of its own, which sees what is stored if the process died right now.
        committed = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING)
    }

    @After
    fun tearDown() {
        committed.close()
        database.close()
    }

    private fun alarm(name: String, time: LocalTime) = Alarm(name = name, time = time, repeatDays = everyDay, enabled = true)

    /** The alarms that are on and when they are to ring, as the next process would find them. */
    private fun committedPlans(): Map<Long, Instant> =
        committed.rawQuery("SELECT id, plannedWakeAtEpochMillis FROM alarms WHERE enabled = 1", null).use { rows ->
            generateSequence { if (rows.moveToNext()) rows.getLong(0) to Instant.ofEpochMilli(rows.getLong(1)) else null }.toMap()
        }

    private suspend fun names() = repository.alarms.first().map { it.name }

    @Test
    fun `at any moment, every stored alarm has its system alarm`() = runBlocking {
        val before = committedPlans()
        val seen = mutableSetOf<Set<Long>>()
        scheduler.changes.clear()
        scheduler.onChange = {
            val plans = committedPlans()
            seen += plans.keys
            plans.forEach { (id, wakeAt) ->
                val delay = scheduler.planned[id]?.let { Duration.between(wakeAt, it.wake.wakeAt) }
                assertTrue("Alarm $id after ${scheduler.changes}: $delay", delay != null && delay in Duration.ZERO..Duration.ofMinutes(1))
            }
        }
        // One in the middle of its light and one that is due within seconds.
        val due = now.toLocalTime().plusSeconds(20)
        val new = listOf(alarm("New", LocalTime.of(6, 10)), alarm("Due", due), alarm("New at nine", LocalTime.of(9, 0)))

        assertTrue(controller.import(new, replaces = true) { false })

        assertEquals("both the old and the new alarms were stored at a change", 2, seen.size)
        assertTrue(before.keys in seen)
        assertEquals(listOf("Due", "New", "New at nine"), names())
        assertEquals(committedPlans(), scheduler.planned.mapValues { it.value.wake.wakeAt })
        val inLight = scheduler.planned.getValue(repository.alarms.first().single { it.name == "New" }.id)
        assertEquals("the light is planned in the end", now.toInstant(), inLight.wake.screenStartAt)
    }

    @Test
    fun `no system alarm goes off before its alarm is stored`() = runBlocking {
        val old = scheduler.planned.keys.toSet()
        var early = emptyList<ScheduledRun>()
        scheduler.onChange = {
            val stored = committedPlans().keys
            early = early + scheduler.planned.values.filter { it.alarmId !in stored && it.alarmId !in old && it.wake.triggerAt < now.toInstant().plusSeconds(60) }
        }

        controller.import(listOf(alarm("New", LocalTime.of(6, 10)), alarm("Due", now.toLocalTime().plusSeconds(1))), replaces = true) { false }

        assertEquals(emptyList<ScheduledRun>(), early)
    }

    @Test
    fun `an alarm whose run comes in right after it was replaced rings to its end and is gone`() = runBlocking {
        val old = repository.alarms.first().single { it.name == "Old" }
        controller.import(listOf(alarm("New", LocalTime.of(9, 0))), replaces = true) { false }
        val newPlans = scheduler.planned.toMap()

        val read = repository.readForRinging(old.id)
        assertEquals(old, read.alarm)
        assertTrue(read.isReplaced)

        val wakeAt = old.plannedWakeAt!!
        controller.onRunStarted(old.id, wakeAt)
        controller.onRunSnoozed(old.id, old)
        val snoozed = repository.readForRinging(old.id).alarm!!
        assertEquals(snoozed.snoozedUntil, scheduler.planned.getValue(old.id).wake.wakeAt)
        assertEquals("never comes back into the list", listOf("New"), names())

        controller.onRunDismissed(old.id, wakeAt, old)

        assertEquals(newPlans, scheduler.planned)
        assertNull(repository.readForRinging(old.id).alarm)
    }

    @Test
    fun `an alarm that is replaced and nobody reacts to repeats as often as it is set to`() = runBlocking {
        val old = repository.alarms.first().single { it.name == "Old" }
        controller.import(emptyList(), replaces = true) { false }

        val ringsAgain = (0..old.ringing.repeatCount).map { controller.onRunUnanswered(old.id, old.plannedWakeAt!!, old) }

        assertEquals(List(old.ringing.repeatCount) { true } + false, ringsAgain)
        assertEquals(emptyMap<Long, ScheduledRun>(), scheduler.planned)
    }

    @Test
    fun `an alarm of an import taken back does not count as replaced`() = runBlocking {
        val old = repository.alarms.first().first()
        var looks = 0

        assertFalse(controller.import(listOf(alarm("New", LocalTime.of(9, 0))), replaces = true) { looks++ > 0 })

        assertEquals(2, looks)
        assertFalse(repository.readForRinging(old.id).isReplaced)
        repository.delete(old.id)
        assertNull(repository.readForRinging(old.id).alarm)
    }

    @Test
    fun `adding deletes nothing`() = runBlocking {
        val before = scheduler.planned.toMap()

        assertTrue(controller.import(listOf(alarm("New", LocalTime.of(9, 0)).copy(enabled = false)), replaces = false) { false })

        assertEquals(listOf("Old", "Old at eight", "New"), names())
        assertEquals(before, scheduler.planned)
    }
}
