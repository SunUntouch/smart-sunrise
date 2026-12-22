package de.sununtouch.smartsunrise.ui.settings

import android.app.LocaleManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.LocaleList
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.alarm.DarkStart
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.domain.AppLanguage
import de.sununtouch.smartsunrise.domain.AppSettings
import de.sununtouch.smartsunrise.domain.ExternalRequests
import de.sununtouch.smartsunrise.domain.SettingsPage
import de.sununtouch.smartsunrise.domain.SliderMarks
import de.sununtouch.smartsunrise.domain.ThemeMode
import de.sununtouch.smartsunrise.domain.VolumeKeyAction
import de.sununtouch.smartsunrise.ui.common.LabeledSlider
import de.sununtouch.smartsunrise.ui.editor.ColorPickerDialog
import de.sununtouch.smartsunrise.ui.readiness.appDetailsIntent
import de.sununtouch.smartsunrise.ui.readiness.hasVendorPowerControls
import de.sununtouch.smartsunrise.ui.theme.AppTheme
import de.sununtouch.smartsunrise.ui.theme.LocalThemeColorTrial
import de.sununtouch.smartsunrise.ui.theme.systemColorScheme

/** The space between the parts of a page, as in the draft. */
private val PAGE_SPACING = 10.dp

/** The content of [page], scrolling on its own. */
@Composable
internal fun SettingsPageContent(
    page: SettingsPage,
    settings: AppSettings,
    save: SettingsChange,
    navigation: SettingsNavigation,
    onExportLog: () -> Unit,
    backup: BackupActions,
    backupPickers: BackupPickers,
    modifier: Modifier = Modifier,
) {
    if (page == SettingsPage.ABOUT) {
        AboutPage(onOpenGames = navigation.onOpenGames, modifier = modifier)
        return
    }
    // A scroll position of each page, so that another page beside the main list opens at its top.
    val scroll = key(page) { rememberScrollState() }
    Column(
        verticalArrangement = Arrangement.spacedBy(PAGE_SPACING),
        modifier = modifier
            .verticalScroll(scroll)
            .padding(PAGE_PADDING),
    ) {
        when (page) {
            SettingsPage.APPEARANCE -> AppearancePage(settings, save)
            SettingsPage.ALARM -> AlarmPage(settings, save)
            SettingsPage.NOTIFICATIONS -> NotificationsPage(settings, save)
            SettingsPage.EXTERNAL_REQUESTS -> ExternalRequestsPage(settings.externalRequests, save)
            SettingsPage.CLOCKS_AND_WIDGETS -> ClocksAndWidgetsPage(navigation)
            SettingsPage.BACKUP -> BackupPage(backup, backupPickers, settings.autoExport)
            SettingsPage.REMOTE_CONTROL -> RemoteControlPage(settings, save, navigation.readRemoteLog)
            SettingsPage.SYSTEM -> SystemPage(settings, save, navigation, onExportLog)
            SettingsPage.ABOUT -> Unit
        }
    }
}

/** Design, theme color, the kind of editor and, from Android 13 on, the language. */
@Composable
private fun AppearancePage(settings: AppSettings, save: SettingsChange) {
    SettingsSection(stringResource(R.string.settings_theme))
    ConnectedChoice(
        options = ThemeMode.entries,
        selected = settings.themeMode,
        label = { stringResource(it.labelRes) },
        onSelect = { mode -> save.save { setThemeMode(mode) } },
    )
    SettingsSection(stringResource(R.string.settings_theme_color))
    ThemeColorChooser(
        color = settings.themeColor,
        onColorChange = { color -> save.save { setThemeColor(color) } },
    )
    SettingsSection(stringResource(R.string.settings_simple_editor))
    ConnectedChoice(
        options = listOf(false, true),
        selected = settings.simpleEditor,
        label = { simple -> stringResource(if (simple) R.string.editor_mode_simple else R.string.editor_mode_full) },
        onSelect = { simple -> save.save { setSimpleEditor(simple) } },
    )
    SettingsHint(
        stringResource(if (settings.simpleEditor) R.string.editor_mode_simple_text else R.string.editor_mode_full_text),
    )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) LanguageChoice()
}

