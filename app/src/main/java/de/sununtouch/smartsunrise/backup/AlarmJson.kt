package de.sununtouch.smartsunrise.backup

import de.sununtouch.smartsunrise.data.AlarmEntity
import de.sununtouch.smartsunrise.data.BackupValueKind
import de.sununtouch.smartsunrise.data.toDomain
import de.sununtouch.smartsunrise.data.toEntity
import de.sununtouch.smartsunrise.domain.Alarm
import org.json.JSONObject
import java.time.DateTimeException
import java.time.LocalTime

/**
 * Writes an alarm or template into a backup file and reads it back, one JSON value per column of [AlarmEntity], under the
 * name of the column. Going through the columns keeps this in step with the database, which already turns every setting
 * into plain values and back.
 *
 * Reading is forgiving, like reading the database: a missing value, or one of the wrong kind or out of range, keeps the
 * default of a new alarm, and unknown names are ignored.
 */
internal object AlarmJson {

    /**
     * Columns that belong to the database or to the runs of an alarm, not to its settings. A test checks that every column
     * is either here or in [exportedNames].
     */
    val notExported: Set<String> = setOf(
        "id",
        "snoozedUntilEpochMillis",
        "plannedWakeAtEpochMillis",
        "wakeAtAfterRunEpochMillis",
        "unansweredRuns",
        "snoozeCount",
        "lastRotationEffect",
        "lastRotationEpochDay",
    )

    /** What a value missing from the file falls back to: a new alarm, switched off. */
    private val default: AlarmEntity = Alarm(time = LocalTime.of(DEFAULT_HOUR, 0)).toEntity()

