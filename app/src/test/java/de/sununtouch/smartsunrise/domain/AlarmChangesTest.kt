package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.lang.reflect.Modifier
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** [Alarm.withChangesOf], which saves the editor onto the alarm as stored by then (smart-sunrise#110). */
class AlarmChangesTest {

    private val base = Alarm(name = "Work", time = LocalTime.of(7, 0))

    /**
     * One change for every field of [Alarm] that the editor may change, each to a value other than the one in [base].
     * The ID is left out on purpose: the patch never moves an alarm to another ID.
     */
    private val changes: Map<String, (Alarm) -> Alarm> = mapOf(
        "name" to { it.copy(name = "Renamed") },
        "time" to { it.copy(time = LocalTime.of(8, 15)) },
        "repeatDays" to { it.copy(repeatDays = setOf(DayOfWeek.MONDAY)) },
        "enabled" to { it.copy(enabled = true) },
        "snoozeMinutes" to { it.copy(snoozeMinutes = 5) },
        "sound" to { it.copy(sound = AlarmSound(volumePercent = 80)) },
        "vibration" to { it.copy(vibration = AlarmVibration(strengthPercent = 90)) },
        "screenLight" to { it.copy(screenLight = ScreenLight(leadMinutes = 45)) },
        "ledLight" to { it.copy(ledLight = LedLight(enabled = true)) },
        "leadSound" to { it.copy(leadSound = LeadSound(enabled = true)) },
        "snoozedUntil" to { it.copy(snoozedUntil = Instant.EPOCH) },
        "plannedWakeAt" to { it.copy(plannedWakeAt = Instant.EPOCH) },
        "ringing" to { it.copy(ringing = RingBehavior(ringMinutes = 5)) },
        "unansweredRuns" to { it.copy(unansweredRuns = 1) },
        "deleteAfterRinging" to { it.copy(deleteAfterRinging = true) },
        "lastRotationEffect" to { it.copy(lastRotationEffect = SunriseEffect.entries.first()) },
        "lastRotationDay" to { it.copy(lastRotationDay = LocalDate.of(2026, 6, 1)) },
        "skippedDate" to { it.copy(skippedDate = LocalDate.of(2026, 6, 2)) },
        "snoozeKeepsLight" to { it.copy(snoozeKeepsLight = false) },
        "snoozeLimit" to { it.copy(snoozeLimit = 0) },
        "snoozeCount" to { it.copy(snoozeCount = 1) },
        "lock" to { it.copy(lock = AlarmLock.FULL) },
        "autoLight" to { it.copy(autoLight = AutoLight(enabled = true)) },
        "wakeAtAfterRun" to { it.copy(wakeAtAfterRun = Instant.EPOCH) },
        "dismissTask" to { it.copy(dismissTask = DismissTask(kind = DismissTaskKind.MATH)) },
    )

    @Test
    fun `the changes cover every field of an alarm`() {
        // A new field of Alarm fails here until it is in the list above, and with it in withChangesOf, which the tests
        // below check field by field. Otherwise the editor would silently drop a change of the new field.
        val fields = Alarm::class.java.declaredFields.filterNot { Modifier.isStatic(it.modifiers) }.map { it.name }
        assertEquals(fields.toSet() - "id", changes.keys)
    }

    @Test
    fun `every field changed in the editor reaches the stored alarm`() {
        for ((field, change) in changes) {
            val edited = change(base)
            // Stored meanwhile with every other field changed elsewhere.
            val stored = (changes - field).values.fold(base.copy(id = 4)) { alarm, other -> other(alarm) }

            assertEquals(field, change(stored), stored.withChangesOf(base, edited))
        }
    }

    @Test
    fun `fields not changed in the editor keep what was stored meanwhile`() {
        val stored = changes.values.fold(base.copy(id = 4)) { alarm, change -> change(alarm) }

        assertEquals(stored, stored.withChangesOf(base, base))
    }

    @Test
    fun `a field changed in both places takes the value of the editor, which saves last`() {
        val stored = base.copy(time = LocalTime.of(9, 0), skippedDate = LocalDate.of(2026, 6, 2))
        val edited = base.copy(time = LocalTime.of(6, 30))

        assertEquals(stored.copy(time = LocalTime.of(6, 30)), stored.withChangesOf(base, edited))
    }

    @Test
    fun `the ID stays the one of the stored alarm`() {
        assertEquals(4L, base.copy(id = 4).withChangesOf(base, base.copy(id = 9, name = "Renamed")).id)
    }
}
