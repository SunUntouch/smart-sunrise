package de.sununtouch.smartsunrise

import android.app.Application
import android.content.res.Configuration
import de.sununtouch.smartsunrise.alarm.ExactAlarmNotification
import de.sununtouch.smartsunrise.alarm.ExternalRequestSync
import de.sununtouch.smartsunrise.alarm.StopwatchNotification
import de.sununtouch.smartsunrise.alarm.TextConfiguration
import de.sununtouch.smartsunrise.alarm.TimerSync
import de.sununtouch.smartsunrise.alarm.UpcomingNotifications
import de.sununtouch.smartsunrise.alarm.shielded
import de.sununtouch.smartsunrise.backup.AlarmLossNotification
import de.sununtouch.smartsunrise.backup.AutoExportJob
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.ui.widget.updateClockWidgets
import de.sununtouch.smartsunrise.ui.widget.updateNextAlarmWidgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/** Runs with every start of the process, also in the background. It lets widgets, notifications and timers follow the saved state, from wherever a change comes. */
class SmartSunriseApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** What the texts and buttons of widgets and notifications were last written for. */
    private lateinit var textConfiguration: TextConfiguration

    override fun onCreate() {
        super.onCreate()
        AppLog.init(this)
        textConfiguration = TextConfiguration(resources.configuration)
        // Before anything can play in this process, which may have been brought back to ring on.
        shielded(TAG, "Could not look after the alarm volume") { container.alarmVolume.recover() }
        follow("The log stopped following its setting") {
            container.settingsRepository.settings.collect { AppLog.isEnabled = it.fileLoggingEnabled }
        }
        follow("The notification stopped following the stopwatch") {
            container.settingsRepository.settings
                .map { Triple(it.stopwatch, it.themeColor, it.stopwatchLiveUpdate) }
                .distinctUntilChanged()
                .collect { (stopwatch, themeColor, isLive) ->
                    StopwatchNotification.refresh(this@SmartSunriseApplication, stopwatch, themeColor, isLive)
                }
        }
        follow("The requests of other apps stopped following their setting") {
            container.settingsRepository.settings
                .map { it.externalRequests }
                .distinctUntilChanged()
                .collect { ExternalRequestSync.apply(this@SmartSunriseApplication, it) }
        }
        // Also on every start of this process, as a restart of the phone drops the notifications.
        follow("The notification stopped following the loss of the alarms") {
            val loss = container.alarmLoss
            loss.isOpen.collect { isOpen ->
                if (isOpen) {
                    AlarmLossNotification.show(this@SmartSunriseApplication, isSilent = !loss.isNew)
                } else {
                    AlarmLossNotification.hide(this@SmartSunriseApplication)
                }
            }
        }
        followExactAlarmPermission()
        // Also on every start of this process, as ending the app in the system settings drops its jobs.
        follow("The daily backup stopped following its setting") {
            container.settingsRepository.settings
                .map { it.autoExport.isOn }
                .distinctUntilChanged()
                .collect { AutoExportJob.sync(this@SmartSunriseApplication, it) }
        }
        // Also on every start of this process, which brings the system alarms of the timers back after a restart.
        follow("The system stopped following the timers") {
            container.settingsRepository.settings
                .map { Triple(it.timers, it.themeColor, it.timerLiveUpdate) to it.timerAddSeconds }
                .distinctUntilChanged()
                .collect { (timerState, addSeconds) ->
                    val (timers, themeColor, isLive) = timerState
                    val ringingIds = container.alarmRunStore.ringingTimerIds.value
                    TimerSync.apply(this@SmartSunriseApplication, timers, themeColor, isLive, ringingIds, addSeconds)
                }
        }
        follow("The clock widget stopped following its look") {
            container.settingsRepository.settings
                .map { Triple(it.clockWidgetStyle, it.clockWidgetNote, it.worldClocks) }
                .distinctUntilChanged()
                .collect { (style, note, zones) ->
                    updateClockWidgets(this@SmartSunriseApplication, style, note, zones)
                }
        }
        // The widget and the notifications about coming alarms follow every change, from wherever it comes. A failure here is left at
        // that, as it must not take down this process, in which the alarms run as well.
        follow("The widget stopped following the alarms") {
            combine(
                container.alarmRepository.alarms,
                container.settingsRepository.settings,
                container.alarmRunStore.runningAlarmId,
            ) { alarms, settings, runningAlarmId -> Triple(alarms, settings, runningAlarmId) }
                .collect { (alarms, settings, runningAlarmId) ->
                    updateNextAlarmWidgets(this@SmartSunriseApplication, alarms)
                    UpcomingNotifications.refresh(this@SmartSunriseApplication, alarms, settings, runningAlarmId)
                }
        }
        // The bridge of the remote control learns of every change of an alarm or of the run, from wherever it comes. The state
        // at the start of the process is no change. The notifier itself checks that the remote control may read.
        follow("The bridge stopped following the alarms") {
            combine(
                container.alarmRepository.alarms,
                container.alarmRunStore.runningAlarmId,
                container.alarmRunStore.activeRun.map { it?.phase },
            ) { alarms, runningAlarmId, phase -> Triple(alarms, runningAlarmId, phase) }
                .distinctUntilChanged()
                .drop(1)
                .collect { container.remoteBridgeNotifier.notifyChanged() }
        }
    }

    /** Also on every start of this process, as Android 12 ends it when the user takes the permission away. */
    private fun followExactAlarmPermission() = follow("The warning about exact alarms stopped following the alarms") {
        container.alarmRepository.alarms
            .map { alarms -> alarms.any { it.enabled } }
            .distinctUntilChanged()
            .collect { ExactAlarmNotification.refresh(this, hasEnabledAlarm = it) }
    }

    /**
     * Writes widgets and notifications again after a change of the language, in the app (Android 13 and later) or in the
     * system, or of the font size, as they otherwise keep the old texts and the old choice of buttons for large fonts
     * until their data changes. It only calls what the collectors above call on any change, with the current state.
     */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!textConfiguration.changesTo(newConfig)) return
        scope.launch {
            try {
                val settings = container.settingsRepository.settings.first()
                val alarms = container.alarmRepository.alarms.first()
                val runningAlarmId = container.alarmRunStore.runningAlarmId.value
                val context = this@SmartSunriseApplication
                updateClockWidgets(context, settings.clockWidgetStyle, settings.clockWidgetNote, settings.worldClocks)
                updateNextAlarmWidgets(context, alarms)
                UpcomingNotifications.refresh(context, alarms, settings, runningAlarmId)
                StopwatchNotification.refresh(context, settings.stopwatch, settings.themeColor, settings.stopwatchLiveUpdate)
                val ringingIds = container.alarmRunStore.ringingTimerIds.value
                TimerSync.apply(context, settings.timers, settings.themeColor, settings.timerLiveUpdate, ringingIds, settings.timerAddSeconds)
            } catch (e: IOException) {
                AppLog.e(TAG, "Widgets and notifications could not follow the new configuration", e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: RuntimeException) {
                AppLog.e(TAG, "Widgets and notifications could not follow the new configuration", e)
            }
        }
    }

    /**
     * Ends the followers. Android calls this only in emulated process environments, never on a device, where the followers
     * end with the process. Robolectric calls it after every test, so that the followers of one test's app cannot fail
     * after it, when its files are gone, and have the failure reported in a later test (smart-sunrise#77).
     */
    override fun onTerminate() {
        scope.cancel()
        super.onTerminate()
    }

    /**
     * Runs [block] for as long as the process lives. A failure, also an [IOException] of the settings file, is logged as
     * [failure] and ends only this one follower, as it must not take down this process, in which the alarms run as well.
     * Cancellation is no failure and ends the follower without a log entry.
     */
    private fun follow(failure: String, block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (e: IOException) {
                AppLog.e(TAG, failure, e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: RuntimeException) {
                AppLog.e(TAG, failure, e)
            }
        }
    }

    private companion object {
        const val TAG = "SmartSunriseApplication"
    }
}
