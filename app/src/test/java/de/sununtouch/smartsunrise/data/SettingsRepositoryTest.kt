package de.sununtouch.smartsunrise.data

import android.app.Application
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import de.sununtouch.smartsunrise.BuildConfig
import de.sununtouch.smartsunrise.domain.AppSettings
import de.sununtouch.smartsunrise.domain.ExternalRequests
import de.sununtouch.smartsunrise.domain.ThemeMode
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Robolectric for Build.VERSION.SDK_INT alone: a plain JVM test reports 0, DataStore then replaces its file with
// File.renameTo, and on Windows that does not overwrite a file with every JDK (fails with 23, works with 25) (#42).
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class SettingsRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.IO + Job())
    private lateinit var repository: SettingsRepository

    @Before
    fun setUp() {
        val dataStore = PreferenceDataStoreFactory.create(scope = scope) {
            folder.newFile("settings.preferences_pb").also { it.delete() }
        }
        repository = SettingsRepository(dataStore)
    }

    @After
    fun tearDown() {
        // Waits for the work in the scope to end, so that none of it fails on the files the test leaves behind (smart-sunrise#77).
        runBlocking { scope.coroutineContext.job.cancelAndJoin() }
    }

    @Test
    fun `unset values fall back to the defaults`() = runTest {
        assertEquals(AppSettings(), repository.settings.first())
    }

    @Test
    fun `the file log defaults to the build type`() = runTest {
        assertEquals(BuildConfig.DEBUG, repository.settings.first().fileLoggingEnabled)
    }

    @Test
    fun `a stored file log choice wins over the default`() = runTest {
        repository.setFileLoggingEnabled(!BuildConfig.DEBUG)
        assertEquals(!BuildConfig.DEBUG, repository.settings.first().fileLoggingEnabled)
    }

    @Test
    fun `changed values are stored`() = runTest {
        repository.setThemeMode(ThemeMode.DARK)
        repository.setBrightnessSteps(20)
        repository.setFileLoggingEnabled(false)
        repository.setAlarmLiveUpdate(true)
        repository.setDarkStart(true)

        assertEquals(
            AppSettings(
                themeMode = ThemeMode.DARK,
                brightnessSteps = 20,
                fileLoggingEnabled = false,
                alarmLiveUpdate = true,
                darkStart = true,
            ),
            repository.settings.first(),
        )
    }

    @Test
    fun `the tutorial counts as done once finished`() = runTest {
        repository.setTutorialDone(true)

        assertEquals(true, repository.settings.first().tutorialDone)
    }

    @Test
    fun `an install from before the tutorial does not see it after an update`() = runTest {
        repository.setSimpleEditor(true)

        assertEquals(true, repository.settings.first().tutorialDone)
    }

    @Test
    fun `a tutorial started again from the settings counts as not done`() = runTest {
        repository.setSimpleEditor(false)
        repository.setTutorialDone(false)

        assertEquals(false, repository.settings.first().tutorialDone)
    }

    @Test
    fun `the theme color is stored and can return to the system colors`() = runTest {
        repository.setThemeColor(0xFF112233.toInt())
        assertEquals(0xFF112233.toInt(), repository.settings.first().themeColor)

        repository.setThemeColor(null)
        assertEquals(null, repository.settings.first().themeColor)
    }

    @Test
    fun `brightness steps are limited to the allowed range`() = runTest {
        repository.setBrightnessSteps(1)
        assertEquals(5, repository.settings.first().brightnessSteps)

        repository.setBrightnessSteps(1000)
        assertEquals(100, repository.settings.first().brightnessSteps)
    }

    @Test
    fun `a debug build answers no requests of other apps by default, a release build all`() = runTest {
        assertEquals(ExternalRequests(), defaultExternalRequests(isDebugBuild = false))
        val release = ExternalRequests()
        assertEquals(listOf(true, true, true, true), listOf(release.setsAlarms, release.setsTimers, release.shows, release.stopsRinging))

        val debug = SettingsRepository(
            PreferenceDataStoreFactory.create(scope = scope) { folder.newFile("debug.preferences_pb").also { it.delete() } },
            defaultExternalRequests(isDebugBuild = true),
        )
        val requests = debug.settings.first().externalRequests
        assertEquals(listOf(false, false, false, false), listOf(requests.setsAlarms, requests.setsTimers, requests.shows, requests.stopsRinging))
        assertEquals(true, requests.alarmsWithLight)
        assertEquals(true, requests.skipsEditor)

        debug.setExternalRequests(requests.copy(setsAlarms = true))
        assertEquals(true, debug.settings.first().externalRequests.setsAlarms)
    }
}
