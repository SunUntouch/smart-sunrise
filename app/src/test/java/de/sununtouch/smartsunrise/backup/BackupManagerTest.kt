package de.sununtouch.smartsunrise.backup

import android.app.Application
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteFullException
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.BuildConfig
import de.sununtouch.smartsunrise.alarm.AlarmController
import de.sununtouch.smartsunrise.alarm.AlarmScheduler
import de.sununtouch.smartsunrise.data.AlarmDao
import de.sununtouch.smartsunrise.data.AlarmDatabase
import de.sununtouch.smartsunrise.data.AlarmEntity
import de.sununtouch.smartsunrise.data.AlarmRepository
import de.sununtouch.smartsunrise.data.BackupValueKind
import de.sununtouch.smartsunrise.data.SettingsRepository
import de.sununtouch.smartsunrise.data.TemplateDatabase
import de.sununtouch.smartsunrise.data.TemplateRepository
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.AlarmLock
import de.sununtouch.smartsunrise.domain.AlarmSound
import de.sununtouch.smartsunrise.domain.AppSettings
import de.sununtouch.smartsunrise.domain.DismissTask
import de.sununtouch.smartsunrise.domain.DismissTaskKind
import de.sununtouch.smartsunrise.domain.DismissTaskLevel
import de.sununtouch.smartsunrise.domain.MiniGame
import de.sununtouch.smartsunrise.domain.RingBehavior
import de.sununtouch.smartsunrise.domain.ScheduledRun
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.Stopwatch
import de.sununtouch.smartsunrise.domain.SunriseEffect
import de.sununtouch.smartsunrise.domain.ThemeMode
import de.sununtouch.smartsunrise.domain.VolumeKeyAction
import de.sununtouch.smartsunrise.domain.WorldClockLayout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

