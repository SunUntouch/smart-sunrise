package de.sununtouch.smartsunrise.data

import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.AppContainer
import de.sununtouch.smartsunrise.SmartSunriseApplication
import de.sununtouch.smartsunrise.domain.Alarm
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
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
    private fun startedApp() = AppContainer(OwnStorage(ApplicationProvider.getApplicationContext<SmartSunriseApplication>(), folder.root))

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
    }
}
