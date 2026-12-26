package de.sununtouch.smartsunrise.alarm

import android.app.Application
import android.media.AudioManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** The alarm volume of the user comes back, also after the process ended while an alarm rang (smart-sunrise#153). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class AlarmVolumeTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val audioManager = app.getSystemService(AudioManager::class.java)
    private val file = File(app.filesDir, "volume")
    private val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
    private var current: Int
        get() = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
        set(value) = audioManager.setStreamVolume(AudioManager.STREAM_ALARM, value, 0)

    /** Every new one stands for a new process. */
    private fun volume() = AlarmVolume(audioManager, file)

    @Before
    fun setUp() {
        file.delete()
        current = USER_VOLUME
    }

    @Test
    fun `it is raised while something plays and comes back after it`() {
        val volume = volume()
        volume.raise("alarm")
        assertEquals(max, current)

        volume.restore("alarm")

        assertEquals(USER_VOLUME, current)
        assertFalse(file.exists())
    }

    @Test
    fun `it stays raised until the last sound has ended`() {
        val volume = volume()
        volume.raise("timer")
        volume.raise("alarm")

        volume.restore("timer")
        assertEquals(max, current)

        volume.restore("alarm")
        assertEquals(USER_VOLUME, current)
    }

    @Test
    fun `the next process puts it back`() {
        volume().raise("alarm")

        volume().recover()

        assertEquals(USER_VOLUME, current)
        assertFalse(file.exists())
    }

    @Test
    fun `a volume changed by the user since stays`() {
        volume().raise("alarm")
        current = USER_VOLUME + 1

        volume().recover()

        assertEquals(USER_VOLUME + 1, current)
        assertFalse(file.exists())
    }

    @Test
    fun `a run that rings on in the next process does not take the maximum for the volume of the user`() {
        volume().raise("alarm")

        val next = volume()
        next.raise("alarm")
        next.restore("alarm")

        assertEquals(USER_VOLUME, current)
    }

    @Test
    fun `without anything left over nothing changes`() {
        current = max

        volume().recover()

        assertEquals(max, current)
    }

    private companion object {
        const val USER_VOLUME = 3
    }
}
