package de.sununtouch.smartsunrise.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import de.sununtouch.smartsunrise.alarm.saveEndOfRinging
import de.sununtouch.smartsunrise.domain.CountdownTimer
import de.sununtouch.smartsunrise.domain.MiniGame
import de.sununtouch.smartsunrise.domain.ThemeMode
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** A write error of the settings file must not end the app (smart-sunrise#79, smart-sunrise#80). */
class SettingsSaveErrorTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.IO + Job())

    @After
    fun tearDown() {
        // Waits for the work in the scope to end, so that none of it fails on the files the test leaves behind (smart-sunrise#77).
        runBlocking { scope.coroutineContext.job.cancelAndJoin() }
    }

    private fun openDataStore(): DataStore<Preferences> = PreferenceDataStoreFactory.create(scope = scope) {
        folder.newFile("settings.preferences_pb").also { it.delete() }
    }

    @Test
    fun `the end of the ringing removes the timer that rang`() = runBlocking {
        val repository = SettingsRepository(openDataStore())
        repository.setTimers(listOf(CountdownTimer.start(1, MINUTE, 0)))

        repository.saveEndOfRinging(setOf(1), addTime = false, now = 0)

        assertEquals(emptyList<CountdownTimer>(), repository.settings.first().timers)
    }

    @Test
    fun `a write error at the end of the ringing is logged and leaves the timers`() = runBlocking {
        val real = openDataStore()
        val timers = listOf(CountdownTimer.start(1, MINUTE, 0))
        SettingsRepository(real).setTimers(timers)
        val repository = SettingsRepository(FailingWrites(real))

        // Throwing would fail the test, as it would end the app in the service.
        repository.saveEndOfRinging(setOf(1), addTime = false, now = 0)

        assertEquals(timers, repository.settings.first().timers)
    }

    @Test
    fun `a write error of a preference is logged and leaves the value`() = runBlocking {
        val repository = SettingsRepository(FailingWrites(openDataStore()))
        val before = repository.settings.first()

        repository.setThemeMode(ThemeMode.DARK)
        repository.setWorldClockColor("Europe/Berlin", 1)
        repository.setTimerVolume(10)
        repository.setClockWidgetNote("note")
        repository.setTutorialDone(true)

        assertEquals(before, repository.settings.first())
    }

    @Test
    fun `a game result that could not be saved gets no place`() = runBlocking {
        val repository = SettingsRepository(FailingWrites(openDataStore()))

        assertNull(repository.recordGameScore(MiniGame.SUN_HOPPER, 100))
    }

    @Test
    fun `a write error reaches a caller that has to know about it`() {
        val repository = SettingsRepository(FailingWrites(openDataStore()))

        assertThrows(IOException::class.java) { runBlocking { repository.setTimers(emptyList()) } }
        assertThrows(IOException::class.java) { runBlocking { repository.replaceBackupValues(emptyMap()) } }
        assertThrows(IOException::class.java) { runBlocking { repository.clearAutoExportFolder() } }
    }

    /** Fails every write like a full storage would; reads come from [real]. */
    private class FailingWrites(private val real: DataStore<Preferences>) : DataStore<Preferences> {
        override val data: Flow<Preferences> get() = real.data

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            throw IOException("No space left")
    }

    private companion object {
        const val MINUTE = 60_000L
    }
}
