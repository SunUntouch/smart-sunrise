package de.sununtouch.smartsunrise.bridge

import android.app.job.JobParameters
import android.app.job.JobService
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Runs the work of [BridgeRuntime]: job [BridgeRuntime.JOB_POLL] fetches commands, [BridgeRuntime.JOB_REPORT] reports
 * changes. Each kind drains its [Coalescer] on a thread of its own, so a slow fetch never holds back a report.
 */
class BridgeJobService : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val jobId = params.jobId
        val coalescer = BridgeRuntime.coalescerFor(jobId) ?: return false
        // Another drain of this kind runs in this process and takes the request: this job is done.
        if (!coalescer.tryStartDrain()) return false
        val engine = BridgeRuntime.engine(this)
        executorFor(jobId).execute {
            try {
                coalescer.drain {
                    when (jobId) {
                        BridgeRuntime.JOB_POLL -> engine.poll()
                        else -> engine.report()
                    }
                }
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    /**
     * The system stops the job (quota, constraints). A request to the provider or the server cannot be broken off
     * halfway safely, so the round finishes on its thread; nothing is rescheduled, the next broadcast starts anew.
     */
    override fun onStopJob(params: JobParameters): Boolean {
        BridgeLog.i(TAG, "Job ${params.jobId} stopped by the system")
        return false
    }

    private companion object {
        const val TAG = "BridgeJobService"
        val pollExecutor: ExecutorService = Executors.newSingleThreadExecutor()
        val reportExecutor: ExecutorService = Executors.newSingleThreadExecutor()

        fun executorFor(jobId: Int): ExecutorService =
            if (jobId == BridgeRuntime.JOB_POLL) pollExecutor else reportExecutor
    }
}
