package de.sununtouch.smartsunrise.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.AlarmLock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class TemplateRepositoryTest {

    private lateinit var database: TemplateDatabase
    private lateinit var repository: TemplateRepository

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Application>(),
            TemplateDatabase::class.java,
        ).allowMainThreadQueries().build()
        repository = TemplateRepository(database.alarmDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `a template keeps the settings and leaves the runs and the lock behind`() = runTest {
        val alarm = Alarm(
            id = 9,
            name = "Gym",
            time = LocalTime.of(6, 0),
            repeatDays = setOf(DayOfWeek.TUESDAY),
            enabled = true,
            snoozeMinutes = 7,
            plannedWakeAt = Instant.EPOCH,
            lock = AlarmLock.DELETE,
        )

        val id = repository.add(alarm)
        val template = repository.get(id)

        assertEquals("Gym", template?.name)
        assertEquals(setOf(DayOfWeek.TUESDAY), template?.repeatDays)
        assertEquals(7, template?.snoozeMinutes)
        assertFalse(template?.enabled ?: true)
        assertNull(template?.plannedWakeAt)
        assertEquals(AlarmLock.NONE, template?.lock)
    }

    @Test
    fun `a deleted template comes back with its place in the order`() = runTest {
        val first = repository.add(Alarm(name = "First", time = LocalTime.of(6, 0)))
        repository.add(Alarm(name = "Second", time = LocalTime.of(5, 0)))
        val deleted = repository.get(first)!!

        repository.delete(first)
        assertTrue(repository.templates.first().none { it.id == first })
        repository.restore(deleted)

        assertEquals(listOf("First", "Second"), repository.templates.first().map { it.name })
    }
}
