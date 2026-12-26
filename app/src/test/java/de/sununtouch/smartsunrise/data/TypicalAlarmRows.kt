package de.sununtouch.smartsunrise.data

/**
 * Rows of the `alarms` table as users really have them, keyed by column name, for migration tests. They name the
 * columns of every version so far; [ExportedSchema.createDatabase] inserts only those an older version already has.
 */
object TypicalAlarmRows {

    /** The table both [AlarmDatabase] and [TemplateDatabase] keep their rows in. */
    const val TABLE = "alarms"

    /**
     * A weekday alarm with a value off the default in every column, so a migration that resets or mixes up a column
     * cannot go unnoticed. The columns of version 1 match the alarm the first migration test always used.
     */
    val work: Map<String, Any?> = mapOf(
        // Version 1
        "id" to 4L,
        "name" to "Work",
        "minuteOfDay" to 420,
        "repeatDaysMask" to 1,
        "enabled" to true,
        "snoozeMinutes" to 10,
        "soundUri" to "content://song",
        "soundStartOffsetSeconds" to 12,
        "soundVolumePercent" to 16,
        "soundFadeInEnabled" to false,
        "soundFadeInSeconds" to 0,
        "vibrationEnabled" to true,
        "vibrationStrengthPercent" to 50,
        "screenEnabled" to true,
        "screenBrightnessPercent" to 99,
        "screenLeadMinutes" to 30,
        "screenStartColor" to -65536,
        "screenEndColor" to -16776961,
        "screenFadeBetweenColors" to true,
        "ledEnabled" to false,
        "ledLeadMinutes" to 0,
        "snoozedUntilEpochMillis" to null,
        "plannedWakeAtEpochMillis" to 1_800_000_000_000L,
        // Added later, each off its default
        "ringMinutes" to 15,
        "repeatCount" to 3,
        "pauseMinutes" to 5,
        "unansweredRuns" to 1,
        "deleteAfterRinging" to true,
        "lock" to "DELETE",
        "autoLightEnabled" to true,
        "autoLightLevel" to "DIM",
        "autoLightFallback" to "LOCATION",
        "dismissTaskKind" to "MATH",
        "dismissTaskLevel" to "HARD",
        "dismissTaskCount" to 3,
        "dismissTaskSounds" to true,
        "dismissTaskSoundVolume" to 70,
        "screenEffect" to "RISING_SUN",
        "screenSunSizePercent" to 60,
        "screenGlowPercent" to 30,
        "screenSunSmallSizePercent" to 25,
        "screenSunSizeMode" to "GROWING",
        "screenSunDirection" to "FROM_TOP",
        "screenSunStyle" to "CLASSIC",
        "screenPlasmaSizePercent" to 80,
        "screenPlasmaSpeedPercent" to 120,
        "screenFractalSpeedPercent" to 90,
        "screenFractalRingsPercent" to 110,
        "screenFractalQuality" to "HIGH",
        "screenFractalRotation" to true,
        "screenFractalStartLevel" to 3,
        "screenFractalJumps" to 7,
        "screenVariation" to "ROTATE_EFFECTS",
        "screenRotationEffects" to "GRADIENT,PLASMA",
        "screenRandomColors" to true,
        "screenDayLooks" to """{"SATURDAY":{"startColor":-23296,"effect":"PLASMA"}}""",
        "screenRandomSeed" to 12_345L,
        "lastRotationEffect" to "PLASMA",
        "lastRotationEpochDay" to 20_800L,
        "skippedEpochDay" to 20_801L,
        "snoozeKeepsLight" to true,
        "snoozeLimit" to 3,
        "snoozeCount" to 1,
        "ledGradual" to true,
        "leadSoundEnabled" to true,
        "leadSoundUri" to "content://birds",
        "leadSoundMinutes" to 15,
        "leadSoundFades" to false,
        "leadSoundStartVolumePercent" to 10,
        "leadSoundEndVolumePercent" to 40,
        "leadSoundBlendRepeats" to false,
        "soundBlendRepeats" to false,
        "screenLightPlayStyle" to "AURORA",
        "screenLightPlayPulse" to "STRONG",
        "screenLightPlayScale" to "HALF",
        "screenLightPlayFramesPerSecond" to 30,
        "screenExtendedEffects" to """{"lastSimpleEffect":"MANDELBROT","plasmaSwirlPercent":80,"sunRaysPercent":70,""" +
            """"sunShimmerPercent":20,"sunGlowPercent":60,"sunLandscape":"SEA","sunLandscapeStyle":"SILHOUETTE",""" +
            """"sunLandscapeHeightPercent":35,"sunLandscapeHazePercent":20,"sunLandscapeMotionPercent":80,"fractalDepthPercent":65,"gradientCloudsPercent":70,""" +
            """"gradientCloudSpeedPercent":150}""",
        "wakeAtAfterRunEpochMillis" to 1_800_000_600_000L,
    )

    /**
     * A switched-off one-off alarm with the system sound, which names only the columns of version 1, so every later
     * column takes the default of the version it is created in, and every nullable column of version 1 is null.
     */
    val nap: Map<String, Any?> = mapOf(
        "id" to 9L,
        "name" to "",
        "minuteOfDay" to 0,
        "repeatDaysMask" to 0,
        "enabled" to false,
        "snoozeMinutes" to 5,
        "soundUri" to null,
        "soundStartOffsetSeconds" to 0,
        "soundVolumePercent" to 100,
        "soundFadeInEnabled" to true,
        "soundFadeInSeconds" to 60,
        "vibrationEnabled" to false,
        "vibrationStrengthPercent" to 100,
        "screenEnabled" to false,
        "screenBrightnessPercent" to 100,
        "screenLeadMinutes" to 20,
        "screenStartColor" to 0,
        "screenEndColor" to -1,
        "screenFadeBetweenColors" to false,
        "ledEnabled" to true,
        "ledLeadMinutes" to 5,
        "snoozedUntilEpochMillis" to null,
        "plannedWakeAtEpochMillis" to null,
    )

    /** Both rows, as [ExportedSchema.createDatabase] takes them. */
    val all: Map<String, List<Map<String, Any?>>> = mapOf(TABLE to listOf(work, nap))
}
