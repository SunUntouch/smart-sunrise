package de.sununtouch.smartsunrise.alarm

import android.content.Intent
import de.sununtouch.smartsunrise.domain.ScheduledRun
import de.sununtouch.smartsunrise.domain.ScheduledWake
import java.time.Instant

private const val EXTRA_ALARM_ID = "alarm_id"
private const val EXTRA_WAKE_AT = "wake_at"
private const val EXTRA_SCREEN_START_AT = "screen_start_at"
private const val EXTRA_LED_START_AT = "led_start_at"
private const val EXTRA_LEAD_SOUND_START_AT = "lead_sound_start_at"

/** Carries a run through a system alarm, which only keeps simple values. */
internal fun Intent.putRun(run: ScheduledRun): Intent = apply {
    putExtra(EXTRA_ALARM_ID, run.alarmId)
    putExtra(EXTRA_WAKE_AT, run.wake.wakeAt.toEpochMilli())
    run.wake.screenStartAt?.let { putExtra(EXTRA_SCREEN_START_AT, it.toEpochMilli()) }
    run.wake.ledStartAt?.let { putExtra(EXTRA_LED_START_AT, it.toEpochMilli()) }
    run.wake.leadSoundStartAt?.let { putExtra(EXTRA_LEAD_SOUND_START_AT, it.toEpochMilli()) }
}

/** Reads what [putRun] wrote, or null if this intent carries no run. */
internal fun Intent.getRun(): ScheduledRun? {
    if (!hasExtra(EXTRA_ALARM_ID) || !hasExtra(EXTRA_WAKE_AT)) return null
    return ScheduledRun(
        alarmId = getLongExtra(EXTRA_ALARM_ID, 0),
        wake = ScheduledWake(
            wakeAt = Instant.ofEpochMilli(getLongExtra(EXTRA_WAKE_AT, 0)),
            screenStartAt = getInstantExtra(EXTRA_SCREEN_START_AT),
            ledStartAt = getInstantExtra(EXTRA_LED_START_AT),
            leadSoundStartAt = getInstantExtra(EXTRA_LEAD_SOUND_START_AT),
        ),
    )
}

private fun Intent.getInstantExtra(name: String): Instant? =
    if (hasExtra(name)) Instant.ofEpochMilli(getLongExtra(name, 0)) else null
