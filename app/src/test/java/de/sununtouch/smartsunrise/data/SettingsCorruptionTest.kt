package de.sununtouch.smartsunrise.data

import android.app.Application
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import de.sununtouch.smartsunrise.domain.AppSettings
import de.sununtouch.smartsunrise.domain.ThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.time.DateTimeException

/**
 * A damaged settings file and one that cannot be read for a while (smart-sunrise#75). Robolectric for the same reason as
 * in [SettingsRepositoryTest].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class SettingsCorruptionTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val scopes = mutableListOf<CoroutineScope>()
    private val file: File by lazy { File(folder.root, "datastore/settings.preferences_pb") }

    @After
    fun tearDown() = runBlocking {
        scopes.forEach { it.coroutineContext.job.cancelAndJoin() }
    }

    /** A new DataStore on [file], set up as in the app; the one before has to be closed first. */
    private fun openDataStore(): DataStore<Preferences> {
        val scope = CoroutineScope(Dispatchers.IO + Job()).also(scopes::add)
        return PreferenceDataStoreFactory.create(corruptionHandler = settingsCorruptionHandler(file), scope = scope) { file }
    }

    private fun closeDataStores() = runBlocking {
        scopes.forEach { it.coroutineContext.job.cancelAndJoin() }
        scopes.clear()
    }

    private fun writeDamagedFile(): ByteArray {
        // Field 1 announces 127 bytes, but the file ends right after: a protobuf parser has to give up.
        val damaged = byteArrayOf(0x0A, 0x7F, 0x01, 0x02)
        file.parentFile!!.mkdirs()
        file.writeBytes(damaged)
        return damaged
    }

    @Test
    fun `a damaged file gives the defaults with the marks, keeps a copy and can be written again`() = runTest {
        val damaged = writeDamagedFile()
        val repository = SettingsRepository(openDataStore())

        assertEquals(
            AppSettings(settingsReset = true, editorModeChosen = true, tutorialDone = true),
            repository.settings.first(),
        )
        assertArrayEquals(damaged, corruptSettingsCopy(file).readBytes())

        repository.setThemeMode(ThemeMode.DARK)
        assertEquals(ThemeMode.DARK, repository.settings.first().themeMode)
        assertTrue(repository.settings.first().settingsReset)
    }

    @Test
    fun `a newer damaged file replaces the older copy`() = runTest {
        corruptSettingsCopy(file).apply {
            parentFile!!.mkdirs()
            writeText("older")
        }
        val damaged = writeDamagedFile()

        SettingsRepository(openDataStore()).settings.first()

        assertArrayEquals(damaged, corruptSettingsCopy(file).readBytes())
    }

    @Test
    fun `the mark can be cleared and stays cleared after a restart`() = runTest {
        writeDamagedFile()
        val repository = SettingsRepository(openDataStore())
        assertTrue(repository.settings.first().settingsReset)

        repository.clearSettingsReset()
        assertFalse(repository.settings.first().settingsReset)

        closeDataStores()
        assertFalse(SettingsRepository(openDataStore()).settings.first().settingsReset)
    }

    @Test
    fun `restoring a backup keeps the mark`() = runTest {
        writeDamagedFile()
        val repository = SettingsRepository(openDataStore())

        repository.replaceBackupValues(mapOf("theme_mode" to ThemeMode.DARK.name))

        val settings = repository.settings.first()
        assertEquals(ThemeMode.DARK, settings.themeMode)
        assertTrue(settings.settingsReset)
    }

    @Test
    fun `a file that cannot be read for a while stays unchanged and a ring goes on with the defaults`() = runTest {
        val real = openDataStore()
        SettingsRepository(real).setThemeMode(ThemeMode.DARK)
        val before = file.readBytes()
        val failing = FailingReads(real)
        val repository = SettingsRepository(failing)

        assertEquals(RingingSettings(AppSettings(), isDefault = true), repository.readForRinging())
        // Everybody else still gets the error, so that nobody saves the defaults over the real values.
        try {
            repository.settings.first()
            fail("The error was swallowed")
        } catch (e: IOException) {
            // Expected.
        }
        assertArrayEquals(before, file.readBytes())
        assertFalse(corruptSettingsCopy(file).exists())

        failing.fails = false
        val afterwards = repository.readForRinging()
        assertFalse(afterwards.isDefault)
        assertEquals(ThemeMode.DARK, afterwards.settings.themeMode)
    }

    @Test
    fun `a readable file is what a ring gets`() = runTest {
        val repository = SettingsRepository(openDataStore())
        repository.setBrightnessSteps(20)

        val ringing = repository.readForRinging()

        assertFalse(ringing.isDefault)
        assertEquals(20, ringing.settings.brightnessSteps)
    }

    @Test
    fun `any failure falls back to the defaults, but a cancellation goes on`() = runTest {
        val defaults = RingingSettings(AppSettings(), isDefault = true)

        assertEquals(defaults, ringingSettingsOf { throw IOException("disk") })
        assertEquals(defaults, ringingSettingsOf { throw DateTimeException("a stored value that cannot be decoded") })
        assertThrows(CancellationException::class.java) {
            runBlocking { ringingSettingsOf { throw CancellationException("the run was stopped") } }
        }
    }

    /** Fails every read like a storage error would, while [fails] is set; writes go to [real]. */
    private class FailingReads(private val real: DataStore<Preferences>) : DataStore<Preferences> {
        @Volatile
        var fails = true

        override val data: Flow<Preferences> = flow {
            if (fails) throw IOException("The storage is not readable right now")
            emitAll(real.data)
        }

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            real.updateData(transform)
    }
}
