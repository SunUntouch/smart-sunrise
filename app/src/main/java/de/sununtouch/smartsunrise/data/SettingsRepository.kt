package de.sununtouch.smartsunrise.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import de.sununtouch.smartsunrise.domain.DEFAULT_FILE_LOGGING
import de.sununtouch.smartsunrise.domain.AlarmSort
import de.sununtouch.smartsunrise.domain.AlarmSortKey
import de.sununtouch.smartsunrise.domain.EffectColorMode
import de.sununtouch.smartsunrise.domain.ExternalRequests
import de.sununtouch.smartsunrise.domain.GameRecord
import de.sununtouch.smartsunrise.domain.GameRecords
import de.sununtouch.smartsunrise.domain.GameSort
import de.sununtouch.smartsunrise.domain.GameSortKey
import de.sununtouch.smartsunrise.domain.MiniGame
import de.sununtouch.smartsunrise.domain.StopwatchEffectRule
import de.sununtouch.smartsunrise.domain.AppSettings
import de.sununtouch.smartsunrise.domain.AutoExport
import de.sununtouch.smartsunrise.domain.ThemeMode
import de.sununtouch.smartsunrise.domain.ClockWidgetStyle
import de.sununtouch.smartsunrise.domain.DismissTaskLevel
import de.sununtouch.smartsunrise.domain.CountdownTimer
import de.sununtouch.smartsunrise.domain.Stopwatch
import de.sununtouch.smartsunrise.domain.VolumeKeyAction
import de.sununtouch.smartsunrise.domain.WorldClock
import de.sununtouch.smartsunrise.domain.WorldClockDial
import de.sununtouch.smartsunrise.domain.WorldClockLayout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.time.Instant
import java.time.LocalDate

/**
 * All settings that are not part of one alarm, and the state of stopwatch and timers. Each setter saves right away and
 * writes the new value to the log, so that a morning can be traced back afterwards.
 *
 * The setters of preferences only log a write error, see [savingSettings], so that a screen needs no care of its own.
 * Those of the timers, the stopwatch and the daily backup, and [replaceBackupValues], throw, as their callers have to
 * know whether the value was written.
 *
 * @param externalRequestsDefault What other apps may ask for as long as the user has not changed it, see
 * [defaultExternalRequests].
 * @param remotePermissions The part of the settings that lies in a file of its own. Without it, the remote control is off
 * and cannot be switched on.
 */
