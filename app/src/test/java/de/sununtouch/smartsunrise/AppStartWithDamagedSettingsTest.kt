package de.sununtouch.smartsunrise

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.data.corruptSettingsCopy
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Collections

/**
 * The real [SmartSunriseApplication] starts on a damaged settings file without an uncaught exception, which would end the
 * process in which the alarms run (smart-sunrise#75).
 *
 * Robolectric has created and started the app of the test before the test can damage the file, so a second instance is
 * started here on a storage folder of its own, which also keeps it from sharing the settings file with the first one.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppStartWithDamagedSettingsTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val uncaught = Collections.synchronizedList(mutableListOf<Throwable>())
    private val handlerBefore = Thread.getDefaultUncaughtExceptionHandler()

    /** The second app; Robolectric only ends the first one, and this one's followers must not outlive its folder. */
    private var app: SmartSunriseApplication? = null

    @After
    fun tearDown() {
        app?.onTerminate()
        Thread.setDefaultUncaughtExceptionHandler(handlerBefore)
    }

    @Test
    fun `the app starts on a damaged settings file and an alarm still gets its settings`() {
        val storage = folder.newFolder("device-protected")
        val settingsFile = File(storage, "datastore/settings.preferences_pb").apply {
            parentFile!!.mkdirs()
            writeBytes(byteArrayOf(0x0A, 0x7F, 0x01, 0x02))
        }
        Thread.setDefaultUncaughtExceptionHandler { _, error -> uncaught += error }

        val app = SmartSunriseApplication().also { app = it }
        attach(app, OwnStorage(ApplicationProvider.getApplicationContext(), app, storage))
        app.onCreate()

        // What the alarm service reads before it lights the screen.
        val ringing = runBlocking { app.container.settingsRepository.readForRinging() }
        assertFalse(ringing.isDefault)
        assertTrue(ringing.settings.settingsReset)
        assertTrue(corruptSettingsCopy(settingsFile).exists())

        // Gives the followers of onCreate, which run on their own threads, the time to fail.
        Thread.sleep(FOLLOWER_WAIT_MILLIS)
        assertEquals(emptyList<Throwable>(), uncaught.toList())
    }

    /** What the system does before onCreate; hidden in the SDK, but there in the Android classes Robolectric runs. */
    private fun attach(app: Application, base: Context) {
        Application::class.java.getDeclaredMethod("attach", Context::class.java)
            .apply { isAccessible = true }
            .invoke(app, base)
    }

    /** The context of the test app, but with [storage] as the device-protected storage of [app]. */
    private class OwnStorage(base: Context, private val app: Application, private val storage: File) : ContextWrapper(base) {
        override fun getApplicationContext(): Context = app

        override fun createDeviceProtectedStorageContext(): Context = object : ContextWrapper(baseContext) {
            override fun getFilesDir(): File = storage
        }
    }

    private companion object {
        const val FOLLOWER_WAIT_MILLIS = 1_000L
    }
}
