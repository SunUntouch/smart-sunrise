package de.sununtouch.smartsunrise.ui.settings

import android.app.Application
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import de.sununtouch.smartsunrise.data.RemotePermissionsRepository
import de.sununtouch.smartsunrise.data.SettingsRepository
import de.sununtouch.smartsunrise.data.createRemotePermissionsStore
import de.sununtouch.smartsunrise.domain.AppSettings
import de.sununtouch.smartsunrise.domain.GuardWindow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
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

/**
 * The page "Remote control" writes its switches and its slider into the real [SettingsRepository], and the slider steps
 * and the warning follow the [GuardWindow] (smart-sunrise#85).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class RemoteControlSettingsModelTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.IO + Job())
    private lateinit var repository: SettingsRepository
    private lateinit var model: RemoteControlSettingsModel

    @Before
    fun setUp() {
        val dataStore = PreferenceDataStoreFactory.create(scope = scope) {
            folder.newFile("settings.preferences_pb").also { it.delete() }
        }
        val permissions = createRemotePermissionsStore(folder.root.resolve("remote-permissions.preferences_pb"), dataStore, scope) { false }
        repository = SettingsRepository(dataStore, remotePermissions = RemotePermissionsRepository(permissions))
        // Each change runs to its end before the test reads the settings.
        model = RemoteControlSettingsModel { change -> runBlocking { repository.change() } }
    }

    @After
    fun tearDown() {
        runBlocking { scope.coroutineContext.job.cancelAndJoin() }
    }

    private fun settings(): AppSettings = runBlocking { repository.settings.first() }

    @Test
    fun `everything starts switched off with a guard window of 12 hours`() {
        val settings = settings()
        (1..4).forEach { assertFalse("group $it", settings.isRemoteGroupEnabled(it)) }
        assertEquals(12, settings.remoteGuardHours)
        assertFalse(GuardSteps.showsWarning(settings.remoteGuardHours))
    }

    @Test
    fun `each switch writes its own group and only that one`() {
        (1..4).forEach { group ->
            model.setGroupEnabled(group, true)
            val settings = settings()
            (1..4).forEach { assertEquals("group $it after switching $group", it <= group, settings.isRemoteGroupEnabled(it)) }
        }
        model.setGroupEnabled(2, false)
        assertFalse(settings().remoteGroup2Enabled)
        assertTrue(settings().remoteGroup3Enabled)
    }

    @Test
    fun `the slider has the steps off and 2 to 24 hours`() {
        assertEquals(listOf(0) + (2..24), GuardSteps.hours)
        assertEquals(0..23, GuardSteps.indices)
        assertEquals(0, GuardSteps.indexOf(GuardWindow.OFF))
        assertEquals(1, GuardSteps.indexOf(2))
        assertEquals(23, GuardSteps.indexOf(24))
        assertEquals(GuardSteps.indexOf(GuardWindow.DEFAULT_HOURS), GuardSteps.indexOf(1))
        assertEquals(0, GuardSteps.hoursAt(-5))
        assertEquals(24, GuardSteps.hoursAt(99))
    }

    @Test
    fun `every slider step is written as its hours, off included`() {
        GuardSteps.indices.forEach { index ->
            model.setGuardStep(index)
            assertEquals(GuardSteps.hours[index], settings().remoteGuardHours)
        }
        model.setGuardStep(0)
        assertEquals(GuardWindow.OFF, settings().remoteGuardHours)
    }

    @Test
    fun `the warning shows at off and only there`() {
        model.setGuardStep(0)
        assertTrue(GuardSteps.showsWarning(settings().remoteGuardHours))
        GuardSteps.hours.drop(1).forEach { assertFalse("$it h", GuardSteps.showsWarning(it)) }
    }

    @Test
    fun `the bridge can open this page with names that never change`() {
        // The bridge app sends exactly these to MainActivity (smart-sunrise#102); a rename here would break it silently.
        assertEquals("open_route", de.sununtouch.smartsunrise.MainActivity.EXTRA_OPEN_ROUTE)
        assertEquals("remote", de.sununtouch.smartsunrise.domain.SettingsPage.REMOTE_CONTROL.key)
    }
}
