package de.sununtouch.smartsunrise.backup

import android.app.Application
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.alarm.AlarmController
import de.sununtouch.smartsunrise.alarm.AlarmScheduler
import de.sununtouch.smartsunrise.data.AlarmDatabase
import de.sununtouch.smartsunrise.data.AlarmRepository
import de.sununtouch.smartsunrise.data.SettingsRepository
import de.sununtouch.smartsunrise.data.TemplateDatabase
import de.sununtouch.smartsunrise.data.TemplateRepository
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.ScheduledRun
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalTime
import java.util.concurrent.CountDownLatch

/** The steps around an import and export; what a backup holds is tested in [BackupManagerTest]. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class BackupTransferTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val file = Uri.parse("content://files/backup.json")
    private lateinit var alarmDatabase: AlarmDatabase
    private lateinit var templateDatabase: TemplateDatabase
    private lateinit var alarms: AlarmRepository
    private lateinit var controller: AlarmController
    private lateinit var transfer: BackupTransfer

    private var isRunActive = false
    private var suggestedMode = ImportMode.ADD
    private var written = ByteArrayOutputStream()
    private var input: () -> InputStream? = { written.toByteArray().inputStream() }
    private var output: () -> OutputStream? = { written }

    private object NoScheduler : AlarmScheduler {
        override fun schedule(run: ScheduledRun) = Unit

        override fun cancel(alarmId: Long) = Unit
    }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        alarmDatabase = Room.inMemoryDatabaseBuilder(context, AlarmDatabase::class.java).build()
        templateDatabase = Room.inMemoryDatabaseBuilder(context, TemplateDatabase::class.java).build()
        alarms = AlarmRepository(alarmDatabase.alarmDao())
        controller = AlarmController(alarms, NoScheduler)
        val settingsFile = folder.newFile("settings.preferences_pb").also { it.delete() }
        val manager = BackupManager(
            alarmRepository = alarms,
            templateRepository = TemplateRepository(templateDatabase.alarmDao()),
            settingsRepository = SettingsRepository(PreferenceDataStoreFactory.create(scope = scope) { settingsFile }),
            alarmController = controller,
            restoreMark = RestoreMark(File(folder.root, "restore.running")),
            appVersion = "1.0.0",
            isRunActive = { isRunActive },
        )
        transfer = BackupTransfer(manager, scope, openInput = { input() }, openOutput = { output() }, suggestedMode = { suggestedMode })
    }

    @After
    fun tearDown() {
        // Waits for the work in the scope to end, so that none of it fails on the files the test leaves behind (smart-sunrise#77).
        runBlocking { scope.coroutineContext.job.cancelAndJoin() }
        alarmDatabase.close()
        templateDatabase.close()
    }

    /** The state once the work at hand is over. */
    private suspend fun settled(): BackupState = withTimeout(10_000) { transfer.state.first { it !is BackupState.Working } }

    private suspend fun names() = alarms.alarms.first().map { it.name }.sorted()

    private suspend fun addAlarm(name: String) = controller.create(Alarm(name = name, time = LocalTime.of(7, 0), enabled = true))

    private suspend fun exported() {
        transfer.export(file)
        assertEquals(BackupState.Finished(BackupOutcome.Exported), settled())
        transfer.close()
        assertEquals(BackupState.Idle, transfer.state.value)
    }

    @Test
    fun `a file is read first and only taken over after the choice`() = runBlocking {
        addAlarm("Work")
        exported()
        addAlarm("New")

        transfer.open(file)

        val choosing = settled() as BackupState.Choosing
        assertEquals(1, choosing.backup.preview.alarmCount)
        assertEquals(2, choosing.ownAlarmCount)
        assertEquals(listOf("New", "Work"), names())

        transfer.import(ImportMode.REPLACE)

        assertEquals(BackupState.Finished(BackupOutcome.Imported(alarms = 1, templates = 0)), settled())
        assertEquals(listOf("Work"), names())
    }

    @Test
    fun `the choice already tells of a one-time alarm that is over`() = runBlocking {
        val alarm = """{"minuteOfDay": 400, "repeatDaysMask": 0, "enabled": true}"""
        val text = """{"format": "${BackupJson.FORMAT}", "version": 1, "createdAt": "2026-01-02T03:00:00Z", "alarms": [$alarm]}"""
        input = { text.byteInputStream() }

        transfer.open(file)

        val preview = (settled() as BackupState.Choosing).backup.preview
        assertEquals(1, preview.passedAlarms)
        assertEquals(0, preview.unreadableAlarms)
    }

    private suspend fun suggestedFor(templates: String): ImportMode {
        input = { """{"format": "${BackupJson.FORMAT}", "version": 1, "templates": [$templates]}""".byteInputStream() }
        transfer.open(file)
        return (settled() as BackupState.Choosing).suggestedMode.also { transfer.close() }
    }

    @Test
    fun `only the templates are suggested when they are missing and the file holds some`() = runBlocking {
        assertEquals(ImportMode.ADD, suggestedFor("""{"minuteOfDay": 400}"""))

        suggestedMode = ImportMode.TEMPLATES

        assertEquals(ImportMode.TEMPLATES, suggestedFor("""{"minuteOfDay": 400}"""))
        assertEquals(ImportMode.ADD, suggestedFor(""))
    }

    @Test
    fun `importing only the templates tells how many are new`() = runBlocking {
        input = { """{"format": "${BackupJson.FORMAT}", "version": 1, "alarms": [{"minuteOfDay": 400}], "templates": [{"minuteOfDay": 400}]}""".byteInputStream() }

        listOf(BackupOutcome.TemplatesImported(added = 1, known = 0), BackupOutcome.TemplatesImported(added = 0, known = 1)).forEach { outcome ->
            transfer.open(file)
            settled()
            transfer.import(ImportMode.TEMPLATES)
            assertEquals(BackupState.Finished(outcome), settled())
            transfer.close()
        }
        assertEquals(emptyList<String>(), names())
    }

    @Test
    fun `cancelling the choice changes nothing, and the import then has nothing to take over`() = runBlocking {
        addAlarm("Work")
        exported()
        transfer.open(file)
        settled()

        transfer.close()
        transfer.import(ImportMode.REPLACE)

        assertEquals(BackupState.Idle, transfer.state.value)
        assertEquals(listOf("Work"), names())
    }

    @Test
    fun `work in progress cannot be closed, and nothing else starts meanwhile`() = runBlocking {
        addAlarm("Work")
        exported()
        val bytes = written.toByteArray()
        val gate = CountDownLatch(1)
        input = {
            gate.await()
            bytes.inputStream()
        }

        transfer.open(file)
        transfer.close()
        transfer.export(file)

        assertEquals(BackupState.Working(BackupWork.READING), transfer.state.value)
        gate.countDown()
        assertTrue(settled() is BackupState.Choosing)
        // The export would have written a second time.
        assertArrayEquals(bytes, written.toByteArray())
    }

    @Test
    fun `a file that cannot be opened or used is reported`() = runBlocking {
        val cases = listOf<Pair<() -> InputStream?, BackupReadError>>(
            { null } to BackupReadError.UNREADABLE,
            { throw SecurityException("no access") } to BackupReadError.UNREADABLE,
            { throw IllegalStateException("provider gone") } to BackupReadError.UNREADABLE,
            { "{".byteInputStream() } to BackupReadError.NOT_JSON,
        )

        cases.forEach { (open, error) ->
            input = open
            transfer.open(file)
            assertEquals(BackupState.Finished(BackupOutcome.NotReadable(error)), settled())
            transfer.close()
        }
    }

    @Test
    fun `a target that cannot be written is reported`() = runBlocking {
        listOf<() -> OutputStream?>({ null }, { throw SecurityException("no access") }).forEach { open ->
            output = open
            transfer.export(file)
            assertEquals(BackupState.Finished(BackupOutcome.ExportFailed), settled())
            transfer.close()
        }
    }

    @Test
    fun `a running alarm refuses the import`() = runBlocking {
        addAlarm("Work")
        exported()
        transfer.open(file)
        settled()
        isRunActive = true

        transfer.import(ImportMode.REPLACE)

        assertEquals(BackupState.Finished(BackupOutcome.RunActive), settled())
        assertEquals(listOf("Work"), names())
    }

    @Test
    fun `a failing database during the import is reported instead of ending the app`() = runBlocking {
        addAlarm("Work")
        exported()
        transfer.open(file)
        settled()
        alarmDatabase.openHelper.writableDatabase.execSQL("DROP TABLE alarms")

        transfer.import(ImportMode.ADD)

        assertEquals(BackupState.Finished(BackupOutcome.ImportFailed), settled())
    }
}