    private val fields: List<Field<*>> = listOf(
        string("name", { it.name }) { e, v -> e.copy(name = v) },
        int("minuteOfDay", { it.minuteOfDay }) { e, v -> e.copy(minuteOfDay = v) },
        int("repeatDaysMask", { it.repeatDaysMask }) { e, v -> e.copy(repeatDaysMask = v) },
        boolean("enabled", { it.enabled }) { e, v -> e.copy(enabled = v) },
        int("snoozeMinutes", { it.snoozeMinutes }) { e, v -> e.copy(snoozeMinutes = v) },
        nullableString("soundUri", { it.soundUri }) { e, v -> e.copy(soundUri = v) },
        int("soundStartOffsetSeconds", { it.soundStartOffsetSeconds }) { e, v -> e.copy(soundStartOffsetSeconds = v) },
        int("soundVolumePercent", { it.soundVolumePercent }) { e, v -> e.copy(soundVolumePercent = v) },
        boolean("soundFadeInEnabled", { it.soundFadeInEnabled }) { e, v -> e.copy(soundFadeInEnabled = v) },
        int("soundFadeInSeconds", { it.soundFadeInSeconds }) { e, v -> e.copy(soundFadeInSeconds = v) },
        boolean("soundBlendRepeats", { it.soundBlendRepeats }) { e, v -> e.copy(soundBlendRepeats = v) },
        boolean("vibrationEnabled", { it.vibrationEnabled }) { e, v -> e.copy(vibrationEnabled = v) },
        int("vibrationStrengthPercent", { it.vibrationStrengthPercent }) { e, v -> e.copy(vibrationStrengthPercent = v) },
        boolean("screenEnabled", { it.screenEnabled }) { e, v -> e.copy(screenEnabled = v) },
        int("screenBrightnessPercent", { it.screenBrightnessPercent }) { e, v -> e.copy(screenBrightnessPercent = v) },
        int("screenLeadMinutes", { it.screenLeadMinutes }) { e, v -> e.copy(screenLeadMinutes = v) },
        int("screenStartColor", { it.screenStartColor }) { e, v -> e.copy(screenStartColor = v) },
        int("screenEndColor", { it.screenEndColor }) { e, v -> e.copy(screenEndColor = v) },
        boolean("screenFadeBetweenColors", { it.screenFadeBetweenColors }) { e, v -> e.copy(screenFadeBetweenColors = v) },
        string("screenEffect", { it.screenEffect }) { e, v -> e.copy(screenEffect = v) },
        int("screenSunSizePercent", { it.screenSunSizePercent }) { e, v -> e.copy(screenSunSizePercent = v) },
        int("screenGlowPercent", { it.screenGlowPercent }) { e, v -> e.copy(screenGlowPercent = v) },
        int("screenSunSmallSizePercent", { it.screenSunSmallSizePercent }) { e, v -> e.copy(screenSunSmallSizePercent = v) },
        string("screenSunSizeMode", { it.screenSunSizeMode }) { e, v -> e.copy(screenSunSizeMode = v) },
        string("screenSunDirection", { it.screenSunDirection }) { e, v -> e.copy(screenSunDirection = v) },
        string("screenSunStyle", { it.screenSunStyle }) { e, v -> e.copy(screenSunStyle = v) },
        int("screenPlasmaSizePercent", { it.screenPlasmaSizePercent }) { e, v -> e.copy(screenPlasmaSizePercent = v) },
        int("screenPlasmaSpeedPercent", { it.screenPlasmaSpeedPercent }) { e, v -> e.copy(screenPlasmaSpeedPercent = v) },
        int("screenFractalSpeedPercent", { it.screenFractalSpeedPercent }) { e, v -> e.copy(screenFractalSpeedPercent = v) },
        int("screenFractalRingsPercent", { it.screenFractalRingsPercent }) { e, v -> e.copy(screenFractalRingsPercent = v) },
        string("screenFractalQuality", { it.screenFractalQuality }) { e, v -> e.copy(screenFractalQuality = v) },
        boolean("screenFractalRotation", { it.screenFractalRotation }) { e, v -> e.copy(screenFractalRotation = v) },
        int("screenFractalStartLevel", { it.screenFractalStartLevel }) { e, v -> e.copy(screenFractalStartLevel = v) },
        int("screenFractalJumps", { it.screenFractalJumps }) { e, v -> e.copy(screenFractalJumps = v) },
        string("screenVariation", { it.screenVariation }) { e, v -> e.copy(screenVariation = v) },
        string("screenRotationEffects", { it.screenRotationEffects }) { e, v -> e.copy(screenRotationEffects = v) },
        boolean("screenRandomColors", { it.screenRandomColors }) { e, v -> e.copy(screenRandomColors = v) },
        // The looks per weekday stay the text of their column, which reading checks on its own.
        string("screenDayLooks", { it.screenDayLooks }) { e, v -> e.copy(screenDayLooks = v) },
        int("screenRandomSeed", { it.screenRandomSeed }) { e, v -> e.copy(screenRandomSeed = v) },
        boolean("ledEnabled", { it.ledEnabled }) { e, v -> e.copy(ledEnabled = v) },
        int("ledLeadMinutes", { it.ledLeadMinutes }) { e, v -> e.copy(ledLeadMinutes = v) },
        boolean("ledGradual", { it.ledGradual }) { e, v -> e.copy(ledGradual = v) },
        int("ringMinutes", { it.ringMinutes }) { e, v -> e.copy(ringMinutes = v) },
        int("repeatCount", { it.repeatCount }) { e, v -> e.copy(repeatCount = v) },
        int("pauseMinutes", { it.pauseMinutes }) { e, v -> e.copy(pauseMinutes = v) },
        boolean("deleteAfterRinging", { it.deleteAfterRinging }) { e, v -> e.copy(deleteAfterRinging = v) },
        string("lock", { it.lock }) { e, v -> e.copy(lock = v) },
        boolean("autoLightEnabled", { it.autoLightEnabled }) { e, v -> e.copy(autoLightEnabled = v) },
        string("autoLightLevel", { it.autoLightLevel }) { e, v -> e.copy(autoLightLevel = v) },
        string("autoLightFallback", { it.autoLightFallback }) { e, v -> e.copy(autoLightFallback = v) },
        string("dismissTaskKind", { it.dismissTaskKind }) { e, v -> e.copy(dismissTaskKind = v) },
        string("dismissTaskLevel", { it.dismissTaskLevel }) { e, v -> e.copy(dismissTaskLevel = v) },
        int("dismissTaskCount", { it.dismissTaskCount }) { e, v -> e.copy(dismissTaskCount = v) },
        boolean("dismissTaskSounds", { it.dismissTaskSounds }) { e, v -> e.copy(dismissTaskSounds = v) },
        int("dismissTaskSoundVolume", { it.dismissTaskSoundVolume }) { e, v -> e.copy(dismissTaskSoundVolume = v) },
        // A skipped day that has passed by now means nothing to the planning, so it can come along as it is.
        nullableLong("skippedEpochDay", { it.skippedEpochDay }) { e, v -> e.copy(skippedEpochDay = v) },
        boolean("snoozeKeepsLight", { it.snoozeKeepsLight }) { e, v -> e.copy(snoozeKeepsLight = v) },
        int("snoozeLimit", { it.snoozeLimit }) { e, v -> e.copy(snoozeLimit = v) },
        boolean("leadSoundEnabled", { it.leadSoundEnabled }) { e, v -> e.copy(leadSoundEnabled = v) },
        nullableString("leadSoundUri", { it.leadSoundUri }) { e, v -> e.copy(leadSoundUri = v) },
        int("leadSoundMinutes", { it.leadSoundMinutes }) { e, v -> e.copy(leadSoundMinutes = v) },
        boolean("leadSoundFades", { it.leadSoundFades }) { e, v -> e.copy(leadSoundFades = v) },
        int("leadSoundStartVolumePercent", { it.leadSoundStartVolumePercent }) { e, v -> e.copy(leadSoundStartVolumePercent = v) },
        int("leadSoundEndVolumePercent", { it.leadSoundEndVolumePercent }) { e, v -> e.copy(leadSoundEndVolumePercent = v) },
        boolean("leadSoundBlendRepeats", { it.leadSoundBlendRepeats }) { e, v -> e.copy(leadSoundBlendRepeats = v) },
        string("screenLightPlayStyle", { it.screenLightPlayStyle }) { e, v -> e.copy(screenLightPlayStyle = v) },
        string("screenLightPlayPulse", { it.screenLightPlayPulse }) { e, v -> e.copy(screenLightPlayPulse = v) },
        string("screenLightPlayScale", { it.screenLightPlayScale }) { e, v -> e.copy(screenLightPlayScale = v) },
        int("screenLightPlayFramesPerSecond", { it.screenLightPlayFramesPerSecond }) { e, v ->
            e.copy(screenLightPlayFramesPerSecond = v)
        },
        // Stays the text of its column like the looks per weekday, which reading checks on its own.
        string("screenExtendedEffects", { it.screenExtendedEffects }) { e, v -> e.copy(screenExtendedEffects = v) },
    )

