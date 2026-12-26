package de.sununtouch.smartsunrise.alarm

import android.os.SystemClock
import java.time.Duration
import java.time.Instant

/**
 * Lets the clock of the service go on with the main looper, as Robolectric moves only that one, and
 * [Instant.now] stays with the real time. Call it before the service is created.
 *
 * @param jump How far the clock was set forward, or back if negative.
 */
internal fun SunriseService.useLooperClock(jump: () -> Duration = { Duration.ZERO }) {
    val startedAt = SystemClock.elapsedRealtime()
    now = { Instant.now().plusMillis(SystemClock.elapsedRealtime() - startedAt).plus(jump()) }
}
