package de.sununtouch.smartsunrise.data

import android.content.Context
import android.content.ContextWrapper
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.net.Uri
import androidx.room.Room
import androidx.room.RoomDatabase.JournalMode
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.AppContainer
import de.sununtouch.smartsunrise.SmartSunriseApplication
import de.sununtouch.smartsunrise.backup.BackupJson
import de.sununtouch.smartsunrise.backup.BackupReadResult
import de.sununtouch.smartsunrise.backup.BackupState
import de.sununtouch.smartsunrise.backup.ImportMode
import de.sununtouch.smartsunrise.domain.Alarm
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalTime

/** A damaged database file keeps a copy and tells about the lost alarms (smart-sunrise#151), with the real wiring of the app. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DamagedDatabaseTest {

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var alarmFile: File
    private lateinit var templateFile: File

    @Before
    fun setUp() {
        alarmFile = File(folder.root, "alarms.db")
        templateFile = File(folder.root, "templates.db")
    }

    /** The app after a start of its process, with all of its files in [folder]. */
    private fun startedApp(storage: File = folder.root) =
        AppContainer(OwnStorage(ApplicationProvider.getApplicationContext<SmartSunriseApplication>(), storage))

    private class OwnStorage(base: Context, private val storage: File) : ContextWrapper(base) {
        override fun getApplicationContext(): Context = this

        override fun createDeviceProtectedStorageContext(): Context = this

        override fun getFilesDir(): File = storage

        override fun getDatabasePath(name: String): File = File(storage, File(name).name)
    }

    private val garbage = ByteArray(8192) { (it * 31).toByte() }

    private suspend fun AppContainer.addAlarm() = alarmRepository.add(Alarm(name = "Work", time = LocalTime.of(6, 45), enabled = true))

    @Test
    fun `a new and a healthy database are no loss`() = runBlocking {
        val app = startedApp()
        app.addAlarm()

        assertEquals(1, app.alarmRepository.alarms.first().size)
        assertFalse(app.alarmLoss.isOpen.value)
        assertFalse(corruptDatabaseCopy(alarmFile).exists())
    }

    @Test
    fun `a damaged database is kept as a copy, reported, and replaced by one that works`() = runBlocking {
        alarmFile.writeBytes(garbage)
        val app = startedApp()

        assertEquals(emptyList<Alarm>(), app.alarmRepository.alarms.first())

        assertArrayEquals(garbage, corruptDatabaseCopy(alarmFile).readBytes())
        assertTrue(app.alarmLoss.isOpen.value)
        assertTrue(app.alarmLoss.isNew)
        app.addAlarm()
        assertEquals(1, app.alarmRepository.alarms.first().size)
    }

    @Test
    fun `the loss stays open over a restart until it is settled`() = runBlocking {
        alarmFile.writeBytes(garbage)
        startedApp().alarmRepository.alarms.first()

        val restarted = startedApp()
        assertTrue(restarted.alarmLoss.isOpen.value)
        assertFalse(restarted.alarmLoss.isNew)

        restarted.alarmLoss.close()
        assertFalse(restarted.alarmLoss.isOpen.value)
        assertFalse(startedApp().alarmLoss.isOpen.value)
    }

    @Test
    fun `a run planned before the loss counts as unreadable until the loss is settled`() = runBlocking {
        alarmFile.writeBytes(garbage)
        val app = startedApp()

        assertEquals(RingingAlarm(null, isUnreadable = true), app.alarmRepository.readForRinging(PLANNED_BEFORE))

        app.alarmLoss.close()
        assertEquals(RingingAlarm(null, isUnreadable = false), app.alarmRepository.readForRinging(PLANNED_BEFORE))
    }

    @Test
    fun `an alarm deleted by the user does not count as lost`() = runBlocking {
        alarmFile.writeBytes(garbage)
        val app = startedApp()
        val id = app.addAlarm()

        app.alarmRepository.delete(id)

        assertEquals(RingingAlarm(null, isUnreadable = false), app.alarmRepository.readForRinging(id))
    }

    private suspend fun AppContainer.saveTemplate() = templateRepository.add(Alarm(name = "Early shift", time = LocalTime.of(5, 0)))

    @Test
    fun `new and healthy templates are no loss, also when they are empty`() = runBlocking {
        assertEquals(emptyList<Alarm>(), startedApp().templateRepository.templates.first())
        val app = startedApp()
        app.saveTemplate()

        assertEquals(1, app.templateRepository.templates.first().size)
        assertFalse(app.templateLoss.isOpen.value)
        assertFalse(corruptDatabaseCopy(templateFile).exists())
    }

    @Test
    fun `lost templates are told once they are read, and over a restart until it is settled`() = runBlocking {
        templateFile.writeBytes(garbage)
        val app = startedApp()
        app.alarmRepository.alarms.first()
        assertFalse("nobody has looked yet", app.templateLoss.isOpen.value)

        app.templateRepository.templates.first()
        assertTrue(app.templateLoss.isOpen.value)
        app.saveTemplate()

        val restarted = startedApp()
        assertTrue(restarted.templateLoss.isOpen.value)
        restarted.templateLoss.close()
        assertFalse(startedApp().templateLoss.isOpen.value)
    }

    @Test
    fun `a file that opens but whose templates are damaged is told at the next start`() = runBlocking {
        val context = OwnStorage(ApplicationProvider.getApplicationContext<SmartSunriseApplication>(), folder.root)
        val database = Room.databaseBuilder(context, TemplateDatabase::class.java, "templates.db").setJournalMode(JournalMode.TRUNCATE).build()
        TemplateRepository(database.alarmDao()).add(Alarm(name = "Early shift", time = LocalTime.of(5, 0)))
        val tablePage = database.openHelper.readableDatabase.query("SELECT rootpage FROM sqlite_master WHERE name = 'alarms'").use {
            it.moveToFirst()
            it.getInt(0)
        }
        database.close()
        val bytes = templateFile.readBytes()
        // Only the page of the table, so that opening the file goes well and reading the templates does not.
        garbage.copyInto(bytes, destinationOffset = (tablePage - 1) * PAGE_BYTES, endIndex = PAGE_BYTES)
        templateFile.writeBytes(bytes)

        // Room cannot go on with the closed file, so this process gets nothing more from it.
        assertThrows(SQLiteDatabaseCorruptException::class.java) { runBlocking { startedApp().templateRepository.templates.first() } }

        val restarted = startedApp()
        assertTrue(restarted.templateLoss.isOpen.value)
        assertEquals(emptyList<Alarm>(), restarted.templateRepository.templates.first())
    }

    @Test
    fun `the daily backup pauses until the loss of the templates is settled`() = runBlocking {
        val app = startedApp()
        // There is no such folder, so every attempt to write into it shows as failed.
        app.settingsRepository.setAutoExportFolder("content://nobody/tree/folder", "Folder")
        app.templateLoss.report()

        app.autoExporter.exportIfDue()
        assertFalse(app.settingsRepository.settings.first().autoExport.hasFailed)

        app.templateLoss.close()
        app.autoExporter.exportIfDue()
        assertTrue(app.settingsRepository.settings.first().autoExport.hasFailed)
    }

    @Test
    fun `restoring suggests only the templates while only they are lost`() = runBlocking {
        val app = startedApp()
        app.saveTemplate()
        val file = File(folder.root, "backup.json").apply { writeBytes(app.backupManager.export().bytes) }
        suspend fun suggested(): ImportMode {
            app.backupTransfer.open(Uri.fromFile(file))
            val choosing = withTimeout(10_000) { app.backupTransfer.state.first { it !is BackupState.Working } } as BackupState.Choosing
            app.backupTransfer.close()
            return choosing.suggestedMode
        }

        assertEquals(ImportMode.ADD, suggested())
        app.templateLoss.report()
        assertEquals(ImportMode.TEMPLATES, suggested())
        app.alarmLoss.report()
        assertEquals("the alarms are needed as well", ImportMode.ADD, suggested())
    }

    @Test
    fun `a backup finds the lost templates, and restoring them settles the loss of only them`() = runBlocking {
        val good = startedApp().run {
            addAlarm()
            saveTemplate()
            backupManager.export().bytes
        }
        val file = (BackupJson.read(good.inputStream()) as BackupReadResult.Success).backup
        File(folder.root, "damaged").mkdir()
        alarmFile = File(folder.root, "damaged/alarms.db").apply { writeBytes(garbage) }
        templateFile = File(folder.root, "damaged/templates.db").apply { writeBytes(garbage) }
        val app = startedApp(File(folder.root, "damaged"))
        app.backupManager.export()
        assertTrue(app.templateLoss.isOpen.value)

        app.backupManager.import(file, ImportMode.TEMPLATES)

        assertEquals(listOf("Early shift"), app.templateRepository.templates.first().map { it.name })
        assertFalse(app.templateLoss.isOpen.value)
        assertTrue("the alarms are still gone", app.alarmLoss.isOpen.value)
        assertEquals(emptyList<Alarm>(), app.alarmRepository.alarms.first())
    }

    @Test
    fun `damaged templates are kept as a copy and are no loss of alarms`() = runBlocking {
        templateFile.writeBytes(garbage)
        val app = startedApp()

        assertEquals(emptyList<Alarm>(), app.templateRepository.templates.first())

        assertArrayEquals(garbage, corruptDatabaseCopy(templateFile).readBytes())
        assertFalse(app.alarmLoss.isOpen.value)
    }

    private companion object {
        const val PLANNED_BEFORE = 77L
        const val PAGE_BYTES = 4096
    }
}