    /** The columns that go into the file, in the order they are written. */
    val exportedNames: List<String> get() = fields.map { it.name }

    /** Everything about [alarm] apart from its ID and its runs. */
    fun encode(alarm: Alarm): JSONObject {
        val entity = alarm.toEntity()
        return JSONObject().apply { fields.forEach { it.write(entity, this) } }
    }

    /** Reads an alarm without an ID or runs, so that it can be stored as a new one. */
    fun decode(json: JSONObject): Alarm {
        val changes = fields.mapNotNull { it.read(json) }
        changes.fold(default) { entity, change -> change(entity) }.toDomainOrNull()?.let { return it }

        // Some value is out of range. Taking the values over one by one leaves out those that the alarm refuses.
        return changes.fold(default) { entity, change ->
            change(entity).takeIf { it.toDomainOrNull() != null } ?: entity
        }.toDomain()
    }

    /**
     * Whether [json] tells when the alarm rings: its time, its days and whether it is on. All three have been in every
     * backup, so a missing one is damage as well. The default that [decode] takes instead would ring at a wrong time.
     */
    fun hasReadableSchedule(json: JSONObject): Boolean {
        fun int(name: String) = BackupJson.valueOf(json.opt(name), BackupValueKind.INT) as Int?
        return int("minuteOfDay") in MINUTES_OF_DAY && int("repeatDaysMask") in DAY_MASKS && json.opt("enabled") is Boolean
    }

    /** Null if a check of the domain model refuses a value, which no version of the app writes, but a file can hold. */
    private fun AlarmEntity.toDomainOrNull(): Alarm? = try {
        toDomain()
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: DateTimeException) {
        // A time of day or a skipped day out of range.
        null
    }

    /**
     * One column in the file.
     *
     * @property isNullable Whether a JSON null is a value of its own, such as "no sound chosen". Otherwise it is ignored.
     */
    private class Field<T : Any>(
        val name: String,
        private val kind: BackupValueKind,
        private val isNullable: Boolean,
        private val get: (AlarmEntity) -> T?,
        private val set: (AlarmEntity, T?) -> AlarmEntity,
    ) {
        fun write(entity: AlarmEntity, json: JSONObject) {
            json.put(name, get(entity) ?: JSONObject.NULL)
        }

        /** The change that the file asks for, or null if the value is missing or of another kind. */
        fun read(json: JSONObject): ((AlarmEntity) -> AlarmEntity)? {
            if (!json.has(name)) return null
            val raw = json.get(name)
            if (raw == JSONObject.NULL) return if (isNullable) { entity -> set(entity, null) } else null
            @Suppress("UNCHECKED_CAST")
            val value = BackupJson.valueOf(raw, kind) as T? ?: return null
            return { entity -> set(entity, value) }
        }
    }

    private fun boolean(name: String, get: (AlarmEntity) -> Boolean, set: (AlarmEntity, Boolean) -> AlarmEntity) =
        Field(name, BackupValueKind.BOOLEAN, isNullable = false, get) { entity, value -> set(entity, requireNotNull(value)) }

    private fun int(name: String, get: (AlarmEntity) -> Int, set: (AlarmEntity, Int) -> AlarmEntity) =
        Field(name, BackupValueKind.INT, isNullable = false, get) { entity, value -> set(entity, requireNotNull(value)) }

    private fun string(name: String, get: (AlarmEntity) -> String, set: (AlarmEntity, String) -> AlarmEntity) =
        Field(name, BackupValueKind.STRING, isNullable = false, get) { entity, value -> set(entity, requireNotNull(value)) }

    private fun nullableString(name: String, get: (AlarmEntity) -> String?, set: (AlarmEntity, String?) -> AlarmEntity) =
        Field(name, BackupValueKind.STRING, isNullable = true, get, set)

    private fun nullableLong(name: String, get: (AlarmEntity) -> Long?, set: (AlarmEntity, Long?) -> AlarmEntity) =
        Field(name, BackupValueKind.LONG, isNullable = true, get, set)

    private const val DEFAULT_HOUR = 7
    private val MINUTES_OF_DAY = 0 until 24 * 60

    /** One bit per weekday, none for an alarm that rings once. */
    private val DAY_MASKS = 0 until (1 shl 7)
}