// Robolectric for Room, org.json and DataStore, see SettingsRepositoryTest.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class BackupManagerTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.IO + Job())
    private val berlin = ZoneId.of("Europe/Berlin")

    /** A Monday morning. */
    private val now = ZonedDateTime.of(2026, 6, 1, 6, 0, 0, 0, berlin)
    private val devices = mutableListOf<Device>()
    private var nextFile = 0

    @After
    fun tearDown() {
        // Waits for the work in the scope to end, so that none of it fails on the files the test leaves behind (smart-sunrise#77).
        runBlocking { scope.coroutineContext.job.cancelAndJoin() }
        devices.forEach { it.close() }
    }

    private class FakeScheduler : AlarmScheduler {
        val planned = mutableMapOf<Long, ScheduledRun>()

        /** Runs once, before the next system alarm is set. */
        var beforeNextPlan: (() -> Unit)? = null

        override fun schedule(run: ScheduledRun) {
            beforeNextPlan?.also { beforeNextPlan = null }?.invoke()
            planned[run.alarmId] = run
        }

        override fun cancel(alarmId: Long) {
            planned.remove(alarmId)
        }
    }

    /** Fails to insert like a full storage does once [insertsLeft] is used up. */
    private class LimitedDao(private val real: AlarmDao) : AlarmDao by real {
        var insertsLeft = Int.MAX_VALUE
        var beforeInsert: () -> Unit = {}

        override suspend fun insert(alarm: AlarmEntity): Long {
            beforeInsert()
            if (insertsLeft-- <= 0) throw SQLiteFullException("database or disk is full")
            return real.insert(alarm)
        }
    }

    /** Fails to write like a full storage does while [isFull]. */
    private class LimitedStore(private val real: DataStore<Preferences>) : DataStore<Preferences> by real {
        var isFull = false

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            if (isFull) throw IOException("No space left on device")
            return real.updateData(transform)
        }
    }

    /** Everything that a backup reads and writes, as on one device. */
    private inner class Device(wasInterrupted: Boolean) {
        private val context = ApplicationProvider.getApplicationContext<Application>()
        private val alarmDatabase = Room.inMemoryDatabaseBuilder(context, AlarmDatabase::class.java).build()
        private val templateDatabase = Room.inMemoryDatabaseBuilder(context, TemplateDatabase::class.java).build()
        val scheduler = FakeScheduler()
        val alarmDao = LimitedDao(alarmDatabase.alarmDao())
        val templateDao = LimitedDao(templateDatabase.alarmDao())
        val alarms = AlarmRepository(alarmDao)
        val templates = TemplateRepository(templateDao)
        private val settingsFile = folder.newFile("settings${nextFile++}.preferences_pb").also { it.delete() }
        val settingsStore = LimitedStore(PreferenceDataStoreFactory.create(scope = scope) { settingsFile })
        val settings = SettingsRepository(settingsStore)
        val controller = AlarmController(alarms, scheduler) { now }
        var isRunActive = false
        var settledLosses = 0
        var settledTemplateLosses = 0
        var clock: Instant = Instant.parse("2026-06-01T03:30:00Z")
        val restoreFile = File(folder.root, "restore${nextFile++}.running").also { if (wasInterrupted) it.createNewFile() }

        val restoreMark = RestoreMark(restoreFile)
        val backup = BackupManager(
            alarms, templates, settings, controller, restoreMark, "0.9.1.2", { isRunActive },
            onAlarmsImported = { settledLosses++ },
            onTemplatesImported = { settledTemplateLosses++ },
        ) { clock }

        suspend fun state() = Triple(alarms.alarms.first().map { it.settingsOnly() }, templates.templates.first().map { it.copy(id = 0) }, settings.settings.first())

        fun close() {
            alarmDatabase.close()
            templateDatabase.close()
        }
    }

    @Test
    fun `only an import that brings alarms settles a loss of the alarms`() = runBlocking {
        val target = device()
        val source = device()

        target.backup.import(target.read(source.backup.export().bytes), ImportMode.ADD)
        assertEquals(0, target.settledLosses)

        source.alarms.add(nap)
        val withAlarm = target.read(source.backup.export().bytes)
        target.isRunActive = true
        target.backup.import(withAlarm, ImportMode.ADD)
        assertEquals("a refused import settles nothing", 0, target.settledLosses)

        target.isRunActive = false
        target.backup.import(withAlarm, ImportMode.ADD)
        assertEquals(1, target.settledLosses)
    }

    @Test
    fun `an alarm with a huge name leaves all alarms readable and planned`() = runBlocking {
        val target = device()
        target.controller.create(nap.copy(enabled = true))
        val huge = """{"name": "${"x".repeat(4 * 1024 * 1024)}", "minuteOfDay": 400, "repeatDaysMask": 0, "enabled": true}"""
        val file = target.read("""{"format": "${BackupJson.FORMAT}", "version": 1, "alarms": [$huge]}""".toByteArray())

        target.backup.import(file, ImportMode.ADD)

        assertEquals(2, target.alarms.alarms.first().size)
        target.scheduler.planned.clear()
        target.controller.rescheduleAll()
        assertEquals(2, target.scheduler.planned.size)
    }

    @Test
    fun `a one-time alarm whose time passes before the import is stored switched off and not planned`() = runBlocking {
        val target = device()
        // The manager of the device lives on 2026-06-01 at 05:30 in Berlin.
        val old = BackupFile(Instant.parse("2026-05-27T20:00:00Z"), null, listOf(nap.copy(enabled = true, repeatDays = emptySet())), emptyList(), emptyMap(), emptyMap())

        target.backup.import(old, ImportMode.REPLACE)

        val stored = target.alarms.alarms.first().single()
        assertEquals(false, stored.enabled)
        assertEquals(null, stored.plannedWakeAt)
        assertEquals(emptyMap<Long, ScheduledRun>(), target.scheduler.planned)
    }

    private fun device(wasInterrupted: Boolean = false) = Device(wasInterrupted).also { devices += it }

    /** What a backup keeps of an alarm. */
    private fun Alarm.settingsOnly() =
        copy(id = 0, snoozedUntil = null, plannedWakeAt = null, unansweredRuns = 0, snoozeCount = 0, lastRotationEffect = null, lastRotationDay = null)

    /** The settings without those that belong to the device, which a backup leaves alone. */
    private fun AppSettings.withoutDeviceState() = copy(
        stopwatch = AppSettings().stopwatch,
        timers = AppSettings().timers,
        timerRecents = AppSettings().timerRecents,
        tutorialDone = AppSettings().tutorialDone,
        editorModeChosen = AppSettings().editorModeChosen,
        vendorHintDismissed = AppSettings().vendorHintDismissed,
        fileLoggingEnabled = AppSettings().fileLoggingEnabled,
    )

    private val work = Alarm(
        name = "Work",
        time = LocalTime.of(6, 45),
        repeatDays = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.FRIDAY),
        enabled = true,
        snoozeMinutes = 7,
        sound = AlarmSound(uri = "content://media/external/audio/media/31", volumePercent = 80, fadeInSeconds = 45),
        screenLight = ScreenLight(brightnessPercent = 70, leadMinutes = 25, effect = SunriseEffect.PLASMA),
        ringing = RingBehavior(ringMinutes = 5, repeatCount = 4, pauseMinutes = 3),
        lock = AlarmLock.FULL,
        dismissTask = DismissTask(kind = DismissTaskKind.MATH, level = DismissTaskLevel.HARD, count = 2),
        snoozeLimit = 1,
        skippedDate = now.toLocalDate().plusDays(7),
        deleteAfterRinging = true,
    )

    private val nap = Alarm(name = "Nap", time = LocalTime.of(14, 0), snoozeKeepsLight = false)

    /** A device in use, with values off the defaults in alarms, templates, settings and games. */
    private suspend fun usedDevice() = device().apply {
        controller.create(work)
        controller.create(nap)
        templates.add(nap.copy(name = "Template", snoozeMinutes = 4))
        settings.setThemeMode(ThemeMode.DARK)
        settings.setThemeColor(0x336699)
        settings.setBrightnessSteps(20)
        settings.setAskOnSave(true)
        settings.setWorldClocks(listOf("Europe/Paris", "Asia/Tokyo"))
        settings.setWorldClockLayout(WorldClockLayout.TILES)
        settings.setTimerDuration(123_000L)
        settings.setTimerSound(null)
        settings.setTimerVolume(35)
        settings.setVolumeKeyAction(VolumeKeyAction.STOP)
        settings.setGameSounds(true)
        settings.setTrainingLevel(DismissTaskLevel.HARD)
        settings.recordGameScore(MiniGame.SUN_HOPPER, 120)
        settings.recordTrainingScore(MiniGame.TRAIN_MATH, DismissTaskLevel.HARD, 9)
        settings.recordSun2048Level(8)
        // What stays on this device.
        settings.setStopwatch(Stopwatch(storedMillis = 1_000L))
        settings.setTimerRecents(listOf(60_000L))
        settings.setTutorialDone(true)
    }

    private suspend fun Device.read(bytes: ByteArray): BackupFile =
        (BackupJson.read(bytes.inputStream()) as BackupReadResult.Success).backup

    @Test
    fun `export and import into a new device brings back alarms, templates, settings, scores and records`() = runTest {
        val source = usedDevice()
        val target = device()

        val result = target.backup.import(target.read(source.backup.export().bytes), ImportMode.REPLACE)

        assertEquals(ImportResult.Done(alarms = 2, templates = 1), result)
        val (sourceAlarms, sourceTemplates, sourceSettings) = source.state()
        val (targetAlarms, targetTemplates, targetSettings) = target.state()
        assertEquals(sourceAlarms.sortedBy { it.name }, targetAlarms.sortedBy { it.name })
        assertEquals(sourceTemplates, targetTemplates)
        assertEquals(sourceSettings.withoutDeviceState(), targetSettings)
        // The test means nothing if the values are the defaults anyway.
        assertNotEquals(AppSettings(), targetSettings)
        assertTrue(targetSettings.gameRecords.isNotEmpty())
        assertTrue(targetSettings.trainingRecords.isNotEmpty())
        assertEquals(8, targetSettings.sun2048BestLevel)
    }

    @Test
    fun `the file leaves out stopwatch, timers and hints, and the import leaves them as they are`() = runTest {
        val source = usedDevice()
        val target = device()
        target.settings.setStopwatch(Stopwatch(storedMillis = 5_000L))
        val text = source.backup.export().bytes.toString(Charsets.UTF_8)

        target.backup.import(target.read(text.toByteArray()), ImportMode.REPLACE)

        listOf("stopwatch", "timer_recents", "tutorial_done").forEach { assertTrue(it, "\"$it\"" !in text) }
        val settings = target.settings.settings.first()
        assertEquals(Stopwatch(storedMillis = 5_000L), settings.stopwatch)
        assertEquals(false, settings.tutorialDone)
    }

    @Test
    fun `imported alarms get new IDs and are planned`() = runTest {
        val source = usedDevice()
        val target = device()
        target.controller.create(Alarm(time = LocalTime.of(5, 0)))
        target.controller.create(Alarm(time = LocalTime.of(5, 30)))

        target.backup.import(target.read(source.backup.export().bytes), ImportMode.ADD)

        val imported = target.alarms.alarms.first().filter { it.name == "Work" || it.name == "Nap" }
        val sourceIds = source.alarms.alarms.first().map { it.id }.toSet()
        assertTrue(imported.none { it.id in sourceIds })
        val workAlarm = imported.single { it.name == "Work" }
        // Monday 06:45, the next run after Monday 06:00, with the light 25 minutes before.
        assertEquals(ZonedDateTime.of(2026, 6, 1, 6, 45, 0, 0, berlin).toInstant(), target.scheduler.planned.getValue(workAlarm.id).wake.wakeAt)
        assertEquals(workAlarm.plannedWakeAt, target.scheduler.planned.getValue(workAlarm.id).wake.wakeAt)
        // The nap is switched off and gets no system alarm.
        assertTrue(imported.single { it.name == "Nap" }.id !in target.scheduler.planned)
    }

    @Test
    fun `an import points the sounds of the app at the package of this build`() = runTest {
        val target = device()
        val bundled = "android.resource://de.sununtouch.smartsunrise/raw/bird_forest"
        val file = BackupFile(null, null, listOf(work.copy(sound = AlarmSound(uri = bundled))), emptyList(), emptyMap(), emptyMap())

        target.backup.import(file, ImportMode.ADD)

        assertEquals(
            "android.resource://${BuildConfig.APPLICATION_ID}/raw/bird_forest",
            target.alarms.alarms.first().single().sound.uri,
        )
    }

    @Test
    fun `adding keeps the alarms, templates, settings and records of the device`() = runTest {
        val source = usedDevice()
        val target = device()
        val own = Alarm(name = "Own", time = LocalTime.of(8, 0), enabled = true, lock = AlarmLock.FULL)
        val ownId = target.controller.create(own)
        target.templates.add(own.copy(name = "Own template"))
        target.settings.setThemeMode(ThemeMode.LIGHT)
        target.settings.recordSun2048Level(3)

        val result = target.backup.import(target.read(source.backup.export().bytes), ImportMode.ADD)

        assertEquals(ImportResult.Done(alarms = 2, templates = 1), result)
        assertEquals(setOf("Own", "Work", "Nap"), target.alarms.alarms.first().map { it.name }.toSet())
        assertEquals(listOf("Own template", "Template"), target.templates.templates.first().map { it.name })
        assertTrue(ownId in target.scheduler.planned)
        val settings = target.settings.settings.first()
        assertEquals(ThemeMode.LIGHT, settings.themeMode)
        assertEquals(3, settings.sun2048BestLevel)
        assertEquals(emptyMap<MiniGame, Any>(), settings.gameRecords)
    }

    @Test
    fun `replacing also removes locked alarms and their system alarms`() = runTest {
        val source = usedDevice()
        val target = device()
        val lockedId = target.controller.create(Alarm(name = "Locked", time = LocalTime.of(8, 0), enabled = true, lock = AlarmLock.FULL))
        val plainId = target.controller.create(Alarm(name = "Plain", time = LocalTime.of(9, 0), enabled = true))
        target.templates.add(Alarm(name = "Old template", time = LocalTime.of(9, 0)))
        target.settings.setUndoSeconds(9)
        target.settings.recordSun2048Level(12)

        target.backup.import(target.read(source.backup.export().bytes), ImportMode.REPLACE)

        assertEquals(setOf("Work", "Nap"), target.alarms.alarms.first().map { it.name }.toSet())
        assertEquals(listOf("Template"), target.templates.templates.first().map { it.name })
        assertTrue(lockedId !in target.scheduler.planned)
        assertTrue(plainId !in target.scheduler.planned)
        assertEquals(target.alarms.alarms.first().filter { it.enabled }.map { it.id }.toSet(), target.scheduler.planned.keys)
        val settings = target.settings.settings.first()
        // Not in the file, so back to the default.
        assertEquals(AppSettings.DEFAULT_UNDO_SECONDS, settings.undoSeconds)
        assertEquals(8, settings.sun2048BestLevel)
    }

    @Test
    fun `an import is refused while an alarm runs or snoozes, without any change`() = runTest {
        val source = usedDevice()
        val file = device().read(source.backup.export().bytes)
        val running = device().apply {
            controller.create(Alarm(name = "Mine", time = LocalTime.of(8, 0), enabled = true))
            isRunActive = true
        }
        val snoozing = device().apply {
            val id = controller.create(Alarm(name = "Mine", time = LocalTime.of(8, 0), enabled = true))
            controller.onRunSnoozed(id)
        }

        listOf(running, snoozing).forEach { device ->
            ALARM_MODES.forEach { mode ->
                val before = device.state()
                val planned = device.scheduler.planned.toMap()

                assertEquals(ImportResult.RunActive, device.backup.import(file, mode))
                assertEquals(before, device.state())
                assertEquals(planned, device.scheduler.planned)
            }
        }
    }

    /** Everything an import can change: alarms with their IDs, system alarms, templates with theirs, settings. */
    private suspend fun Device.everything() = listOf(
        alarms.alarms.first(),
        scheduler.planned.toMap(),
        templates.templates.first(),
        settings.settings.first(),
    )

    private suspend fun oldDevice(wasInterrupted: Boolean = false) = device(wasInterrupted).apply {
        controller.create(Alarm(name = "Old", time = LocalTime.of(8, 0), repeatDays = DayOfWeek.entries.toSet(), enabled = true))
        controller.create(Alarm(name = "Old nap", time = LocalTime.of(15, 0), enabled = true))
        templates.add(Alarm(name = "Old template", time = LocalTime.of(9, 0)))
        settings.setUndoSeconds(9)
    }

    /** Imports [file] and gives the error that [BackupTransfer] would report, or null if there was none. */
    private suspend fun Device.importError(file: BackupFile, mode: ImportMode): Exception? = try {
        backup.import(file, mode)
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: SQLiteException) {
        e
    } catch (e: IOException) {
        e
    } catch (e: IllegalStateException) {
        e
    }

    @Test
    fun `an import that fails leaves alarms, system alarms, templates and settings as they were`() = runTest {
        val file = device().read(usedDevice().backup.export().bytes)
        val failures = mapOf<String, Device.() -> Unit>(
            "the first alarm" to { alarmDao.insertsLeft = 0 },
            "the second alarm" to { alarmDao.insertsLeft = 1 },
            "planning" to { scheduler.beforeNextPlan = { error("too many alarms") } },
            "a template" to { templateDao.insertsLeft = 0 },
            "the settings" to { settingsStore.isFull = true },
        )

        ALARM_MODES.forEach { mode ->
            failures.filterKeys { mode == ImportMode.REPLACE || it != "the settings" }.forEach { (what, failure) ->
                val target = oldDevice()
                val before = target.everything()
                target.failure()

                assertNotNull("$mode, $what", target.importError(file, mode))
                assertEquals("$mode, $what", before, target.everything())
            }
        }
    }

    @Test
    fun `an alarm that begins to run during the import keeps everything as it was`() = runTest {
        val file = device().read(usedDevice().backup.export().bytes)

        ALARM_MODES.forEach { mode ->
            val target = oldDevice()
            val before = target.everything()
            target.scheduler.beforeNextPlan = { target.isRunActive = true }

            assertEquals(ImportResult.RunActive, target.backup.import(file, mode))
            assertEquals("$mode", before, target.everything())
        }
    }

    @Test
    fun `a backup written during the import holds the state before or after it`() = runTest {
        val source = usedDevice()
        val target = oldDevice()
        val export = CompletableDeferred<WrittenBackup>()
        target.scheduler.beforeNextPlan = {
            val exporting = Thread { export.complete(runBlocking { target.backup.export() }) }.apply { start() }
            // Done by now unless it waits for the import.
            exporting.join(EXPORT_CHANCE_MILLIS)
        }

        target.backup.import(target.read(source.backup.export().bytes), ImportMode.REPLACE)

        val written = target.read(export.await().bytes)
        assertEquals(setOf("Work", "Nap"), written.alarms.map { it.name }.toSet())
        assertEquals(listOf("Template"), written.templates.map { it.name })
        assertEquals(null, written.settings["undo_seconds"])
    }

    @Test
    fun `only an import cut off by the end of the process is reported at the next start`() = runTest {
        val file = device().read(usedDevice().backup.export().bytes)
        val endings = mapOf<String, Device.() -> Unit>("done" to {}, "refused" to { isRunActive = true }, "failed" to { error("too many alarms") })

        endings.forEach { (ending, end) ->
            val target = oldDevice()
            var isReportedMeanwhile = false
            target.scheduler.beforeNextPlan = {
                isReportedMeanwhile = RestoreMark(target.restoreFile).isInterrupted.value
                assertEquals("$ending: this process tells the end itself", false, target.restoreMark.isInterrupted.value)
                target.end()
            }

            val error = target.importError(file, ImportMode.REPLACE)

            assertEquals(ending, ending == "failed", error != null)
            assertEquals(ending, true, isReportedMeanwhile)
            assertEquals(ending, false, RestoreMark(target.restoreFile).isInterrupted.value)
        }
    }

    @Test
    fun `an interruption stays reported until a backup is restored completely`() = runTest {
        val file = device().read(usedDevice().backup.export().bytes)
        val target = oldDevice(wasInterrupted = true)
        assertEquals(true, target.restoreMark.isInterrupted.value)

        target.templateDao.insertsLeft = 0
        assertNotNull(target.importError(file, ImportMode.REPLACE))
        assertEquals("after a failure", true, target.restoreMark.isInterrupted.value)
        assertEquals(true, target.restoreFile.exists())

        target.templateDao.insertsLeft = Int.MAX_VALUE
        target.backup.import(file, ImportMode.REPLACE)
        assertEquals(false, target.restoreMark.isInterrupted.value)
        assertEquals(false, target.restoreFile.exists())
    }

    @Test
    fun `importing only the templates adds the missing ones and touches nothing else`() = runTest {
        val file = device().read(usedDevice().backup.export().bytes)
        val target = oldDevice()
        val before = target.everything()

        assertEquals(ImportResult.TemplatesDone(added = 1, known = 0), target.backup.import(file, ImportMode.TEMPLATES))

        val restored = target.templates.templates.first()
        assertEquals(listOf("Old template", "Template"), restored.map { it.name })
        assertEquals(file.templates.single(), restored.last().copy(id = 0))
        assertEquals(before[2], restored.dropLast(1))
        assertEquals("alarms, system alarms and settings", before.filterIndexed { index, _ -> index != 2 }, target.everything().filterIndexed { index, _ -> index != 2 })

        assertEquals(ImportResult.TemplatesDone(added = 0, known = 1), target.backup.import(file, ImportMode.TEMPLATES))
        assertEquals("no copies", restored, target.templates.templates.first())
    }

    @Test
    fun `a template changed since is not the one of the file, and both stay`() = runTest {
        val file = device().read(usedDevice().backup.export().bytes)
        val target = device()
        target.templates.add(file.templates.single().copy(snoozeMinutes = 9))

        assertEquals(ImportResult.TemplatesDone(added = 1, known = 0), target.backup.import(file, ImportMode.TEMPLATES))

        assertEquals(listOf(9, 4), target.templates.templates.first().map { it.snoozeMinutes })
    }

    @Test
    fun `importing only the templates works during a run and a snooze and leaves them alone`() = runTest {
        val file = device().read(usedDevice().backup.export().bytes)
        val device = oldDevice().apply {
            controller.onRunSnoozed(alarms.alarms.first().first().id)
            isRunActive = true
        }
        val alarms = device.alarms.alarms.first()
        val planned = device.scheduler.planned.toMap()

        assertEquals(ImportResult.TemplatesDone(added = 1, known = 0), device.backup.import(file, ImportMode.TEMPLATES))

        assertEquals(alarms, device.alarms.alarms.first())
        assertEquals(planned, device.scheduler.planned)
    }

    @Test
    fun `importing only the templates settles only a loss of them, not an interruption from before`() = runTest {
        val file = device().read(usedDevice().backup.export().bytes)
        val target = oldDevice(wasInterrupted = true)

        target.backup.import(file, ImportMode.TEMPLATES)

        assertEquals(0, target.settledLosses)
        assertEquals(1, target.settledTemplateLosses)
        assertEquals(true, target.restoreMark.isInterrupted.value)
        assertEquals(true, target.restoreFile.exists())

        val fresh = device()
        fresh.backup.import(file, ImportMode.TEMPLATES)
        assertEquals(false, fresh.restoreFile.exists())
    }

    @Test
    fun `only an import that brings templates settles a loss of them`() = runTest {
        val file = device().read(usedDevice().backup.export().bytes)
        val target = device()

        ALARM_MODES.forEach { mode -> target.backup.import(file.copy(templates = emptyList()), mode) }
        assertEquals(0, target.settledTemplateLosses)
        ALARM_MODES.forEach { mode -> target.backup.import(file, mode) }
        assertEquals(2, target.settledTemplateLosses)
    }

    @Test
    fun `importing only the templates stores all of them or none`() = runTest {
        val file = device().read(usedDevice().backup.export().bytes).let { it.copy(templates = it.templates + nap.copy(name = "Second")) }
        val target = oldDevice()
        val before = target.everything()
        var isReportedMeanwhile = false
        target.templateDao.beforeInsert = { isReportedMeanwhile = RestoreMark(target.restoreFile).isInterrupted.value }
        target.templateDao.insertsLeft = 1

        assertNotNull(target.importError(file, ImportMode.TEMPLATES))

        assertEquals(before, target.everything())
        assertEquals("the end of the process would be told", true, isReportedMeanwhile)
        assertEquals(false, target.restoreFile.exists())
        assertEquals(0, target.settledTemplateLosses)
    }

    /** A one-time alarm at the time that a clock [minutes] from the clock of this device shows. */
    private fun Device.once(name: String, minutes: Long) = Alarm(
        name = name,
        time = clock.atZone(ZoneId.systemDefault()).plusMinutes(minutes).toLocalTime(),
        enabled = true,
    )

    private fun Device.inMinutes(minutes: Long): Instant = clock.plusSeconds(minutes * 60)

    @Test
    fun `a one-time alarm that rings or snoozes goes into the backup switched off`() = runTest {
        val device = device()
        val everyDay = DayOfWeek.entries.toSet()
        with(device) {
            alarms.add(once("Rings", -1).copy(plannedWakeAt = inMinutes(-1)))
            alarms.add(once("Rings right now", 0).copy(plannedWakeAt = inMinutes(0)))
            alarms.add(once("Snoozes", -14).copy(plannedWakeAt = inMinutes(5), snoozedUntil = inMinutes(5), snoozeCount = 2))
            alarms.add(once("Snoozes for hours", -300).copy(plannedWakeAt = inMinutes(5), snoozedUntil = inMinutes(5), snoozeCount = 30))
            alarms.add(once("Repeats", -1).copy(plannedWakeAt = inMinutes(-1), repeatDays = everyDay))
            alarms.add(once("Repeats and snoozes", -5).copy(plannedWakeAt = inMinutes(5), snoozedUntil = inMinutes(5), repeatDays = everyDay))
            // Before its alarm time nobody was woken yet, so it still has to ring when the backup comes back right away.
            alarms.add(once("Shows its light", 10).copy(plannedWakeAt = inMinutes(10)))
            // A new time set while it rang is a run to come (smart-sunrise#145), also behind a snooze pressed after that.
            alarms.add(once("Moved", 120).copy(plannedWakeAt = inMinutes(120)))
            alarms.add(once("Moved and snoozes", 180).copy(plannedWakeAt = inMinutes(5), snoozedUntil = inMinutes(5), wakeAtAfterRun = inMinutes(180)))
            val tomorrow = inMinutes(24 * 60 - 60)
            alarms.add(once("Moved to tomorrow and snoozes", -60).copy(plannedWakeAt = inMinutes(5), snoozedUntil = inMinutes(5), wakeAtAfterRun = tomorrow))
        }

        val written = device.read(device.backup.export().bytes)

        val on = setOf("Repeats", "Repeats and snoozes", "Shows its light", "Moved", "Moved and snoozes", "Moved to tomorrow and snoozes")
        assertEquals(on, written.alarms.filter { it.enabled }.map { it.name }.toSet())
        assertEquals(10, device.alarms.alarms.first().count { it.enabled })
        device.clock = device.inMinutes(30)
        assertEquals("over by now", on - "Shows its light", device.backup.prepare(written).alarms.filter { it.enabled }.map { it.name }.toSet())
    }

    @Test
    fun `a snooze long past does not block the import, one that just ended still does`() = runTest {
        val file = device().read(usedDevice().backup.export().bytes)
        // The backup of a device thinks it is 03:30 UTC.
        suspend fun deviceSnoozedUntil(time: String) = device().apply {
            val id = controller.create(Alarm(name = "Mine", time = LocalTime.of(8, 0), enabled = true))
            alarms.update(alarms.get(id)!!.copy(snoozedUntil = Instant.parse(time)))
        }

        assertTrue(deviceSnoozedUntil("2026-06-01T03:00:00Z").backup.import(file, ImportMode.ADD) is ImportResult.Done)
        assertEquals(ImportResult.RunActive, deviceSnoozedUntil("2026-06-01T03:29:00Z").backup.import(file, ImportMode.ADD))
    }

    @Test
    fun `a file that cannot be read changes nothing`() = runTest {
        val target = usedDevice()
        val before = target.state()
        val files = listOf("{", """{"format": "other"}""", """{"format": "smart-sunrise-backup", "version": 99, "alarms": []}""")

        files.forEach { text ->
            val result = BackupJson.read(text.byteInputStream())
            assertTrue(text, result is BackupReadResult.Failure)
        }

        assertEquals(before, target.state())
    }

    @Test
    fun `every backed-up key keeps its value and kind through a round trip`() = runTest {
        val device = device()
        val values = (SettingsRepository.BackupKeys.settings + SettingsRepository.BackupKeys.games).mapValues { (_, kind) ->
            when (kind) {
                BackupValueKind.BOOLEAN -> true
                BackupValueKind.INT -> 3
                BackupValueKind.LONG -> 4L
                BackupValueKind.STRING -> "x"
            }
        }

        device.settings.replaceBackupValues(values)

        assertEquals(values, device.settings.readBackupValues())
        // Reading them all must not run into a value of the wrong kind.
        device.settings.settings.first()
    }

    private companion object {
        /** How long an export during an import gets to finish, plenty for a few reads. */
        const val EXPORT_CHANCE_MILLIS = 1000L

        /** The ways of an import that change alarms. */
        val ALARM_MODES = listOf(ImportMode.ADD, ImportMode.REPLACE)
    }
}
