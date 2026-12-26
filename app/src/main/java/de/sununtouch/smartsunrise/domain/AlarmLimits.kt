package de.sununtouch.smartsunrise.domain

/**
 * How far the settings of an alarm go, for the controls of the editor and for alarms from a backup file, see
 * [withinLimits]. The domain model does not refuse a value beyond them, as an alarm that is stored has to stay readable.
 */
object AlarmLimits {
    val SNOOZE_MINUTES = 0..60
    val RING_MINUTES = 1..30
    val PAUSE_MINUTES = 1..30
    val FADE_IN_SECONDS = 0..300
    val PLASMA_PERCENT = 50..200
    val FRACTAL_RINGS_PERCENT = 50..200
    val FRACTAL_SPEED_PERCENT = 50..500

    /** Far above any name typed by hand. One of some megabytes would keep Android from reading the list of all alarms. */
    const val NAME_LENGTH = 500

    /** Far above any real address of a sound, even one with a long path in it. */
    const val SOUND_URI_LENGTH = 8_000

    /** A day. A start beyond the end of the sound plays it from its beginning. */
    const val SOUND_START_SECONDS = 24 * 60 * 60
}

/**
 * This alarm with every value beyond [AlarmLimits] at the nearest one that the app offers, for an alarm from a file that
 * anyone may have changed. A name too long is cut, and a sound whose address is too long gives way to the system sound.
 */
fun Alarm.withinLimits(): Alarm = copy(
    name = name.cutTo(AlarmLimits.NAME_LENGTH),
    snoozeMinutes = snoozeMinutes.coerceIn(AlarmLimits.SNOOZE_MINUTES),
    snoozeLimit = snoozeLimit.coerceIn(0, Steps.SNOOZE_LIMIT.max),
    sound = sound.copy(
        uri = sound.uri?.takeIf { it.length <= AlarmLimits.SOUND_URI_LENGTH },
        startOffsetSeconds = sound.startOffsetSeconds.coerceAtMost(AlarmLimits.SOUND_START_SECONDS),
        fadeInSeconds = sound.fadeInSeconds.coerceIn(AlarmLimits.FADE_IN_SECONDS),
    ),
    leadSound = leadSound.copy(
        uri = leadSound.uri?.takeIf { it.length <= AlarmLimits.SOUND_URI_LENGTH },
        leadMinutes = leadSound.leadMinutes.coerceAtMost(NextAlarmCalculator.MAX_LEAD_MINUTES),
    ),
    screenLight = screenLight.withinLimits().let { light ->
        light.copy(dayLooks = light.dayLooks.mapValues { (_, look) -> look.withinLimits() })
    },
    ledLight = ledLight.copy(leadMinutes = ledLight.leadMinutes.coerceAtMost(NextAlarmCalculator.MAX_LEAD_MINUTES)),
    ringing = ringing.copy(
        ringMinutes = ringing.ringMinutes.coerceIn(AlarmLimits.RING_MINUTES),
        repeatCount = ringing.repeatCount.coerceAtMost(Steps.REPEATS.max),
        pauseMinutes = ringing.pauseMinutes.coerceIn(AlarmLimits.PAUSE_MINUTES),
    ),
)

private fun ScreenLight.withinLimits(): ScreenLight = copy(
    leadMinutes = leadMinutes.coerceAtMost(NextAlarmCalculator.MAX_LEAD_MINUTES),
    plasmaSizePercent = plasmaSizePercent.coerceIn(AlarmLimits.PLASMA_PERCENT),
    plasmaSpeedPercent = plasmaSpeedPercent.coerceIn(AlarmLimits.PLASMA_PERCENT),
    fractalSpeedPercent = fractalSpeedPercent.coerceIn(AlarmLimits.FRACTAL_SPEED_PERCENT),
    fractalRingsPercent = fractalRingsPercent.coerceIn(AlarmLimits.FRACTAL_RINGS_PERCENT),
    fractalStartLevel = fractalStartLevel.coerceIn(0, MandelbrotZoom.MAX_FIRST_LEVEL),
    fractalJumps = fractalJumps.coerceIn(1, MandelbrotZoom.MAX_LEVELS_PER_TARGET),
)

/** The first [length] characters, without half of an emoji at the end. */
private fun String.cutTo(length: Int): String =
    if (this.length <= length) this else take(length).let { if (it.last().isHighSurrogate()) it.dropLast(1) else it }