/**
 * The language of the app (S2). Android keeps it for the app and restarts the screen in it, and the same choice shows in
 * the app settings of the system. Before Android 13, the app follows the language of the system.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun LanguageChoice() {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(LocaleManager::class.java) }
    var language by remember(manager) {
        mutableStateOf(AppLanguage.fromTags(manager?.applicationLocales?.toLanguageTags().orEmpty()))
    }
    SettingsSection(stringResource(R.string.settings_language))
    ConnectedChoice(
        options = AppLanguage.entries,
        selected = language,
        label = { stringResource(it.labelRes) },
        onSelect = { chosen ->
            language = chosen
            manager?.applicationLocales = if (chosen == AppLanguage.SYSTEM) {
                LocaleList.getEmptyLocaleList()
            } else {
                LocaleList.forLanguageTags(chosen.tag)
            }
        },
    )
}

/** Questions on switching off and saving, the volume keys, the time to undo and the brightness steps (draft "Wecker"). */
@Composable
private fun AlarmPage(settings: AppSettings, save: SettingsChange) {
    SettingsGroup {
        SettingsSwitchRow(
            title = stringResource(R.string.settings_confirm_switch_off),
            summary = stringResource(R.string.settings_confirm_switch_off_summary),
            checked = settings.confirmSwitchOff,
            onCheckedChange = { confirm -> save.save { setConfirmSwitchOff(confirm) } },
        )
        SettingsSwitchRow(
            title = stringResource(R.string.settings_ask_on_save),
            summary = stringResource(R.string.settings_ask_on_save_summary),
            checked = settings.askOnSave,
            onCheckedChange = { ask -> save.save { setAskOnSave(ask) } },
        )
    }
    DarkStartGroup(settings.darkStart) { enabled -> save.save { setDarkStart(enabled) } }
    SettingsSection(stringResource(R.string.settings_volume_keys))
    ConnectedChoice(
        options = VolumeKeyAction.entries,
        selected = settings.volumeKeyAction,
        label = { stringResource(it.labelRes) },
        onSelect = { action -> save.save { setVolumeKeyAction(action) } },
    )
    SettingsHint(stringResource(R.string.settings_volume_keys_hint))
    SettingsSection(stringResource(R.string.settings_undo_seconds))
    LabeledSlider(
        label = stringResource(R.string.settings_undo_after_deleting),
        value = settings.undoSeconds,
        range = AppSettings.UNDO_SECONDS_RANGE,
        marks = SliderMarks.of(AppSettings.DEFAULT_UNDO_SECONDS, minor = listOf(10, 15)),
        valueText = stringResource(R.string.settings_undo_seconds_value, settings.undoSeconds),
        onValueChange = { seconds -> save.save { setUndoSeconds(seconds) } },
        modifier = Modifier.padding(horizontal = LOOSE_LINE_PADDING),
    )
    AdvancedCard(
        title = stringResource(R.string.settings_advanced),
        summary = stringResource(R.string.settings_brightness_steps_summary, settings.brightnessSteps),
    ) {
        LabeledSlider(
            label = stringResource(R.string.settings_brightness_steps),
            value = settings.brightnessSteps,
            range = AppSettings.BRIGHTNESS_STEPS_RANGE,
            marks = SliderMarks.of(AppSettings.DEFAULT_BRIGHTNESS_STEPS, minor = SliderMarks.PERCENT_QUARTERS),
            valueText = settings.brightnessSteps.toString(),
            onValueChange = { steps -> save.save { setBrightnessSteps(steps) } },
        )
        Text(
            text = stringResource(R.string.settings_brightness_steps_hint),
            style = AppTheme.type.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * The start of the light without a bright moment. Switching it on leads to the permission it needs, and as long as that is
 * missing, a row below says so and leads there again.
 */
@Composable
private fun DarkStartGroup(isOn: Boolean, onChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    var isAllowed by remember { mutableStateOf(DarkStart.isAllowed(context)) }
    // The user comes back from the settings of the system.
    LifecycleResumeEffect(Unit) {
        isAllowed = DarkStart.isAllowed(context)
        onPauseOrDispose {}
    }
    SettingsGroup {
        SettingsSwitchRow(
            title = stringResource(R.string.settings_dark_start),
            summary = stringResource(R.string.settings_dark_start_summary),
            checked = isOn,
            onCheckedChange = { enabled ->
                onChange(enabled)
                if (enabled && !isAllowed) openOverlaySettings(context)
            },
        )
        if (isOn && !isAllowed) {
            SettingsRow(
                title = stringResource(R.string.settings_dark_start_allow),
                summary = stringResource(R.string.settings_dark_start_allow_summary),
                onClick = { openOverlaySettings(context) },
            )
        }
    }
}

/** Some systems show the list of all apps there instead of this one. */
private fun openOverlaySettings(context: Context) {
    try {
        context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:${context.packageName}".toUri()))
    } catch (e: ActivityNotFoundException) {
        AppLog.w("SettingsPages", "No screen for showing over other apps", e)
        context.startActivity(appDetailsIntent(context))
    }
}

/**
 * The reminder, the lock screen, the fitness watch and the status bar. The hints on Mi Fitness and the HyperOS island
 * only show on Xiaomi phones (ST5), where these apps exist.
 */
@Composable
private fun NotificationsPage(settings: AppSettings, save: SettingsChange) {
    val isXiaomi = remember { hasVendorPowerControls() }
    SettingsGroup {
        SettingsSwitchRow(
            title = stringResource(R.string.settings_reminder_notification),
            checked = settings.reminderNotification,
            onCheckedChange = { enabled -> save.save { setReminderNotification(enabled) } },
        )
        SettingsSwitchRow(
            title = stringResource(R.string.settings_lock_screen_alarms),
            checked = settings.lockScreenAlarms,
            onCheckedChange = { enabled -> save.save { setLockScreenAlarms(enabled) } },
        )
        SettingsSwitchRow(
            title = stringResource(R.string.settings_wearable_alerts),
            summary = stringResource(
                if (isXiaomi) R.string.settings_wearable_alerts_summary_xiaomi else R.string.settings_wearable_alerts_summary,
            ),
            checked = settings.wearableAlerts,
            onCheckedChange = { enabled -> save.save { setWearableAlerts(enabled) } },
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            SettingsSwitchRow(
                title = stringResource(R.string.settings_alarm_live_update),
                summary = stringResource(
                    if (isXiaomi) {
                        R.string.settings_alarm_live_update_summary_xiaomi
                    } else {
                        R.string.settings_alarm_live_update_summary
                    },
                ),
                checked = settings.alarmLiveUpdate,
                onCheckedChange = { isLive -> save.save { setAlarmLiveUpdate(isLive) } },
            )
        }
    }
}

/** What voice assistants and other apps may ask for, as before the redesign. */
@Composable
private fun ExternalRequestsPage(requests: ExternalRequests, save: SettingsChange) {
    fun store(changed: ExternalRequests) = save.save { setExternalRequests(changed) }

    SettingsHint(stringResource(R.string.settings_external_hint))
    SettingsGroup {
        SettingsSwitchRow(
            title = stringResource(R.string.settings_external_sets_alarms),
            checked = requests.setsAlarms,
            onCheckedChange = { store(requests.copy(setsAlarms = it)) },
        )
        SettingsSwitchRow(
            title = stringResource(R.string.settings_external_sets_timers),
            checked = requests.setsTimers,
            onCheckedChange = { store(requests.copy(setsTimers = it)) },
        )
        SettingsSwitchRow(
            title = stringResource(R.string.settings_external_shows),
            checked = requests.shows,
            onCheckedChange = { store(requests.copy(shows = it)) },
        )
        SettingsSwitchRow(
            title = stringResource(R.string.settings_external_stops_ringing),
            checked = requests.stopsRinging,
            onCheckedChange = { store(requests.copy(stopsRinging = it)) },
        )
    }
    if (requests.setsAlarms) {
        SettingsGroup {
            SettingsSwitchRow(
                title = stringResource(R.string.settings_external_alarms_with_light),
                checked = requests.alarmsWithLight,
                onCheckedChange = { store(requests.copy(alarmsWithLight = it)) },
            )
            SettingsSwitchRow(
                title = stringResource(R.string.settings_external_skips_editor),
                checked = requests.skipsEditor,
                onCheckedChange = { store(requests.copy(skipsEditor = it)) },
            )
        }
    }
}

/**
 * The settings of the stopwatch, the timer and the clock widget, which open as screens of their own, and the widgets to
 * put on the home screen (WM4) where the launcher allows it.
 */
@Composable
private fun ClocksAndWidgetsPage(navigation: SettingsNavigation) {
    val context = LocalContext.current
    val canPin = remember(context) { canPinWidgets(context) }
    SettingsGroup {
        SettingsRow(title = stringResource(R.string.stopwatch_settings_title), onClick = navigation.onOpenStopwatchSettings)
        SettingsRow(title = stringResource(R.string.timer_settings_title), onClick = navigation.onOpenTimerSettings)
        SettingsRow(
            title = stringResource(R.string.clock_widget_settings_title),
            onClick = navigation.onOpenClockWidgetSettings,
        )
    }
    if (canPin) {
        SettingsGroup {
            SettingsRow(
                title = stringResource(R.string.settings_pin_clock_widget),
                summary = stringResource(R.string.settings_pin_widget_summary),
                trailingIcon = R.drawable.ic_add,
                onClick = { pinWidget(context, PinnableWidget.CLOCK) },
            )
            SettingsRow(
                title = stringResource(R.string.settings_pin_next_alarm_widget),
                summary = stringResource(R.string.settings_pin_widget_summary),
                trailingIcon = R.drawable.ic_add,
                onClick = { pinWidget(context, PinnableWidget.NEXT_ALARM) },
            )
        }
    }
}

/** The date and time of the phone, the log, and the introduction once more. */
@Composable
private fun SystemPage(
    settings: AppSettings,
    save: SettingsChange,
    navigation: SettingsNavigation,
    onExportLog: () -> Unit,
) {
    val context = LocalContext.current
    SettingsGroup {
        SettingsRow(title = stringResource(R.string.settings_date_time), onClick = { openDateSettings(context) })
    }
    SettingsSection(stringResource(R.string.settings_log))
    LogSettings(
        isEnabled = settings.fileLoggingEnabled,
        onEnabledChange = { enabled -> save.save { setFileLoggingEnabled(enabled) } },
        onExport = onExportLog,
    )
    SettingsGroup {
        SettingsRow(title = stringResource(R.string.settings_start_tutorial), onClick = navigation.onStartTutorial)
    }
}

/** Some phones have no such screen on their own, which must not take the app down. */
private fun openDateSettings(context: Context) {
    try {
        context.startActivity(Intent(Settings.ACTION_DATE_SETTINGS))
    } catch (e: ActivityNotFoundException) {
        AppLog.w("SettingsScreen", "This phone has no date settings to open", e)
    }
}

private val VolumeKeyAction.labelRes: Int
    get() = when (this) {
        VolumeKeyAction.NONE -> R.string.settings_volume_none
        VolumeKeyAction.SNOOZE -> R.string.alarm_snooze
        VolumeKeyAction.STOP -> R.string.alarm_stop
    }

private val ThemeMode.labelRes: Int
    get() = when (this) {
        ThemeMode.SYSTEM -> R.string.settings_theme_system
        ThemeMode.LIGHT -> R.string.settings_theme_light
        ThemeMode.DARK -> R.string.settings_theme_dark
    }

/** The system language under the same word as the system design; the languages under their own names. */
private val AppLanguage.labelRes: Int
    get() = when (this) {
        AppLanguage.SYSTEM -> R.string.settings_theme_system
        AppLanguage.ENGLISH -> R.string.language_english
        AppLanguage.GERMAN -> R.string.language_german
    }

private class ThemeColorPreset(val color: Int, @param:StringRes val name: Int)

private val THEME_COLOR_PRESETS = listOf(
    ThemeColorPreset(0xFFFF8C00.toInt(), R.string.color_orange),
    ThemeColorPreset(0xFFFBC02D.toInt(), R.string.color_yellow),
    ThemeColorPreset(0xFFD32F2F.toInt(), R.string.color_red),
    ThemeColorPreset(0xFFE91E63.toInt(), R.string.color_pink),
    ThemeColorPreset(0xFF7B1FA2.toInt(), R.string.color_purple),
    ThemeColorPreset(0xFF3F51B5.toInt(), R.string.color_indigo),
    ThemeColorPreset(0xFF1976D2.toInt(), R.string.color_blue),
    ThemeColorPreset(0xFF00ACC1.toInt(), R.string.color_light_blue),
    ThemeColorPreset(0xFF00897B.toInt(), R.string.color_teal),
    ThemeColorPreset(0xFF388E3C.toInt(), R.string.color_green),
)

private val RAINBOW = listOf(
    Color.Red,
    Color.Yellow,
    Color.Green,
    Color.Cyan,
    Color.Blue,
    Color.Magenta,
    Color.Red,
)

/**
 * The system colors, a few ready colors, and the color wheel for any other one. Every change is stored at
 * once, which recolors the whole app behind the open wheel.
 *
 * @param color The chosen color, or null for the system colors.
 */
@Composable
private fun ThemeColorChooser(color: Int?, onColorChange: (Int?) -> Unit) {
    // The color from before the wheel opened, which may be the system colors.
    var colorBeforeWheel by remember { mutableStateOf<Int?>(null) }
    var showWheel by remember { mutableStateOf(false) }
    val currentThemeColor = MaterialTheme.colorScheme.primary.toArgb()
    val isPreset = THEME_COLOR_PRESETS.any { it.color == color }
    val systemColors = systemColorScheme(darkTheme = false)

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        // Shows the actual color of the system, marked as the automatic one.
        ThemeColorButton(
            description = stringResource(R.string.settings_theme_system),
            isSelected = color == null,
            fill = SolidColor(systemColors.primary),
            onClick = { onColorChange(null) },
        ) {
            // Only a mark for the eye, as a screen reader already announces the name of the button.
            Text(
                text = stringResource(R.string.settings_theme_color_auto),
                color = systemColors.onPrimary,
                modifier = Modifier.clearAndSetSemantics { },
            )
        }
        THEME_COLOR_PRESETS.forEach { preset ->
            ThemeColorButton(
                description = stringResource(preset.name),
                isSelected = color == preset.color,
                fill = SolidColor(Color(preset.color)),
                onClick = { onColorChange(preset.color) },
            )
        }
        ThemeColorButton(
            description = stringResource(R.string.settings_theme_color_custom),
            isSelected = color != null && !isPreset,
            fill = Brush.sweepGradient(RAINBOW),
            onClick = {
                colorBeforeWheel = color
                showWheel = true
            },
        )
    }
    // The wheel only tries a color out on the whole app and saves it on "OK", so that leaving the app with the
    // wheel open keeps the color from before.
    val trial = LocalThemeColorTrial.current
    // Ends the try once the saved color has arrived, so that the theme does not flash back in between.
    LaunchedEffect(showWheel, color) {
        if (!showWheel && trial.value == color) trial.value = null
    }
    DisposableEffect(trial) {
        onDispose { trial.value = null }
    }
    if (showWheel) {
        ColorPickerDialog(
            initial = colorBeforeWheel ?: currentThemeColor,
            onColorChange = { trial.value = it },
            onClose = { showWheel = false },
            onCancel = { trial.value = null },
            onConfirm = onColorChange,
            isSeeThrough = false,
        )
    }
}

@Composable
private fun ThemeColorButton(
    description: String,
    isSelected: Boolean,
    fill: Brush,
    onClick: () -> Unit,
    content: @Composable () -> Unit = {},
) {
    val ringColor = if (isSelected) MaterialTheme.colorScheme.onSurface else Color.Transparent
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .border(3.dp, ringColor, CircleShape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics {
                contentDescription = description
                selected = isSelected
            }
            .padding(7.dp)
            .background(fill, CircleShape),
    ) {
        content()
    }
}
