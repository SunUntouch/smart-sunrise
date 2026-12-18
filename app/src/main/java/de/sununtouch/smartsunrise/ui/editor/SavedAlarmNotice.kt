package de.sununtouch.smartsunrise.ui.editor

import java.time.Duration
import java.time.Instant
import java.util.concurrent.atomic.AtomicReference

/**
 * Carries "rings in …" from the editor, which closes as soon as an alarm is saved, to the alarm list, which shows it as a
 * snackbar. A notice the list does not pick up soon after, for example because saving left the app, is dropped, so that
 * it never turns up later out of context.
 */
object SavedAlarmNotice {

    /** How long a notice waits for the list. Going back to it takes well under a second. */
    val MAX_AGE: Duration = Duration.ofSeconds(10)

    private class Notice(val wakeAt: Instant, val postedAt: Instant)

    private val pending = AtomicReference<Notice?>(null)

    /** Hands the next wake-up time of an alarm that was just saved switched on to the list. */
    fun post(wakeAt: Instant, now: Instant = Instant.now()) {
        pending.set(Notice(wakeAt, now))
    }

    /** Returns the wake-up time of a fresh notice and removes it, so that it is shown only once, or null if there is none. */
    fun take(now: Instant = Instant.now()): Instant? {
        val notice = pending.getAndSet(null) ?: return null
        return notice.wakeAt.takeIf { Duration.between(notice.postedAt, now) <= MAX_AGE }
    }
}
