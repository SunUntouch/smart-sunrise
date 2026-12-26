package de.sununtouch.smartsunrise.alarm

import android.app.KeyguardManager
import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.database.sqlite.SQLiteException
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import android.text.format.DateFormat
import android.widget.Toast
import de.sununtouch.smartsunrise.data.AppLog
import androidx.annotation.VisibleForTesting
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.SmartSunriseApplication
import de.sununtouch.smartsunrise.data.RingingAlarm
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.RunQueue
import de.sununtouch.smartsunrise.domain.RunStatus
import de.sununtouch.smartsunrise.domain.RunStatusKind
import de.sununtouch.smartsunrise.domain.RunningAlarm
import de.sununtouch.smartsunrise.domain.ScheduledRun
import de.sununtouch.smartsunrise.domain.AlarmSound
import de.sununtouch.smartsunrise.domain.DismissTask
import de.sununtouch.smartsunrise.domain.LeadSound
import de.sununtouch.smartsunrise.domain.ScheduledWake
import de.sununtouch.smartsunrise.domain.SunriseTimeline
import de.sununtouch.smartsunrise.domain.SunriseVariator
import de.sununtouch.smartsunrise.domain.NextAlarmCalculator
import de.sununtouch.smartsunrise.domain.standInAlarm
import de.sununtouch.smartsunrise.ui.alarm.AlarmActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

/**
 * Performs alarm runs: first the light phase, then sound and vibration until the user reacts.
 *
 * The run lives here and not in the alarm screen, so it does not depend on an activity. All state is
 * only touched on the main thread.
 *
 * A run goes through these steps, all timed against the wall clock so a restarted run picks up at the
 * right point:
 * 1. A system alarm fires and [AlarmReceiver] starts this service with [ACTION_RUN].
 * 2. The camera LED turns on at its start time, independently of the other steps.
 * 3. At the start of the screen light, or at the wake-up time without one, a notification opens the
 *    alarm screen. The screen reads the sunrise from [AlarmRunStore] and draws it by itself.
 * 4. At the wake-up time sound and vibration start.
 * 5. The user stops or snoozes, or the ring time of the alarm ends the run. [AlarmController] then
 *    plans the next run, and the next waiting run starts or the service ends.
 */
class SunriseService : Service() {

    private val container by lazy { (application as SmartSunriseApplication).container }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val notifications by lazy { AlarmNotifications(this) }
    private lateinit var textConfiguration: TextConfiguration
    private val audio by lazy { AudioController(this, scope) }
    private val leadAudio by lazy { AudioController(this, scope) }
    private var leadSoundJob: Job? = null
    private val vibration by lazy { VibrationController(this) }
    private val torch by lazy { TorchController(this) }

    private val queue = RunQueue()
    private var runJob: Job? = null

    /** Completed by the system alarm at the wake-up time to end every wait of the current run, see [RunQueue.isWakeCall]. */
    private var wakeCall = CompletableDeferred<Unit>()

    /** The start that came in last, which decides whether the service may end, see [shutDown]. */
    private var lastStartId = 0

    /** The clock on the wall, which a test can move. */
    @VisibleForTesting
    internal var now: () -> Instant = Instant::now
    private var isRinging = false
    private var isLightEnded = false

    /** The sound before the alarm has ended, which the volume keys do, but not a bright room. */
    private var isSoundEnded = false

    /** No screen is needed until the alarm rings, which is the case unless a sound before the alarm still plays. */
    private var isScreenEnded = false
    private var alertCanSnooze = false

    /**
     * What the notifications of the run say, or null while that is still being set up. The app gets the same through
     * [de.sununtouch.smartsunrise.alarm.AlarmRunStore.runningAlarm], so set the name and the task of the run first.
     */
    private var status: RunStatus? = null
        set(value) {
            field = value
            val alarmId = queue.current?.alarmId
            container.alarmRunStore.publishStatus(
                if (value == null || alarmId == null) null else RunningAlarm(alarmId, runName, value, dismissTask.isEnabled),
            )
        }

    /**
     * Whether the alert is up. It then tells the status and is the notification of the service, in place of the one
     * the service shows otherwise, so that the run has one entry only.
     */
    private var isAlertShown = false

    /** Set while the service ends, when it must not go into the foreground again. */
    private var isDestroyed = false

    /** The snooze that waits in the service, for its system alarm to ring it if the wait runs late. */
    private var snoozeWait: SnoozeWait? = null
        set(value) {
            field = value
            container.alarmRunStore.snoozingAlarmId = value?.alarmId
            container.alarmRunStore.darkSnoozeAlarmId = value?.takeIf { !it.keepsLight }?.alarmId
        }

    /** Stores the last snooze, which settling an ended run waits for. */
    private var snoozeStoring: Job? = null

    /** How many runs are still being checked, see [enqueueChecked], which keeps the service from ending meanwhile. */
    private var checkingRuns = 0
    private var isStatusVisible = false
    private var isStatusLive = false
    private var themeColor: Int? = null

    /** Whether the alert that is up sits in the status bar, which it only does on a device in use. */
    private var isAlertLive = false

    /** When the wait for the wake-up time began, for showing how much of it is left. */
    private var countsFrom = Instant.EPOCH

    /** What stopping the current run needs, and the name it shows, for a stop that comes in from outside the screen. */
    private var dismissTask = DismissTask()
    private var runName = ""

    /** The alarm that rings right now, and what its screen shows, for a snooze that keeps the screen open. */
    private var ringingAlarm: Alarm? = null
    private var ringingRun: ActiveRun? = null

