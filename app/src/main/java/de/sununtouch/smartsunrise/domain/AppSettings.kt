package de.sununtouch.smartsunrise.domain

import de.sununtouch.smartsunrise.BuildConfig

/** Light or dark, or following the system. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** What the volume keys do on the alarm screen. [SNOOZE] ends the light in the lead, and the alarm still rings. */
enum class VolumeKeyAction { NONE, SNOOZE, STOP }

/** How the saved clocks are shown: large in a list, small in a list, side by side, or small below a world map. */
enum class WorldClockLayout { LIST, COMPACT, TILES, MAP }

/** What a clock tile shows: the time in digits, large or small, or hands with marks, numbers or nothing around them. */
enum class WorldClockDial { DIGITAL, DIGITAL_SMALL, MARKS, NUMBERS, PLAIN }

/** How the list of the small games is sorted: by name, by the last round, or by how often a game was played. */
enum class GameSortKey { NAME, LAST_PLAYED, PLAYS }

/**
 * The chosen order of the games.
 *
 * @property isDescending Whether the order is turned around from how [key] starts: names from A, the rest with the
 * latest or most played game on top.
 */
data class GameSort(val key: GameSortKey = GameSortKey.NAME, val isDescending: Boolean = false) {

    /** Whether the largest value stands on top, which the arrow shows: the latter two orders start that way. */
    val isLargestFirst: Boolean get() = if (key == GameSortKey.NAME) isDescending else !isDescending
}

/** Where the color of the stopwatch effects comes from: the theme, a color of the user, or a new strong one each time. */
enum class EffectColorMode { THEME, CUSTOM, RAINBOW }

