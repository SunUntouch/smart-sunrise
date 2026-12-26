package de.sununtouch.smartsunrise.backup

import android.app.Application
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.alarm.AlarmController
import de.sununtouch.smartsunrise.alarm.AlarmScheduler
import de.sununtouch.smartsunrise.data.AlarmDao
import de.sununtouch.smartsunrise.data.AlarmDatabase
import de.sununtouch.smartsunrise.data.AlarmEntity
import de.sununtouch.smartsunrise.data.AlarmRepository
import de.sununtouch.smartsunrise.data.SettingsRepository
import de.sununtouch.smartsunrise.data.TemplateDatabase
import de.sununtouch.smartsunrise.data.TemplateRepository
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.AutoExport
import de.sununtouch.smartsunrise.domain.ScheduledRun
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.util.Collections

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class AutoExporterTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val folders = FakeFolders()
    private val shown: MutableList<Boolean> = Collections.synchronizedList(mutableListOf())
    private var now = Instant.parse("2026-12-17T11:00:00Z")
    private var isPaused = false

    /** Runs before the templates are read. */
    private var onRead: () -> Unit = {}
    private lateinit var alarmDatabase: AlarmDatabase
    private lateinit var templateDatabase: TemplateDatabase
    private lateinit var alarms: AlarmRepository
    private lateinit var templates: TemplateRepository
    private lateinit var settings: SettingsRepository
    private lateinit var exporter: AutoExporter

    private object NoScheduler : AlarmScheduler {
        override fun schedule(run: ScheduledRun) = Unit

        override fun cancel(alarmId: Long) = Unit
    }

    private inner class ReadingDao(private val real: AlarmDao) : AlarmDao by real {
        override fun observeAll(): Flow<List<AlarmEntity>> = real.observeAll().onStart { onRead() }
    }

    /** Folders in memory, with the access of the app to them. */
    private class FakeFolders : ExportFolders {
        val files: MutableMap<String, ByteArray> = Collections.synchronizedMap(linkedMapOf())
        val kept: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())
        var writeError: Exception? = null
        var onWrite: () -> Unit = {}
        var deleteError: Exception? = null
        var canKeepAccess = true

        override fun keepAccess(folder: String) {
            if (!canKeepAccess) throw SecurityException("No access")
            kept += folder
        }

        override fun releaseAccess(folder: String) {
            kept -= folder
        }

        override fun nameOf(folder: String) = folder.substringAfterLast('/')

        override fun isIn(folder: String, file: String) = file.startsWith("$folder/")

        override fun create(folder: String, name: String): String {
            if (folder !in kept) throw SecurityException("No access")
            return "$folder/$name".also { files[it] = ByteArray(0) }
        }

        override fun write(file: String, bytes: ByteArray) {
            onWrite()
            writeError?.let { throw it }
            files[file] = bytes
        }

        override fun delete(file: String) {
            deleteError?.let { throw it }
            files.remove(file) ?: throw IllegalArgumentException("No such file")
        }
    }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        alarmDatabase = Room.inMemoryDatabaseBuilder(context, AlarmDatabase::class.java).build()
        templateDatabase = Room.inMemoryDatabaseBuilder(context, TemplateDatabase::class.java).build()
        alarms = AlarmRepository(alarmDatabase.alarmDao())
        templates = TemplateRepository(ReadingDao(templateDatabase.alarmDao()))
        val settingsFile = folder.newFile("settings.preferences_pb").also { it.delete() }
        settings = SettingsRepository(PreferenceDataStoreFactory.create(scope = scope) { settingsFile })
        val manager = BackupManager(
            alarmRepository = alarms,
            templateRepository = templates,
            settingsRepository = settings,
            alarmController = AlarmController(alarms, NoScheduler),
            restoreMark = RestoreMark(File(folder.root, "restore.running")),
            appVersion = "1.0.0",
            isRunActive = { false },
        )
        exporter = AutoExporter(manager, settings, folders, scope, showFailure = { shown += it }, now = { now }, zone = { ZoneId.of("Europe/Berlin") }, isPaused = { isPaused })
    }

    @After
    fun tearDown() {
        runBlocking { scope.coroutineContext.job.cancelAndJoin() }
        alarmDatabase.close()
        templateDatabase.close()
    }

    /** Waits for the stored state, as choosing and turning off work in the background. */
    private suspend fun awaitState(condition: (AutoExport) -> Boolean): AutoExport =
        withTimeout(10_000) { settings.settings.first { condition(it.autoExport) }.autoExport }

    private suspend fun chooseAndWait(folder: String) {
        exporter.choose(folder)
        awaitState { it.folder == folder && (it.lastSavedAt != null || it.hasFailed) }
    }

    private suspend fun awaitTrue(condition: () -> Boolean) = withTimeout(10_000) { while (!condition()) delay(5) }

    private suspend fun exportFor(days: Int) = repeat(days) {
        now += Duration.ofDays(1)
        exporter.exportIfDue()
    }

    @Test
    fun `choosing a folder writes a first backup that can be read`() = runBlocking {
        alarms.add(Alarm(name = "Work", time = LocalTime.of(6, 45)))

        chooseAndWait(CLOUD)

        val state = settings.settings.first().autoExport
        assertEquals(AutoExport(CLOUD, "cloud", lastSavedAt = now), state)
        val (name, bytes) = folders.files.entries.single()
        assertEquals("$CLOUD/smart-sunrise-auto-2026-12-17_12-00-00.json", name)
        val read = BackupJson.read(bytes.inputStream()) as BackupReadResult.Success
        assertEquals(listOf("Work"), read.backup.alarms.map { it.name })
    }

    @Test
    fun `nothing is written while it is off`() = runBlocking {
        exporter.exportIfDue()

        assertTrue(folders.files.isEmpty())
    }

    @Test
    fun `a second call on the same day writes nothing, also at the same moment`() = runBlocking {
        chooseAndWait(CLOUD)
        now += Duration.ofDays(1)

        List(5) { async(Dispatchers.IO) { exporter.exportIfDue() } }.awaitAll()

        assertEquals(2, folders.files.size)
    }

    @Test
    fun `only the last seven files stay`() = runBlocking {
        chooseAndWait(CLOUD)

        exportFor(days = 9)

        assertEquals((20..26).map { "$CLOUD/smart-sunrise-auto-2026-12-${it}_12-00-00.json" }, folders.files.keys.toList())
        assertEquals(folders.files.keys.toList(), settings.autoExportFiles())
    }

    private fun backupIn(file: String) = (BackupJson.read(folders.files.getValue(file).inputStream()) as BackupReadResult.Success).backup

    private fun alarmsIn(file: String) = backupIn(file).alarms.map { it.name }

    @Test
    fun `backups without alarms never push out the last one with alarms`() = runBlocking {
        val id = alarms.add(Alarm(name = "Work", time = LocalTime.of(6, 45)))
        chooseAndWait(CLOUD)
        exportFor(days = 6)
        val lastGood = folders.files.keys.last()

        alarms.delete(id)
        exportFor(days = 20)

        assertEquals(listOf("Work"), alarmsIn(lastGood))
        assertEquals(lastGood, exporter.lastWithAlarms())
        assertEquals("the good one and the last seven", 8, folders.files.size)

        alarms.add(Alarm(name = "New", time = LocalTime.of(7, 0)))
        exportFor(days = 1)
        assertFalse("a newer one with alarms takes its place", lastGood in folders.files)
        assertEquals(7, folders.files.size)
    }

    @Test
    fun `an open loss of the alarms leaves the folder alone`() = runBlocking {
        chooseAndWait(CLOUD)
        exportFor(days = 6)
        val before = folders.files.keys.toList()

        isPaused = true
        exportFor(days = 10)
        assertEquals(before, folders.files.keys.toList())
        assertFalse(settings.settings.first().autoExport.hasFailed)

        isPaused = false
        exporter.exportIfDue()
        assertEquals(before.drop(1), folders.files.keys.toList().dropLast(1))
    }

    @Test
    fun `a loss that the backup itself finds pushes out nothing, and the last one before it is offered`() = runBlocking {
        templates.add(Alarm(name = "Early shift", time = LocalTime.of(5, 0)))
        chooseAndWait(CLOUD)
        exportFor(days = 6)
        val before = folders.files.keys.toList()

        // What reading a damaged file does: an empty one takes its place, and the loss is open.
        onRead = {
            templateDatabase.clearAllTables()
            isPaused = true
        }
        exportFor(days = 10)

        assertEquals(before, folders.files.keys.toList())
        assertEquals(before.last(), exporter.last())
        assertEquals(listOf("Early shift"), backupIn(before.last()).templates.map { it.name })
    }

    @Test
    fun `there is no backup to restore while the daily backup is off`() = runBlocking {
        assertEquals(null, exporter.lastWithAlarms())
        assertEquals(null, exporter.last())
        alarms.add(Alarm(name = "Work", time = LocalTime.of(6, 45)))
        chooseAndWait(CLOUD)
        assertEquals(folders.files.keys.single(), exporter.lastWithAlarms())

        exporter.turnOff()
        awaitState { !it.isOn }

        assertEquals(null, exporter.lastWithAlarms())
        assertEquals(null, exporter.last())
    }

    @Test
    fun `a file left unfinished by the end of the process goes with the next backup`() = runBlocking {
        chooseAndWait(CLOUD)
        val good = folders.files.keys.single()
        // What the process leaves behind when it ends between creating and finishing the file.
        val unfinished = folders.create(CLOUD, "unfinished.json")
        settings.setAutoExportUnfinished(unfinished)

        exportFor(days = 1)

        assertFalse(unfinished in folders.files)
        assertTrue(good in folders.files)
        assertEquals(2, folders.files.size)
        assertEquals(null, settings.autoExportUnfinished())
    }

    @Test
    fun `the address of a file is stored before its content is written`() = runBlocking {
        chooseAndWait(CLOUD)
        var storedWhileWriting: String? = null
        folders.onWrite = { storedWhileWriting = runBlocking { settings.autoExportUnfinished() } }

        exportFor(days = 1)

        assertEquals(folders.files.keys.last(), storedWhileWriting)
        assertEquals(null, settings.autoExportUnfinished())
    }

    @Test
    fun `an unfinished file that is gone already does not hold up the backup`() = runBlocking {
        chooseAndWait(CLOUD)
        settings.setAutoExportUnfinished("$CLOUD/gone.json")

        exportFor(days = 1)

        assertEquals(2, folders.files.size)
        assertFalse(settings.settings.first().autoExport.hasFailed)
        assertEquals(null, settings.autoExportUnfinished())
    }

    @Test
    fun `files that the app did not write stay`() = runBlocking {
        val foreign = "$CLOUD/smart-sunrise-auto-2026-01-01_12-00-00.json"
        folders.files[foreign] = ByteArray(1)
        chooseAndWait(CLOUD)

        exportFor(days = 9)

        assertEquals(8, folders.files.size)
        assertTrue(foreign in folders.files)
    }

    @Test
    fun `a failure deletes nothing, shows, and the next call tries again`() = runBlocking {
        chooseAndWait(CLOUD)
        exportFor(days = 6)
        val before = folders.files.keys.toList()
        val lastSavedAt = now

        val failedSince = now + Duration.ofDays(1)
        for (error in listOf(IOException("Full"), SecurityException("Folder gone"))) {
            folders.writeError = error
            exportFor(days = 1)
            assertEquals(before, folders.files.keys.toList())
            assertEquals(AutoExport(CLOUD, "cloud", lastSavedAt, failedSince), settings.settings.first().autoExport)
        }

        folders.writeError = null
        exporter.exportIfDue()

        assertEquals(7, folders.files.size)
        assertEquals(AutoExport(CLOUD, "cloud", now), settings.settings.first().autoExport)
    }

    @Test
    fun `days of failures show one notification, which goes with the next backup`() = runBlocking {
        chooseAndWait(CLOUD)
        folders.writeError = IOException("Full")

        exportFor(days = 3)
        assertFalse(true in shown)
        exportFor(days = 4)
        assertEquals(1, shown.count { it })
        assertTrue(shown.last())

        folders.writeError = null
        exportFor(days = 1)
        assertFalse(shown.last())

        // New failures count from their own start.
        folders.writeError = IOException("Full")
        exportFor(days = 3)
        assertEquals(1, shown.count { it })
        exportFor(days = 1)
        assertEquals(2, shown.count { it })
    }

    @Test
    fun `turning off takes the notification away`() = runBlocking {
        chooseAndWait(CLOUD)
        folders.writeError = IOException("Full")
        exportFor(days = 4)
        assertTrue(shown.last())

        exporter.turnOff()

        awaitTrue { !shown.last() }
    }

    @Test
    fun `an old file that cannot be deleted does not spoil the backup`() = runBlocking {
        chooseAndWait(CLOUD)
        exportFor(days = 6)
        folders.deleteError = IllegalArgumentException("Deleted by the user")

        exportFor(days = 1)

        assertFalse(settings.settings.first().autoExport.hasFailed)
        assertEquals(7, settings.autoExportFiles().size)
    }

    @Test
    fun `another folder gets its own files, and the old one keeps its files but not the access`() = runBlocking {
        chooseAndWait(CLOUD)

        chooseAndWait(CARD)
        exportFor(days = 8)

        assertEquals(1, folders.files.keys.count { it.startsWith(CLOUD) })
        assertEquals(7, folders.files.keys.count { it.startsWith(CARD) })
        assertEquals(setOf(CARD), folders.kept)
    }

    @Test
    fun `turning off gives the access back, and the same folder goes on with its files`() = runBlocking {
        chooseAndWait(CLOUD)
        exportFor(days = 6)

        exporter.turnOff()
        assertEquals(AutoExport(), awaitState { !it.isOn })
        awaitTrue { folders.kept.isEmpty() }
        exportFor(days = 1)
        assertEquals(7, folders.files.size)

        val oldest = folders.files.keys.first()
        chooseAndWait(CLOUD)
        // The old file only goes once the new one is stored.
        awaitTrue { oldest !in folders.files }
        assertEquals(7, folders.files.size)
    }

    @Test
    fun `a folder whose access cannot be kept shows as failed`() = runBlocking {
        folders.canKeepAccess = false

        chooseAndWait(CLOUD)

        assertTrue(settings.settings.first().autoExport.hasFailed)
        assertTrue(folders.files.isEmpty())
    }

    @Test
    fun `the job of the system is always told about the end`() = runBlocking {
        chooseAndWait(CLOUD)
        now += Duration.ofDays(1)
        folders.writeError = IOException("Full")
        val finished = CompletableDeferred<Unit>()

        exporter.runJob { finished.complete(Unit) }

        withTimeout(10_000) { finished.await() }
        assertTrue(settings.settings.first().autoExport.hasFailed)
    }

    private companion object {
        const val CLOUD = "content://documents/tree/cloud"
        const val CARD = "content://documents/tree/card"
    }
}
