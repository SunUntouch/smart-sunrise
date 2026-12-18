package de.sununtouch.smartsunrise.domain

import java.text.Collator

/** What the alarm list is ordered by: the time of day, the next ringing, the name, or the order of creation. */
enum class AlarmSortKey { TIME, NEXT_RING, NAME, CREATED }

/**
 * The order of the alarm list. Alarms without a value for [key], such as switched off ones for the next ringing or those
 * without a name, always come last, ordered by time, as they would otherwise fill the top of a descending list. Equal
 * values are ordered by time and then by creation, in both directions, so that the list does not jump around.
 */
data class AlarmSort(val key: AlarmSortKey = AlarmSortKey.TIME, val isDescending: Boolean = false) {

    /** Choosing the current key again turns the direction around, and another key starts ascending. */
    fun choose(chosen: AlarmSortKey): AlarmSort =
        if (chosen == key) copy(isDescending = !isDescending) else AlarmSort(chosen)

    /** @param collator Compares names as the language of the phone does, so that umlauts sort with their letters. */
    fun sort(alarms: List<Alarm>, collator: Comparator<String> = localCollator()): List<Alarm> {
        val primary: Comparator<Alarm> = when (key) {
            AlarmSortKey.TIME -> compareBy { it.time }
            AlarmSortKey.NEXT_RING -> compareBy { it.nextRing() }
            AlarmSortKey.NAME -> compareBy(collator) { it.name }
            AlarmSortKey.CREATED -> compareBy { it.id }
        }
        val ties = compareBy<Alarm>({ it.time }, { it.id })
        val (ranked, rest) = alarms.partition { it.hasValueFor(key) }
        return ranked.sortedWith((if (isDescending) primary.reversed() else primary).then(ties)) + rest.sortedWith(ties)
    }

    private fun localCollator(): Comparator<String> {
        val collator = Collator.getInstance()
        return Comparator { first, second -> collator.compare(first, second) }
    }

    private fun Alarm.nextRing() =plannedWakeAt.takeIf { enabled }

    private fun Alarm.hasValueFor(key: AlarmSortKey): Boolean = when (key) {
        AlarmSortKey.NEXT_RING -> nextRing() != null
        AlarmSortKey.NAME -> name.isNotBlank()
        AlarmSortKey.TIME, AlarmSortKey.CREATED -> true
    }
}
