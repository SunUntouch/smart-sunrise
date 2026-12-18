package de.sununtouch.smartsunrise

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The followers of the real app end with it. Robolectric starts a new app for every test and ends the old one through
 * onTerminate, and a follower left running could fail later, when the files of its test are gone, and have the failure
 * reported in some other test (smart-sunrise#77).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppTerminateTest {

    @Test
    fun `the followers end when the app is terminated`() {
        val app = ApplicationProvider.getApplicationContext<SmartSunriseApplication>()
        val job = followersOf(app)
        assertTrue(job.isActive)

        app.onTerminate()

        assertFalse(job.isActive)
    }

    /** The scope is private, as nothing in the app but the app itself may end it. */
    private fun followersOf(app: SmartSunriseApplication): Job =
        SmartSunriseApplication::class.java.getDeclaredField("scope")
            .apply { isAccessible = true }
            .get(app)
            .let { (it as CoroutineScope).coroutineContext.job }
}
