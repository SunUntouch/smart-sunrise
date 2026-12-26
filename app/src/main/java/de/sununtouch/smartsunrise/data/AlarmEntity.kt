package de.sununtouch.smartsunrise.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.AlarmLock
import de.sununtouch.smartsunrise.domain.AutoLight
import de.sununtouch.smartsunrise.domain.AutoLightFallback
import de.sununtouch.smartsunrise.domain.AutoLightLevel
import de.sununtouch.smartsunrise.domain.DismissTask
import de.sununtouch.smartsunrise.domain.DismissTaskKind
import de.sununtouch.smartsunrise.domain.DismissTaskLevel
import de.sununtouch.smartsunrise.domain.AlarmSound
import de.sununtouch.smartsunrise.domain.AlarmVibration
import de.sununtouch.smartsunrise.domain.LeadSound
import de.sununtouch.smartsunrise.domain.LightPlayPulse
import de.sununtouch.smartsunrise.domain.LightPlayScale
import de.sununtouch.smartsunrise.domain.LightPlayStyle
import de.sununtouch.smartsunrise.domain.LedLight
import de.sununtouch.smartsunrise.domain.RingBehavior
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.SunDirection
import de.sununtouch.smartsunrise.domain.FractalQuality
import de.sununtouch.smartsunrise.domain.SunSizeMode
import de.sununtouch.smartsunrise.domain.SunriseVariation
import de.sununtouch.smartsunrise.domain.SunStyle
import de.sununtouch.smartsunrise.domain.ShaderTuning
import de.sununtouch.smartsunrise.domain.SunriseEffect
import de.sununtouch.smartsunrise.domain.epochDayOrNull
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime

/**
 * Database row of an [Alarm].
 *
 * The auto-generated key uses SQLite AUTOINCREMENT, so the ID of a deleted alarm is never reused and
 * a stale system alarm can never fire for a different alarm.
 */
