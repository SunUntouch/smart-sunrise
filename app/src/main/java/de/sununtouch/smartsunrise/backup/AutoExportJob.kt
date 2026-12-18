package de.sununtouch.smartsunrise.backup

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import de.sununtouch.smartsunrise.SmartSunriseApplication
import de.sununtouch.smartsunrise.data.AppLog
import java.util.concurrent.TimeUnit

/**
 * Lets the system start the daily backup at a moment that suits it, together with the work of other apps. It is no system
 * alarm, as the time of day does not matter.
 *
 * The job comes twice a day and [AutoExporter] writes only once. A job that comes once a day drifts, so that it would skip
 * a calendar day now and then, and a failed backup would wait for a whole day.
 */
class AutoExportJob : JobService() {

    override fun onStartJob(params: JobParameters): Boolean {
        (application as SmartSunriseApplication).container.autoExporter.runJob { jobFinished(params, false) }
        return true
    }

    /** The backup goes on, as it takes a moment only. If the process ends with it, the next job finds it still due. */
    override fun onStopJob(params: JobParameters): Boolean = false

    companion object {
        private const val TAG = "AutoExportJob"
        private const val JOB_ID = 1
        private val PERIOD_MILLIS = TimeUnit.HOURS.toMillis(12)

        /** Plans the job or takes it away. A planned one is left alone, as planning it again would start its time anew. */
        fun sync(context: Context, isOn: Boolean) {
            val scheduler = context.getSystemService(JobScheduler::class.java)
            if (!isOn) {
                scheduler.cancel(JOB_ID)
                return
            }
            if (scheduler.getPendingJob(JOB_ID) != null) return
            val job = JobInfo.Builder(JOB_ID, ComponentName(context, AutoExportJob::class.java))
                .setPeriodic(PERIOD_MILLIS)
                .setPersisted(true)
                .build()
            val isPlanned = scheduler.schedule(job) == JobScheduler.RESULT_SUCCESS
            AppLog.i(TAG, "Daily backup planned: $isPlanned")
        }
    }
}
