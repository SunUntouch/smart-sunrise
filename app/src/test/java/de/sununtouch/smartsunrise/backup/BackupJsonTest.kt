package de.sununtouch.smartsunrise.backup

import android.app.Application
import androidx.datastore.preferences.core.Preferences
import de.sununtouch.smartsunrise.data.AlarmEntity
import de.sununtouch.smartsunrise.data.DayLooksJson
import de.sununtouch.smartsunrise.data.SettingsRepository
import de.sununtouch.smartsunrise.data.TypicalAlarmRows
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.AlarmSound
import de.sununtouch.smartsunrise.domain.BeepVoice
import de.sununtouch.smartsunrise.domain.LeadSound
import de.sununtouch.smartsunrise.domain.RingBehavior
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.withinLimits
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.lang.reflect.Modifier
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

// Robolectric for the real org.json, which the Android stubs of a plain JVM test leave out.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class BackupJsonTest {

    @Test
    fun `every alarm column is exported or left out on purpose`() {
        val columns = AlarmEntity::class.java.declaredFields
            .filterNot { Modifier.isStatic(it.modifiers) }
            .map { it.name }
            .toSet()
        val exported = AlarmJson.exportedNames.toSet()

        assertEquals("A column is in both lists", emptySet<String>(), exported intersect AlarmJson.notExported)
        assertEquals(
            "Add the new column to AlarmJson, as a field or to notExported",
            columns,
            exported + AlarmJson.notExported,
        )
    }

    @Test
    fun `every settings key is backed up or left out on purpose`() {
        // The keys are private, so they are found by their type, which also finds a key added later.
        val keys = SettingsRepository::class.java.declaredFields
            .filter { Modifier.isStatic(it.modifiers) && Preferences.Key::class.java.isAssignableFrom(it.type) }
            .map { field ->
                field.isAccessible = true
                (field.get(null) as Preferences.Key<*>).name
            }
            .toSet()
        val settings = SettingsRepository.BackupKeys.settings.keys
        val games = SettingsRepository.BackupKeys.games.keys
        val left = SettingsRepository.BackupKeys.notBackedUp

        assertTrue("Found no keys, the lookup is broken", keys.size > 40)
        assertEquals(emptySet<String>(), settings intersect games)
        assertEquals(emptySet<String>(), (settings + games) intersect left)
        assertEquals("Add the new key to SettingsRepository.BackupKeys", keys, settings + games + left)
    }

    @Test
    fun `the left-out settings are exactly the agreed ones`() {
        assertEquals(
            setOf(
                "stopwatch", "timers", "timer_recents", "tutorial_done", "editor_mode_chosen", "vendor_hint_dismissed",
                "file_logging", "settings_reset", "auto_export_folder", "auto_export_folder_name", "auto_export_last",
                "auto_export_failed_since", "auto_export_reported", "auto_export_files",
                "auto_export_files_without_alarms", "auto_export_unfinished",
                // The remote control stays off after a restore, see BackupKeys.notBackedUp.
                "remote_group_1", "remote_group_2", "remote_group_3", "remote_group_4", "remote_guard_hours",
                // The pairing with the bridge belongs to this phone (smart-sunrise#85).
                "remote_bridge_paired",
            ),
            SettingsRepository.BackupKeys.notBackedUp,
        )
        assertEquals(
            setOf("game_scores", "game_records", "training_records", "sun_2048_best_level"),
            SettingsRepository.BackupKeys.games.keys,
        )
    }

    @Test
    fun `every exported column comes back with its value`() {
        // A row with a value off the database default in every column.
        val row = TypicalAlarmRows.work
        val json = JSONObject()
        AlarmJson.exportedNames.forEach { json.put(it, row.getValue(it) ?: JSONObject.NULL) }

        val alarm = AlarmJson.decode(json)
        val written = AlarmJson.encode(alarm)

        AlarmJson.exportedNames.filter { it != "screenDayLooks" }.forEach { name ->
            assertEquals(name, row[name].normalized(), written.get(name).normalized())
        }
        // The looks are written again in full, so their text differs while the looks are the same.
        assertEquals(DayLooksJson.decode(row.getValue("screenDayLooks") as String), alarm.screenLight.dayLooks)
        assertTrue(alarm.screenLight.dayLooks.isNotEmpty())
    }

    @Test
    fun `the runs of an alarm stay out of the file`() {
        val alarm = Alarm(
            id = 12,
            time = LocalTime.of(6, 30),
            enabled = true,
            snoozedUntil = Instant.parse("2026-12-17T05:40:00Z"),
            plannedWakeAt = Instant.parse("2026-12-17T05:30:00Z"),
            wakeAtAfterRun = Instant.parse("2026-12-17T07:30:00Z"),
            unansweredRuns = 2,
            snoozeCount = 1,
        )

        val json = AlarmJson.encode(alarm)

        AlarmJson.notExported.forEach { assertTrue(it, !json.has(it)) }
        assertEquals(alarm.duplicate(alarm.name).copy(enabled = true), AlarmJson.decode(json))
    }

    @Test
    fun `a whole file comes back the same`() {
        val backup = BackupFile(
            createdAt = Instant.parse("2026-12-17T03:00:00Z"),
            appVersion = "0.9.5.2",
            alarms = listOf(Alarm(time = LocalTime.of(6, 0), name = "Work", enabled = true)),
            templates = listOf(Alarm(time = LocalTime.of(9, 0), name = "Weekend")),
            settings = mapOf("theme_mode" to "DARK", "timer_duration" to 90_000L, "brightness_steps" to 20, "ask_on_save" to true),
            games = mapOf("sun_2048_best_level" to 9, "game_records" to "text"),
        )

        assertEquals(BackupReadResult.Success(backup), BackupJson.decode(BackupJson.encode(backup)))
    }

    @Test
    fun `missing, unknown and invalid values fall back to the defaults`() {
        val alarm = JSONObject()
            .put("name", 5)
            .put("minuteOfDay", 1500)
            .put("soundVolumePercent", 300)
            .put("screenBrightnessPercent", 0)
            .put("snoozeMinutes", 15)
            .put("enabled", "yes")
            .put("lock", "SOMETHING")
            .put("soundUri", JSONObject.NULL)
            .put("ringMinutes", JSONObject.NULL)
            .put("skippedEpochDay", Long.MAX_VALUE)
            .put("unknownSetting", true)
        val file = file()
            .put("alarms", JSONArray().put(alarm).put(42).put("text"))
            .put("templates", "not a list")
            .put("settings", JSONObject().put("theme_mode", 3).put("brightness_steps", 20).put("unknown", 1).put("sun_2048_best_level", 4))
            .put("games", JSONObject().put("sun_2048_best_level", 7.5).put("game_records", "records"))
            .put("createdAt", "yesterday")
            .put("somethingNew", JSONObject())

        val backup = (BackupJson.decode(file.toString()) as BackupReadResult.Success).backup

        assertEquals(listOf(Alarm(time = LocalTime.of(7, 0), snoozeMinutes = 15)), backup.alarms)
        assertEquals(emptyList<Alarm>(), backup.templates)
        assertEquals(mapOf("brightness_steps" to 20), backup.settings)
        assertEquals(mapOf("game_records" to "records"), backup.games)
        assertEquals(null, backup.createdAt)
        assertEquals("its time, its days and its switch", 1, backup.unreadableAlarms)
        assertEquals("42 and the text", 2, backup.lostEntries)
    }

    @Test
    fun `an alarm without a readable time, days or switch comes in switched off and is counted`() {
        val good = AlarmJson.encode(Alarm(name = "Early", time = LocalTime.of(5, 30), repeatDays = setOf(DayOfWeek.MONDAY), enabled = true))
        fun broken(name: String, value: Any?) = JSONObject(good.toString()).also { if (value == null) it.remove(name) else it.put(name, value) }
        val cases = listOf(
            broken("minuteOfDay", 9_999), broken("minuteOfDay", -1), broken("minuteOfDay", "05:30"), broken("minuteOfDay", null),
            broken("repeatDaysMask", "MONDAY"), broken("repeatDaysMask", 128), broken("repeatDaysMask", null),
            broken("enabled", "yes"), broken("enabled", null),
        )

        cases.forEach { json ->
            val backup = decoded(good, json)
            assertEquals("$json", listOf(true, false), backup.alarms.map { it.enabled })
            assertEquals("$json", "Early", backup.alarms.last().name)
            assertEquals("$json", 1, backup.preview.unreadableAlarms)
        }
        assertEquals(0, decoded(good).unreadableAlarms)
        assertEquals("the limits themselves are fine", 0, decoded(broken("minuteOfDay", 1439), broken("repeatDaysMask", 127), broken("repeatDaysMask", 0)).unreadableAlarms)
    }

    @Test
    fun `an entry that is no alarm or template is counted as lost`() {
        val file = file().put("alarms", JSONArray().put("broken").put(JSONObject())).put("templates", JSONArray().put(JSONObject.NULL))

        val preview = (BackupJson.decode(file.toString()) as BackupReadResult.Success).backup.preview

        assertEquals(1, preview.alarmCount)
        assertEquals(2, preview.lostEntries)
    }

    @Test
    fun `deeply nested JSON is a damaged file instead of a crash, also inside a text`() {
        val nested = "[".repeat(1_000_000)
        val inFile = file().toString().dropLast(1) + ",\"x\":" + nested
        val inText = file().put("alarms", JSONArray().put(JSONObject().put("screenDayLooks", "{\"MONDAY\":$nested"))).toString()

        listOf(inFile, inText).forEach {
            assertEquals(BackupReadResult.Failure(BackupReadError.NOT_JSON), BackupJson.decode(it))
        }
    }

    @Test
    fun `texts and times beyond what the app offers are brought back into its limits`() {
        val huge = JSONObject()
            .put("name", "x".repeat(499) + "\uD83D\uDE00")
            .put("soundUri", "content://" + "x".repeat(1_000_000))
            .put("leadSoundUri", "content://" + "x".repeat(1_000_000))
        listOf(
            "screenLeadMinutes", "ledLeadMinutes", "leadSoundMinutes", "snoozeMinutes", "ringMinutes", "pauseMinutes", "repeatCount",
            "snoozeLimit", "soundFadeInSeconds", "soundStartOffsetSeconds", "screenPlasmaSizePercent", "screenFractalJumps",
        ).forEach { huge.put(it, 1_000_000) }
        huge.put("screenDayLooks", """{"MONDAY": {"fractalJumps": 1000000}}""")
        val file = file().put("alarms", JSONArray().put(huge)).put("templates", JSONArray().put(huge))

        val backup = (BackupJson.decode(file.toString()) as BackupReadResult.Success).backup

        (backup.alarms + backup.templates).forEach { alarm ->
            assertEquals("no half emoji at the end", "x".repeat(499), alarm.name)
            assertEquals(null, alarm.sound.uri)
            assertEquals(null, alarm.leadSound.uri)
            assertEquals(listOf(120, 120, 120), listOf(alarm.screenLight.leadMinutes, alarm.ledLight.leadMinutes, alarm.leadSound.leadMinutes))
            assertEquals(60, alarm.snoozeMinutes)
            assertEquals(5, alarm.snoozeLimit)
            assertEquals(RingBehavior(ringMinutes = 30, repeatCount = 10, pauseMinutes = 30), alarm.ringing)
            assertEquals(300, alarm.sound.fadeInSeconds)
            assertEquals(86_400, alarm.sound.startOffsetSeconds)
            assertEquals(200, alarm.screenLight.plasmaSizePercent)
            assertEquals(10, alarm.screenLight.fractalJumps)
            assertEquals(10, alarm.screenLight.dayLooks.getValue(DayOfWeek.MONDAY).fractalJumps)
        }
    }

    @Test
    fun `everything the app itself can set passes the limits unchanged`() {
        val light = ScreenLight(leadMinutes = 120, plasmaSizePercent = 50, fractalSpeedPercent = 500, fractalStartLevel = 10, fractalJumps = 2)
        val alarm = Alarm(
            name = "x".repeat(500),
            time = LocalTime.of(5, 30),
            snoozeMinutes = 0,
            snoozeLimit = 0,
            ringing = RingBehavior(ringMinutes = 1, repeatCount = RingBehavior.UNTIL_STOPPED, pauseMinutes = 30),
            sound = AlarmSound(uri = "content://" + "x".repeat(4_000), fadeInSeconds = 300),
            screenLight = light.copy(dayLooks = mapOf(DayOfWeek.MONDAY to ScreenLight(plasmaSpeedPercent = 200))),
        )

        assertEquals(alarm, alarm.withinLimits())
    }

    @Test
    fun `a date that no backup can have counts as unknown`() {
        listOf("1970-01-01T00:00:00Z", "+1000000000-12-31T23:59:59Z", "-1000000000-01-01T00:00:00Z").forEach {
            val backup = (BackupJson.decode(file().put("createdAt", it).toString()) as BackupReadResult.Success).backup
            assertEquals(it, null, backup.createdAt)
        }
    }

    @Test
    fun `a one-time alarm whose run is over since the backup comes in switched off`() {
        val berlin = ZoneId.of("Europe/Berlin")
        // A Monday evening.
        val written = ZonedDateTime.of(2026, 12, 21, 22, 0, 0, 0, berlin)
        val once = Alarm(time = LocalTime.of(5, 30), enabled = true)
        val weekly = once.copy(repeatDays = setOf(DayOfWeek.TUESDAY))
        val skipsTuesday = once.copy(skippedDate = LocalDate.of(2026, 12, 22))
        val off = once.copy(enabled = false)
        val backup = BackupFile(written.toInstant(), null, listOf(once, weekly, skipsTuesday, off), emptyList(), emptyMap(), emptyMap())
        fun at(day: Int, hour: Int, minute: Int) = backup.withPassedAlarmsOff(ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, berlin))

        assertEquals("before its run", backup, at(22, 5, 29))
        val tuesday = at(22, 5, 30)
        assertEquals(listOf(false, true, true, false), tuesday.alarms.map { it.enabled })
        assertEquals(1, tuesday.preview.passedAlarms)
        assertEquals("the skipped day moved it to Wednesday", listOf(false, true, false, false), at(23, 6, 0).alarms.map { it.enabled })
        assertEquals("counted once, however often it is prepared", tuesday, tuesday.withPassedAlarmsOff(ZonedDateTime.of(2026, 12, 22, 6, 0, 0, 0, berlin)))

        assertEquals("a file of the future", backup, at(20, 6, 0))
        val undated = backup.copy(createdAt = null)
        assertEquals("nobody can tell", undated, undated.withPassedAlarmsOff(written.plusDays(9)))
    }

    @Test
    fun `broken files give their own errors`() {
        val cases = mapOf(
            """{"format": "smart-sunrise-backup", "version": 1, "alarms": [""" to BackupReadError.NOT_JSON,
            "" to BackupReadError.NOT_JSON,
            "[1, 2]" to BackupReadError.NOT_JSON,
            """{"format": "other-app", "version": 1}""" to BackupReadError.NOT_A_BACKUP,
            """{"version": 1, "alarms": []}""" to BackupReadError.NOT_A_BACKUP,
            """{"format": "smart-sunrise-backup"}""" to BackupReadError.NOT_A_BACKUP,
            """{"format": "smart-sunrise-backup", "version": "1"}""" to BackupReadError.NOT_A_BACKUP,
            """{"format": "smart-sunrise-backup", "version": 0}""" to BackupReadError.NOT_A_BACKUP,
            """{"format": "smart-sunrise-backup", "version": 2}""" to BackupReadError.NEWER_VERSION,
        )

        cases.forEach { (text, error) ->
            assertEquals(text, BackupReadResult.Failure(error), BackupJson.read(text.byteInputStream()))
        }
    }

    @Test
    fun `a file above the size limit is refused without reading it all`() {
        val stream = CountingStream(BackupJson.MAX_BYTES * 3L)

        assertEquals(BackupReadResult.Failure(BackupReadError.TOO_LARGE), BackupJson.read(stream))
        assertTrue(stream.served <= BackupJson.MAX_BYTES + 1L)
    }

    @Test
    fun `too many alarms or templates are refused`() {
        val many = JSONArray().apply { repeat(BackupJson.MAX_ALARMS + 1) { put(JSONObject()) } }

        assertEquals(BackupReadResult.Failure(BackupReadError.TOO_LARGE), BackupJson.decode(file().put("alarms", many).toString()))
        assertEquals(BackupReadResult.Failure(BackupReadError.TOO_LARGE), BackupJson.decode(file().put("templates", many).toString()))
    }

    @Test
    fun `a stream that fails gives its own error`() {
        val failing = object : InputStream() {
            override fun read(): Int = throw IOException("gone")
        }

        assertEquals(BackupReadResult.Failure(BackupReadError.UNREADABLE), BackupJson.read(failing))
    }

    @Test
    fun `a byte order mark in front is accepted`() {
        val text = "\uFEFF" + file().toString()

        assertTrue(BackupJson.read(ByteArrayInputStream(text.toByteArray())) is BackupReadResult.Success)
    }

    @Test
    fun `the preview counts the alarms whose sound file may be missing on another device`() {
        val time = LocalTime.of(7, 0)
        val alarms = listOf(
            Alarm(time = time, sound = AlarmSound(uri = "content://media/external/audio/media/31")),
            Alarm(time = time, leadSound = LeadSound(enabled = true, uri = "content://com.android.externalstorage.documents/x")),
            // Not counted: a lead sound that is switched off, the sounds of the app and of the system, and no sound at all.
            Alarm(time = time, leadSound = LeadSound(enabled = false, uri = "content://media/external/audio/media/31")),
            Alarm(time = time, sound = AlarmSound(uri = "android.resource://de.sununtouch.smartsunrise/raw/bird_forest")),
            Alarm(time = time, sound = AlarmSound(uri = BeepVoice().toUri())),
            Alarm(time = time, sound = AlarmSound(uri = "content://settings/system/alarm_alert")),
            Alarm(time = time),
        )
        val created = Instant.parse("2026-12-17T03:00:00Z")
        val backup = BackupFile(created, "0.9", alarms, listOf(Alarm(time = time)), emptyMap(), emptyMap())

        assertEquals(
            BackupPreview(createdAt = created, appVersion = "0.9", alarmCount = 7, templateCount = 1, alarmsWithOwnSound = 2, hasOwnTimerSound = false),
            backup.preview,
        )
    }

    @Test
    fun `the preview tells a timer sound of the device from those that are the same everywhere`() {
        fun hasOwnTimerSound(vararg settings: Pair<String, Any>) =
            BackupFile(null, null, emptyList(), emptyList(), mapOf(*settings), emptyMap()).preview.hasOwnTimerSound

        assertTrue(hasOwnTimerSound("timer_sound" to "content://media/external/audio/media/31"))
        assertFalse(hasOwnTimerSound("timer_sound" to "system"))
        assertFalse(hasOwnTimerSound("timer_sound" to "android.resource://de.sununtouch.smartsunrise/raw/x"))
        assertFalse(hasOwnTimerSound("timer_sound" to "android.resource://de.sununtouch.smartsunrise.debug/raw/x"))
        assertFalse(hasOwnTimerSound())
    }

    @Test
    fun `the sounds of the app in a debug backup count as the same everywhere`() {
        val alarm = Alarm(time = LocalTime.of(7, 0), sound = AlarmSound(uri = "$DEBUG_PREFIX/raw/bird_forest"))
        assertFalse(alarm.hasOwnSoundFile)
    }

    @Test
    fun `the sounds of the app are pointed at the package of the importing build, both ways`() {
        assertEquals("$DEBUG_PREFIX/raw/sea_waves", "$RELEASE_PREFIX/raw/sea_waves".forPackage(DEBUG_PACKAGE))
        assertEquals("$RELEASE_PREFIX/raw/sea_waves", "$DEBUG_PREFIX/raw/sea_waves".forPackage(RELEASE_PACKAGE))
        assertEquals("$RELEASE_PREFIX/raw/sea_waves", "$RELEASE_PREFIX/raw/sea_waves".forPackage(RELEASE_PACKAGE))
    }

    @Test
    fun `other sound addresses stay as they are`() {
        listOf(
            "content://media/external/audio/media/31",
            "content://settings/system/alarm_alert",
            BeepVoice().toUri(),
            "android.resource://com.example.other/raw/x",
            "system",
        ).forEach { assertEquals(it, it.forPackage(RELEASE_PACKAGE)) }
    }

    @Test
    fun `a whole backup is pointed at the package, alarms, lead sounds, templates and timer sound`() {
        val time = LocalTime.of(7, 0)
        val alarm = Alarm(
            time = time,
            sound = AlarmSound(uri = "$DEBUG_PREFIX/raw/bird_forest"),
            leadSound = LeadSound(enabled = true, uri = "$DEBUG_PREFIX/raw/sea_waves"),
        )
        val own = Alarm(time = time, sound = AlarmSound(uri = "content://media/external/audio/media/31"))
        val backup = BackupFile(null, null, listOf(alarm, own), listOf(alarm), mapOf("timer_sound" to "$DEBUG_PREFIX/raw/x", "volume" to 5), emptyMap())

        val moved = backup.forPackage(RELEASE_PACKAGE)

        val expected = alarm.copy(
            sound = alarm.sound.copy(uri = "$RELEASE_PREFIX/raw/bird_forest"),
            leadSound = alarm.leadSound.copy(uri = "$RELEASE_PREFIX/raw/sea_waves"),
        )
        assertEquals(listOf(expected, own), moved.alarms)
        assertEquals(listOf(expected), moved.templates)
        assertEquals(mapOf("timer_sound" to "$RELEASE_PREFIX/raw/x", "volume" to 5), moved.settings)
    }

    private companion object {
        const val RELEASE_PACKAGE = "de.sununtouch.smartsunrise"
        const val DEBUG_PACKAGE = "de.sununtouch.smartsunrise.debug"
        const val RELEASE_PREFIX = "android.resource://$RELEASE_PACKAGE"
        const val DEBUG_PREFIX = "android.resource://$DEBUG_PACKAGE"
    }

    private fun decoded(vararg alarms: JSONObject): BackupFile {
        val text = file().put("alarms", JSONArray().apply { alarms.forEach(::put) }).toString()
        return (BackupJson.decode(text) as BackupReadResult.Success).backup
    }

    private fun file() = JSONObject().put("format", BackupJson.FORMAT).put("version", BackupJson.VERSION)

    /** Compares whole numbers whatever their type, as the parser picks Int or Long by size. */
    private fun Any?.normalized(): Any? = when (this) {
        JSONObject.NULL -> null
        is Int -> toLong()
        else -> this
    }

    /** Serves [size] bytes of spaces and counts how many were taken. */
    private class CountingStream(private val size: Long) : InputStream() {
        var served = 0L

        override fun read(): Int = if (served < size) 32.also { served++ } else -1

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (served >= size) return -1
            val count = minOf(length.toLong(), size - served).toInt()
            buffer.fill(32, offset, offset + count)
            served += count
            return count
        }
    }
}
