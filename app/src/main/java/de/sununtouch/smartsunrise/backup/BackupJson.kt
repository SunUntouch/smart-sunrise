package de.sununtouch.smartsunrise.backup

import de.sununtouch.smartsunrise.data.BackupValueKind
import de.sununtouch.smartsunrise.data.SettingsRepository
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.GeneratedVoice
import de.sununtouch.smartsunrise.domain.NextAlarmCalculator
import de.sununtouch.smartsunrise.domain.withinLimits
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.time.DateTimeException
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.time.ZonedDateTime

/**
 * The content of a backup file: alarms, templates, settings, and the scores and records of the games. Running timers, the
 * stopwatch and the state of alarm runs are not part of it.
 *
 * @property createdAt When the file was written, or null if a file does not tell.
 * @property appVersion The version of the app that wrote the file, or null if a file does not tell.
 * @property alarms The alarms without IDs, ready to be stored as new ones.
 * @property templates The templates without IDs.
 * @property settings Stored values by key name, see [SettingsRepository.BackupKeys.settings]. Unset ones are missing.
 * @property games Scores and records by key name, see [SettingsRepository.BackupKeys.games].
 * @property unreadableAlarms How many of [alarms] are switched off because the file does not tell when they ring.
 * @property lostEntries How many entries of the file are no alarm or template at all and are missing here.
 * @property passedAlarms How many of [alarms] are switched off because they were to ring once and that day is over, see
 * [withPassedAlarmsOff].
 */
data class BackupFile(
    val createdAt: Instant?,
    val appVersion: String?,
    val alarms: List<Alarm>,
    val templates: List<Alarm>,
    val settings: Map<String, Any>,
    val games: Map<String, Any>,
    val unreadableAlarms: Int = 0,
    val lostEntries: Int = 0,
    val passedAlarms: Int = 0,
) {
    /** What the user sees before choosing how to import the file. */
    val preview: BackupPreview
        get() = BackupPreview(
            createdAt = createdAt,
            appVersion = appVersion,
            alarmCount = alarms.size,
            templateCount = templates.size,
            alarmsWithOwnSound = alarms.count { it.hasOwnSoundFile },
            hasOwnTimerSound = SettingsRepository.BackupKeys.timerSoundUri(settings).isDeviceBound(),
            unreadableAlarms = unreadableAlarms,
            lostEntries = lostEntries,
            passedAlarms = passedAlarms,
        )

    /**
     * This backup with every one-time alarm switched off whose run lies between the writing of the file and [now]. Such an
     * alarm stores no date, so it would ring once more on the next day (smart-sunrise#179). Without a date of the file
     * nobody can tell, and the alarm stays on.
     */
    fun withPassedAlarmsOff(now: ZonedDateTime): BackupFile {
        val writtenAt = createdAt?.atZone(now.zone) ?: return this
        fun Alarm.hasPassed() = enabled && repeatDays.isEmpty() &&
            !NextAlarmCalculator.next(this, writtenAt).wakeAt.isAfter(now.toInstant())
        return copy(
            alarms = alarms.map { if (it.hasPassed()) it.copy(enabled = false) else it },
            passedAlarms = passedAlarms + alarms.count { it.hasPassed() },
        )
    }

    /**
     * These alarms of the device as they go into a file written at [now]: a one-time alarm that has begun to ring is
     * switched off. It is still on until its run ends, and restored on the same day it would ring once more on the next
     * (smart-sunrise#189).
     *
     * One that only shows its light stays on, as nobody was woken yet: a file restored before its time must still ring it,
     * and after that, [withPassedAlarmsOff] takes care of it. One that got a new time while it rang stays on as well, as
     * its planned run is still to come then (smart-sunrise#145).
     */
    fun withBegunAlarmsOff(now: ZonedDateTime): BackupFile {
        fun Alarm.hasBegun() = enabled && repeatDays.isEmpty() &&
            if (snoozedUntil == null) plannedWakeAt?.isAfter(now.toInstant()) == false else hasRungBefore(now)
        return copy(alarms = alarms.map { if (it.hasBegun()) it.copy(enabled = false) else it })
    }

    /**
     * Whether the time of this snoozing alarm is the one that it rang at, and not a new one set before the snooze, which
     * hides the plan for it. Then the time was over a while ago. A new time that is a little earlier than the old one looks
     * the same, and the alarm goes into the file switched off.
     */
    private fun Alarm.hasRungBefore(now: ZonedDateTime): Boolean =
        !NextAlarmCalculator.next(copy(snoozedUntil = null), now.minus(LONGEST_SNOOZING)).wakeAt.isAfter(now.toInstant())

    private companion object {
        /** How long after its time an alarm may still snooze to be taken for the same run. */
        val LONGEST_SNOOZING: Duration = Duration.ofHours(3)
    }
}

