package de.sununtouch.smartsunrise.bridge

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.edit
import java.io.File

/**
 * The process-wide parts of the bridge and the way from a broadcast to the work: a receiver asks a [Coalescer]; when no
 * drain runs, it schedules the job of that kind, and [BridgeJobService] drains it.
 *
 * Why a job and not `goAsync()`: both start within milliseconds in Deep Doze (smart-sunrise#83), but one round may take
 * several requests of up to 10 s each, more than the 10 s a receiver gets. On Android 12 and later the job is
 * expedited, which Doze and App Standby do not hold back; it needs the battery setting "no restrictions" and autostart
 * on HyperOS, which D2 explains.
 */
object BridgeRuntime {
    private const val TAG = "BridgeRuntime"

    /** Job ID of fetching commands. */
    const val JOB_POLL = 1

    /** Job ID of reporting changes and approvals. */
    const val JOB_REPORT = 2

    /** Minimum time between two fetches, and the bundling window of change reports. */
    const val WINDOW_MS = 5_000L

    /** Pokes: at most one fetch per [WINDOW_MS], a poke in between runs after it. */
    val pollCoalescer = Coalescer(leadMs = 0, minGapMs = WINDOW_MS)

    /** Changes of the app: reported [WINDOW_MS] after the first one, together with all that follow within that time. */
    val reportCoalescer = Coalescer(leadMs = WINDOW_MS, minGapMs = 0)

    @Volatile
    private var engine: BridgeEngine? = null

    /** The engine of this process, built on first use. */
    fun engine(context: Context): BridgeEngine = engine ?: synchronized(this) {
        engine ?: context.applicationContext.let { app ->
            BridgeEngine(
                tokenStore = KeystoreTokenStore(app),
                localNetworkAllowed = { LocalNetwork.isAllowed(app) },
                app = ContentResolverAppGateway(app.contentResolver),
                status = PrefsStatusStore(app),
                commandLog = commandLog(app),
            )
        }.also { engine = it }
    }

    /**
     * Forgets everything that belongs to the old pairing: the state of the last contact, the command log and approvals
     * not reported yet. For "Unpair" and for a new pairing; the pairing itself is replaced or cleared by the caller.
     */
    fun forgetPairingState(context: Context) {
        PrefsStatusStore(context.applicationContext).clear()
        commandLog(context.applicationContext).clear()
        engine?.forgetConfirmations()
    }

    /** The log of the last commands, in `filesDir`. */
    fun commandLog(context: Context): CommandLog =
        FileCommandLog(File(context.filesDir, FileCommandLog.FILE_NAME))

    /** Asks for a fetch (a poke arrived). */
    fun requestPoll(context: Context) {
        if (!pollCoalescer.request()) schedule(context, JOB_POLL)
    }

    /** Asks for a report (the app changed, or approved a command). */
    fun requestReport(context: Context) {
        if (!reportCoalescer.request()) schedule(context, JOB_REPORT)
    }

    /** The coalescer of the job [jobId], or null for an unknown one. */
    fun coalescerFor(jobId: Int): Coalescer? = when (jobId) {
        JOB_POLL -> pollCoalescer
        JOB_REPORT -> reportCoalescer
        else -> null
    }

    /** Schedules the job [jobId], expedited where possible; a scheduled one of the same ID is replaced. */
    private fun schedule(context: Context, jobId: Int) {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        val builder = JobInfo.Builder(jobId, ComponentName(context, BridgeJobService::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
        val expedited = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        if (expedited) builder.setExpedited(true)
        val scheduled = trySchedule(scheduler, builder.build()) ||
            // Out of expedited quota: a normal job still runs, only later.
            (expedited && trySchedule(scheduler, builder.setExpedited(false).build()))
        if (!scheduled) BridgeLog.w(TAG, "Could not schedule job $jobId")
    }

    private fun trySchedule(scheduler: JobScheduler, job: JobInfo): Boolean = try {
        scheduler.schedule(job) == JobScheduler.RESULT_SUCCESS
    } catch (e: RuntimeException) {
        BridgeLog.w(TAG, "Scheduling job ${job.id} failed", e)
        false
    }
}

/** The runtime permission `ACCESS_LOCAL_NETWORK` of Android 17 (smart-sunrise#83, `rules/android.md`). */
object LocalNetwork {
    /** The permission name; written out, as older platforms do not know the constant. */
    const val PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

    /** The first API level that blocks the home network for apps targeting it (Android 17). */
    const val FIRST_API = 37

    /** Whether the bridge may reach the home network: always below Android 17, else only with the permission. */
    fun isAllowed(context: Context, sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
        sdkInt < FIRST_API || context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED

    /**
     * Whether the bridge has asked for the permission before. After a refusal Android shows its dialog again only while
     * `shouldShowRequestPermissionRationale` is true, so once asked and no longer explainable, the screen opens the app
     * settings instead of a request that would end at once.
     */
    fun wasAsked(context: Context): Boolean = prefs(context).getBoolean(KEY_ASKED, false)

    /** Notes that the bridge asked for the permission. */
    fun markAsked(context: Context) = prefs(context).edit { putBoolean(KEY_ASKED, true) }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private const val PREFS = "local_network"
    private const val KEY_ASKED = "asked"
}