    /**
     * The alarm as it was when the current run began, for its end if the stored one cannot be read then. Null if it
     * could not be read at the beginning either, as its stand-in must not be taken for the real one.
     */
    private var startedAs: Alarm? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        textConfiguration = TextConfiguration(resources.configuration)
        // A heads-up that is still up would lie over the alarm screen, which shows all of it (smart-sunrise#60). Only a
        // device in use has one; a locked one just opened the screen by this very alert.
        scope.launch {
            container.alarmRunStore.isAlarmScreenVisible.collect { isVisible ->
                if (isVisible && isDeviceInUse()) updateAlert()
            }
        }
        // The look of the status follows the settings. A failure only leaves it quiet and must not touch a run.
        scope.launch {
            try {
                container.settingsRepository.settings
                    .map { Triple(it.showsRunStatus, it.themeColor, it.alarmLiveUpdate) }
                    .distinctUntilChanged()
                    .collect { (isVisible, color, isLive) ->
                        isStatusVisible = isVisible
                        themeColor = color
                        isStatusLive = isLive
                        if (queue.current == null) return@collect
                        // An alert posted before the settings were read, which only changes on a device in use.
                        if (isAlertShown && isLive && isDeviceInUse()) updateAlert()
                        postStatus()
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "The status of the run stopped following the settings", e)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        AppLog.i(TAG, "Received ${intent?.action} while running ${queue.current?.alarmId}")
        lastStartId = startId
        when (intent?.action) {
            ACTION_RUN -> {
                // Android kills the app unless this follows a foreground start within seconds.
                goForeground()
                intent.getRun()?.let(::enqueueChecked) ?: shutDownIfIdle()
                // Brings the run back if the system kills the process, which only a run needs.
                return START_REDELIVER_INTENT
            }
            ACTION_ABANDON_SNOOZE -> {
                val alarmId = intent.getLongExtra(EXTRA_ALARM_ID, -1L)
                if (queue.snoozingAlarmId == alarmId) abandonCurrentRun("its alarm was changed or called off during the snooze")
                else if (queue.current == null) shutDown()
            }
            ACTION_ALARM_MOVED -> alarmMoved(
                intent.getLongExtra(EXTRA_ALARM_ID, -1L),
                Instant.ofEpochMilli(intent.getLongExtra(EXTRA_NEXT_WAKE_AT, 0L)),
            )
            ACTION_STOP -> if (!RunQueue.isStopFor(intent.alarmIdOrNull(), queue.current?.alarmId)) {
                // A press that belongs to a run that has ended, see [RunQueue.isStopFor].
                AppLog.i(TAG, "Ignoring a stop of alarm ${intent.alarmIdOrNull()} while running ${queue.current?.alarmId}")
                shutDownIfIdle()
            } else if (dismissTask.isEnabled && !intent.getBooleanExtra(EXTRA_TASK_SOLVED, false)) {
                askForTask(isScreenOpening = intent.getBooleanExtra(EXTRA_FROM_SCREEN, false))
            } else {
                if (dismissTask.isEnabled) AppLog.i(TAG, "The task of alarm ${queue.current?.alarmId} was solved")
                finishCurrentRun(RunEnd.STOPPED)
            }
            ACTION_SNOOZE -> snooze(intent.alarmIdOrNull())
            ACTION_END_LIGHT -> if (!RunQueue.isStopFor(intent.alarmIdOrNull(), queue.current?.alarmId)) {
                // Meant for a run that has ended, as with a stop: the light of the next alarm stays.
                AppLog.i(TAG, "Ignoring the end of the light of alarm ${intent.alarmIdOrNull()} while running ${queue.current?.alarmId}")
                shutDownIfIdle()
            } else {
                endLight()
            }
            ACTION_TASK_CANCELLED -> taskCancelled()
            // The user swiped the alert away, so the notification of the service has to take over.
            ACTION_ALERT_DISMISSED -> if (queue.current == null) {
                shutDown()
            } else {
                isAlertShown = false
                postStatus()
            }
            else -> shutDownIfIdle()
        }
        // After the process was killed, Android would hand in every intent again, and a button pressed back then
        // would snooze or stop once more. Seen on the emulator: the start flags did not tell a redelivered intent.
        return START_NOT_STICKY
    }

    /**
     * The notification of a running alarm follows a change of the language or the font size at once instead of with the
     * next change of the run (smart-sunrise#64). Nothing else of the configuration matters here, such as a rotation.
     */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!textConfiguration.changesTo(newConfig) || queue.current == null) return
        AppLog.i(TAG, "Language or font size changed, the notification of the run follows")
        if (isAlertShown) updateAlert() else postStatus()
    }

    override fun onDestroy() {
        isDestroyed = true
        stopOutputs()
        container.alarmRunStore.publish(null)
        container.alarmRunStore.publishStatus(null)
        container.alarmRunStore.setRunningAlarm(null)
        container.alarmRunStore.snoozingAlarmId = null
        container.alarmRunStore.darkSnoozeAlarmId = null
        wakeLock?.takeIf { it.isHeld }?.release()
        scope.cancel()
        super.onDestroy()
    }

    private fun goForeground() {
        notifications.createChannels()
        startForegroundWithStatus()

        // Without it the CPU may sleep during a long sunrise and the timers below would run late.
        if (wakeLock == null) {
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SmartSunrise:run")
                // Not counted, so that a snooze can renew it and one release still ends it.
                .apply { setReferenceCounted(false) }
                .apply { acquire(WAKE_LOCK_TIMEOUT.toMillis()) }
        }
    }

    /**
     * Keeps the service in the foreground with the notification it should show right now, which a further run must not
     * reset: the alert while it is up, and else its own one.
     */
    private fun startForegroundWithStatus() {
        val keptAlert = isAlertShown &&
            runCatching { startForegroundWith(NotificationIds.ALARM_ALERT, alertNotification(isUpdate = true)) }
                .onFailure { AppLog.w(TAG, "Could not keep the alert as the notification of the service", it) }
                .isSuccess
        // The service must be in the foreground in any case, or Android ends the app.
        if (!keptAlert) startForegroundWith(NotificationIds.RUN_STATUS, serviceNotification())
    }

    /**
     * Android shows one notification for the service. Moving it to another ID takes the one before away, which is how
     * the alert and the notification of the service hand over to each other without a second entry (smart-sunrise#49).
     */
    private fun startForegroundWith(id: Int, notification: Notification) {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED
        } else {
            0
        }
        ServiceCompat.startForeground(this, id, notification, type)
    }

    /** The notification of the service as it should look right now, while the alert is not up. */
    private fun serviceNotification(): Notification {
        notifications.runAlarmId = queue.current?.alarmId
        val current = status ?: return notifications.quiet(runName)
        return notifications.running(
            name = runName,
            status = current,
            isVisible = current.showsVisibly(isStatusVisible),
            hasScreen = container.alarmRunStore.activeRun.value != null,
            needsTask = dismissTask.isEnabled,
            themeColor = themeColor,
            isLive = isStatusLive,
        )
    }

    /**
     * Brings the notification of the service up to date. It only informs, so a failure stays in here. While the alert
     * is up, there is nothing to do, as the alert tells the status then.
     */
    private fun postStatus() {
        if (isAlertShown || isDestroyed) return
        runCatching { startForegroundWithStatus() }
            .onFailure { AppLog.w(TAG, "Could not update the status of the run", it) }
    }

    private fun setStatus(kind: RunStatusKind, canSnooze: Boolean = false) {
        val run = queue.current ?: return
        status = RunStatus.of(kind, run.wake.wakeAt, canSnooze, countsFrom)
    }

    /** Tells what the run does now, in the alert if that is up, and else in the notification of the service. */
    private fun showStatus(kind: RunStatusKind) {
        setStatus(kind)
        if (isAlertShown) updateAlert()
        postStatus()
    }

    /**
     * Posts the alert as new, so that it opens the alarm screen or shows as a heads-up. With the alarm screen in view
     * already, it does neither, see [alertNotification]. It never throws, as the sound that follows must not depend on a
     * notification: if the service cannot take it as its own, it is posted plainly.
     */
    private fun showAlert() {
        isAlertShown = true
        val alert = runCatching { alertNotification(isUpdate = false) }
            .onFailure { AppLog.e(TAG, "Could not build the alert", it) }
            .getOrNull() ?: return
        runCatching { startForegroundWith(NotificationIds.ALARM_ALERT, alert) }.onFailure { error ->
            AppLog.e(TAG, "Could not show the alert as the notification of the service, posting it plainly", error)
            runCatching { notifications.post(NotificationIds.ALARM_ALERT, alert) }
                .onFailure { AppLog.e(TAG, "Could not post the alert", it) }
        }
    }

    /**
     * Opens the alarm screen without a bright moment, see [DarkStart]. The alert follows once the screen is in view, and
     * then silently. If the screen does not come into view in time, the same alert opens it as ever.
     *
     * @return Whether that is under way. If not, the caller has to show the alert.
     */
    private fun openScreenDark(wakeAt: Instant): Boolean {
        val darkStart = DarkStart(this)
        if (!DarkStart.hasTime(now(), wakeAt) || !darkStart.isPossible() || !darkStart.openScreen()) return false
        // Beside the run, which goes on to wait for the wake-up time.
        scope.launch(runJob!!) {
            delay(DarkStart.LOCK_SCREEN_MILLIS)
            if (isScreenEnded || isAlertShown) return@launch
            darkStart.turnDisplayOn()
            val isOpen = withTimeoutOrNull(DarkStart.TIMEOUT_MILLIS) {
                while (!isAlarmScreenInView()) delay(DarkStart.CHECK_MILLIS)
                true
            } ?: false
            AppLog.i(TAG, if (isOpen) "The alarm screen started dark" else "The alarm screen did not start dark, the alert opens it")
            if (!isScreenEnded && !isAlertShown) showAlert()
        }
        return true
    }

    /** Brings an alert that is up to date without announcing it again. A failure leaves it as it was. */
    private fun updateAlert() {
        if (!isAlertShown || isDestroyed) return
        runCatching { startForegroundWith(NotificationIds.ALARM_ALERT, alertNotification(isUpdate = true)) }
            .onFailure { AppLog.w(TAG, "Could not update the alert", it) }
    }

    /**
     * The alert as it should look right now. While the alarm screen is in view, it is silent, as it would show as a
     * heads-up over the screen otherwise (smart-sunrise#44, smart-sunrise#60). A silent one also takes a heads-up away
     * that is still up.
     */
    private fun alertNotification(isUpdate: Boolean): Notification {
        isAlertLive = isStatusLive && isDeviceInUse()
        notifications.runAlarmId = queue.current?.alarmId
        return notifications.alert(
            name = runName,
            canSnooze = alertCanSnooze,
            needsTask = dismissTask.isEnabled,
            status = status,
            isUpdate = isUpdate,
            isSilent = isAlarmScreenInView(),
            isLive = isAlertLive,
            themeColor = themeColor,
        )
    }

    /** With the display off, the alert has to turn it on, even if the screen has not been told to stop yet. */
    private fun isAlarmScreenInView() = container.alarmRunStore.isAlarmScreenVisible.value &&
        getSystemService(PowerManager::class.java).isInteractive

    private fun isDeviceInUse() = getSystemService(PowerManager::class.java).isInteractive &&
        !getSystemService(KeyguardManager::class.java).isKeyguardLocked

    /** Takes the alert away by going back to the notification of the service, which removes the alert with it. */
    private fun cancelAlert() {
        val wasShown = isAlertShown
        isAlertShown = false
        if (wasShown) postStatus()
        // Only reaches an alert that is not the notification of the service, such as one left from before.
        notifications.cancelAlert()
    }

    private fun enqueue(run: ScheduledRun) {
        if (queue.isSnoozeBackstop(run)) {
            // The wait in the service may run late, so the system alarm at the end of the snooze rings it as well.
            AppLog.i(TAG, "The system alarm of the snooze of alarm ${run.alarmId} came in")
            snoozeWait?.let { waitForSnoozeEnd(it, isFirst = false) }
            return
        }
        if (!isRinging && queue.isWakeCall(run, now())) {
            AppLog.i(TAG, "The system alarm of alarm ${run.alarmId} at ${run.wake.wakeAt} came in during its light and rings it")
            queue.updateCurrentWake(run.wake)
            wakeCall.complete(Unit)
            return
        }
        if (queue.snoozingAlarmId != null) AppLog.i(TAG, "Alarm ${run.alarmId} takes over from a snooze")
        val currentChanged = queue.offer(run, keepCurrent = isRinging)
        // Lets every alarm ring on time. The replaced one counts as unanswered, so it comes back as set.
        if (isRinging && queue.replacesRinging(run, now())) {
            AppLog.i(TAG, "Alarm ${run.alarmId} takes over from the ringing alarm ${queue.current?.alarmId}")
            finishCurrentRun(RunEnd.UNANSWERED)
        } else if (currentChanged) {
            startCurrentRun()
        }
    }

    /**
     * Takes in a run after a look at its alarm. Android delivers a run again after the process was killed, and since
     * then the alarm may have been snoozed to another moment, or stopped and planned for its next day: the system alarm
     * of that planning brings it back then (smart-sunrise#63). A run from a system alarm always matches the stored
     * planning, as every system alarm is set for the stored wake-up time. If the alarm cannot be read, the run rings.
     *
     * A run whose alarm is gone or off is dropped here already, so that it cannot end a ringing one: restoring a backup
     * that is cut off can leave system alarms without an alarm (smart-sunrise#173).
     */
    private fun enqueueChecked(run: ScheduledRun) {
        checkingRuns++
        // After a restart of the app, the alarm screen may be open already and waits for this run.
        if (queue.current == null && run.isScreenDue(now())) container.alarmRunStore.expectRun(true)
        scope.launch {
            val read = try {
                container.alarmRepository.readForRinging(run.alarmId)
            } finally {
                checkingRuns--
            }
            val reason = reasonToDrop(run, read)
            if (reason == null) {
                enqueue(run)
                planFollowUp(run)
            } else {
                AppLog.i(TAG, "The run of alarm ${run.alarmId} at ${run.wake.wakeAt} is dropped: $reason")
                if (queue.current == null && checkingRuns == 0) shutDown()
            }
        }
    }

    /** Why [run] must not start by what [read] tells about its alarm, or null if it may. */
    private fun reasonToDrop(run: ScheduledRun, read: RingingAlarm): String? {
        val alarm = read.alarm
        val checkedAt = now()
        return when {
            RunQueue.isOutdatedBySnooze(run, alarm?.snoozedUntil, checkedAt) -> "outdated by its snooze until ${alarm?.snoozedUntil}"
            alarm != null && RunQueue.isOutdatedByPlanning(run, alarm.enabled, alarm.plannedWakeAt, checkedAt) ->
                "outdated by its planned run at ${alarm.plannedWakeAt}"
            read.isUnreadable || alarm?.enabled == true || queue.current?.alarmId == run.alarmId -> null
            else -> if (alarm == null) "its alarm is gone" else "its alarm is off"
        }
    }

    /** Beside the run, so that it can neither hold it up nor be cut off with it, see [AlarmController.onRunStarted]. */
    private fun planFollowUp(run: ScheduledRun) {
        scope.launch(NonCancellable) {
            try {
                container.alarmController.onRunStarted(run.alarmId, run.wake.wakeAt)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.e(TAG, "Could not plan the follow-up of alarm ${run.alarmId}", e)
            }
        }
    }

    /**
     * The alarm got another time or other days and rings at [nextWakeAt] now. Its light ends like with Stop, so a task
     * has to be solved first; until then the run goes on and rings at the old time as well. A ringing alarm rings on.
     * Either way the end of the run keeps the new time, see [AlarmController.onRunDismissed] (smart-sunrise#145).
     */
    private fun alarmMoved(alarmId: Long, nextWakeAt: Instant) {
        val run = queue.current
        when {
            run == null -> shutDown()
            run.alarmId != alarmId -> queue.removeWaiting(alarmId)
            isRinging || run.wake.wakeAt == nextWakeAt -> Unit
            dismissTask.isEnabled -> askForTask(isScreenOpening = false)
            else -> finishCurrentRun(RunEnd.STOPPED)
        }
    }

    /**
     * Drops the current run without settling its alarm, as its stored state already tells what comes next: a snooze
     * with its own system alarm, or a change made since.
     */
    private fun abandonCurrentRun(reason: String) {
        AppLog.i(TAG, "Run of alarm ${queue.current?.alarmId} dropped: $reason")
        container.alarmRunStore.publish(null)
        queue.removeCurrent()
        startCurrentRun()
    }

    /** Replaces whatever is running with the first run of the queue, or ends the service if it is empty. */
    private fun startCurrentRun() {
        runJob?.cancel()
        stopOutputs()
        isRinging = false
        dismissTask = DismissTask()
        runName = ""
        startedAs = null
        wakeCall = CompletableDeferred()

        snoozeWait = null
        val run = queue.current
        container.alarmRunStore.setRunningAlarm(run?.alarmId)
        container.alarmRunStore.expectRun(run != null && run.isScreenDue(now()))
        if (run == null) {
            shutDown()
            return
        }
        scope.launchAssigned({ runJob = it }) {
            val read = container.alarmRepository.readForRinging(run.alarmId)
            val alarm = read.alarm
            if (read.isUnreadable) {
                // Rings at the wake-up time all the same, without the light, whose settings nobody knows (smart-sunrise#147).
                val standIn = standInAlarm(run.alarmId, run.wake.wakeAt.atZone(ZoneId.systemDefault()))
                perform(run.copy(wake = ScheduledWake(run.wake.wakeAt)), standIn)
            } else if (alarm == null || !alarm.enabled) {
                // The alarm may have been deleted or turned off after the system alarm was already due.
                queue.removeCurrent()
                startCurrentRun()
            } else {
                startedAs = alarm
                perform(run, alarm)
            }
        }
    }

    /**
     * Ends the light phase early, without touching the alarm itself: the run goes on in the background and
     * rings at its wake-up time, when the alarm screen opens again in the dark.
     */
    private fun endLight() {
        // A snooze in the dark has no light, so this can only be an outdated button.
        if (isRinging || queue.current == null || (queue.snoozingAlarmId != null && snoozeWait?.keepsLight != true)) {
            shutDownIfIdle()
            return
        }
        isLightEnded = true
        isSoundEnded = true
        isScreenEnded = true
        stopLeadSound()
        container.alarmRunStore.alarmSoundEnded()
        torch.turnOff()
        cancelAlert()
        container.alarmRunStore.publish(null)
        // A snooze stays one, now in the dark, so that its entry keeps telling when it rings again.
        val isSnoozing = queue.snoozingAlarmId != null
        showStatus(if (isSnoozing) RunStatusKind.SNOOZED else RunStatusKind.LIGHT_ENDED)
    }

    /**
     * Ends the light because the room is bright anyway, see [AutoLightWatcher]. A sound before the alarm goes on, and
     * then the screen stays without its effect, so that it can still be stopped. Without one, the screen stays off
     * until the alarm rings, as after the volume keys.
     */
    private fun endLightForBrightRoom(published: ActiveRun, keepsScreen: Boolean) {
        if (isRinging || queue.current == null) return
        isLightEnded = true
        torch.turnOff()
        if (keepsScreen) {
            container.alarmRunStore.publish(published.copy(timeline = null))
        } else {
            isScreenEnded = true
            cancelAlert()
            container.alarmRunStore.publish(null)
        }
        showStatus(RunStatusKind.LIGHT_ENDED)
    }

    /**
     * Stores which effect this run shows, for the next run to continue from. A failure here only means
     * that the effect repeats next time, so it must never get in the way of the alarm.
     */
    private suspend fun rememberRotation(alarm: Alarm, day: LocalDate) {
        val effect = SunriseVariator.rotatedEffect(alarm, day) ?: return
        if (alarm.lastRotationDay == day && alarm.lastRotationEffect == effect) return
        try {
            container.alarmRepository.saveRotation(alarm.id, effect, day)
        } catch (e: SQLiteException) {
            AppLog.e(TAG, "Could not store the effect of alarm ${alarm.id}", e)
        }
    }

    /**
     * Performs one run until it rings out. Cancelling [runJob] interrupts it at any waiting point,
     * which is how stopping and a takeover by an earlier alarm work.
     */
    private suspend fun perform(run: ScheduledRun, alarm: Alarm) {
        val name = alarm.name.ifEmpty { getString(R.string.alarm_default_name) }
        AppLog.i(TAG, "Run of alarm ${alarm.id} started, waking at ${run.wake.wakeAt}")
        isLightEnded = false
        isSoundEnded = false
        isScreenEnded = false
        dismissTask = alarm.dismissTask
        runName = name
        var startsDark = false
        val timeline = run.wake.screenStartAt?.let { startAt ->
            // The defaults for this run if the settings cannot be read, as nothing there may keep an alarm from ringing.
            val settings = container.settingsRepository.readForRinging().settings
            val steps = settings.brightnessSteps
            startsDark = settings.darkStart
            val day = run.wake.wakeAt.atZone(ZoneId.systemDefault()).toLocalDate()
            rememberRotation(alarm, day)
            val light = SunriseVariator.lightFor(alarm, day)
            AppLog.i(TAG, "Alarm ${alarm.id} shows ${light.effect} on $day, variation ${alarm.screenLight.variation}")
            SunriseTimeline(light, startAt, run.wake.wakeAt, steps)
        }
        // Snoozing is only offered while ringing. During the light phase, Stop ends the run.
        val pulseSounds = pulseSoundUris(alarm, timeline?.light, Settings.System.DEFAULT_ALARM_ALERT_URI.toString())
        val published = ActiveRun(alarm.id, name, RunPhase.LIGHT, canSnooze = false, timeline, alarm.dismissTask, pulseSounds)
        container.alarmRunStore.publish(published)

        val lightStartsAt = listOfNotNull(run.wake.screenStartAt, run.wake.ledStartAt).minOrNull()
        countsFrom = listOfNotNull(lightStartsAt, run.wake.leadSoundStartAt).minOrNull() ?: run.wake.wakeAt
        val isLightDue = lightStartsAt != null && !lightStartsAt.isAfter(now())
        showStatus(if (isLightDue) RunStatusKind.LIGHT else RunStatusKind.WAITING)
        if (lightStartsAt != null && !isLightDue) {
            scope.launch(runJob!!) {
                delayUntil(lightStartsAt)
                if (!isLightEnded && !isRinging) showStatus(RunStatusKind.LIGHT)
            }
        }

        // The LED may start before the screen, and the screen must stay dark until its turn.
        run.wake.ledStartAt?.let { ledStartAt ->
            scope.launch(runJob!!) {
                delayUntil(ledStartAt)
                when {
                    isLightEnded -> Unit
                    else -> shielded(TAG, "Could not turn on the LED") {
                        if (alarm.ledLight.gradual) torch.turnOnGradually(Duration.between(now(), run.wake.wakeAt)) else torch.turnOn()
                    }
                }
            }
        }
        run.wake.leadSoundStartAt?.let { startAt ->
            leadSoundJob = scope.launch(runJob!!) {
                delayUntil(startAt)
                if (!isSoundEnded) {
                    shielded(TAG, "The sound before the alarm failed") { playLeadSound(alarm.leadSound, run.wake.wakeAt) }
                }
            }
        }
        // Only while there is light to spare, and never past the wake-up time, as the alarm always rings.
        if (alarm.autoLight.enabled && lightStartsAt != null) {
            scope.launch(runJob!!) {
                delayUntil(lightStartsAt)
                shielded(TAG, "The automatic light failed, the light stays on") {
                    val reason = withTimeoutOrNull(Duration.between(now(), run.wake.wakeAt).toMillis().coerceAtLeast(0)) {
                        AutoLightWatcher(this@SunriseService, alarm.autoLight).awaitBright()
                    } ?: return@launch
                    AppLog.i(TAG, "The room of alarm ${alarm.id} is bright ($reason), ending its light")
                    endLightForBrightRoom(published, keepsScreen = run.wake.leadSoundStartAt != null && !isSoundEnded)
                }
            }
        }
        delayUntil(run.wake.screenStartAt ?: run.wake.wakeAt, wakeCall)
        alertCanSnooze = false
        if (!isScreenEnded) {
            if (!startsDark || !openScreenDark(run.wake.wakeAt)) showAlert()
            watchAlarmScreen()
        }

        delayUntil(run.wake.wakeAt, wakeCall)
        ring(alarm, published)
    }

    /**
     * Plays the quiet sound until it gets cancelled. The volume follows the clock instead of counting up, so
     * that a run restarted by the system continues at the right volume.
     */
    private suspend fun playLeadSound(sound: LeadSound, wakeAt: Instant) {
        val lead = Duration.ofMinutes(sound.leadMinutes.toLong()).toMillis().toDouble()
        fun volume() = sound.volumeAt(1 - Duration.between(now(), wakeAt).toMillis() / lead)

        container.alarmRunStore.alarmSoundBegins()
        leadAudio.setVolumePercent(volume())
        leadAudio.start(AlarmSound(uri = sound.uri, volumePercent = volume(), blendRepeats = sound.blendRepeats))
        while (sound.fades) {
            delay(LEAD_VOLUME_INTERVAL_MILLIS)
            leadAudio.setVolumePercent(volume())
        }
    }

    private fun stopLeadSound() {
        leadSoundJob?.cancel()
        leadSoundJob = null
        leadAudio.stop()
    }

    /** Keeps the alarm screen in view for as long as the current job runs. */
    private fun watchAlarmScreen() {
        scope.launch(runJob!!) {
            while (true) {
                delay(SCREEN_CHECK_INTERVAL.toMillis())
                if (!isScreenEnded) reopenCoveredAlarmScreen()
            }
        }
    }

    private suspend fun ring(alarm: Alarm, published: ActiveRun) {
        isRinging = true
        queue.endSnooze()
        snoozeWait = null
        // After an ended light it stays dark, as the user chose that, and only the sound wakes them.
        val ringingTimeline = if (isLightEnded) null else published.timeline
        isLightEnded = false
        isSoundEnded = false
        isScreenEnded = false
        dismissTask = alarm.dismissTask
        val ringing = published.copy(
            phase = RunPhase.RINGING,
            canSnooze = alarm.canSnooze,
            timeline = ringingTimeline,
            dismissTask = alarm.dismissTask,
        )
        ringingAlarm = alarm
        ringingRun = ringing
        container.alarmRunStore.publish(ringing)
        alertCanSnooze = alarm.canSnooze
        setStatus(RunStatusKind.RINGING, alarm.canSnooze)
        // Neither may keep the sound from starting, so both handle their failures themselves.
        showAlert()
        runCatching { reopenCoveredAlarmScreen() }.onFailure { AppLog.e(TAG, "Could not bring up the alarm screen", it) }
        container.alarmRunStore.alarmSoundBegins()
        stopLeadSound()
        audio.start(alarm.sound)
        if (alarm.vibration.enabled) vibration.start(alarm.vibration.strengthPercent)
        // After the sound, so that it can never delay or stop it.
        runCatching {
            if (container.settingsRepository.settings.first().wearableAlerts) {
                WearableAlert.showAlarm(this, ringing.name, notifications.stopIntent(dismissTask.isEnabled))
            }
        }.onFailure { AppLog.w(TAG, "No notification for a watch", it) }

        // An alarm nobody reacts to ends this run instead of draining the battery. Ending it also lets
        // a waiting alarm take its turn, even if this one repeats without a limit.
        delay(Duration.ofMinutes(alarm.ringing.ringMinutes.toLong()).toMillis())
        finishCurrentRun(RunEnd.UNANSWERED)
    }

    /**
     * Snoozes the ringing alarm. The run goes on until it rings again: with the screen open if the alarm keeps its
     * light, and else in the dark, with only the notification of the service, which then always shows the time of the
     * snooze and Stop (smart-sunrise#49, N2). The snooze is still planned as usual, so that the system alarm brings it
     * back if the system kills this service.
     *
     * A snooze only waits in the service while no other alarm is queued, and gives way to any that comes in, see
     * [RunQueue.snoozeCurrent]. Otherwise it ends the run, and the system alarm brings it back (smart-sunrise#61).
     */
    private fun snooze(requestedAlarmId: Long?) {
        val alarm = ringingAlarm
        val ringing = ringingRun
        if (queue.snoozingAlarmId != null) {
            // An outdated button, or a second press while the first is stored. It would move the snooze on.
            AppLog.i(TAG, "Alarm ${queue.current?.alarmId} already snoozes")
            return
        }
        if (requestedAlarmId != null && requestedAlarmId != queue.current?.alarmId) {
            // A late press that belongs to a run that has ended, such as a second one after a snooze.
            AppLog.i(TAG, "Ignoring a snooze of alarm $requestedAlarmId while running ${queue.current?.alarmId}")
            shutDownIfIdle()
            return
        }
        if (!isRinging) {
            // Nothing offers it before the ringing, and it would end a run that still has to ring (smart-sunrise#168).
            AppLog.i(TAG, "Ignoring a snooze of alarm ${queue.current?.alarmId}, which does not ring")
            shutDownIfIdle()
            return
        }
        if (alarm == null || ringing == null || !alarm.canSnooze) {
            // Snoozing must not end an alarm that cannot snooze, as that would get around its task.
            AppLog.i(TAG, "Alarm ${queue.current?.alarmId} cannot snooze")
            return
        }
        if (!queue.snoozeCurrent()) {
            AppLog.i(TAG, "Alarm ${alarm.id} snoozes by its system alarm, as other alarms wait")
            finishCurrentRun(RunEnd.SNOOZED)
            return
        }

        val keepsLight = alarm.snoozeKeepsLight && ringing.timeline != null
        AppLog.i(TAG, "Alarm ${alarm.id} snoozes ${if (keepsLight) "with its light on" else "in the dark"}")
        runJob?.cancel()
        audio.stop()
        container.alarmRunStore.alarmSoundEnded()
        vibration.stop()
        // Nothing rings until the snooze is over, so a watch must not say that it does.
        WearableAlert.cancelAlarm(this)
        isRinging = false
        renewWakeLock()
        val waiting = ringing.copy(phase = RunPhase.LIGHT, canSnooze = false, timeline = ringing.timeline.takeIf { keepsLight })
        alertCanSnooze = false
        // Until the end of the snooze is stored, the notifications tell no time.
        status = null
        if (keepsLight) {
            container.alarmRunStore.publish(waiting)
            showAlert()
        } else {
            // Closes the alarm screen and ends the LED, as there is nothing to show until it rings again.
            isScreenEnded = true
            torch.turnOff()
            container.alarmRunStore.publish(null)
            cancelAlert()
        }
        val wait = SnoozeWait(alarm.copy(snoozeCount = alarm.snoozeCount + 1), waiting, keepsLight)
        snoozeWait = wait
        waitForSnoozeEnd(wait, isFirst = true)
    }

    /**
     * Waits for the end of the snooze and rings then. With [isFirst], it stores the snooze first. Later, it starts the
     * wait again for the system alarm of the snooze, which rings it at once if the wait in the service ran late.
     *
     * Right before ringing, the stored alarm has to match the snooze still. If it was changed or switched off in the
     * meantime, the run is dropped without settling it, as that would settle the changed alarm (smart-sunrise#61). An alarm
     * that cannot be read rings as it was when it was snoozed (smart-sunrise#147).
     */
    private fun waitForSnoozeEnd(wait: SnoozeWait, isFirst: Boolean) {
        runJob?.cancel()
        val begunAs = startedAs
        val rangAt = queue.current?.wake?.wakeAt
        // Not part of the run, so that another alarm taking over right now cannot keep the snooze from being planned.
        val storing = if (isFirst) {
            scope.launch(NonCancellable) { wait.unsavedUntil = container.alarmController.onRunSnoozed(wait.alarmId, begunAs, rangAt) }
                .also { snoozeStoring = it }
        } else {
            null
        }
        scope.launchAssigned({ runJob = it }) {
            storing?.join()
            val snoozedRead = container.alarmRepository.readForRinging(wait.alarmId)
            val snoozed = snoozedRead.alarm
            val wakeAt = wait.unsavedUntil ?: if (snoozedRead.isUnreadable) wait.assumedEnd() else snoozed?.snoozedUntil
            if (wakeAt == null || (!snoozedRead.isUnreadable && snoozed?.enabled != true)) {
                if (isFirst) finishCurrentRun(RunEnd.STOPPED) else abandonCurrentRun("its snooze is no longer stored")
                return@launchAssigned
            }
            queue.updateCurrentWake(ScheduledWake(wakeAt))
            if (isFirst) {
                countsFrom = now()
                val keepsLight = wait.keepsLight && !isLightEnded
                showStatus(if (keepsLight) RunStatusKind.SNOOZED_WITH_LIGHT else RunStatusKind.SNOOZED)
                confirmSnooze(wakeAt)
            }
            if (wait.keepsLight) watchAlarmScreen()
            delayUntil(wakeAt)
            val currentRead = container.alarmRepository.readForRinging(wait.alarmId)
            val current = currentRead.alarm
            // Without a first look, there is no snooze to compare with. A change ends the wait by [abandonSnooze] as well.
            val isSameSnooze = snoozed == null || current?.snoozedUntil == snoozed.snoozedUntil
            if (!currentRead.isUnreadable && (current?.enabled != true || !isSameSnooze)) {
                abandonCurrentRun("its alarm changed during the snooze")
                return@launchAssigned
            }
            // The alert of the ringing opens the screen again, which then has to be kept in view.
            if (!wait.keepsLight) watchAlarmScreen()
            ring(current ?: wait.alarm, wait.waiting)
        }
    }

    /** Tells briefly until when the alarm snoozes, as the screen closes right away after a snooze in the dark. */
    private fun confirmSnooze(wakeAt: Instant) {
        val time = DateFormat.getTimeFormat(this).format(Date.from(wakeAt))
        runCatching { Toast.makeText(this, getString(R.string.notification_run_snoozed, time), Toast.LENGTH_LONG).show() }
            .onFailure { AppLog.w(TAG, "Could not confirm the snooze", it) }
    }

    /** Gives the run its full time again, as a snooze makes it last longer than planned at its start. */
    private fun renewWakeLock() {
        wakeLock?.acquire(WAKE_LOCK_TIMEOUT.toMillis())
    }

    /**
     * Brings the alarm screen back if something covered it, as an alarm must not ring in the dark.
     * For example, Xiaomi's app lock moves a locked app to the front when the device wakes up, which
     * pushes the alarm screen away, so that the screen then turns off by its normal timeout.
     *
     * Only a new notification opens the screen again, and only on a sleeping or locked device. Someone
     * using the unlocked device is left alone and still has the heads-up notification.
     */
    private fun reopenCoveredAlarmScreen() {
        // A screen behind a display that is off does not count, as after a dark start that got stuck.
        if (isAlarmScreenInView()) return

        if (isDeviceInUse()) {
            // The user left the alarm screen to use the device, so the alert can move into the status bar now.
            if (isAlertShown && isStatusLive && !isAlertLive) updateAlert()
            return
        }

        AppLog.i(TAG, "Alarm screen is not in view, bringing it up")
        cancelAlert()
        showAlert()
    }

    /**
     * Brings up the alarm screen with the task, for a stop from a notification, another app or the watch. After an
     * ended light it comes back dark, as stopping now would also spare the alarm that is still to ring.
     *
     * @param isScreenOpening Whether the alarm screen asked for this as it opens, from the list or the Stop button of a
     * notification. It needs no alert to come up then, and as it is not in view yet, a new one would show as a heads-up.
     */
    private fun askForTask(isScreenOpening: Boolean) {
        val run = queue.current ?: return finishCurrentRun(RunEnd.STOPPED)
        AppLog.i(TAG, "Stopping alarm ${run.alarmId} needs its task first")
        val store = container.alarmRunStore
        if (store.activeRun.value == null) {
            isScreenEnded = false
            val phase = if (isRinging) RunPhase.RINGING else RunPhase.LIGHT
            store.publish(ActiveRun(run.alarmId, runName, phase, canSnooze = isRinging && alertCanSnooze, timeline = null, dismissTask))
        }
        store.requestTask()
        if (isScreenOpening) return
        cancelAlert()
        showAlert()
    }

    /**
     * The user went back from the task without solving it. A screen that only came up for the task, without light and
     * before the ringing, closes again, as it would otherwise stay on in the dark until the alarm rings.
     */
    private fun taskCancelled() {
        val active = container.alarmRunStore.activeRun.value ?: return shutDownIfIdle()
        if (isRinging || active.timeline != null) return
        AppLog.i(TAG, "The task of alarm ${active.alarmId} was left, closing its dark screen")
        isScreenEnded = true
        container.alarmRunStore.publish(null)
        cancelAlert()
    }

    private fun finishCurrentRun(end: RunEnd) {
        AppLog.i(TAG, "Run of alarm ${queue.current?.alarmId} ended: $end")
        val run = queue.current
        // A button of an outdated notification can restart the service without any run.
        if (run == null) {
            shutDown()
            return
        }
        runJob?.cancel()
        stopOutputs()
        isRinging = false
        // The alarm screen stays open if the next alarm needs it right now. Closed, it would not come back on an
        // unlocked device, where the alert only shows as a heads-up (smart-sunrise#71).
        val next = queue.removeCurrent()
        container.alarmRunStore.publish(null, isNextComing = next != null && next.isScreenDue(now()))
        val storing = snoozeStoring
        val begunAs = startedAs
        // Not part of the run, so that another alarm taking over right now cannot keep the alarm from being settled.
        val settling = scope.launch(NonCancellable) {
            // A snooze pressed just before must be stored first, or it would come back after this end.
            storing?.join()
            val controller = container.alarmController
            // The ended alarm counts as running until the controller has settled it, so that it never shows as coming.
            container.alarmRunStore.endRun({ queue.current?.alarmId }) {
                when (end) {
                    RunEnd.STOPPED -> controller.onRunDismissed(run.alarmId, run.wake.wakeAt, begunAs)
                    RunEnd.SNOOZED -> {
                        val unsavedUntil = controller.onRunSnoozed(run.alarmId, begunAs, run.wake.wakeAt)
                        (unsavedUntil ?: container.alarmRepository.readForRinging(run.alarmId).alarm?.snoozedUntil)?.let(::confirmSnooze)
                    }
                    RunEnd.UNANSWERED -> {
                        val name = (container.alarmRepository.readForRinging(run.alarmId).alarm ?: begunAs)?.name.orEmpty()
                        val ringsAgain = controller.onRunUnanswered(run.alarmId, run.wake.wakeAt, begunAs)
                        if (!ringsAgain) {
                            notifications.showMissed(run.alarmId, name.ifEmpty { getString(R.string.alarm_default_name) })
                        }
                    }
                }
            }
        }
        // Cancelled when another run has taken over meanwhile, which then is the current one already.
        scope.launchAssigned({ runJob = it }) {
            settling.join()
            startCurrentRun()
        }
    }

    private fun stopOutputs() {
        stopLeadSound()
        audio.stop()
        container.alarmRunStore.alarmSoundEnded()
        vibration.stop()
        torch.turnOff()
        // First, so that the notification of the service which takes over from the alert offers no outdated buttons.
        status = null
        cancelAlert()
        WearableAlert.cancelAlarm(this)
    }

    /** The alarm that a stop or snooze is meant for, or null if it names none. */
    private fun Intent.alarmIdOrNull(): Long? = getLongExtra(EXTRA_ALARM_ID, -1L).takeIf { it >= 0 }

    /** Ends a service that a late button started again without any run, as it would otherwise stay. */
    private fun shutDownIfIdle() {
        if (queue.current == null) shutDown()
    }

    /**
     * Ends the service unless another start is on its way. A plain [stopSelf] would take that start down with it, such as
     * the one of an alarm that is due in the very moment another one ends, which then stayed silent (smart-sunrise#149).
     * Every start that finds nothing to do comes back here, so the service still ends.
     */
    private fun shutDown() {
        // A run that is still being looked at comes next, see [enqueueChecked].
        if (checkingRuns > 0) return
        if (!stopSelfResult(lastStartId)) {
            AppLog.i(TAG, "Another start is on its way, the service goes on")
            return
        }
        container.alarmRunStore.expectRun(false)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    /**
     * Waits until the clock on the wall shows [moment], or until [call] ends the wait. It looks at the clock again and
     * again, as that can be set meanwhile, mostly by the network: the alarm rings when the new clock shows its time, and
     * at once if that is over already (smart-sunrise#148).
     */
    private suspend fun delayUntil(moment: Instant, call: Job? = null) {
        while (call?.isCompleted != true) {
            val remaining = Duration.between(now(), moment).toMillis()
            if (remaining <= 0) return
            val step = minOf(remaining, CLOCK_CHECK_INTERVAL.toMillis())
            if (call == null) delay(step) else withTimeoutOrNull(step) { call.join() }
        }
    }

    private enum class RunEnd { STOPPED, SNOOZED, UNANSWERED }

    /** What a snooze that waits in the service rings with at its end: the stored alarm, or [alarm] if that cannot be read. */
    private data class SnoozeWait(val alarm: Alarm, val waiting: ActiveRun, val keepsLight: Boolean) {
        val alarmId get() = alarm.id

        /** Until when it snoozes if that could not be stored, so that it still rings then. */
        var unsavedUntil: Instant? = null

        private val pressedAt = Instant.now()

        /** When it ends as far as this service knows, for a stored end that cannot be read. */
        fun assumedEnd(): Instant = NextAlarmCalculator.snoozeUntil(alarm, pressedAt)
    }

    companion object {
        private const val TAG = "SunriseService"

        const val ACTION_RUN = "de.sununtouch.smartsunrise.action.RUN"
        const val ACTION_STOP = "de.sununtouch.smartsunrise.action.STOP"
        const val ACTION_SNOOZE = "de.sununtouch.smartsunrise.action.SNOOZE"
        private const val EXTRA_TASK_SOLVED = "task_solved"
        private const val LEAD_VOLUME_INTERVAL_MILLIS = 1_000L
        const val ACTION_END_LIGHT = "de.sununtouch.smartsunrise.action.END_LIGHT"
        const val ACTION_ALERT_DISMISSED = "de.sununtouch.smartsunrise.action.ALERT_DISMISSED"
        const val ACTION_TASK_CANCELLED = "de.sununtouch.smartsunrise.action.TASK_CANCELLED"
        private const val ACTION_ABANDON_SNOOZE = "de.sununtouch.smartsunrise.action.ABANDON_SNOOZE"
        private const val ACTION_ALARM_MOVED = "de.sununtouch.smartsunrise.action.ALARM_MOVED"
        private const val EXTRA_NEXT_WAKE_AT = "next_wake_at"
        private const val EXTRA_FROM_SCREEN = "from_screen"
        private const val EXTRA_ALARM_ID = "alarm_id"
        private const val STOP_URI_SCHEME = "smartsunrise-stop"
        private const val SNOOZE_URI_SCHEME = "smartsunrise-snooze"
        private const val END_LIGHT_URI_SCHEME = "smartsunrise-end-light"

        private val SCREEN_CHECK_INTERVAL: Duration = Duration.ofSeconds(10)

        /** How late a clock that was set may be noticed. The run keeps the CPU awake anyway, so a look costs next to nothing. */
        private val CLOCK_CHECK_INTERVAL: Duration = Duration.ofSeconds(10)

        /** Longer than any run: the maximum light lead of 100 minutes plus the maximum ring time. */
        private val WAKE_LOCK_TIMEOUT: Duration = Duration.ofHours(4)

        fun startRun(context: Context, run: ScheduledRun) {
            val intent = Intent(context, SunriseService::class.java).setAction(ACTION_RUN).putRun(run)
            ContextCompat.startForegroundService(context, intent)
        }

        /**
         * Stops the run of [alarmId] after its task was solved on the alarm screen, which is the only place that solves
         * it.
         */
        fun stopAfterTask(context: Context, alarmId: Long) {
            context.startService(stopIntent(context, alarmId).putExtra(EXTRA_TASK_SOLVED, true))
        }

        /**
         * Stops the run of [alarmId], and nothing if another one runs by then, see [RunQueue.isStopFor]. An alarm with a
         * dismiss task still asks for it first.
         */
        fun stop(context: Context, alarmId: Long) {
            context.startService(stopIntent(context, alarmId))
        }

        /**
         * The stop of the run of [alarmId], or of whatever runs if it is null. The alarm also goes into the data of the
         * intent, so that pending intents for different alarms stay apart instead of one taking over the alarm of the
         * other through [PendingIntent.FLAG_UPDATE_CURRENT][android.app.PendingIntent.FLAG_UPDATE_CURRENT].
         */
        internal fun stopIntent(context: Context, alarmId: Long?): Intent =
            Intent(context, SunriseService::class.java).setAction(ACTION_STOP).putAlarm(STOP_URI_SCHEME, alarmId)

        /** Asks for the task of the run from the alarm screen that opens for it, see [askForTask]. */
        fun requestTaskFromScreen(context: Context) {
            context.startService(
                Intent(context, SunriseService::class.java).setAction(ACTION_STOP).putExtra(EXTRA_FROM_SCREEN, true),
            )
        }

        /** Drops a snooze of [alarmId] that waits in the service, as the alarm was changed, see [RunControl.abandonSnooze]. */
        fun abandonSnooze(context: Context, alarmId: Long) {
            context.startService(
                Intent(context, SunriseService::class.java).setAction(ACTION_ABANDON_SNOOZE).putExtra(EXTRA_ALARM_ID, alarmId),
            )
        }

        /** Tells the run of [alarmId] that its alarm now rings at [nextWakeAt], see [RunControl.alarmMoved]. */
        fun alarmMoved(context: Context, alarmId: Long, nextWakeAt: Instant) {
            context.startService(
                Intent(context, SunriseService::class.java)
                    .setAction(ACTION_ALARM_MOVED)
                    .putExtra(EXTRA_ALARM_ID, alarmId)
                    .putExtra(EXTRA_NEXT_WAKE_AT, nextWakeAt.toEpochMilli()),
            )
        }

        /** Snoozes the run of [alarmId], and nothing if another one runs by then. */
        fun snooze(context: Context, alarmId: Long) {
            context.startService(snoozeIntent(context, alarmId))
        }

        /** The snooze of the run of [alarmId], or of whatever runs if it is null. See [stopIntent] for its data. */
        internal fun snoozeIntent(context: Context, alarmId: Long?): Intent =
            Intent(context, SunriseService::class.java).setAction(ACTION_SNOOZE).putAlarm(SNOOZE_URI_SCHEME, alarmId)

        /**
         * Ends the light of the run of [alarmId], and nothing if another one runs by then, like [stop]. The buttons of
         * the notification and the screen send [ACTION_END_LIGHT] without an alarm, which applies to whatever runs.
         */
        fun endLight(context: Context, alarmId: Long) {
            context.startService(endLightIntent(context, alarmId))
        }

        /** The end of the light of the run of [alarmId], or of whatever runs if it is null. See [stopIntent] for its data. */
        internal fun endLightIntent(context: Context, alarmId: Long?): Intent =
            Intent(context, SunriseService::class.java).setAction(ACTION_END_LIGHT).putAlarm(END_LIGHT_URI_SCHEME, alarmId)

        private fun Intent.putAlarm(scheme: String, alarmId: Long?): Intent = apply {
            if (alarmId != null) {
                putExtra(EXTRA_ALARM_ID, alarmId)
                data = Uri.fromParts(scheme, alarmId.toString(), null)
            }
        }

        fun sendAction(context: Context, action: String) {
            context.startService(Intent(context, SunriseService::class.java).setAction(action))
        }

        /**
         * Stops the run from inside the app, as the Stop button of its notification does: with [needsTask], it opens the
         * alarm screen with the task, as an unsolved task stops nothing.
         */
        fun stopFromApp(context: Context, alarmId: Long, needsTask: Boolean) {
            if (needsTask) {
                context.startActivity(
                    Intent(context, AlarmActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        .putExtra(AlarmActivity.EXTRA_SHOW_TASK, true),
                )
            } else {
                stop(context, alarmId)
            }
        }
    }
}