class SettingsRepository(
    private val dataStore: DataStore<Preferences>,
    private val externalRequestsDefault: ExternalRequests = ExternalRequests(),
    private val remotePermissions: RemotePermissionsRepository? = null,
) {

    /** The settings without the [RemotePermissions], which are off here. */
    private val ownSettings: Flow<AppSettings> = dataStore.data.map { preferences ->
        AppSettings(
            themeMode = preferences[THEME_MODE]
                ?.let { name -> ThemeMode.entries.firstOrNull { it.name == name } }
                ?: ThemeMode.SYSTEM,
            themeColor = preferences[THEME_COLOR],
            brightnessSteps = (preferences[BRIGHTNESS_STEPS] ?: AppSettings.DEFAULT_BRIGHTNESS_STEPS)
                .coerceIn(AppSettings.BRIGHTNESS_STEPS_RANGE),
            undoSeconds = (preferences[UNDO_SECONDS] ?: AppSettings.DEFAULT_UNDO_SECONDS)
                .coerceIn(AppSettings.UNDO_SECONDS_RANGE),
            // On by default, as it is too late to turn it on after an alarm has failed.
            fileLoggingEnabled = preferences[FILE_LOGGING] ?: DEFAULT_FILE_LOGGING,
            vendorHintDismissed = preferences[VENDOR_HINT_DISMISSED] ?: false,
            confirmSwitchOff = preferences[CONFIRM_SWITCH_OFF] ?: true,
            askOnSave = preferences[ASK_ON_SAVE] ?: false,
            reminderNotification = preferences[REMINDER_NOTIFICATION] ?: false,
            lockScreenAlarms = preferences[LOCK_SCREEN_ALARMS] ?: false,
            wearableAlerts = preferences[WEARABLE_ALERTS] ?: false,
            alarmLiveUpdate = preferences[ALARM_LIVE_UPDATE] ?: false,
            darkStart = preferences[DARK_START] ?: false,
            simpleEditor = preferences[SIMPLE_EDITOR] ?: false,
            editorModeChosen = preferences[EDITOR_MODE_CHOSEN] ?: false,
            // An install from before the tutorial has answered the question of the first start, and an update must not
            // greet such a user as new.
            tutorialDone = preferences[TUTORIAL_DONE] ?: preferences[EDITOR_MODE_CHOSEN] ?: false,
            worldClocks = preferences[WORLD_CLOCKS]?.split(CLOCK_SEPARATOR)?.filter(String::isNotEmpty).orEmpty(),
            worldClockColors = WorldClock.colorsFromText(preferences[WORLD_CLOCK_COLORS]),
            worldClockLayout = preferences[WORLD_CLOCK_LAYOUT]
                ?.let { name -> WorldClockLayout.entries.firstOrNull { it.name == name } }
                ?: WorldClockLayout.LIST,
            externalRequests = ExternalRequests(
                setsAlarms = preferences[EXTERNAL_SETS_ALARMS] ?: externalRequestsDefault.setsAlarms,
                setsTimers = preferences[EXTERNAL_SETS_TIMERS] ?: externalRequestsDefault.setsTimers,
                shows = preferences[EXTERNAL_SHOWS] ?: externalRequestsDefault.shows,
                stopsRinging = preferences[EXTERNAL_STOPS_RINGING] ?: externalRequestsDefault.stopsRinging,
                alarmsWithLight = preferences[EXTERNAL_ALARMS_WITH_LIGHT] ?: externalRequestsDefault.alarmsWithLight,
                skipsEditor = preferences[EXTERNAL_SKIPS_EDITOR] ?: externalRequestsDefault.skipsEditor,
            ),
            // Older versions kept only the best score, which becomes the first of the list.
            gameRecords = preferences[GAME_RECORDS]?.let(GameRecords::fromText)
                ?: GameRecords.fromBestScores(MiniGame.scoresFromText(preferences[GAME_SCORES])),
            gameSounds = preferences[GAME_SOUNDS] ?: false,
            earlyBirdTilt = preferences[EARLY_BIRD_TILT] ?: false,
            trainingRecords = GameRecords.keyedFromText(preferences[TRAINING_RECORDS]),
            trainingLevel = preferences[TRAINING_LEVEL]?.let { name -> DismissTaskLevel.entries.firstOrNull { it.name == name } }
                ?: DismissTaskLevel.MEDIUM,
            sun2048BestLevel = preferences[SUN_2048_BEST_LEVEL] ?: 0,
            gameVibration = preferences[GAME_VIBRATION] ?: false,
            gameSort = GameSort(
                key = preferences[GAME_SORT]?.let { name -> GameSortKey.entries.firstOrNull { it.name == name } } ?: GameSortKey.NAME,
                isDescending = preferences[GAME_SORT_DESCENDING] ?: false,
            ),
            alarmSort = AlarmSort(
                key = preferences[ALARM_SORT]?.let { name -> AlarmSortKey.entries.firstOrNull { it.name == name } }
                    ?: AlarmSortKey.TIME,
                isDescending = preferences[ALARM_SORT_DESCENDING] ?: false,
            ),
            worldClockDials = WorldClock.dialsFromText(preferences[WORLD_CLOCK_DIALS]),
            stopwatch = Stopwatch.fromText(preferences[STOPWATCH]),
            stopwatchEffects = StopwatchEffectRule.listFromText(preferences[STOPWATCH_EFFECTS]),
            stopwatchEffectsTogether = preferences[STOPWATCH_EFFECTS_TOGETHER] ?: false,
            timerLiveUpdate = preferences[TIMER_LIVE_UPDATE] ?: true,
            stopwatchLiveUpdate = preferences[STOPWATCH_LIVE_UPDATE] ?: true,
            stopwatchEffectColorMode = preferences[STOPWATCH_EFFECT_COLOR_MODE]
                ?.let { name -> EffectColorMode.entries.firstOrNull { it.name == name } }
                ?: EffectColorMode.THEME,
            stopwatchEffectColor = preferences[STOPWATCH_EFFECT_COLOR] ?: AppSettings.DEFAULT_EFFECT_COLOR,
            timers = CountdownTimer.listFromText(preferences[TIMERS]),
            timerDurationMillis = preferences[TIMER_DURATION] ?: AppSettings.DEFAULT_TIMER_MILLIS,
            timerSoundUri = when (val uri = preferences[TIMER_SOUND]) {
                null -> AppSettings().timerSoundUri
                TIMER_SOUND_SYSTEM -> null
                else -> uri
            },
            timerVolumePercent = (preferences[TIMER_VOLUME] ?: AppSettings.DEFAULT_TIMER_VOLUME).coerceIn(0, 100),
            timerRingMinutes = (preferences[TIMER_RING_MINUTES] ?: AppSettings.DEFAULT_TIMER_RING_MINUTES)
                .coerceIn(AppSettings.TIMER_RING_MINUTES_RANGE),
            timerVibrates = preferences[TIMER_VIBRATES] ?: false,
            clockWidgetStyle = ClockWidgetStyle.fromText(preferences[CLOCK_WIDGET_STYLE]),
            clockWidgetNote = preferences[CLOCK_WIDGET_NOTE].orEmpty(),
            timerAddSeconds = (preferences[TIMER_ADD_SECONDS] ?: AppSettings.DEFAULT_TIMER_ADD_SECONDS)
                .coerceIn(AppSettings.TIMER_ADD_SECONDS_RANGE),
            timerPresetMinutes = preferences[TIMER_PRESETS]?.split(CLOCK_SEPARATOR)?.mapNotNull(String::toIntOrNull)
                ?.takeIf { it.size == AppSettings.DEFAULT_TIMER_PRESETS.size }
                ?: AppSettings.DEFAULT_TIMER_PRESETS,
            timerRecents = preferences[TIMER_RECENTS]?.split(CLOCK_SEPARATOR)?.mapNotNull(String::toLongOrNull).orEmpty(),
            volumeKeyAction = preferences[VOLUME_KEY_ACTION]
                ?.let { name -> VolumeKeyAction.entries.firstOrNull { it.name == name } }
                ?: VolumeKeyAction.SNOOZE,
            settingsReset = preferences[SETTINGS_RESET] ?: false,
            autoExport = AutoExport(
                folder = preferences[AUTO_EXPORT_FOLDER],
                folderName = preferences[AUTO_EXPORT_FOLDER_NAME].orEmpty(),
                lastSavedAt = preferences[AUTO_EXPORT_LAST]?.let(Instant::ofEpochMilli),
                failedSince = preferences[AUTO_EXPORT_FAILED_SINCE]?.let(Instant::ofEpochMilli),
                isFailureReported = preferences[AUTO_EXPORT_REPORTED] ?: false,
            ),
        )
    }

    /**
     * Emits again after every change, first when both files are read. A value out of range or unknown falls back to its
     * default, as it must not stop an alarm.
     */
    val settings: Flow<AppSettings> = combine(
        ownSettings,
        remotePermissions?.permissions ?: flowOf(RemotePermissions()),
    ) { settings, remote ->
        settings.copy(
            remoteGroup1Enabled = 1 in remote.groups,
            remoteGroup2Enabled = 2 in remote.groups,
            remoteGroup3Enabled = 3 in remote.groups,
            remoteGroup4Enabled = 4 in remote.groups,
            remoteGuardHours = remote.guardHours,
        )
    }

    /**
     * The settings for one alarm or timer that is about to ring. A damaged file is already replaced by the defaults
     * (see [settingsCorruptionHandler]), so what fails here is a read that may work again later. Only this ring then
     * goes on with the defaults; nothing is written, and [settings] itself still fails, so that nobody saves the
     * defaults over the real values or drops the system alarms of timers it could not read.
     *
     * The permissions of the remote control are not read here and show as off, so that a ring never waits for their file.
     */
    suspend fun readForRinging(): RingingSettings = ringingSettingsOf { ownSettings.first() }

    /** Like [edit], for a value whose loss only costs that one change. */
    private suspend fun save(transform: suspend (MutablePreferences) -> Unit): Boolean =
        savingSettings("Could not save a setting") { dataStore.edit(transform) }

    suspend fun setThemeMode(mode: ThemeMode) {
        AppLog.i(TAG, "setThemeMode $mode")
        save { it[THEME_MODE] = mode.name }
    }

    /** @param color The color for the look of the app, or null for the system colors. */
    suspend fun setThemeColor(color: Int?) {
        AppLog.i(TAG, "setThemeColor $color")
        save { if (color == null) it.remove(THEME_COLOR) else it[THEME_COLOR] = color }
    }

    suspend fun setBrightnessSteps(steps: Int) {
        AppLog.i(TAG, "setBrightnessSteps $steps")
        save { it[BRIGHTNESS_STEPS] = steps.coerceIn(AppSettings.BRIGHTNESS_STEPS_RANGE) }
    }

    suspend fun setUndoSeconds(seconds: Int) {
        AppLog.i(TAG, "setUndoSeconds $seconds")
        save { it[UNDO_SECONDS] = seconds.coerceIn(AppSettings.UNDO_SECONDS_RANGE) }
    }

    suspend fun setFileLoggingEnabled(enabled: Boolean) {
        AppLog.i(TAG, "setFileLoggingEnabled $enabled")
        save { it[FILE_LOGGING] = enabled }
    }

    suspend fun setConfirmSwitchOff(confirm: Boolean) {
        AppLog.i(TAG, "setConfirmSwitchOff $confirm")
        save { it[CONFIRM_SWITCH_OFF] = confirm }
    }

    suspend fun setAskOnSave(ask: Boolean) {
        AppLog.i(TAG, "setAskOnSave $ask")
        save { it[ASK_ON_SAVE] = ask }
    }

    suspend fun setWorldClocks(zones: List<String>) {
        AppLog.i(TAG, "setWorldClocks $zones")
        save { it[WORLD_CLOCKS] = zones.joinToString(CLOCK_SEPARATOR) }
    }

    /** Gives the clock of [zone] its own [color], or takes it away again with null. */
    suspend fun setWorldClockColor(zone: String, color: Int?) {
        AppLog.i(TAG, "setWorldClockColor $zone, $color")
        save { preferences ->
            val colors = WorldClock.colorsFromText(preferences[WORLD_CLOCK_COLORS])
            preferences[WORLD_CLOCK_COLORS] =
                WorldClock.colorsToText(if (color == null) colors - zone else colors + (zone to color))
        }
    }

    suspend fun setExternalRequests(requests: ExternalRequests) {
        AppLog.i(TAG, "setExternalRequests $requests")
        save {
            it[EXTERNAL_SETS_ALARMS] = requests.setsAlarms
            it[EXTERNAL_SETS_TIMERS] = requests.setsTimers
            it[EXTERNAL_SHOWS] = requests.shows
            it[EXTERNAL_STOPS_RINGING] = requests.stopsRinging
            it[EXTERNAL_ALARMS_WITH_LIGHT] = requests.alarmsWithLight
            it[EXTERNAL_SKIPS_EDITOR] = requests.skipsEditor
        }
    }

    /**
     * Adds a finished round of [game] in one step, so that two rounds cannot overwrite each other.
     *
     * @return The place of [score] among the best, from 0, or null if it did not get in.
     */
    suspend fun recordGameScore(game: MiniGame, score: Int): Int? {
        AppLog.i(TAG, "recordGameScore $game, $score")
        var place: Int? = null
        val isSaved = save { preferences ->
            val records = preferences[GAME_RECORDS]?.let(GameRecords::fromText)
                ?: GameRecords.fromBestScores(MiniGame.scoresFromText(preferences[GAME_SCORES]))
            val (updated, rank) = GameRecords.add(
                record = records[game] ?: GameRecord(),
                game = game,
                score = score,
                day = LocalDate.now(),
                nowMillis = System.currentTimeMillis(),
            )
            place = rank
            preferences[GAME_RECORDS] = GameRecords.toText(records + (game to updated))
        }
        return place.takeIf { isSaved }
    }

    /** Like [recordGameScore], for a training at [level], which keeps its own best times. */
    suspend fun recordTrainingScore(game: MiniGame, level: DismissTaskLevel, score: Int): Int? {
        AppLog.i(TAG, "recordTrainingScore $game, $level, $score")
        var place: Int? = null
        val isSaved = save { preferences ->
            val records = GameRecords.keyedFromText(preferences[TRAINING_RECORDS])
            val key = GameRecords.trainingKey(game, level)
            val (updated, rank) = GameRecords.add(records[key] ?: GameRecord(), game, score, LocalDate.now(), System.currentTimeMillis())
            place = rank
            preferences[TRAINING_RECORDS] = GameRecords.keyedToText(records + (key to updated))
        }
        return place.takeIf { isSaved }
    }

    suspend fun setTrainingLevel(level: DismissTaskLevel) {
        AppLog.i(TAG, "setTrainingLevel $level")
        save { it[TRAINING_LEVEL] = level.name }
    }

    suspend fun setEarlyBirdTilt(enabled: Boolean) {
        AppLog.i(TAG, "setEarlyBirdTilt $enabled")
        save { it[EARLY_BIRD_TILT] = enabled }
    }

    /** Keeps [level] if it is higher than the highest tile so far, in one step. */
    suspend fun recordSun2048Level(level: Int) {
        AppLog.i(TAG, "recordSun2048Level $level")
        save { if (level > (it[SUN_2048_BEST_LEVEL] ?: 0)) it[SUN_2048_BEST_LEVEL] = level }
    }

    suspend fun setGameSounds(enabled: Boolean) {
        AppLog.i(TAG, "setGameSounds $enabled")
        save { it[GAME_SOUNDS] = enabled }
    }

    suspend fun setGameVibration(enabled: Boolean) {
        AppLog.i(TAG, "setGameVibration $enabled")
        save { it[GAME_VIBRATION] = enabled }
    }

    suspend fun setGameSort(sort: GameSort) {
        AppLog.i(TAG, "setGameSort $sort")
        save {
            it[GAME_SORT] = sort.key.name
            it[GAME_SORT_DESCENDING] = sort.isDescending
        }
    }

    suspend fun setAlarmSort(sort: AlarmSort) {
        AppLog.i(TAG, "setAlarmSort $sort")
        save {
            it[ALARM_SORT] = sort.key.name
            it[ALARM_SORT_DESCENDING] = sort.isDescending
        }
    }

    suspend fun setWorldClockLayout(layout: WorldClockLayout) {
        AppLog.i(TAG, "setWorldClockLayout $layout")
        save { it[WORLD_CLOCK_LAYOUT] = layout.name }
    }

    /** Gives the tile of [zone] its [dial], or the normal one again with null. */
    suspend fun setWorldClockDial(zone: String, dial: WorldClockDial?) {
        AppLog.i(TAG, "setWorldClockDial $zone, $dial")
        save { preferences ->
            val dials = WorldClock.dialsFromText(preferences[WORLD_CLOCK_DIALS])
            preferences[WORLD_CLOCK_DIALS] =
                WorldClock.dialsToText(if (dial == null) dials - zone else dials + (zone to dial))
        }
    }

    suspend fun setStopwatchEffects(rules: List<StopwatchEffectRule>) {
        AppLog.i(TAG, "setStopwatchEffects $rules")
        save { it[STOPWATCH_EFFECTS] = StopwatchEffectRule.listToText(rules) }
    }

    suspend fun setStopwatchEffectColorMode(mode: EffectColorMode) {
        AppLog.i(TAG, "setStopwatchEffectColorMode $mode")
        save { it[STOPWATCH_EFFECT_COLOR_MODE] = mode.name }
    }

    suspend fun setStopwatchEffectColor(color: Int) {
        AppLog.i(TAG, "setStopwatchEffectColor $color")
        save { it[STOPWATCH_EFFECT_COLOR] = color }
    }

    suspend fun setTimerLiveUpdate(isLive: Boolean) {
        AppLog.i(TAG, "setTimerLiveUpdate $isLive")
        save { it[TIMER_LIVE_UPDATE] = isLive }
    }

    suspend fun setStopwatchLiveUpdate(isLive: Boolean) {
        AppLog.i(TAG, "setStopwatchLiveUpdate $isLive")
        save { it[STOPWATCH_LIVE_UPDATE] = isLive }
    }

    suspend fun setStopwatchEffectsTogether(together: Boolean) {
        AppLog.i(TAG, "setStopwatchEffectsTogether $together")
        save { it[STOPWATCH_EFFECTS_TOGETHER] = together }
    }

    suspend fun setStopwatch(stopwatch: Stopwatch) {
        AppLog.i(TAG, "setStopwatch $stopwatch")
        dataStore.edit { it[STOPWATCH] = stopwatch.toText() }
    }

    suspend fun setTimers(timers: List<CountdownTimer>) {
        AppLog.i(TAG, "setTimers $timers")
        dataStore.edit { it[TIMERS] = CountdownTimer.listToText(timers) }
    }

    suspend fun setTimerDuration(millis: Long) {
        AppLog.i(TAG, "setTimerDuration $millis")
        save { it[TIMER_DURATION] = millis }
    }

    suspend fun setTimerSound(uri: String?) {
        AppLog.i(TAG, "setTimerSound $uri")
        save { it[TIMER_SOUND] = uri ?: TIMER_SOUND_SYSTEM }
    }

    suspend fun setTimerVolume(percent: Int) {
        AppLog.i(TAG, "setTimerVolume $percent")
        save { it[TIMER_VOLUME] = percent.coerceIn(0, 100) }
    }

    suspend fun setTimerRingMinutes(minutes: Int) {
        AppLog.i(TAG, "setTimerRingMinutes $minutes")
        save { it[TIMER_RING_MINUTES] = minutes.coerceIn(AppSettings.TIMER_RING_MINUTES_RANGE) }
    }

    suspend fun setClockWidgetStyle(style: ClockWidgetStyle) {
        AppLog.i(TAG, "setClockWidgetStyle $style")
        save { it[CLOCK_WIDGET_STYLE] = style.toText() }
    }

    suspend fun setClockWidgetNote(note: String) {
        AppLog.i(TAG, "setClockWidgetNote $note")
        save { it[CLOCK_WIDGET_NOTE] = note }
    }

    suspend fun setTimerVibrates(vibrates: Boolean) {
        AppLog.i(TAG, "setTimerVibrates $vibrates")
        save { it[TIMER_VIBRATES] = vibrates }
    }

    suspend fun setTimerAddSeconds(seconds: Int) {
        AppLog.i(TAG, "setTimerAddSeconds $seconds")
        save { it[TIMER_ADD_SECONDS] = seconds.coerceIn(AppSettings.TIMER_ADD_SECONDS_RANGE) }
    }

    suspend fun setTimerPresetMinutes(minutes: List<Int>) {
        AppLog.i(TAG, "setTimerPresetMinutes $minutes")
        save { it[TIMER_PRESETS] = minutes.joinToString(CLOCK_SEPARATOR) }
    }

    suspend fun setTimerRecents(recents: List<Long>) {
        AppLog.i(TAG, "setTimerRecents $recents")
        dataStore.edit { it[TIMER_RECENTS] = recents.joinToString(CLOCK_SEPARATOR) }
    }

    suspend fun setReminderNotification(enabled: Boolean) {
        AppLog.i(TAG, "setReminderNotification $enabled")
        save { it[REMINDER_NOTIFICATION] = enabled }
    }

    suspend fun setLockScreenAlarms(enabled: Boolean) {
        AppLog.i(TAG, "setLockScreenAlarms $enabled")
        save { it[LOCK_SCREEN_ALARMS] = enabled }
    }

    /** Also counts as the answer to the question at the first start, so that it is not asked again. */
    suspend fun setSimpleEditor(simple: Boolean) {
        AppLog.i(TAG, "setSimpleEditor $simple")
        save {
            it[SIMPLE_EDITOR] = simple
            it[EDITOR_MODE_CHOSEN] = true
        }
    }

    suspend fun setDarkStart(enabled: Boolean) {
        AppLog.i(TAG, "setDarkStart $enabled")
        save { it[DARK_START] = enabled }
    }

    suspend fun setAlarmLiveUpdate(enabled: Boolean) {
        AppLog.i(TAG, "setAlarmLiveUpdate $enabled")
        save { it[ALARM_LIVE_UPDATE] = enabled }
    }

    /** Allows or forbids the remote control the operations of [group], 1 to 4, see [AppSettings.isRemoteGroupEnabled]. */
    suspend fun setRemoteGroupEnabled(group: Int, enabled: Boolean) {
        AppLog.i(TAG, "setRemoteGroupEnabled $group $enabled")
        checkNotNull(remotePermissions).setGroupEnabled(group, enabled)
    }

    /** Sets the guard window of the remote control, 0 for off or 2 to 24 hours, see [AppSettings.remoteGuardHours]. */
    suspend fun setRemoteGuardHours(hours: Int) {
        AppLog.i(TAG, "setRemoteGuardHours $hours")
        checkNotNull(remotePermissions).setGuardHours(hours)
    }

    suspend fun setWearableAlerts(enabled: Boolean) {
        AppLog.i(TAG, "setWearableAlerts $enabled")
        save { it[WEARABLE_ALERTS] = enabled }
    }

    suspend fun setVolumeKeyAction(action: VolumeKeyAction) {
        AppLog.i(TAG, "setVolumeKeyAction $action")
        save { it[VOLUME_KEY_ACTION] = action.name }
    }

    /** Marks the tutorial as finished or skipped, so that it does not start by itself again. */
    suspend fun setTutorialDone(done: Boolean) {
        AppLog.i(TAG, "setTutorialDone $done")
        save { it[TUTORIAL_DONE] = done }
    }

    /** Hides the card that tells about settings reset after a damaged file, see [AppSettings.settingsReset]. */
    suspend fun clearSettingsReset() {
        AppLog.i(TAG, "clearSettingsReset")
        save { it.remove(SETTINGS_RESET) }
    }

    /** Hides the hint about the power settings of the vendor for good. */
    suspend fun dismissVendorHint() {
        AppLog.i(TAG, "dismissVendorHint")
        save { it[VENDOR_HINT_DISMISSED] = true }
    }

    /** Turns the daily backup on with [folder], for which none is written yet. */
    suspend fun setAutoExportFolder(folder: String, name: String) {
        AppLog.i(TAG, "setAutoExportFolder")
        dataStore.edit {
            it[AUTO_EXPORT_FOLDER] = folder
            it[AUTO_EXPORT_FOLDER_NAME] = name
            it.remove(AUTO_EXPORT_LAST)
            it.remove(AUTO_EXPORT_FAILED_SINCE)
            it.remove(AUTO_EXPORT_REPORTED)
        }
    }

    /** Turns the daily backup off. [autoExportFiles] stay, for choosing the same folder again. */
    suspend fun clearAutoExportFolder() {
        AppLog.i(TAG, "clearAutoExportFolder")
        dataStore.edit {
            it.remove(AUTO_EXPORT_FOLDER)
            it.remove(AUTO_EXPORT_FOLDER_NAME)
            it.remove(AUTO_EXPORT_LAST)
            it.remove(AUTO_EXPORT_FAILED_SINCE)
            it.remove(AUTO_EXPORT_REPORTED)
        }
    }

    /** The addresses of the files that the daily backup wrote and has not deleted, from the oldest to the newest. */
    suspend fun autoExportFiles(): List<String> =
        dataStore.data.first()[AUTO_EXPORT_FILES]?.split(FILE_SEPARATOR)?.filter(String::isNotEmpty).orEmpty()

    /** Those of [autoExportFiles] that hold no alarm. Files from before this was kept track of are not among them. */
    suspend fun autoExportFilesWithoutAlarms(): Set<String> =
        dataStore.data.first()[AUTO_EXPORT_FILES_WITHOUT_ALARMS]?.split(FILE_SEPARATOR)?.filter(String::isNotEmpty).orEmpty().toSet()

    /** The address of a backup file that was created but not finished, or null. */
    suspend fun autoExportUnfinished(): String? = dataStore.data.first()[AUTO_EXPORT_UNFINISHED]

    /** Stores [file] as begun, until [setAutoExportSaved] or null here. */
    suspend fun setAutoExportUnfinished(file: String?) {
        dataStore.edit { if (file == null) it.remove(AUTO_EXPORT_UNFINISHED) else it[AUTO_EXPORT_UNFINISHED] = file }
    }

    /**
     * Stores a written backup. Its time only counts if [folder] is still the chosen one, as it can change meanwhile.
     *
     * @param withoutAlarms The files that hold no alarm. Those not in [files] are dropped.
     */
    suspend fun setAutoExportSaved(folder: String, at: Instant, files: List<String>, withoutAlarms: Set<String>) {
        AppLog.i(TAG, "setAutoExportSaved $at, ${files.size} files")
        dataStore.edit {
            it[AUTO_EXPORT_FILES] = files.joinToString(FILE_SEPARATOR)
            it[AUTO_EXPORT_FILES_WITHOUT_ALARMS] = files.filter { file -> file in withoutAlarms }.joinToString(FILE_SEPARATOR)
            it.remove(AUTO_EXPORT_UNFINISHED)
            if (it[AUTO_EXPORT_FOLDER] == folder) {
                it[AUTO_EXPORT_LAST] = at.toEpochMilli()
                it.remove(AUTO_EXPORT_FAILED_SINCE)
                it.remove(AUTO_EXPORT_REPORTED)
            }
        }
    }

    /**
     * Stores that a backup into [folder] failed at [at], unless another one was chosen meanwhile. Only the first of several
     * failures in a row counts.
     */
    suspend fun setAutoExportFailed(folder: String, at: Instant) {
        AppLog.i(TAG, "setAutoExportFailed $at")
        dataStore.edit {
            if (it[AUTO_EXPORT_FOLDER] == folder && it[AUTO_EXPORT_FAILED_SINCE] == null) {
                it[AUTO_EXPORT_FAILED_SINCE] = at.toEpochMilli()
            }
        }
    }

    /** Stores that the user was told about the failures, until a backup goes well or the folder changes. */
    suspend fun setAutoExportReported() {
        AppLog.i(TAG, "setAutoExportReported")
        dataStore.edit { it[AUTO_EXPORT_REPORTED] = true }
    }

    /** The stored values of all keys in [BackupKeys], by key name. Unset keys are left out, as they stand for their default. */
    suspend fun readBackupValues(): Map<String, Any> {
        val names = BackupKeys.settings.keys + BackupKeys.games.keys
        return dataStore.data.first().asMap()
            .filterKeys { it.name in names }
            .mapKeys { it.key.name }
    }

    /**
     * Replaces the values of all keys in [BackupKeys] in one step, for restoring a backup. A key missing from [values], or
     * holding a value of another kind, goes back to its default. All other keys stay as they are.
     */
    suspend fun replaceBackupValues(values: Map<String, Any>) {
        AppLog.i(TAG, "replaceBackupValues ${values.keys.sorted()}")
        dataStore.edit { preferences ->
            (BackupKeys.settings + BackupKeys.games).forEach { (name, kind) ->
                val value = values[name]
                when (kind) {
                    BackupValueKind.BOOLEAN -> preferences.setOrRemove(booleanPreferencesKey(name), value as? Boolean)
                    BackupValueKind.INT -> preferences.setOrRemove(intPreferencesKey(name), value as? Int)
                    BackupValueKind.LONG -> preferences.setOrRemove(longPreferencesKey(name), value as? Long)
                    BackupValueKind.STRING -> preferences.setOrRemove(stringPreferencesKey(name), value as? String)
                }
            }
        }
    }

    private fun <T : Any> MutablePreferences.setOrRemove(key: Preferences.Key<T>, value: T?) {
        if (value == null) remove(key) else set(key, value)
    }

    /**
     * Which stored values a backup file carries, by key name and kind. A key that is in none of these lists nor in
     * [notBackedUp] fails a test, so that a new setting cannot be left out of backups by accident.
     */
    object BackupKeys {
        /** The settings of the app, which a backup replaces only as a whole. */
        val settings: Map<String, BackupValueKind> = listOf(
            entry(THEME_MODE),
            entry(THEME_COLOR),
            entry(BRIGHTNESS_STEPS),
            entry(UNDO_SECONDS),
            entry(CONFIRM_SWITCH_OFF),
            entry(ASK_ON_SAVE),
            entry(REMINDER_NOTIFICATION),
            entry(LOCK_SCREEN_ALARMS),
            entry(WEARABLE_ALERTS),
            entry(ALARM_LIVE_UPDATE),
            entry(DARK_START),
            entry(SIMPLE_EDITOR),
            entry(WORLD_CLOCKS),
            entry(WORLD_CLOCK_COLORS),
            entry(WORLD_CLOCK_LAYOUT),
            entry(WORLD_CLOCK_DIALS),
            entry(ALARM_SORT),
            entry(ALARM_SORT_DESCENDING),
            entry(EXTERNAL_SETS_ALARMS),
            entry(EXTERNAL_SETS_TIMERS),
            entry(EXTERNAL_SHOWS),
            entry(EXTERNAL_STOPS_RINGING),
            entry(EXTERNAL_ALARMS_WITH_LIGHT),
            entry(EXTERNAL_SKIPS_EDITOR),
            entry(GAME_SOUNDS),
            entry(GAME_VIBRATION),
            entry(GAME_SORT),
            entry(GAME_SORT_DESCENDING),
            entry(EARLY_BIRD_TILT),
            entry(TRAINING_LEVEL),
            entry(STOPWATCH_EFFECTS),
            entry(STOPWATCH_EFFECTS_TOGETHER),
            entry(STOPWATCH_EFFECT_COLOR_MODE),
            entry(STOPWATCH_EFFECT_COLOR),
            entry(STOPWATCH_LIVE_UPDATE),
            entry(TIMER_LIVE_UPDATE),
            entry(TIMER_DURATION),
            entry(TIMER_SOUND),
            entry(TIMER_VOLUME),
            entry(TIMER_RING_MINUTES),
            entry(TIMER_VIBRATES),
            entry(TIMER_ADD_SECONDS),
            entry(TIMER_PRESETS),
            entry(CLOCK_WIDGET_STYLE),
            entry(CLOCK_WIDGET_NOTE),
            entry(VOLUME_KEY_ACTION),
        ).toMap()

        /** The address of the timer sound in the stored [values], or null for the system alarm sound or none stored. */
        fun timerSoundUri(values: Map<String, Any>): String? =
            (values[TIMER_SOUND.name] as? String)?.takeIf { it != TIMER_SOUND_SYSTEM }

        /** Scores and records of the games, a section of their own in the file. */
        val games: Map<String, BackupValueKind> = listOf(
            entry(GAME_SCORES),
            entry(GAME_RECORDS),
            entry(TRAINING_RECORDS),
            entry(SUN_2048_BEST_LEVEL),
        ).toMap()

        /**
         * What belongs to this device or to the moment: running stopwatch and timers, the hints already seen, the file log
         * and the folder of the daily backup, which another device has no access to. The permissions of the remote control
         * stay off after a restore, as they open the phone to another device and have to be given on purpose. They lie in a
         * file of their own, see [RemotePermissionsRepository], and only versions up to 1.2.0 kept them here. The first-start
         * question counts as seen, as the tutorial reads it as done, see [AppSettings.tutorialDone].
         */
        val notBackedUp: Set<String> = setOf(
            STOPWATCH,
            TIMERS,
            TIMER_RECENTS,
            TUTORIAL_DONE,
            EDITOR_MODE_CHOSEN,
            VENDOR_HINT_DISMISSED,
            FILE_LOGGING,
            SETTINGS_RESET,
            AUTO_EXPORT_FOLDER,
            AUTO_EXPORT_FOLDER_NAME,
            AUTO_EXPORT_LAST,
            AUTO_EXPORT_FAILED_SINCE,
            AUTO_EXPORT_REPORTED,
            AUTO_EXPORT_FILES,
            AUTO_EXPORT_FILES_WITHOUT_ALARMS,
            AUTO_EXPORT_UNFINISHED,
            REMOTE_GROUP_1,
            REMOTE_GROUP_2,
            REMOTE_GROUP_3,
            REMOTE_GROUP_4,
            REMOTE_GUARD_HOURS,
            REMOTE_BRIDGE_PAIRED,
        ).mapTo(mutableSetOf()) { it.name }

        @JvmName("booleanEntry")
        private fun entry(key: Preferences.Key<Boolean>) = key.name to BackupValueKind.BOOLEAN

        @JvmName("intEntry")
        private fun entry(key: Preferences.Key<Int>) = key.name to BackupValueKind.INT

        @JvmName("longEntry")
        private fun entry(key: Preferences.Key<Long>) = key.name to BackupValueKind.LONG

        @JvmName("stringEntry")
        private fun entry(key: Preferences.Key<String>) = key.name to BackupValueKind.STRING
    }

    private companion object {
        const val TAG = "Settings"
        val VENDOR_HINT_DISMISSED = booleanPreferencesKey("vendor_hint_dismissed")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val CONFIRM_SWITCH_OFF = booleanPreferencesKey("confirm_switch_off")
        val ASK_ON_SAVE = booleanPreferencesKey("ask_on_save")
        val REMINDER_NOTIFICATION = booleanPreferencesKey("reminder_notification")
        val LOCK_SCREEN_ALARMS = booleanPreferencesKey("lock_screen_alarms")
        val WEARABLE_ALERTS = booleanPreferencesKey("wearable_alerts")
        val ALARM_LIVE_UPDATE = booleanPreferencesKey("alarm_live_update")
        val DARK_START = booleanPreferencesKey("dark_start")
        val SIMPLE_EDITOR = booleanPreferencesKey("simple_editor")
        val EDITOR_MODE_CHOSEN = booleanPreferencesKey(EDITOR_MODE_CHOSEN_KEY)
        val TUTORIAL_DONE = booleanPreferencesKey(TUTORIAL_DONE_KEY)
        val WORLD_CLOCKS = stringPreferencesKey("world_clocks")
        const val CLOCK_SEPARATOR = ","
        val WORLD_CLOCK_COLORS = stringPreferencesKey("world_clock_colors")
        val WORLD_CLOCK_LAYOUT = stringPreferencesKey("world_clock_layout")
        val ALARM_SORT = stringPreferencesKey("alarm_sort")
        val GAME_SCORES = stringPreferencesKey("game_scores")
        val GAME_RECORDS = stringPreferencesKey("game_records")
        val GAME_SOUNDS = booleanPreferencesKey("game_sounds")
        val EARLY_BIRD_TILT = booleanPreferencesKey("early_bird_tilt")
        val TRAINING_RECORDS = stringPreferencesKey("training_records")
        val TRAINING_LEVEL = stringPreferencesKey("training_level")
        val SUN_2048_BEST_LEVEL = intPreferencesKey("sun_2048_best_level")
        val GAME_VIBRATION = booleanPreferencesKey("game_vibration")
        val GAME_SORT = stringPreferencesKey("game_sort")
        val GAME_SORT_DESCENDING = booleanPreferencesKey("game_sort_descending")
        val EXTERNAL_SETS_ALARMS = booleanPreferencesKey("external_sets_alarms")
        val EXTERNAL_SETS_TIMERS = booleanPreferencesKey("external_sets_timers")
        val EXTERNAL_SHOWS = booleanPreferencesKey("external_shows")
        val EXTERNAL_STOPS_RINGING = booleanPreferencesKey("external_stops_ringing")
        val EXTERNAL_ALARMS_WITH_LIGHT = booleanPreferencesKey("external_alarms_with_light")
        val EXTERNAL_SKIPS_EDITOR = booleanPreferencesKey("external_skips_editor")
        val ALARM_SORT_DESCENDING = booleanPreferencesKey("alarm_sort_descending")
        val WORLD_CLOCK_DIALS = stringPreferencesKey("world_clock_dials")
        val STOPWATCH = stringPreferencesKey("stopwatch")
        val STOPWATCH_EFFECTS = stringPreferencesKey("stopwatch_effects")
        val STOPWATCH_EFFECTS_TOGETHER = booleanPreferencesKey("stopwatch_effects_together")
        val TIMER_LIVE_UPDATE = booleanPreferencesKey("timer_live_update")
        val STOPWATCH_LIVE_UPDATE = booleanPreferencesKey("stopwatch_live_update")
        val STOPWATCH_EFFECT_COLOR_MODE = stringPreferencesKey("stopwatch_effect_color_mode")
        val STOPWATCH_EFFECT_COLOR = intPreferencesKey("stopwatch_effect_color")
        val TIMERS = stringPreferencesKey("timers")
        val TIMER_DURATION = longPreferencesKey("timer_duration")
        val TIMER_SOUND = stringPreferencesKey("timer_sound")

        /** Stands for the system alarm sound, as nothing saved at all means the sound that timers start with. */
        const val TIMER_SOUND_SYSTEM = "system"
        val TIMER_VOLUME = intPreferencesKey("timer_volume")
        val TIMER_RING_MINUTES = intPreferencesKey("timer_ring_minutes")
        val TIMER_VIBRATES = booleanPreferencesKey("timer_vibrates")
        val CLOCK_WIDGET_STYLE = stringPreferencesKey("clock_widget_style")
        val CLOCK_WIDGET_NOTE = stringPreferencesKey("clock_widget_note")
        val TIMER_ADD_SECONDS = intPreferencesKey("timer_add_seconds")
        val TIMER_PRESETS = stringPreferencesKey("timer_presets")
        val TIMER_RECENTS = stringPreferencesKey("timer_recents")
        val VOLUME_KEY_ACTION = stringPreferencesKey("volume_key_action")
        val THEME_COLOR = intPreferencesKey("theme_color")
        val BRIGHTNESS_STEPS = intPreferencesKey("brightness_steps")
        val UNDO_SECONDS = intPreferencesKey("undo_seconds")
        val FILE_LOGGING = booleanPreferencesKey("file_logging")

        /** Set by [settingsCorruptionHandler] in the defaults that replace a damaged file. */
        val SETTINGS_RESET = booleanPreferencesKey(SETTINGS_RESET_KEY)

        val AUTO_EXPORT_FOLDER = stringPreferencesKey("auto_export_folder")
        val AUTO_EXPORT_FOLDER_NAME = stringPreferencesKey("auto_export_folder_name")
        val AUTO_EXPORT_LAST = longPreferencesKey("auto_export_last")
        val AUTO_EXPORT_FAILED_SINCE = longPreferencesKey("auto_export_failed_since")
        val AUTO_EXPORT_REPORTED = booleanPreferencesKey("auto_export_reported")
        val AUTO_EXPORT_FILES = stringPreferencesKey("auto_export_files")
        val AUTO_EXPORT_FILES_WITHOUT_ALARMS = stringPreferencesKey("auto_export_files_without_alarms")
        val AUTO_EXPORT_UNFINISHED = stringPreferencesKey("auto_export_unfinished")

        // No longer read or written here: versions up to 1.2.0 kept the permissions of the remote control in this file.
        // Listed so that none of them ever lands in a backup, see BackupKeys.notBackedUp.
        val REMOTE_GROUP_1 = booleanPreferencesKey("remote_group_1")
        val REMOTE_GROUP_2 = booleanPreferencesKey("remote_group_2")
        val REMOTE_GROUP_3 = booleanPreferencesKey("remote_group_3")
        val REMOTE_GROUP_4 = booleanPreferencesKey("remote_group_4")
        val REMOTE_GUARD_HOURS = intPreferencesKey("remote_guard_hours")

        /** A placeholder for "the bridge is paired", which only the bridge can know (smart-sunrise#102). */
        val REMOTE_BRIDGE_PAIRED = booleanPreferencesKey("remote_bridge_paired")

        /** Cannot be part of an address, unlike the comma. */
        const val FILE_SEPARATOR = "\n"
    }
}

