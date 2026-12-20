package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class NextAlarmCalculatorTest {

    private val berlin = ZoneId.of("Europe/Berlin")

    /** 2026-06-01 is a Monday. */
    private fun at(month: Int, day: Int, hour: Int, minute: Int = 0): ZonedDateTime =
        ZonedDateTime.of(2026, month, day, hour, minute, 0, 0, berlin)

    private fun alarm(
        hour: Int,
        minute: Int = 0,
        repeatDays: Set<DayOfWeek> = emptySet(),
        screenLead: Int? = null,
        ledLead: Int? = null,
    ) = Alarm(
        time = LocalTime.of(hour, minute),
        repeatDays = repeatDays,
        screenLight = ScreenLight(enabled = screenLead != null, leadMinutes = screenLead ?: 0),
        ledLight = LedLight(enabled = ledLead != null, leadMinutes = ledLead ?: 0),
    )

    @Test
    fun `one-shot alarm fires today when its time is still ahead`() {
        val wake = NextAlarmCalculator.next(alarm(7), at(6, 1, 6))

        assertEquals(at(6, 1, 7).toInstant(), wake.wakeAt)
    }

    @Test
    fun `one-shot alarm fires tomorrow when its time has passed`() {
        val wake = NextAlarmCalculator.next(alarm(7), at(6, 1, 8))

        assertEquals(at(6, 2, 7).toInstant(), wake.wakeAt)
    }

    @Test
    fun `alarm set for exactly now fires at the next occurrence`() {
        val wake = NextAlarmCalculator.next(alarm(7), at(6, 1, 7))

        assertEquals(at(6, 2, 7).toInstant(), wake.wakeAt)
    }

    @Test
    fun `repeating alarm skips to its next weekday`() {
        val alarm = alarm(7, repeatDays = setOf(DayOfWeek.THURSDAY))

        val wake = NextAlarmCalculator.next(alarm, at(6, 1, 6))

        assertEquals(at(6, 4, 7).toInstant(), wake.wakeAt)
    }

    @Test
    fun `repeating alarm on a single weekday returns one week later once its time has passed`() {
        val alarm = alarm(7, repeatDays = setOf(DayOfWeek.MONDAY))

        val wake = NextAlarmCalculator.next(alarm, at(6, 1, 8))

        assertEquals(at(6, 8, 7).toInstant(), wake.wakeAt)
    }

    @Test
    fun `repeating alarm wraps from Sunday to Monday`() {
        val alarm = alarm(7, repeatDays = setOf(DayOfWeek.MONDAY))

        // 2026-06-07 is a Sunday.
        val wake = NextAlarmCalculator.next(alarm, at(6, 7, 12))

        assertEquals(at(6, 8, 7).toInstant(), wake.wakeAt)
    }

    @Test
    fun `lights start their lead time before the wake-up time`() {
        val wake = NextAlarmCalculator.next(alarm(7, screenLead = 30, ledLead = 10), at(6, 1, 5))

        assertEquals(at(6, 1, 6, 30).toInstant(), wake.screenStartAt)
        assertEquals(at(6, 1, 6, 50).toInstant(), wake.ledStartAt)
        assertEquals(at(6, 1, 6, 30).toInstant(), wake.triggerAt)
    }

    @Test
    fun `lead sound starts before everything else and sets the trigger`() {
        val alarm = alarm(7, screenLead = 30).copy(leadSound = LeadSound(enabled = true, leadMinutes = 40))

        val wake = NextAlarmCalculator.next(alarm, at(6, 1, 5))

        assertEquals(at(6, 1, 6, 20).toInstant(), wake.leadSoundStartAt)
        assertEquals(at(6, 1, 6, 20).toInstant(), wake.triggerAt)
    }

    @Test
    fun `lead sound is off when disabled and after a snooze`() {
        val lead = LeadSound(enabled = false, leadMinutes = 40)
        assertNull(NextAlarmCalculator.next(alarm(7).copy(leadSound = lead), at(6, 1, 5)).leadSoundStartAt)

        val now = at(6, 1, 5)
        val snoozed = alarm(7).copy(
            leadSound = lead.copy(enabled = true),
            snoozedUntil = now.toInstant().plusSeconds(600),
        )
        assertNull(NextAlarmCalculator.next(snoozed, now).leadSoundStartAt)
    }

    @Test
    fun `lead sound moves between its volumes and can stay at one`() {
        val fading = LeadSound(fades = true, startVolumePercent = 10, endVolumePercent = 30)

        assertEquals(10, fading.volumeAt(-0.5))
        assertEquals(20, fading.volumeAt(0.5))
        assertEquals(30, fading.volumeAt(1.5))
        assertEquals(30, fading.copy(fades = false).volumeAt(0.0))
    }

    @Test
    fun `disabled lights have no start time and the alarm triggers at the wake-up time`() {
        val wake = NextAlarmCalculator.next(alarm(7), at(6, 1, 5))

        assertNull(wake.screenStartAt)
        assertNull(wake.ledStartAt)
        assertEquals(at(6, 1, 7).toInstant(), wake.triggerAt)
    }

    /** Legacy bug: the alarm moved to the next day although its wake-up time was still ahead. */
    @Test
    fun `repeating alarm keeps today when only the light start has passed`() {
        val now = at(6, 1, 6, 45)
        val alarm = alarm(7, repeatDays = setOf(DayOfWeek.MONDAY), screenLead = 30)

        val wake = NextAlarmCalculator.next(alarm, now)

        assertEquals(at(6, 1, 7).toInstant(), wake.wakeAt)
        assertEquals(now.toInstant(), wake.screenStartAt)
    }

    @Test
    fun `one-shot alarm shortens the light when its start has passed`() {
        val now = at(6, 1, 6, 45)

        val wake = NextAlarmCalculator.next(alarm(7, screenLead = 30), now)

        assertEquals(at(6, 1, 7).toInstant(), wake.wakeAt)
        assertEquals(now.toInstant(), wake.screenStartAt)
    }

    /** Legacy bug: the alarm rang again after about 25 seconds when the lead exceeded the snooze. */
    @Test
    fun `snooze shorter than the light lead waits for the full snooze time`() {
        val now = at(6, 1, 7).toInstant()
        val alarm = alarm(7, screenLead = 30, ledLead = 30).copy(snoozeMinutes = 10)

        val snoozed = alarm.copy(snoozedUntil = NextAlarmCalculator.snoozeUntil(alarm, now))
        val wake = NextAlarmCalculator.next(snoozed, at(6, 1, 7))

        assertEquals(now.plus(Duration.ofMinutes(10)), wake.wakeAt)
        assertEquals(wake.wakeAt, wake.triggerAt)
        assertNull(wake.screenStartAt)
        assertNull(wake.ledStartAt)
    }

    @Test
    fun `elapsed snooze is ignored`() {
        val alarm = alarm(7).copy(snoozedUntil = at(6, 1, 7, 10).toInstant())

        val wake = NextAlarmCalculator.next(alarm, at(6, 1, 8))

        assertEquals(at(6, 2, 7).toInstant(), wake.wakeAt)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `snoozing is rejected when the snooze time is zero`() {
        NextAlarmCalculator.snoozeUntil(alarm(7).copy(snoozeMinutes = 0), at(6, 1, 7).toInstant())
    }

    /** Legacy bug: days were added as fixed 24 hours, so the alarm was off by one hour. */
    @Test
    fun `wake-up time keeps its wall-clock time across the spring change`() {
        val wake = NextAlarmCalculator.next(alarm(7), at(3, 28, 22))

        assertEquals(ZonedDateTime.of(2026, 3, 29, 7, 0, 0, 0, berlin).toInstant(), wake.wakeAt)
    }

    /** Legacy bug: days were added as fixed 24 hours, so the alarm was off by one hour. */
    @Test
    fun `wake-up time keeps its wall-clock time across the autumn change`() {
        val wake = NextAlarmCalculator.next(alarm(7), at(10, 24, 22))

        assertEquals(ZonedDateTime.of(2026, 10, 25, 7, 0, 0, 0, berlin).toInstant(), wake.wakeAt)
    }

    @Test
    fun `time skipped by the spring change moves forward by the gap`() {
        val wake = NextAlarmCalculator.next(alarm(2, 30), at(3, 29, 0))

        assertEquals(ZonedDateTime.of(2026, 3, 29, 3, 30, 0, 0, berlin).toInstant(), wake.wakeAt)
    }

    @Test
    fun `time occurring twice in autumn uses its first occurrence`() {
        val wake = NextAlarmCalculator.next(alarm(2, 30), at(10, 25, 0))

        val firstOccurrence = ZonedDateTime.of(2026, 10, 25, 2, 30, 0, 0, berlin).withEarlierOffsetAtOverlap()
        assertEquals(firstOccurrence.toInstant(), wake.wakeAt)
    }

    @Test
    fun `time occurring twice in autumn does not fire again during the second occurrence`() {
        val secondPass = ZonedDateTime.of(2026, 10, 25, 2, 45, 0, 0, berlin).withLaterOffsetAtOverlap()

        val wake = NextAlarmCalculator.next(alarm(2, 30), secondPass)

        assertEquals(ZonedDateTime.of(2026, 10, 26, 2, 30, 0, 0, berlin).toInstant(), wake.wakeAt)
    }

    @Test
    fun `light lead counts real minutes across a daylight saving change`() {
        val wake = NextAlarmCalculator.next(alarm(3, 15, screenLead = 30), at(3, 29, 0))

        // 03:15 summer time minus 30 real minutes is 01:45 winter time.
        assertEquals(ZonedDateTime.of(2026, 3, 29, 1, 45, 0, 0, berlin).toInstant(), wake.screenStartAt)
    }

    // ---- The next run as it is planned ----

    /** A daily alarm at 07:00 with 20 minutes of light, planned for [plannedAt]. */
    private fun planned(plannedAt: ZonedDateTime?) =
        alarm(7, repeatDays = DayOfWeek.entries.toSet(), screenLead = 20)
            .copy(enabled = true, plannedWakeAt = plannedAt?.toInstant())

    @Test
    fun `planned run stays tomorrow after a run stopped during its light`() {
        // Stopped at 06:50 for 07:00: the controller planned the next day, while 07:00 of today still lies ahead.
        val wake = NextAlarmCalculator.nextPlanned(planned(at(6, 2, 7)), at(6, 1, 6, 50))!!

        assertEquals(at(6, 2, 7).toInstant(), wake.wakeAt)
        assertEquals(at(6, 2, 6, 40).toInstant(), wake.screenStartAt)
    }

    @Test
    fun `planned run ahead gives the same run as the calculation from now`() {
        val alarm = planned(at(6, 1, 7))

        assertEquals(NextAlarmCalculator.next(alarm, at(6, 1, 6)), NextAlarmCalculator.nextPlanned(alarm, at(6, 1, 6)))
    }

    @Test
    fun `planned run keeps a skipped day`() {
        // Today's run was stopped during its light, and tomorrow's run is skipped.
        val alarm = planned(at(6, 3, 7)).copy(skippedDate = LocalDate.of(2026, 6, 2))

        val wake = NextAlarmCalculator.nextPlanned(alarm, at(6, 1, 6, 50))!!

        assertEquals(at(6, 3, 7).toInstant(), wake.wakeAt)
    }

    @Test
    fun `planned run of a snoozed alarm is the snooze`() {
        val alarm = planned(at(6, 1, 7, 10)).copy(snoozedUntil = at(6, 1, 7, 10).toInstant())

        val wake = NextAlarmCalculator.nextPlanned(alarm, at(6, 1, 7, 2))!!

        assertEquals(at(6, 1, 7, 10).toInstant(), wake.wakeAt)
        assertNull(wake.screenStartAt)
    }

    @Test
    fun `alarm that is off has no planned run`() {
        assertNull(NextAlarmCalculator.nextPlanned(planned(at(6, 2, 7)).copy(enabled = false), at(6, 1, 6)))
    }

    @Test
    fun `planned run that has passed plans from now`() {
        // A run missed while the phone was off, not yet resolved by the controller.
        val wake = NextAlarmCalculator.nextPlanned(planned(at(5, 31, 7)), at(6, 1, 6))!!

        assertEquals(at(6, 1, 7).toInstant(), wake.wakeAt)
    }

    @Test
    fun `planned run without a stored moment plans from now`() {
        val wake = NextAlarmCalculator.nextPlanned(planned(null), at(6, 1, 6))!!

        assertEquals(at(6, 1, 7).toInstant(), wake.wakeAt)
    }

    // ---- Planning again after a run that ended during its light ----

    @Test
    fun `run stopped during its light is the ended run`() {
        assertEquals(at(6, 1, 7).toInstant(), NextAlarmCalculator.endedRun(planned(at(6, 2, 7)), at(6, 1, 6, 55)))
    }

    @Test
    fun `alarm planned as usual has no ended run`() {
        assertNull(NextAlarmCalculator.endedRun(planned(at(6, 1, 7)), at(6, 1, 6, 55)))
    }

    @Test
    fun `skipped day is no ended run`() {
        val alarm = planned(at(6, 2, 7)).copy(skippedDate = LocalDate.of(2026, 6, 1))

        assertNull(NextAlarmCalculator.endedRun(alarm, at(6, 1, 6, 55)))
    }

    @Test
    fun `snoozed alarm has no ended run`() {
        val alarm = planned(at(6, 2, 7)).copy(snoozedUntil = at(6, 1, 7, 5).toInstant())

        assertNull(NextAlarmCalculator.endedRun(alarm, at(6, 1, 6, 55)))
    }

    @Test
    fun `run whose light was shortened after the stop is still the ended run`() {
        // #101: stopped at 06:50 for 07:00 with 30 minutes of light, shortened to 5 minutes at 06:52, renamed at 06:53.
        // By the new lead the light starts at 06:55, after 06:53, yet the run of today ended at 06:50.
        val shortened = planned(at(6, 2, 7)).let { it.copy(screenLight = it.screenLight.copy(leadMinutes = 5)) }
        val now = at(6, 1, 6, 53)

        assertEquals(at(6, 1, 7).toInstant(), NextAlarmCalculator.endedRun(shortened, now))
        assertEquals(at(6, 1, 7), NextAlarmCalculator.replanFrom(shortened, shortened.copy(name = "Renamed"), now))
        assertEquals(at(6, 2, 7).toInstant(), NextAlarmCalculator.nextPlanned(shortened, now)!!.wakeAt)
    }

    @Test
    fun `run whose light was switched off after the stop is still the ended run`() {
        val dark = alarm(7, repeatDays = DayOfWeek.entries.toSet()).copy(enabled = true, plannedWakeAt = at(6, 2, 7).toInstant())

        assertEquals(at(6, 1, 7).toInstant(), NextAlarmCalculator.endedRun(dark, at(6, 1, 6, 55)))
    }

    @Test
    fun `run further ahead than the longest lead has not ended`() {
        val window = NextAlarmCalculator.MAX_LEAD_MINUTES.toLong()

        assertEquals(at(6, 1, 7).toInstant(), NextAlarmCalculator.endedRun(planned(at(6, 2, 7)), at(6, 1, 7).minusMinutes(window)))
        assertNull(NextAlarmCalculator.endedRun(planned(at(6, 2, 7)), at(6, 1, 7).minusMinutes(window + 1)))
    }

    @Test
    fun `stored lead longer than the window widens it`() {
        // A lead beyond what the editor and the remote control set, such as from an edited backup.
        val longLead = planned(at(6, 2, 7)).let { it.copy(screenLight = it.screenLight.copy(leadMinutes = 180)) }

        assertEquals(at(6, 1, 7).toInstant(), NextAlarmCalculator.endedRun(longLead, at(6, 1, 4, 30)))
    }

    @Test
    fun `stored run that does not follow the run of today is not trusted`() {
        val alarm = planned(at(6, 3, 7))

        assertNull(NextAlarmCalculator.endedRun(alarm, at(6, 1, 6, 55)))
        assertEquals(at(6, 1, 7).toInstant(), NextAlarmCalculator.nextPlanned(alarm, at(6, 1, 6, 55))!!.wakeAt)
    }

    @Test
    fun `stored run from before a change of the time zone is not trusted`() {
        // Planned for 07:00 in Berlin, the phone in Tokyo since, and the light of 07:00 there running.
        val tokyo = ZoneId.of("Asia/Tokyo")
        val now = ZonedDateTime.of(2026, 6, 1, 6, 50, 0, 0, tokyo)

        assertNull(NextAlarmCalculator.endedRun(planned(at(6, 1, 7)), now))
        assertEquals(now.withHour(7).withMinute(0).toInstant(), NextAlarmCalculator.nextPlanned(planned(at(6, 1, 7)), now)!!.wakeAt)
    }

    @Test
    fun `run stopped during its light on the day the clocks go forward is the ended run`() {
        // 02:30 does not exist on 29 March 2026 and rings at 03:30, so its light starts at 03:10.
        val alarm = alarm(2, 30, repeatDays = DayOfWeek.entries.toSet(), screenLead = 20)
            .copy(enabled = true, plannedWakeAt = at(3, 30, 2, 30).toInstant())
        val now = at(3, 29, 3, 20)
        val ringing = ZonedDateTime.of(2026, 3, 29, 3, 30, 0, 0, berlin)

        assertEquals(ringing.toInstant(), NextAlarmCalculator.endedRun(alarm, now))
        assertEquals(at(3, 30, 2, 30).toInstant(), NextAlarmCalculator.nextPlanned(alarm, now)!!.wakeAt)
    }

    @Test
    fun `a change that keeps time and days plans after the ended run`() {
        val stopped = planned(at(6, 2, 7))

        assertEquals(at(6, 1, 7), NextAlarmCalculator.replanFrom(stopped, stopped.copy(name = "Renamed"), at(6, 1, 6, 55)))
    }

    @Test
    fun `a new time or new days plan from now`() {
        val stopped = planned(at(6, 2, 7))
        val now = at(6, 1, 6, 55)

        assertEquals(now, NextAlarmCalculator.replanFrom(stopped, stopped.copy(time = LocalTime.of(7, 30)), now))
        assertEquals(now, NextAlarmCalculator.replanFrom(stopped, stopped.copy(repeatDays = setOf(DayOfWeek.MONDAY)), now))
    }

    @Test
    fun `skipping after a run stopped during its light skips the next day`() {
        assertEquals(LocalDate.of(2026, 6, 2), NextAlarmCalculator.nextRunDate(planned(at(6, 2, 7)), at(6, 1, 6, 55)))
    }

    @Test
    fun `skipping as usual skips the run of today`() {
        assertEquals(LocalDate.of(2026, 6, 1), NextAlarmCalculator.nextRunDate(planned(at(6, 1, 7)), at(6, 1, 6, 55)))
    }
}
