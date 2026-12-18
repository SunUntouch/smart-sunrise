package de.sununtouch.smartsunrise.backup

import android.app.Application
import android.app.job.JobScheduler
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 36], application = Application::class)
class AutoExportJobTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val scheduler = context.getSystemService(JobScheduler::class.java)

    @Test
    fun `the job comes twice a day and survives a restart`() {
        AutoExportJob.sync(context, isOn = true)

        val job = scheduler.allPendingJobs.single()
        assertTrue(job.isPeriodic)
        assertTrue(job.isPersisted)
        assertEquals(Duration.ofHours(12).toMillis(), job.intervalMillis)
    }

    @Test
    fun `a planned job is not planned again, which would start its time anew`() {
        AutoExportJob.sync(context, isOn = true)
        val job = scheduler.allPendingJobs.single()

        AutoExportJob.sync(context, isOn = true)

        assertSame(job, scheduler.allPendingJobs.single())
    }

    @Test
    fun `turning off takes the job away`() {
        AutoExportJob.sync(context, isOn = true)

        AutoExportJob.sync(context, isOn = false)

        assertTrue(scheduler.allPendingJobs.isEmpty())
    }
}