@Entity(tableName = "alarms")
data class AlarmEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val name: String,
    val minuteOfDay: Int,
    val repeatDaysMask: Int,
    val enabled: Boolean,
    val snoozeMinutes: Int,
    val soundUri: String?,
    val soundStartOffsetSeconds: Int,
    val soundVolumePercent: Int,
    val soundFadeInEnabled: Boolean,
    val soundFadeInSeconds: Int,
    val vibrationEnabled: Boolean,
    val vibrationStrengthPercent: Int,
    val screenEnabled: Boolean,
    val screenBrightnessPercent: Int,
    val screenLeadMinutes: Int,
    val screenStartColor: Int,
    val screenEndColor: Int,
    val screenFadeBetweenColors: Boolean,
    val ledEnabled: Boolean,
    val ledLeadMinutes: Int,
    val snoozedUntilEpochMillis: Long?,
    val plannedWakeAtEpochMillis: Long?,
    // The default values fill in the existing rows when the database is migrated.
    @ColumnInfo(defaultValue = "10") val ringMinutes: Int,
    @ColumnInfo(defaultValue = "2") val repeatCount: Int,
    @ColumnInfo(defaultValue = "10") val pauseMinutes: Int,
    @ColumnInfo(defaultValue = "0") val unansweredRuns: Int,
    @ColumnInfo(defaultValue = "0") val deleteAfterRinging: Boolean,
    @ColumnInfo(defaultValue = "NONE") val lock: String,
    @ColumnInfo(defaultValue = "0") val autoLightEnabled: Boolean,
    @ColumnInfo(defaultValue = "BRIGHT") val autoLightLevel: String,
    @ColumnInfo(defaultValue = "LIGHT") val autoLightFallback: String,
    @ColumnInfo(defaultValue = "NONE") val dismissTaskKind: String,
    @ColumnInfo(defaultValue = "EASY") val dismissTaskLevel: String,
    @ColumnInfo(defaultValue = "1") val dismissTaskCount: Int,
    @ColumnInfo(defaultValue = "0") val dismissTaskSounds: Boolean,
    @ColumnInfo(defaultValue = "40") val dismissTaskSoundVolume: Int,
    // Existing alarms keep the gradient they were set up with.
    @ColumnInfo(defaultValue = "GRADIENT") val screenEffect: String,
    @ColumnInfo(defaultValue = "50") val screenSunSizePercent: Int,
    @ColumnInfo(defaultValue = "50") val screenGlowPercent: Int,
    @ColumnInfo(defaultValue = "20") val screenSunSmallSizePercent: Int,
    @ColumnInfo(defaultValue = "CONSTANT") val screenSunSizeMode: String,
    @ColumnInfo(defaultValue = "FROM_BOTTOM") val screenSunDirection: String,
    @ColumnInfo(defaultValue = "NATURAL") val screenSunStyle: String,
    @ColumnInfo(defaultValue = "100") val screenPlasmaSizePercent: Int,
    @ColumnInfo(defaultValue = "100") val screenPlasmaSpeedPercent: Int,
    @ColumnInfo(defaultValue = "100") val screenFractalSpeedPercent: Int,
    @ColumnInfo(defaultValue = "100") val screenFractalRingsPercent: Int,
    @ColumnInfo(defaultValue = "MEDIUM") val screenFractalQuality: String,
    @ColumnInfo(defaultValue = "0") val screenFractalRotation: Boolean,
    @ColumnInfo(defaultValue = "2") val screenFractalStartLevel: Int,
    @ColumnInfo(defaultValue = "5") val screenFractalJumps: Int,
    @ColumnInfo(defaultValue = "NONE") val screenVariation: String,
    @ColumnInfo(defaultValue = "") val screenRotationEffects: String,
    @ColumnInfo(defaultValue = "0") val screenRandomColors: Boolean,
    @ColumnInfo(defaultValue = "") val screenDayLooks: String,
    @ColumnInfo(defaultValue = "0") val screenRandomSeed: Int,
    val lastRotationEffect: String?,
    val lastRotationEpochDay: Long?,
    val skippedEpochDay: Long?,
    @ColumnInfo(defaultValue = "0") val snoozeKeepsLight: Boolean,
    @ColumnInfo(defaultValue = "0") val snoozeLimit: Int,
    @ColumnInfo(defaultValue = "0") val snoozeCount: Int,
    @ColumnInfo(defaultValue = "0") val ledGradual: Boolean,
    @ColumnInfo(defaultValue = "0") val leadSoundEnabled: Boolean,
    val leadSoundUri: String?,
    @ColumnInfo(defaultValue = "10") val leadSoundMinutes: Int,
    @ColumnInfo(defaultValue = "1") val leadSoundFades: Boolean,
    @ColumnInfo(defaultValue = "5") val leadSoundStartVolumePercent: Int,
    @ColumnInfo(defaultValue = "30") val leadSoundEndVolumePercent: Int,
    @ColumnInfo(defaultValue = "1") val leadSoundBlendRepeats: Boolean,
    @ColumnInfo(defaultValue = "1") val soundBlendRepeats: Boolean,
    @ColumnInfo(defaultValue = ShaderTuning.DEFAULT_STYLE_NAME) val screenLightPlayStyle: String,
    @ColumnInfo(defaultValue = ShaderTuning.DEFAULT_PULSE_NAME) val screenLightPlayPulse: String,
    @ColumnInfo(defaultValue = ShaderTuning.DEFAULT_SCALE_NAME) val screenLightPlayScale: String,
    @ColumnInfo(defaultValue = ShaderTuning.DEFAULT_FRAMES_PER_SECOND_TEXT) val screenLightPlayFramesPerSecond: Int,
    @ColumnInfo(defaultValue = "") val screenExtendedEffects: String,
    val wakeAtAfterRunEpochMillis: Long?,
)

private const val MINUTES_PER_HOUR = 60