/**
 * What a ringing alarm or timer goes on with.
 *
 * @property isDefault Whether reading failed and [settings] are only the defaults, so that, for example, an unknown
 *   timer may still be the one that rings.
 */
data class RingingSettings(val settings: AppSettings, val isDefault: Boolean)

/**
 * Runs [save], which writes to the settings file. A write error, such as a full storage, is logged as [failure], as it
 * must not take down this process, in which the alarms run as well.
 *
 * @return Whether it was written.
 */
internal suspend fun savingSettings(failure: String, save: suspend () -> Unit): Boolean = try {
    save()
    true
} catch (e: IOException) {
    AppLog.e("Settings", failure, e)
    false
}

/**
 * Reads with [read] and falls back to the defaults for any failure, which is logged; see [SettingsRepository.readForRinging].
 * Not only for an [IOException], as a stored value that cannot be decoded must not silence an alarm (smart-sunrise#171).
 */
internal suspend fun ringingSettingsOf(read: suspend () -> AppSettings): RingingSettings =
    try {
        RingingSettings(read(), isDefault = false)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AppLog.e("SettingsRepository", "The settings could not be read, this ring goes on with the defaults", e)
        RingingSettings(AppSettings(), isDefault = true)
    }

/** The kind of a stored value, which a value from a backup file has to match before it is written back. */
enum class BackupValueKind { BOOLEAN, INT, LONG, STRING }

/**
 * What other apps may ask for until the user changes it. A debug build installs next to the release app, which holds the
 * real alarms, so it answers none of their requests by default: Android then offers only one alarm clock app. The way it
 * answers ([ExternalRequests.alarmsWithLight], [ExternalRequests.skipsEditor]) keeps the normal default.
 *
 * @param isDebugBuild Whether this is a debug build, `BuildConfig.DEBUG`.
 */
fun defaultExternalRequests(isDebugBuild: Boolean): ExternalRequests = if (isDebugBuild) {
    ExternalRequests(setsAlarms = false, setsTimers = false, shows = false, stopsRinging = false)
} else {
    ExternalRequests()
}
