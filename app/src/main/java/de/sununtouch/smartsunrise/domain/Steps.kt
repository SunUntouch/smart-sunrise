package de.sununtouch.smartsunrise.domain

/**
 * The steps of a stepper (a value with a minus and a plus button) over a small range of whole numbers, for settings
 * where a slider would be too coarse to hit a single value. One step beyond [max] can stand for "without a limit",
 * stored as [unlimited]; it comes last, as it is the most extreme choice.
 *
 * @property min The smallest number.
 * @property max The largest number.
 * @property unlimited The stored value for "without a limit" one step above [max], or null if there is no such step.
 */
data class Steps(val min: Int, val max: Int, val unlimited: Int? = null) {

    private val lastPosition = if (unlimited != null) max + 1 else max

    private fun positionOf(value: Int): Int = if (unlimited != null && value == unlimited) max + 1 else value

    private fun valueAt(position: Int): Int = if (unlimited != null && position > max) unlimited else position

    /** Whether a step down is possible from [value]. */
    fun canDecrease(value: Int): Boolean = positionOf(value) > min

    /** Whether a step up is possible from [value]. */
    fun canIncrease(value: Int): Boolean = positionOf(value) < lastPosition

    /**
     * One step down from [value], kept in the range. A stored number above [max], from an older version or a template,
     * steps down to [max] rather than past it to "without a limit".
     */
    fun decrease(value: Int): Int =
        if (value != unlimited && value > max) max else valueAt((positionOf(value) - 1).coerceIn(min, lastPosition))

    /** One step up from [value], kept in the range. */
    fun increase(value: Int): Int = valueAt((positionOf(value) + 1).coerceIn(min, lastPosition))

    companion object {
        /** How often an alarm nobody reacts to rings again: none, 1 to 10 times, or until it is stopped. */
        val REPEATS = Steps(min = 0, max = 10, unlimited = RingBehavior.UNTIL_STOPPED)

        /** How often snoozing is allowed: 1 to 5 times, or without a limit, which an alarm stores as 0. */
        val SNOOZE_LIMIT = Steps(min = 1, max = 5, unlimited = 0)
    }
}
