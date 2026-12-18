package de.sununtouch.smartsunrise.domain

/**
 * A stopwatch that only remembers moments, so it needs no running service and costs no power while nobody looks. It
 * counts by the clock of the phone, as that also goes on through a restart, and setting the clock back cannot make
 * the time negative.
 *
 * @property storedMillis The time counted up to the last pause.
 * @property runningSince The clock time of the last start, or null while it is paused.
 * @property laps The total time at each lap, oldest first.
 */
data class Stopwatch(
    val storedMillis: Long = 0,
    val runningSince: Long? = null,
    val laps: List<Long> = emptyList(),
) {
    val isRunning: Boolean get() = runningSince != null
    val isReset: Boolean get() = !isRunning && storedMillis == 0L && laps.isEmpty()

    /** What was stored plus the running part. Never negative, also if the clock was set back. */
    fun elapsedAt(now: Long): Long = storedMillis + (runningSince?.let { (now - it).coerceAtLeast(0) } ?: 0)

    /** Also resumes after a pause. A stopwatch that runs stays as it is. */
    fun started(now: Long): Stopwatch = if (isRunning) this else copy(runningSince = now)

    /** Stores the time counted so far. */
    fun paused(now: Long): Stopwatch = copy(storedMillis = elapsedAt(now), runningSince = null)

    /** Stores the total time, from which the screen works out the time of each lap. */
    fun withLap(now: Long): Stopwatch = copy(laps = laps + elapsedAt(now))

    /** One line for the settings, which [fromText] reads again. */
    fun toText(): String = "$storedMillis;${runningSince ?: ""};${laps.joinToString(",")}"

    companion object {
        private const val MILLIS_PER_CENTISECOND = 10
        private const val MILLIS_PER_SECOND = 1_000L
        private const val SECONDS_PER_MINUTE = 60L
        private const val MINUTES_PER_HOUR = 60L

        /** Reads what [toText] wrote. Anything it cannot read gives a stopwatch at zero. */
        fun fromText(text: String?): Stopwatch {
            val parts = text.orEmpty().split(';')
            if (parts.size != 3) return Stopwatch()
            return Stopwatch(
                storedMillis = parts[0].toLongOrNull() ?: return Stopwatch(),
                runningSince = parts[1].toLongOrNull(),
                laps = parts[2].split(',').mapNotNull(String::toLongOrNull),
            )
        }

        /** For example 01:23.45, with the hours in front once there are any. */
        fun format(millis: Long): String {
            val seconds = millis / MILLIS_PER_SECOND
            val minutes = seconds / SECONDS_PER_MINUTE
            val hours = minutes / MINUTES_PER_HOUR
            val centiseconds = millis % MILLIS_PER_SECOND / MILLIS_PER_CENTISECOND
            val clock = "${twoDigits(minutes % MINUTES_PER_HOUR)}:${twoDigits(seconds % SECONDS_PER_MINUTE)}." +
                twoDigits(centiseconds)
            return if (hours > 0) "${twoDigits(hours)}:$clock" else clock
        }

        private fun twoDigits(value: Long) = value.toString().padStart(2, '0')
    }
}