/**
 * The summary of a backup file for the import dialog.
 *
 * @property alarmsWithOwnSound Alarms that play a sound file of their own, chosen on the device that wrote the backup. Its
 * address may lead nowhere on another device. Such an alarm then rings with the alarm sound of the system, or with a
 * generated tone if that cannot be played either, as for any sound that cannot be played.
 * @property hasOwnTimerSound Whether the timer plays such a file. It only matters for replacing, which takes over the settings.
 * @property unreadableAlarms See [BackupFile.unreadableAlarms].
 * @property lostEntries See [BackupFile.lostEntries].
 * @property passedAlarms See [BackupFile.passedAlarms].
 */
data class BackupPreview(
    val createdAt: Instant?,
    val appVersion: String?,
    val alarmCount: Int,
    val templateCount: Int,
    val alarmsWithOwnSound: Int,
    val hasOwnTimerSound: Boolean,
    val unreadableAlarms: Int = 0,
    val lostEntries: Int = 0,
    val passedAlarms: Int = 0,
)

/** Why a file cannot be imported. Nothing has been changed in any of these cases. */
enum class BackupReadError {
    /** The file could not be read at all. */
    UNREADABLE,

    /** Larger than [BackupJson.MAX_BYTES], or with more alarms or templates than an import takes. */
    TOO_LARGE,

    /** Not JSON, for example a broken or cut-off file. */
    NOT_JSON,

    /** JSON, but not a backup of this app, or without a valid version. */
    NOT_A_BACKUP,

    /** A backup of a newer version of the app, whose format this version does not know. */
    NEWER_VERSION,
}

/** The outcome of reading a backup file. */
sealed interface BackupReadResult {
    data class Success(val backup: BackupFile) : BackupReadResult

    data class Failure(val error: BackupReadError) : BackupReadResult
}

/**
 * Writes and reads the backup file.
 *
 * Reading checks the whole file before anything is written: a file that is no backup of this app, or one of a newer
 * format, gives a [BackupReadError]. Within a valid file it is forgiving, like reading the database: unknown names are
 * ignored, and a value that is missing or of the wrong kind keeps its default. An alarm whose time, days or switch cannot
 * be read comes in switched off, and [BackupFile] counts it, as a default would make it ring at a wrong time. Values
 * beyond what the app offers are brought back into its limits, see [withinLimits].
 */
object BackupJson {
    const val FORMAT = "smart-sunrise-backup"

    /** Raised when an older version could no longer read a new file correctly. Additional values do not need it. */
    const val VERSION = 1

    /** Far above any real backup, which has some kilobytes per alarm, but small enough to read into memory at once. */
    const val MAX_BYTES = 5 * 1024 * 1024

    /** Far above any real use. Android also limits how many system alarms an app may set. */
    const val MAX_ALARMS = 200
    const val MAX_TEMPLATES = 200

    /** The text of a backup file, indented so that it can also be read by a person. */
    fun encode(backup: BackupFile): String = JSONObject()
        .put(KEY_FORMAT, FORMAT)
        .put(KEY_VERSION, VERSION)
        .put(KEY_CREATED_AT, backup.createdAt?.toString() ?: JSONObject.NULL)
        .put(KEY_APP_VERSION, backup.appVersion ?: JSONObject.NULL)
        .put(KEY_ALARMS, JSONArray().apply { backup.alarms.forEach { put(AlarmJson.encode(it)) } })
        .put(KEY_TEMPLATES, JSONArray().apply { backup.templates.forEach { put(AlarmJson.encode(it)) } })
        .put(KEY_SETTINGS, JSONObject(backup.settings))
        .put(KEY_GAMES, JSONObject(backup.games))
        .toString(INDENT)

