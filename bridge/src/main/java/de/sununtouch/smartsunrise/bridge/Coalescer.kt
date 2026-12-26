package de.sununtouch.smartsunrise.bridge

import android.os.SystemClock

/**
 * Bundles requests for one kind of work so that it runs neither too often nor loses a request.
 *
 * - [leadMs]: each round waits this long after it begins, and requests during the wait join it. Used to bundle the
 *   change broadcasts of the app (5 s).
 * - [minGapMs]: two rounds start at least this far apart. Used to throttle the pokes (5 s): a poke within the gap is not
 *   dropped but runs once the gap is over, as it may stand for a command queued after the previous fetch.
 *
 * Requests that arrive while a round runs cause exactly one more round. A drain runs on one thread (the job); callers
 * on other threads only call [request].
 *
 * @param clock milliseconds that only run forwards: the time since the phone started, as setting the clock of the phone
 *   back must not hold up the next round. Only kept in memory, so a restart of the phone does not matter.
 * @param sleep blocks for the given milliseconds; tests advance a fake clock instead.
 */
class Coalescer(
    private val leadMs: Long,
    private val minGapMs: Long,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
    private val sleep: (Long) -> Unit = Thread::sleep,
) {
    private val lock = Any()
    private var requested = false
    private var active = false
    private var lastStart: Long? = null

    /**
     * Asks for a round. Returns true when a running drain will take the request, false when the caller has to start
     * one (schedule the job).
     */
    fun request(): Boolean = synchronized(lock) {
        requested = true
        active
    }

    /**
     * Claims the drain for the calling job and counts its start as a request, so that a job that survived its process
     * (with the requests of the old process gone) still runs once. Returns false when another drain is running already,
     * which then takes the request.
     */
    fun tryStartDrain(): Boolean = synchronized(lock) {
        requested = true
        if (active) return false
        active = true
        true
    }

    /** Runs [round] until no request is left, honouring [leadMs] and [minGapMs]. Only after [tryStartDrain]. */
    fun drain(round: () -> Unit) {
        while (true) {
            val wait = synchronized(lock) {
                if (!requested) {
                    active = false
                    return
                }
                val gapLeft = lastStart?.let { it + minGapMs - clock() } ?: 0L
                // Never longer than the gap itself, whatever the clock says.
                maxOf(leadMs, gapLeft.coerceAtMost(minGapMs))
            }
            if (wait > 0) {
                try {
                    sleep(wait)
                } catch (e: InterruptedException) {
                    synchronized(lock) { active = false }
                    Thread.currentThread().interrupt()
                    return
                }
            }
            // Requests up to here join this round; later ones make another.
            synchronized(lock) {
                requested = false
                lastStart = clock()
            }
            try {
                round()
            } catch (e: RuntimeException) {
                BridgeLog.w(TAG, "Round failed", e)
            }
        }
    }

    private companion object {
        const val TAG = "Coalescer"
    }
}
