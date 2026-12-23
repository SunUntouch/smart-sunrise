package de.sununtouch.smartsunrise.ui.editor

import android.app.Application
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.alarm.AlarmController
import de.sununtouch.smartsunrise.alarm.AlarmScheduler
import de.sununtouch.smartsunrise.data.AlarmDatabase
import de.sununtouch.smartsunrise.data.AlarmRepository
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.ScheduledRun
import de.sununtouch.smartsunrise.domain.SunriseEffect
import kotlinx.coroutines.CompletableDeferred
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class AlarmEditorViewModelTest {

    private class FakeScheduler : AlarmScheduler {
        val planned = mutableMapOf<Long, ScheduledRun>()

        override fun schedule(run: ScheduledRun) {
            planned[run.alarmId] = run
        }

        override fun cancel(alarmId: Long) {
            planned.remove(alarmId)
        }
    }

    private val now = ZonedDateTime.of(2026, 6, 1, 6, 0, 0, 0, ZoneId.of("Europe/Berlin"))
    private val scheduler = FakeScheduler()
    private lateinit var database: AlarmDatabase
    private lateinit var repository: AlarmRepository
    private lateinit var controller: AlarmController

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Application>(),
            AlarmDatabase::class.java,
        ).build()
        repository = AlarmRepository(database.alarmDao())
        controller = AlarmController(repository, scheduler) { now }
    }

    /** Every view model of a test, to end its coroutines in [tearDown]. */
    private val viewModels = mutableListOf<AlarmEditorViewModel>()

    /** A view model as the screen makes it, ended with the test. */
    private fun editor(
        alarmId: Long,
        repository: AlarmRepository,
        controller: AlarmController,
        isCopy: Boolean = false,
        copyName: (String) -> String = { it },
        request: Alarm? = null,
        hasRequestedTime: Boolean = false,
    ) = AlarmEditorViewModel(
        alarmId,
        repository,
        controller,
        isCopy = isCopy,
        copyName = copyName,
        request = request,
        hasRequestedTime = hasRequestedTime,
    ).also(viewModels::add)

    /**
     * Ends the coroutines of the view models and waits for them before the database closes. A view model whose loading
     * the test never waited for could otherwise still read the closed database, and the failure would be reported as an
     * uncaught exception in a later test (smart-sunrise#77).
     */
    @After
    fun tearDown() {
        viewModels.forEach { viewModel -> onMain { viewModel.viewModelScope.coroutineContext.job.cancelAndJoin() } }
        database.close()
    }

    /** Runs [block] while the main looper keeps working, as view model coroutines need it. */
    private fun <T> onMain(block: suspend () -> T): T {
        val result = CoroutineScope(Dispatchers.Default).async { block() }
        while (!result.isCompleted) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(5)
        }
        return runBlocking { result.await() }
    }

    private fun AlarmEditorViewModel.awaitDraft(): Alarm = onMain { draft.filterNotNull().first() }

    private fun AlarmEditorViewModel.saveAndWait(enabled: Boolean = true) {
        val done = CompletableDeferred<Unit>()
        save(enabled) { done.complete(Unit) }
        onMain { done.await() }
    }

    @Test
    fun `new alarm starts enabled and is stored and planned on save`() {
        val viewModel = editor(AlarmEditorViewModel.NEW_ALARM, repository, controller)
        assertTrue(viewModel.isNew)
        assertTrue(viewModel.awaitDraft().enabled)
        assertEquals(SunriseEffect.RISING_SUN_EXTENDED, viewModel.awaitDraft().screenLight.effect)

        viewModel.edit { it.copy(name = "Work", time = LocalTime.of(7, 30)) }
        viewModel.saveAndWait()

        val stored = onMain { repository.alarms.first() }.single()
        assertEquals("Work", stored.name)
        assertEquals(now.withHour(7).withMinute(30).toInstant(), scheduler.planned[stored.id]?.wake?.wakeAt)
    }

    @Test
    fun `a copy starts from the saved alarm and is stored as a new one, switched off`() {
        val originalId = onMain { controller.create(Alarm(name = "Work", time = LocalTime.of(7, 30), enabled = true)) }
        val viewModel = editor(originalId, repository, controller, isCopy = true, copyName = { "$it (copy)" })
        assertTrue(viewModel.isNew)
        assertEquals("Work (copy)", viewModel.awaitDraft().name)
        assertFalse(viewModel.hasUnsavedChanges)
        // A copy starts off, so saving it asks instead of keeping it off without a word.
        assertTrue(onMain { viewModel.asksOnOrOff(askOnSave = false) })

        // The user answers "off".
        viewModel.saveAndWait(enabled = false)

        val stored = onMain { repository.alarms.first() }
        assertEquals(2, stored.size)
        val copy = stored.single { it.id != originalId }
        assertEquals("Work (copy)", copy.name)
        assertFalse(copy.enabled)
        assertTrue(stored.single { it.id == originalId }.enabled)
        assertNull(scheduler.planned[copy.id])
    }

    @Test
    fun `nothing is stored before saving`() {
        val viewModel = editor(AlarmEditorViewModel.NEW_ALARM, repository, controller)
        viewModel.awaitDraft()

        viewModel.edit { it.copy(name = "Unsaved") }

        assertTrue(onMain { repository.alarms.first() }.isEmpty())
        assertTrue(scheduler.planned.isEmpty())
    }

    @Test
    fun `changes are detected as unsaved`() {
        val viewModel = editor(AlarmEditorViewModel.NEW_ALARM, repository, controller)
        viewModel.awaitDraft()
        assertFalse(viewModel.hasUnsavedChanges)

        viewModel.edit { it.copy(name = "Changed") }

        assertTrue(viewModel.hasUnsavedChanges)
    }

    @Test
    fun `an alarm that does not exist is reported missing, and saving stores nothing`() {
        listOf(false, true).forEach { isCopy ->
            val viewModel = editor(alarmId = 4711, repository, controller, isCopy = isCopy)
            onMain { viewModel.isMissing.first { it } }

            viewModel.save(enabled = true) { error("an editor without an alarm must not leave by saving") }
            assertEquals(emptyList<Alarm>(), onMain { repository.alarms.first() })
        }
        // An alarm that exists is not missing.
        val id = onMain { controller.create(Alarm(time = LocalTime.of(7, 0), enabled = true)) }
        val found = editor(id, repository, controller)
        found.awaitDraft()
        assertFalse(found.isMissing.value)
    }

    @Test
    fun `existing alarm is loaded, updated and replanned`() {
        val id = onMain { controller.create(Alarm(time = LocalTime.of(7, 0), enabled = true)) }
        val viewModel = editor(id, repository, controller)
        assertFalse(viewModel.isNew)
        assertEquals(id, viewModel.awaitDraft().id)

        viewModel.edit { it.copy(time = LocalTime.of(8, 0)) }
        viewModel.saveAndWait()

        assertEquals(LocalTime.of(8, 0), onMain { repository.get(id) }?.time)
        assertEquals(now.withHour(8).toInstant(), scheduler.planned[id]?.wake?.wakeAt)
    }

    @Test
    fun `saving a renamed alarm keeps a run stopped during its light ended`() {
        // The run of 06:10 was stopped at 06:00 during its light, so the alarm waits for the next day (smart-sunrise#99).
        val alarm = Alarm(time = LocalTime.of(6, 10), repeatDays = DayOfWeek.entries.toSet(), enabled = true)
        val id = onMain { controller.create(alarm) }
        onMain { controller.onRunDismissed(id, now.withMinute(10).toInstant()) }
        val viewModel = editor(id, repository, controller)
        viewModel.awaitDraft()

        viewModel.edit { it.copy(name = "Renamed") }
        viewModel.saveAndWait()

        assertEquals("Renamed", onMain { repository.get(id) }?.name)
        assertEquals(now.plusDays(1).withMinute(10).toInstant(), scheduler.planned[id]?.wake?.wakeAt)
    }

    @Test
    fun `saving a switched off alarm as on turns it on`() {
        val id = onMain { controller.create(Alarm(time = LocalTime.of(7, 0), enabled = false)) }
        val viewModel = editor(id, repository, controller)
        viewModel.awaitDraft()

        viewModel.edit { it.copy(time = LocalTime.of(8, 0)) }
        viewModel.saveAndWait()

        assertTrue(onMain { repository.get(id) }!!.enabled)
        assertEquals(now.withHour(8).toInstant(), scheduler.planned[id]?.wake?.wakeAt)
    }

    @Test
    fun `saving an alarm as off keeps it from being planned`() {
        val id = onMain { controller.create(Alarm(time = LocalTime.of(7, 0), enabled = true)) }
        val viewModel = editor(id, repository, controller)
        viewModel.awaitDraft()

        viewModel.saveAndWait(enabled = false)

        assertFalse(onMain { repository.get(id) }!!.enabled)
        assertNull(scheduler.planned[id])
    }

    @Test
    fun `saving an alarm as on tells the list when it rings`() {
        SavedAlarmNotice.take()
        val viewModel = editor(AlarmEditorViewModel.NEW_ALARM, repository, controller)
        viewModel.awaitDraft()

        viewModel.edit { it.copy(time = LocalTime.of(7, 30)) }
        viewModel.saveAndWait()

        assertEquals(now.withHour(7).withMinute(30).toInstant(), SavedAlarmNotice.take())
    }

    @Test
    fun `saving an alarm as off tells the list nothing`() {
        SavedAlarmNotice.take()
        val id = onMain { controller.create(Alarm(time = LocalTime.of(7, 0), enabled = true)) }
        val viewModel = editor(id, repository, controller)
        viewModel.awaitDraft()

        viewModel.saveAndWait(enabled = false)

        assertNull(SavedAlarmNotice.take())
    }

    @Test
    fun `an alarm that is on saves without asking unless asking is chosen`() {
        val id = onMain { controller.create(Alarm(time = LocalTime.of(7, 0), enabled = true)) }
        val viewModel = editor(id, repository, controller)
        viewModel.awaitDraft()

        assertFalse(onMain { viewModel.asksOnOrOff(askOnSave = false) })
        assertTrue(onMain { viewModel.asksOnOrOff(askOnSave = true) })
    }

    @Test
    fun `an alarm switched off while the editor is open asks on saving`() {
        // A one-time alarm rings and switches itself off while its editor or the tablet pane is still open.
        val id = onMain { controller.create(Alarm(time = LocalTime.of(7, 0), enabled = true)) }
        val viewModel = editor(id, repository, controller)
        assertTrue(viewModel.awaitDraft().enabled)

        onMain { controller.setEnabled(id, false) }

        assertTrue(onMain { viewModel.asksOnOrOff(askOnSave = false) })
    }

    @Test
    fun `an alarm that is off always asks on saving`() {
        // For example a one-time alarm that has rung, or one switched off by hand.
        val id = onMain { controller.create(Alarm(time = LocalTime.of(7, 0), enabled = false)) }
        val viewModel = editor(id, repository, controller)
        viewModel.awaitDraft()

        assertTrue(onMain { viewModel.asksOnOrOff(askOnSave = false) })
        assertTrue(onMain { viewModel.asksOnOrOff(askOnSave = true) })
    }

    @Test
    fun `a new alarm saves on without asking`() {
        val viewModel = editor(AlarmEditorViewModel.NEW_ALARM, repository, controller)
        viewModel.awaitDraft()

        assertFalse(onMain { viewModel.asksOnOrOff(askOnSave = false) })
    }

    @Test
    fun `a second tap on save stores the alarm only once and leaves once`() {
        val viewModel = editor(AlarmEditorViewModel.NEW_ALARM, repository, controller)
        viewModel.awaitDraft()

        var leaves = 0
        val done = CompletableDeferred<Unit>()
        viewModel.save(enabled = true) { leaves++; done.complete(Unit) }
        viewModel.save(enabled = true) { leaves++ }
        onMain { done.await() }

        assertEquals(1, onMain { repository.alarms.first() }.size)
        assertEquals(1, leaves)
    }

    @Test
    fun `only a new alarm without a requested time opens the time picker at the start`() {
        val id = onMain { controller.create(Alarm(time = LocalTime.of(7, 0), enabled = true)) }
        assertTrue(editor(AlarmEditorViewModel.NEW_ALARM, repository, controller).opensTimePickerAtStart)
        assertFalse(editor(id, repository, controller).opensTimePickerAtStart)
        assertFalse(editor(id, repository, controller, isCopy = true).opensTimePickerAtStart)
        // A built-in template arrives as a request at the current time, so it still opens the picker.
        val template = Alarm(time = LocalTime.of(6, 0), enabled = true)
        assertTrue(
            editor(AlarmEditorViewModel.NEW_ALARM, repository, controller, request = template)
                .opensTimePickerAtStart,
        )
        assertFalse(
            editor(
                AlarmEditorViewModel.NEW_ALARM,
                repository,
                controller,
                request = template,
                hasRequestedTime = true,
            ).opensTimePickerAtStart,
        )
    }

    @Test
    fun `deleting removes the alarm and its planned run`() {
        val id = onMain { controller.create(Alarm(time = LocalTime.of(7, 0), enabled = true)) }
        assertNotNull(scheduler.planned[id])
        val viewModel = editor(id, repository, controller)
        viewModel.awaitDraft()

        val done = CompletableDeferred<Unit>()
        viewModel.delete { done.complete(Unit) }
        onMain { done.await() }

        assertNull(onMain { repository.get(id) })
        assertNull(scheduler.planned[id])
    }

    // ---- Saving changes only what the editor changed (smart-sunrise#110) ----

    /** Stores an alarm on every day at 07:00, switched on. */
    private fun dailyAlarm(): Long = onMain {
        controller.create(Alarm(name = "Work", time = LocalTime.of(7, 0), repeatDays = DayOfWeek.entries.toSet(), enabled = true))
    }

    /** An editor that has loaded the alarm [id]. */
    private fun openEditor(id: Long): AlarmEditorViewModel = editor(id, repository, controller).also { it.awaitDraft() }

    @Test
    fun `saving a new time keeps a skip made while the editor was open`() {
        val id = dailyAlarm()
        val viewModel = openEditor(id)
        onMain { controller.skipNextRun(id) }

        viewModel.edit { it.copy(time = LocalTime.of(7, 30)) }
        viewModel.saveAndWait()

        val stored = onMain { repository.get(id) }!!
        assertEquals(LocalTime.of(7, 30), stored.time)
        assertEquals(LocalDate.of(2026, 6, 1), stored.skippedDate)
        assertEquals(now.plusDays(1).withHour(7).withMinute(30).toInstant(), scheduler.planned[id]?.wake?.wakeAt)
    }

    @Test
    fun `saving a new name keeps a skip taken back by switching while the editor was open`() {
        val id = dailyAlarm()
        // Skipped before the editor opens, so that its draft still holds the skip.
        onMain { controller.skipNextRun(id) }
        val viewModel = openEditor(id)
        onMain {
            controller.setEnabled(id, false)
            controller.setEnabled(id, true)
        }
        val switched = onMain { repository.get(id) }!!

        viewModel.edit { it.copy(name = "Renamed") }
        viewModel.saveAndWait(enabled = true)

        val stored = onMain { repository.get(id) }!!
        assertEquals("Renamed", stored.name)
        assertNull(stored.skippedDate)
        assertEquals(switched.screenLight, stored.screenLight)
        assertEquals(now.withHour(7).toInstant(), scheduler.planned[id]?.wake?.wakeAt)
    }

    @Test
    fun `saving a new name keeps an alarm switched on while the editor was open as it was switched`() {
        val id = onMain { controller.create(Alarm(name = "Work", time = LocalTime.of(7, 0), enabled = false)) }
        val viewModel = openEditor(id)
        onMain { controller.setEnabled(id, true) }
        val switched = onMain { repository.get(id) }!!

        viewModel.edit { it.copy(name = "Renamed") }
        // Saving does not ask, as the stored alarm is on.
        assertFalse(onMain { viewModel.asksOnOrOff(askOnSave = false) })
        viewModel.saveAndWait(enabled = true)

        val stored = onMain { repository.get(id) }!!
        assertEquals("Renamed", stored.name)
        assertTrue(stored.enabled)
        // Switching on rolled new dice for the light, which the draft still has the old ones of.
        assertEquals(switched.screenLight, stored.screenLight)
    }

    @Test
    fun `a field changed in the editor and elsewhere takes the value saved last, from the editor`() {
        val id = dailyAlarm()
        val viewModel = openEditor(id)
        onMain { controller.update(id) { it.copy(time = LocalTime.of(8, 0), name = "Remote") } }

        viewModel.edit { it.copy(time = LocalTime.of(6, 30)) }
        viewModel.saveAndWait()

        val stored = onMain { repository.get(id) }!!
        assertEquals(LocalTime.of(6, 30), stored.time)
        // Not changed in the editor, so the name from elsewhere stays.
        assertEquals("Remote", stored.name)
        assertEquals(now.withHour(6).withMinute(30).toInstant(), scheduler.planned[id]?.wake?.wakeAt)
    }
}