    /** Reads at most [MAX_BYTES] from [input], which this does not close. Blocks, so it must not run on the main thread. */
    fun read(input: InputStream): BackupReadResult {
        val bytes = try {
            input.readAtMost(MAX_BYTES + 1)
        } catch (_: IOException) {
            return BackupReadResult.Failure(BackupReadError.UNREADABLE)
        }
        if (bytes.size > MAX_BYTES) return BackupReadResult.Failure(BackupReadError.TOO_LARGE)
        return decode(bytes.toString(Charsets.UTF_8))
    }

    /** Checks and reads the whole [text]. */
    fun decode(text: String): BackupReadResult = try {
        parse(text)
    } catch (_: StackOverflowError) {
        // The parser calls itself for every level, so a file built of a million brackets would end the app.
        BackupReadResult.Failure(BackupReadError.NOT_JSON)
    }

    private fun parse(text: String): BackupReadResult {
        val json = try {
            // An editor on Windows may have put a byte order mark in front.
            JSONObject(text.removePrefix(BYTE_ORDER_MARK))
        } catch (_: JSONException) {
            return BackupReadResult.Failure(BackupReadError.NOT_JSON)
        }

        if (json.opt(KEY_FORMAT) != FORMAT) return BackupReadResult.Failure(BackupReadError.NOT_A_BACKUP)
        val version = valueOf(json.opt(KEY_VERSION), BackupValueKind.INT) as Int?
        when {
            version == null || version < 1 -> return BackupReadResult.Failure(BackupReadError.NOT_A_BACKUP)
            version > VERSION -> return BackupReadResult.Failure(BackupReadError.NEWER_VERSION)
        }

        val alarmEntries = json.entries(KEY_ALARMS)
        val templateEntries = json.entries(KEY_TEMPLATES)
        val alarms = alarmEntries.filterNotNull()
        val templates = templateEntries.filterNotNull()
        if (alarms.size > MAX_ALARMS || templates.size > MAX_TEMPLATES) {
            return BackupReadResult.Failure(BackupReadError.TOO_LARGE)
        }

        return BackupReadResult.Success(
            BackupFile(
                createdAt = (json.opt(KEY_CREATED_AT) as? String)?.toInstantOrNull(),
                appVersion = json.opt(KEY_APP_VERSION) as? String,
                alarms = alarms.map(::decodeAlarm),
                templates = templates.map { AlarmJson.decode(it).withinLimits() },
                settings = json.values(KEY_SETTINGS, SettingsRepository.BackupKeys.settings),
                games = json.values(KEY_GAMES, SettingsRepository.BackupKeys.games),
                unreadableAlarms = alarms.count { !AlarmJson.hasReadableSchedule(it) },
                lostEntries = (alarmEntries + templateEntries).count { it == null },
            ),
        )
    }

    private fun decodeAlarm(json: JSONObject): Alarm {
        val alarm = AlarmJson.decode(json).withinLimits()
        return if (AlarmJson.hasReadableSchedule(json)) alarm else alarm.copy(enabled = false)
    }

    /**
     * [raw] as a value of [kind], or null if it is of another kind. A whole number may come as either Int or Long from the
     * parser, depending on its size, and only a fraction is refused.
     */
    internal fun valueOf(raw: Any?, kind: BackupValueKind): Any? = when (kind) {
        BackupValueKind.BOOLEAN -> raw as? Boolean
        BackupValueKind.INT -> when (raw) {
            is Int -> raw
            is Long -> raw.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()
            else -> null
        }
        BackupValueKind.LONG -> when (raw) {
            is Int -> raw.toLong()
            is Long -> raw
            else -> null
        }
        BackupValueKind.STRING -> raw as? String
    }

    /** The objects of the array under [key], with null for anything else in it, which is no alarm. */
    private fun JSONObject.entries(key: String): List<JSONObject?> {
        val array = optJSONArray(key) ?: return emptyList()
        return (0 until array.length()).map { array.optJSONObject(it) }
    }