/** One column per setting, so that a new setting is one more automatic migration; the extended effects share one. */
internal fun Alarm.toEntity() = AlarmEntity(
    id = id,
    name = name,
    minuteOfDay = time.hour * MINUTES_PER_HOUR + time.minute,
    repeatDaysMask = repeatDays.toMask(),
    enabled = enabled,
    snoozeMinutes = snoozeMinutes,
    soundUri = sound.uri,
    soundStartOffsetSeconds = sound.startOffsetSeconds,
    soundVolumePercent = sound.volumePercent,
    soundFadeInEnabled = sound.fadeInEnabled,
    soundFadeInSeconds = sound.fadeInSeconds,
    soundBlendRepeats = sound.blendRepeats,
    vibrationEnabled = vibration.enabled,
    vibrationStrengthPercent = vibration.strengthPercent,
    screenEnabled = screenLight.enabled,
    screenBrightnessPercent = screenLight.brightnessPercent,
    screenLeadMinutes = screenLight.leadMinutes,
    screenStartColor = screenLight.startColor,
    screenEndColor = screenLight.endColor,
    screenFadeBetweenColors = screenLight.fadeBetweenColors,
    ledEnabled = ledLight.enabled,
    ledLeadMinutes = ledLight.leadMinutes,
    snoozedUntilEpochMillis = snoozedUntil?.toEpochMilli(),
    plannedWakeAtEpochMillis = plannedWakeAt?.toEpochMilli(),
    wakeAtAfterRunEpochMillis = wakeAtAfterRun?.toEpochMilli(),
    ringMinutes = ringing.ringMinutes,
    repeatCount = ringing.repeatCount,
    pauseMinutes = ringing.pauseMinutes,
    unansweredRuns = unansweredRuns,
    deleteAfterRinging = deleteAfterRinging,
    lock = lock.name,
    autoLightEnabled = autoLight.enabled,
    autoLightLevel = autoLight.level.name,
    autoLightFallback = autoLight.fallback.name,
    dismissTaskKind = dismissTask.kind.name,
    dismissTaskLevel = dismissTask.level.name,
    dismissTaskCount = dismissTask.count,
    dismissTaskSounds = dismissTask.sounds,
    dismissTaskSoundVolume = dismissTask.soundVolumePercent,
    screenEffect = screenLight.effect.name,
    screenSunSizePercent = screenLight.sunSizePercent,
    screenGlowPercent = screenLight.glowPercent,
    screenSunSmallSizePercent = screenLight.sunSmallSizePercent,
    screenSunSizeMode = screenLight.sunSizeMode.name,
    screenSunDirection = screenLight.sunDirection.name,
    screenSunStyle = screenLight.sunStyle.name,
    screenPlasmaSizePercent = screenLight.plasmaSizePercent,
    screenPlasmaSpeedPercent = screenLight.plasmaSpeedPercent,
    screenFractalSpeedPercent = screenLight.fractalSpeedPercent,
    screenFractalRingsPercent = screenLight.fractalRingsPercent,
    screenFractalQuality = screenLight.fractalQuality.name,
    screenFractalRotation = screenLight.fractalRotation,
    screenFractalStartLevel = screenLight.fractalStartLevel,
    screenFractalJumps = screenLight.fractalJumps,
    screenVariation = screenLight.variation.name,
    screenRotationEffects = screenLight.rotationEffects.joinToString(",") { it.name },
    screenRandomColors = screenLight.randomColors,
    screenDayLooks = DayLooksJson.encode(screenLight.dayLooks),
    screenRandomSeed = screenLight.randomSeed,
    screenLightPlayStyle = screenLight.lightPlayStyle.name,
    screenLightPlayPulse = screenLight.lightPlayPulse.name,
    screenLightPlayScale = screenLight.lightPlayScale.name,
    screenLightPlayFramesPerSecond = screenLight.lightPlayFramesPerSecond,
    screenExtendedEffects = ExtendedEffectsJson.encode(screenLight.extendedEffects),
    lastRotationEffect = lastRotationEffect?.name,
    lastRotationEpochDay = lastRotationDay?.toEpochDay(),
    skippedEpochDay = skippedDate?.toEpochDay(),
    snoozeKeepsLight = snoozeKeepsLight,
    snoozeLimit = snoozeLimit,
    snoozeCount = snoozeCount,
    ledGradual = ledLight.gradual,
    leadSoundEnabled = leadSound.enabled,
    leadSoundUri = leadSound.uri,
    leadSoundMinutes = leadSound.leadMinutes,
    leadSoundFades = leadSound.fades,
    leadSoundStartVolumePercent = leadSound.startVolumePercent,
    leadSoundEndVolumePercent = leadSound.endVolumePercent,
    leadSoundBlendRepeats = leadSound.blendRepeats,
)

