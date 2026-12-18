package de.sununtouch.smartsunrise.domain

import java.time.Instant

/**
 * The alarm that the hero of the overview names.
 *
 * @property wakeAt The time the hero shows: the planned wake-up time, the time a run in progress counts to, or the time
 *   the alarm began to ring.
 * @property isRinging Whether this is the alarm that rings right now, as no other one is planned.
 */
data class HeroAlarm(val alarm: Alarm, val wakeAt: Instant, val isRinging: Boolean)

/**
 * The alarm the hero names.
 *
 * While an alarm rings, its banner shows it, so the hero names the one after it; if there is none, it names the ringing
 * one rather than saying that no alarm is set. In every other state of a run, such as the light before the alarm or a
 * snooze, the run is still ahead: it counts with the time the run counts to, as the stored plan of the alarm may
 * already be its next day, or nothing for a one-time alarm.
 *
 * @param running The run in progress, or null.
 */
fun heroAlarm(alarms: List<Alarm>, running: RunningAlarm?): HeroAlarm? {
    val runAlarm = running?.let { run -> alarms.firstOrNull { it.id == run.alarmId } }
    val next = alarms.filter { it.id != running?.alarmId }.nextAlarm()?.let { HeroAlarm(it, it.plannedWakeAt!!, isRinging = false) }
    if (running == null || runAlarm == null) return next
    if (running.status.kind == RunStatusKind.RINGING) {
        return next ?: HeroAlarm(runAlarm, running.status.countsTo, isRinging = true)
    }
    val run = HeroAlarm(runAlarm, running.status.countsTo, isRinging = false)
    return if (next != null && next.wakeAt < run.wakeAt) next else run
}
