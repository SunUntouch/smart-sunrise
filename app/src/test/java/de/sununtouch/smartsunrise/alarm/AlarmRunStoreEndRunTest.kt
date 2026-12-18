package de.sununtouch.smartsunrise.alarm

import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.UpcomingAlarms
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalTime

/** Guards smart-sunrise#29: a stopped alarm must never show as the coming alarm, not even for a moment. */
class AlarmRunStoreEndRunTest {

    private val now = Instant.parse("2026-12-14T06:00:00Z")

    private fun alarm(id: Long, wakeAt: Instant?, enabled: Boolean = true) =
        Alarm(id = id, time = LocalTime.of(7, 0), enabled = enabled, plannedWakeAt = wakeAt)

    /** What the notification would show, worked out like UpcomingNotifications does on every change. */
    private fun comingIds(alarms: List<Alarm>, store: AlarmRunStore): List<Long> {
        val upcoming = UpcomingAlarms.at(now, alarms, showReminders = true, showLockScreen = true, store.runningAlarmId.value)
        return (upcoming.lockScreen + upcoming.reminders).map { it.id }.distinct()
    }

    @Test
    fun `the stopped alarm never shows as coming while its run ends`() = runTest {
        val store = AlarmRunStore()
        store.setRunningAlarm(1L)
        // Its wake time still lies ahead while the sunrise runs, until the controller settles the alarm.
        var alarms = listOf(alarm(1, now.plus(Duration.ofMinutes(10))), alarm(2, now.plus(Duration.ofHours(2))))
        val seen = mutableListOf<List<Long>>()
        seen += comingIds(alarms, store)

        store.endRun(nextAlarmId = { null }) {
            seen += comingIds(alarms, store)
            alarms = listOf(alarm(1, null, enabled = false), alarms[1])
            seen += comingIds(alarms, store)
        }
        seen += comingIds(alarms, store)

        seen.forEach { assertFalse("stopped alarm shown as coming: $it", 1L in it) }
        assertEquals(listOf(2L), seen.last())
        assertNull(store.runningAlarmId.value)
    }

    @Test
    fun `the next alarm takes over even when settling fails`() = runTest {
        val store = AlarmRunStore()
        store.setRunningAlarm(1L)

        runCatching { store.endRun(nextAlarmId = { 3L }) { error("database gone") } }

        assertEquals(3L, store.runningAlarmId.value)
    }

    @Test
    fun `a run that started while settling stays the running one`() = runTest {
        val store = AlarmRunStore()
        store.setRunningAlarm(1L)
        var current: Long? = null

        store.endRun(nextAlarmId = { current }) {
            // Another alarm comes in while the ended one is still being stored.
            current = 2L
            store.setRunningAlarm(2L)
        }

        assertEquals(2L, store.runningAlarmId.value)
    }
}