/**
 * @property confirmSwitchOff Whether switching off a repeating alarm asks if only the next run is meant.
 * @property askOnSave Whether saving an alarm asks if it should be on or off, instead of keeping its state. Off by
 *   default: a snackbar on the list tells when a saved alarm rings instead.
 * @property volumeKeyAction What the volume keys do on the alarm screen.
 * @property reminderNotification Whether a silent notification announces an alarm one hour before it rings.
 * @property lockScreenAlarms Whether a silent notification lists the alarms of the next twelve hours.
 * @property darkStart Whether the alarm screen opens behind the dark display, so that the light starts without a moment at
 * the brightness of the system. Needs the permission to show over other apps, and without it changes nothing.
 * @property simpleEditor Whether the alarm editor shows only the most important settings, see [editorModeChosen].
 * @property editorModeChosen Whether the user has answered the question about it, which is asked once.
 * @property tutorialDone Whether the welcome pages and the guided tour of the first start were finished or skipped.
 * @property wearableAlerts Whether a ringing alarm or timer also posts a plain notification, for a fitness watch.
 * @property settingsReset Whether the settings file was found damaged and replaced by the defaults, which a card on the
 *   alarm list tells until the user confirms it.
 * @property alarmLiveUpdate Whether the notification of a running alarm sits in the status bar with its time, from
 * Android 16 on.
 * @property worldClocks The zone IDs of the saved clocks, in the order they are shown.
 * @property worldClockColors The color of those clocks that have their own, by zone ID.
 * @property worldClockLayout How the saved clocks are shown.
 * @property alarmSort The order of the alarm list.
 * @property gameRecords The best results of each small game, with how often and when it was played.
 * @property gameSounds Whether the small games make sounds.
 * @property gameVibration Whether the small games vibrate on hits and at the end.
 * @property gameSort The order of the list of the small games.
 * @property trainingRecords The best times of the trainings, by [GameRecords.trainingKey], one list per level.
 * @property trainingLevel The level the trainings are played at, as chosen last.
 * @property earlyBirdTilt Whether the bird of Early Bird follows the tilt of the phone.
 * @property sun2048BestLevel The highest tile ever reached in Sun 2048, as its level.
 * @property externalRequests What other apps may ask for, and how the app answers.
 * @property stopwatch The state of the stopwatch.
 * @property stopwatchEffects The effects on the time of the stopwatch, with the interval of each.
 * @property stopwatchEffectsTogether Whether rules that meet at the same moment all play, instead of the longest only.
 * @property stopwatchEffectColorMode Where the color of the stopwatch effects comes from.
 * @property stopwatchEffectColor The color of the user for the stopwatch effects, kept while another mode is chosen.
 * @property timers The timers that are set. The screen shows the first one for now.
 * @property timerDurationMillis The time that the next timer starts with, which is the one used last.
 * @property timerSoundUri The sound of the timers, separate from those of the alarms, or null for the system alarm sound.
 * @property timerVolumePercent The volume of the timers.
 * @property timerRingMinutes How long a timer rings before it gives up.
 * @property timerVibrates Whether a timer also vibrates when it rings.
 * @property timerLiveUpdate Whether the notification of a timer sits in the status bar with its time, from Android 16 on.
 * @property stopwatchLiveUpdate The same for the stopwatch.
 * @property timerAddSeconds How much time the add button of a timer gives.
 * @property timerPresetMinutes The fixed times offered when setting a timer.
 * @property clockWidgetStyle How the clock widgets look.
 * @property clockWidgetNote A text of the user below the clock on larger widgets, or empty for none.
 * @property timerRecents The times used last, newest first, of which the screen shows as many as fit.
 * @property worldClockDials The face of those clock tiles that do not show digits, by zone ID.
 * @property themeColor The color that the look of the app is derived from, or null for the system colors.
 * @property brightnessSteps Number of steps the sunrise brightness increases in.
 * @property undoSeconds How long the offer to undo a deletion stays visible.
 * @property autoExport The daily backup into a folder, which is off by default.
 * @property remoteGroup1Enabled Whether the remote control may read the state of the alarms. Off by default, like the
 *   other groups of the remote control (smart-sunrise#4).
 * @property remoteGroup2Enabled Whether it may switch alarms on and off and skip runs.
 * @property remoteGroup3Enabled Whether it may create, change and delete alarms.
 * @property remoteGroup4Enabled Whether it may snooze and stop the alarm that runs.
 * @property remoteGuardHours How many hours before a run a weakening remote change needs a tap on the phone: 0 for
 *   never, or 2 to 24, see [GuardWindow].
 */
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val themeColor: Int? = null,
    val brightnessSteps: Int = DEFAULT_BRIGHTNESS_STEPS,
    val undoSeconds: Int = DEFAULT_UNDO_SECONDS,
    val fileLoggingEnabled: Boolean = DEFAULT_FILE_LOGGING,
    val vendorHintDismissed: Boolean = false,
    val confirmSwitchOff: Boolean = true,
    val askOnSave: Boolean = false,
    val volumeKeyAction: VolumeKeyAction = VolumeKeyAction.SNOOZE,
    val reminderNotification: Boolean = false,
    val lockScreenAlarms: Boolean = false,
    val wearableAlerts: Boolean = false,
    val alarmLiveUpdate: Boolean = false,
    val darkStart: Boolean = false,
    val simpleEditor: Boolean = false,
    val editorModeChosen: Boolean = false,
    val tutorialDone: Boolean = false,
    val worldClocks: List<String> = emptyList(),
    val worldClockColors: Map<String, Int> = emptyMap(),
    val worldClockLayout: WorldClockLayout = WorldClockLayout.LIST,
    val alarmSort: AlarmSort = AlarmSort(),
    val gameRecords: Map<MiniGame, GameRecord> = emptyMap(),
    val gameSounds: Boolean = false,
    val gameVibration: Boolean = false,
    val gameSort: GameSort = GameSort(),
    val earlyBirdTilt: Boolean = false,
    val trainingRecords: Map<String, GameRecord> = emptyMap(),
    val trainingLevel: DismissTaskLevel = DismissTaskLevel.MEDIUM,
    val sun2048BestLevel: Int = 0,
    val externalRequests: ExternalRequests = ExternalRequests(),
    val worldClockDials: Map<String, WorldClockDial> = emptyMap(),
    val stopwatch: Stopwatch = Stopwatch(),
    val stopwatchEffects: List<StopwatchEffectRule> = emptyList(),
    val stopwatchEffectsTogether: Boolean = false,
    val stopwatchEffectColorMode: EffectColorMode = EffectColorMode.THEME,
    val stopwatchEffectColor: Int = DEFAULT_EFFECT_COLOR,
    val timers: List<CountdownTimer> = emptyList(),
    val timerDurationMillis: Long = DEFAULT_TIMER_MILLIS,
    val timerSoundUri: String? = BeepVoice().toUri(),
    val timerVolumePercent: Int = DEFAULT_TIMER_VOLUME,
    val timerRingMinutes: Int = DEFAULT_TIMER_RING_MINUTES,
    val timerVibrates: Boolean = false,
    val timerLiveUpdate: Boolean = true,
    val stopwatchLiveUpdate: Boolean = true,
    val timerAddSeconds: Int = DEFAULT_TIMER_ADD_SECONDS,
    val timerPresetMinutes: List<Int> = DEFAULT_TIMER_PRESETS,
    val timerRecents: List<Long> = emptyList(),
    val clockWidgetStyle: ClockWidgetStyle = ClockWidgetStyle(),
    val clockWidgetNote: String = "",
    val settingsReset: Boolean = false,
    val autoExport: AutoExport = AutoExport(),
    val remoteGroup1Enabled: Boolean = false,
    val remoteGroup2Enabled: Boolean = false,
    val remoteGroup3Enabled: Boolean = false,
    val remoteGroup4Enabled: Boolean = false,
    val remoteGuardHours: Int = GuardWindow.DEFAULT_HOURS,
) {
    /** Whether the notification of a run shows in plain sight, which suits those who want to see alarms there anyway. */
    val showsRunStatus: Boolean get() = reminderNotification || lockScreenAlarms || alarmLiveUpdate

    /** Whether the remote control may run operations of [group], 1 to 4. Any other group is never allowed. */
    fun isRemoteGroupEnabled(group: Int): Boolean = when (group) {
        1 -> remoteGroup1Enabled
        2 -> remoteGroup2Enabled
        3 -> remoteGroup3Enabled
        4 -> remoteGroup4Enabled
        else -> false
    }

    companion object {
        const val DEFAULT_BRIGHTNESS_STEPS = 100
        val BRIGHTNESS_STEPS_RANGE = 5..100
        const val DEFAULT_UNDO_SECONDS = 6
        const val DEFAULT_EFFECT_COLOR = 0xFFFF8F00.toInt()
        const val DEFAULT_TIMER_MILLIS = 5 * 60_000L
        const val DEFAULT_TIMER_VOLUME = 50
        const val DEFAULT_TIMER_RING_MINUTES = 5
        val TIMER_RING_MINUTES_RANGE = 1..30
        const val DEFAULT_TIMER_ADD_SECONDS = 60
        val TIMER_ADD_SECONDS_RANGE = 10..600
        val DEFAULT_TIMER_PRESETS = listOf(1, 5, 10, 30)
        val TIMER_PRESET_MINUTES_RANGE = 1..120
        val UNDO_SECONDS_RANGE = 2..20
    }
}

/** The file log is on by default only in debug builds; release builds write nothing until the user turns it on. */
val DEFAULT_FILE_LOGGING: Boolean = BuildConfig.DEBUG
