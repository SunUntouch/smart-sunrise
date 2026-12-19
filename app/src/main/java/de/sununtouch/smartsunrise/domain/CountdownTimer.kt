package de.sununtouch.smartsunrise.domain

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * A timer that only remembers moments, like [Stopwatch]. While it runs it knows when it ends, and while it is paused
 * it knows what is left. It is saved as soon as it changes, so it survives closing the app and restarting the phone.
 * The technique allows several at once, while the screen shows one for now.
 *
 * @property id Tells timers apart for the system alarm that ends each of them.
 * @property durationMillis The full length, including added time, which is what a progress display compares to.
 * @property endsAt The clock time it ends at, or null while it is paused.
 * @property pausedRemainingMillis What is left while it is paused.
 * @property label What it is for, such as "Pizza" from a voice assistant (smart-sunrise#94), or null for a plain timer.
 */
data class CountdownTimer(
    val id: Long,
    val durationMillis: Long,
    val endsAt: Long?,
    val pausedRemainingMillis: Long = 0,
    val label: String? = null,
) {
    val isRunning: Boolean get() = endsAt != null

    /** Never below zero, also long after the end. */
    fun remainingAt(now: Long): Long = endsAt?.let { (it - now).coerceAtLeast(0) } ?: pausedRemainingMillis

    /** Whether its time is up. A paused timer always has time left, as it only pauses while it counts. */
    fun hasEndedAt(now: Long): Boolean = endsAt != null && endsAt <= now

    /** Whether it ended so long ago, say with the phone switched off, that ringing now would only confuse. */
    fun isTooLateAt(now: Long): Boolean = endsAt != null && now - endsAt > TOO_LATE_MILLIS

    /**
     * When the system alarm that ends it should come, or null if none is needed: while it is paused, and while it
     * already [rings][isRinging]. An end that has passed without ringing, as after the process was gone, rings
     * shortly after [now]. Re-planning a timer that rings would bring a second ring for it.
     */
    fun fireAt(now: Long, isRinging: Boolean): Long? {
        val end = endsAt ?: return null
        return if (isRinging) null else maxOf(end, now + OVERDUE_DELAY_MILLIS)
    }

    /** Stores what is left, as the end moves on with every moment of the pause. */
    fun pausedAt(now: Long): CountdownTimer = copy(endsAt = null, pausedRemainingMillis = remainingAt(now))

    /** Sets a new end from what was left. A timer that runs stays as it is. */
    fun resumedAt(now: Long): CountdownTimer = if (isRunning) this else copy(endsAt = now + pausedRemainingMillis)

    /** Also brings back a timer whose time was up, which then counts the added time from now on. */
    fun withAddedTimeAt(now: Long, millis: Long): CountdownTimer {
        val remaining = remainingAt(now) + millis
        return if (isRunning) {
            copy(durationMillis = durationMillis + millis, endsAt = now + remaining)
        } else {
            copy(durationMillis = durationMillis + millis, pausedRemainingMillis = remaining)
        }
    }

    /**
     * Sets what is left to a certain time, as from a touch on the ring. At least one second stays, so that touching
     * zero by accident does not ring at once, and its length stays as it is, so that the ring still means the same.
     */
    fun withRemainingAt(now: Long, millis: Long): CountdownTimer {
        val remaining = millis.coerceIn(MIN_SET_MILLIS, durationMillis.coerceAtLeast(MIN_SET_MILLIS))
        return if (isRunning) copy(endsAt = now + remaining) else copy(pausedRemainingMillis = remaining)
    }

    /** The label goes last and URL-encoded, so that a comma or a colon in it cannot break the list. */
    private fun toText(): String {
        val base = "$id:$durationMillis:${endsAt ?: ""}:$pausedRemainingMillis"
        return if (label == null) base else "$base:${URLEncoder.encode(label, Charsets.UTF_8.name())}"
    }

    companion object {
        const val MAX_MILLIS = 100 * 60 * 60 * 1_000L - 1_000L
        private const val OVERDUE_DELAY_MILLIS = 500L
        private const val MILLIS_PER_SECOND = 1_000L
        private const val MIN_SET_MILLIS = 1_000L
        private const val MAX_RECENTS = 12
        private const val MILLIS_PER_MINUTE = 60_000L
        private const val SECONDS_PER_MINUTE = 60L
        private const val MINUTES_PER_HOUR = 60L
        private const val TOO_LATE_MILLIS = 30 * MILLIS_PER_MINUTE
        private const val MAX_LABEL_LENGTH = 60

        fun start(id: Long, durationMillis: Long, now: Long, label: String? = null) =
            CountdownTimer(id, durationMillis, now + durationMillis, label = labelOf(label))

        /**
         * A label as another app sent it, on one line and cut to a length a notification title can show; null when
         * nothing is left, so that the timer is called "Timer" as before.
         */
        fun labelOf(message: String?): String? =
            message?.replace(Regex("\\s+"), " ")?.trim()?.take(MAX_LABEL_LENGTH)?.trim()?.ifEmpty { null }

        /** Puts a time just used in front of those used before, each only once. The screen shows as many as fit. */
        fun withRecent(recents: List<Long>, millis: Long): List<Long> = (listOf(millis) + (recents - millis)).take(MAX_RECENTS)

        fun listToText(timers: List<CountdownTimer>): String = timers.joinToString(",") { it.toText() }

        /**
         * Reads what [listToText] wrote, and skips any entry it cannot read. Entries from before labels have four
         * parts.
         */
        fun listFromText(text: String?): List<CountdownTimer> = text.orEmpty().split(',').mapNotNull { entry ->
            val parts = entry.split(':')
            if (parts.size !in 4..5) return@mapNotNull null
            CountdownTimer(
                id = parts[0].toLongOrNull() ?: return@mapNotNull null,
                durationMillis = parts[1].toLongOrNull() ?: return@mapNotNull null,
                endsAt = parts[2].toLongOrNull(),
                pausedRemainingMillis = parts[3].toLongOrNull() ?: return@mapNotNull null,
                label = parts.getOrNull(4)?.let { decodeLabel(it) },
            )
        }

        private fun decodeLabel(encoded: String): String? = try {
            labelOf(URLDecoder.decode(encoded, Charsets.UTF_8.name()))
        } catch (_: IllegalArgumentException) {
            null
        }

        /**
         * For example 04:59, with the hours in front once there are any. Rounds up, as 00:00 should appear only
         * when the time is really over, and a timer of five minutes should start at 05:00.
         */
        fun format(millis: Long): String {
            val seconds = (millis + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND
            val minutes = seconds / SECONDS_PER_MINUTE
            val hours = minutes / MINUTES_PER_HOUR
            val clock = "${twoDigits(minutes % MINUTES_PER_HOUR)}:${twoDigits(seconds % SECONDS_PER_MINUTE)}"
            return if (hours > 0) "${twoDigits(hours)}:$clock" else clock
        }

        private fun twoDigits(value: Long) = value.toString().padStart(2, '0')
    }
}