    /** The known values of the object under [key] that have the right kind. */
    private fun JSONObject.values(key: String, kinds: Map<String, BackupValueKind>): Map<String, Any> {
        val section = optJSONObject(key) ?: return emptyMap()
        return kinds.mapNotNull { (name, kind) -> valueOf(section.opt(name), kind)?.let { name to it } }.toMap()
    }

    /** A date outside [PLAUSIBLE_YEARS] tells nothing about when the file was written, and an extreme one has no local time. */
    private fun String.toInstantOrNull(): Instant? = try {
        Instant.parse(this).takeIf { it.atOffset(ZoneOffset.UTC).year in PLAUSIBLE_YEARS }
    } catch (_: DateTimeException) {
        null
    }

    /** Stops after [limit] bytes, so that a huge file is not read into memory just to be refused. */
    private fun InputStream.readAtMost(limit: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(BUFFER_BYTES)
        while (output.size() < limit) {
            val count = read(buffer, 0, minOf(buffer.size, limit - output.size()))
            if (count < 0) break
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private const val KEY_FORMAT = "format"
    private const val KEY_VERSION = "version"
    private const val KEY_CREATED_AT = "createdAt"
    private const val KEY_APP_VERSION = "appVersion"
    private const val KEY_ALARMS = "alarms"
    private const val KEY_TEMPLATES = "templates"
    private const val KEY_SETTINGS = "settings"
    private const val KEY_GAMES = "games"

    /** From the year of the first version of the app on. An earlier date comes from a clock that was wrong. */
    private val PLAUSIBLE_YEARS = 2026..9999
    private const val INDENT = 2
    private const val BUFFER_BYTES = 8 * 1024
    private const val BYTE_ORDER_MARK = "\uFEFF"
}

/**
 * Whether the alarm plays a sound file chosen on its device, whose address may not exist on another one. The sounds of the
 * app and the default sound of the system are the same everywhere.
 */
internal val Alarm.hasOwnSoundFile: Boolean
    get() = sound.uri.isDeviceBound() || (leadSound.enabled && leadSound.uri.isDeviceBound())

private fun String?.isDeviceBound(): Boolean = when {
    this == null -> false
    GeneratedVoice.fromUri(this) != null -> false
    BUNDLED_SOUND_PREFIXES.any(::startsWith) -> false
    startsWith(SYSTEM_DEFAULT_SOUND_PREFIX) -> false
    else -> true
}

/**
 * The addresses of the sounds that come with the app, see `BundledSound`. They contain the package, which differs between
 * the release build and the debug build (suffix `.debug`), so a backup of either holds one of these.
 */
private val BUNDLED_SOUND_PREFIXES = listOf(
    "android.resource://de.sununtouch.smartsunrise/",
    "android.resource://de.sununtouch.smartsunrise.debug/",
)

/**
 * This address of a sound that comes with the app, pointed at the package [appPackage], so that a backup of the debug
 * build finds the sounds of the app in the release build and the other way round. Any other address stays as it is.
 */
internal fun String.forPackage(appPackage: String): String {
    val prefix = BUNDLED_SOUND_PREFIXES.firstOrNull(::startsWith) ?: return this
    return "android.resource://$appPackage/" + removePrefix(prefix)
}

/**
 * This backup with every address of a sound that comes with the app pointed at the package [appPackage], see
 * [String.forPackage]: the sounds of the alarms and templates and the text values of the settings, such as the timer sound.
 */
internal fun BackupFile.forPackage(appPackage: String): BackupFile {
    fun Alarm.moved() = copy(
        sound = sound.copy(uri = sound.uri?.forPackage(appPackage)),
        leadSound = leadSound.copy(uri = leadSound.uri?.forPackage(appPackage)),
    )
    return copy(
        alarms = alarms.map { it.moved() },
        templates = templates.map { it.moved() },
        settings = settings.mapValues { (_, value) -> (value as? String)?.forPackage(appPackage) ?: value },
    )
}

/** The placeholders for the default sounds of the system, such as `Settings.System.DEFAULT_ALARM_ALERT_URI`. */
private const val SYSTEM_DEFAULT_SOUND_PREFIX = "content://settings/system/"