/** Builds the alarm from its columns. Checks in the domain model can throw on values that no version of the app writes. */
internal fun AlarmEntity.toDomain() = Alarm(
    id = id,
    name = name,
    time = LocalTime.of(minuteOfDay / MINUTES_PER_HOUR, minuteOfDay % MINUTES_PER_HOUR),
    repeatDays = repeatDaysMask.toDays(),
    enabled = enabled,
    snoozeMinutes = snoozeMinutes,
    leadSound = LeadSound(
        enabled = leadSoundEnabled,
        uri = leadSoundUri,
        leadMinutes = leadSoundMinutes,
        fades = leadSoundFades,
        startVolumePercent = leadSoundStartVolumePercent,
        endVolumePercent = leadSoundEndVolumePercent,
        blendRepeats = leadSoundBlendRepeats,
    ),
    sound = AlarmSound(
        uri = soundUri,
        startOffsetSeconds = soundStartOffsetSeconds,
        volumePercent = soundVolumePercent,
        fadeInEnabled = soundFadeInEnabled,
        fadeInSeconds = soundFadeInSeconds,
        blendRepeats = soundBlendRepeats,
    ),
    vibration = AlarmVibration(
        enabled = vibrationEnabled,
        strengthPercent = vibrationStrengthPercent,
    ),
    screenLight = ScreenLight(
        enabled = screenEnabled,
        brightnessPercent = screenBrightnessPercent,
        leadMinutes = screenLeadMinutes,
        startColor = screenStartColor,
        endColor = screenEndColor,
        fadeBetweenColors = screenFadeBetweenColors,
        // An unknown name, say after going back to an older version, must not break the alarm.
        effect = SunriseEffect.entries.firstOrNull { it.name == screenEffect } ?: SunriseEffect.GRADIENT,
        sunSizePercent = screenSunSizePercent,
        glowPercent = screenGlowPercent,
        sunSmallSizePercent = screenSunSmallSizePercent,
        sunSizeMode = SunSizeMode.entries.firstOrNull { it.name == screenSunSizeMode } ?: SunSizeMode.CONSTANT,
        sunDirection = SunDirection.entries.firstOrNull { it.name == screenSunDirection } ?: SunDirection.FROM_BOTTOM,
        sunStyle = SunStyle.entries.firstOrNull { it.name == screenSunStyle } ?: SunStyle.NATURAL,
        plasmaSizePercent = screenPlasmaSizePercent,
        plasmaSpeedPercent = screenPlasmaSpeedPercent,
        fractalSpeedPercent = screenFractalSpeedPercent,
        fractalRingsPercent = screenFractalRingsPercent,
        fractalQuality = FractalQuality.entries.firstOrNull { it.name == screenFractalQuality } ?: FractalQuality.MEDIUM,
        fractalRotation = screenFractalRotation,
        fractalStartLevel = screenFractalStartLevel,
        fractalJumps = screenFractalJumps,
        variation = SunriseVariation.entries.firstOrNull { it.name == screenVariation } ?: SunriseVariation.NONE,
        rotationEffects = screenRotationEffects.split(",").mapNotNull { name ->
            SunriseEffect.entries.firstOrNull { it.name == name }
        }.toSet(),
        randomColors = screenRandomColors,
        dayLooks = DayLooksJson.decode(screenDayLooks),
        randomSeed = screenRandomSeed,
        lightPlayStyle = LightPlayStyle.entries.firstOrNull { it.name == screenLightPlayStyle } ?: ShaderTuning.DEFAULT_STYLE,
        lightPlayPulse = LightPlayPulse.entries.firstOrNull { it.name == screenLightPlayPulse } ?: ShaderTuning.DEFAULT_PULSE,
        lightPlayScale = LightPlayScale.entries.firstOrNull { it.name == screenLightPlayScale } ?: ShaderTuning.DEFAULT_SCALE,
        lightPlayFramesPerSecond = ShaderTuning.frameRateOrDefault(screenLightPlayFramesPerSecond),
        extendedEffects = ExtendedEffectsJson.decode(screenExtendedEffects),
    ),
    ledLight = LedLight(
        enabled = ledEnabled,
        leadMinutes = ledLeadMinutes,
        gradual = ledGradual,
    ),
    snoozedUntil = snoozedUntilEpochMillis?.let(Instant::ofEpochMilli),
    plannedWakeAt = plannedWakeAtEpochMillis?.let(Instant::ofEpochMilli),
    wakeAtAfterRun = wakeAtAfterRunEpochMillis?.let(Instant::ofEpochMilli),
    ringing = RingBehavior(
        ringMinutes = ringMinutes,
        repeatCount = repeatCount,
        pauseMinutes = pauseMinutes,
    ),
    unansweredRuns = unansweredRuns,
    deleteAfterRinging = deleteAfterRinging,
    lock = AlarmLock.entries.firstOrNull { it.name == lock } ?: AlarmLock.NONE,
    autoLight = AutoLight(
        enabled = autoLightEnabled,
        level = AutoLightLevel.entries.firstOrNull { it.name == autoLightLevel } ?: AutoLightLevel.BRIGHT,
        fallback = AutoLightFallback.entries.firstOrNull { it.name == autoLightFallback } ?: AutoLightFallback.LIGHT,
    ),
    dismissTask = DismissTask(
        kind = DismissTaskKind.entries.firstOrNull { it.name == dismissTaskKind } ?: DismissTaskKind.NONE,
        level = DismissTaskLevel.entries.firstOrNull { it.name == dismissTaskLevel } ?: DismissTaskLevel.EASY,
        count = dismissTaskCount.coerceIn(DismissTask.COUNT_RANGE),
        sounds = dismissTaskSounds,
        soundVolumePercent = dismissTaskSoundVolume.coerceIn(DismissTask.SOUND_VOLUME_RANGE),
    ),
    lastRotationEffect = SunriseEffect.entries.firstOrNull { it.name == lastRotationEffect },
    lastRotationDay = lastRotationEpochDay?.let(::epochDayOrNull),
    skippedDate = skippedEpochDay?.let(::epochDayOrNull),
    snoozeKeepsLight = snoozeKeepsLight,
    snoozeLimit = snoozeLimit,
    snoozeCount = snoozeCount,
)

/** Stores the weekdays as one bit each, with Monday in the lowest bit. */
private fun Set<DayOfWeek>.toMask(): Int =
    fold(0) { mask, day -> mask or (1 shl day.ordinal) }

private fun Int.toDays(): Set<DayOfWeek> =
    DayOfWeek.entries.filterTo(mutableSetOf()) { this and (1 shl it.ordinal) != 0 }
