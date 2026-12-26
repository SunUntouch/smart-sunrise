package de.sununtouch.smartsunrise.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.SmartSunriseApplication
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.data.RingingSettings
import de.sununtouch.smartsunrise.domain.AlarmSound
import de.sununtouch.smartsunrise.domain.AppSettings
import de.sununtouch.smartsunrise.domain.CountdownTimer
import de.sununtouch.smartsunrise.ui.ROUTE_TIMER
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Rings for timers whose time is up, with the sound chosen for timers. It runs apart from [SunriseService], so that a
 * failure in here can never touch an alarm.
 *
 * An alarm has priority. While one is audible this stays silent, and rings on after the alarm has ended, for the rest
 * of its ring time. The alarm stops this sound through [AlarmRunStore.alarmSoundBegins] on the same thread, before it
 * starts its own, so that the two never overlap.
 */
class TimerRingService : Service() {
    private val container by lazy { (application as SmartSunriseApplication).container }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audio by lazy { AudioController(this, scope) }
    private val vibration by lazy { VibrationController(this) }
    private val ringingIds = mutableSetOf<Long>()

    /** What was posted last, kept so that bringing the service to the foreground again changes nothing. */
    private var shownNotification: Notification? = null

    /** Whether the watch alert joins the notification of the ringing, so that the phone shows them as one bundle. */
    private var isGrouped = false

    /** What the add button gives, which its text names; the settings are read when the timer rings. */
    private var addSeconds = AppSettings.DEFAULT_TIMER_ADD_SECONDS
    private var themeColor: Int? = null

    /** Whether it sits in the status bar like the running timer did, see [AppSettings.timerLiveUpdate]. */
    private var isLive = false

    /** When the time of the first ringing timer was up, which the notification counts from. */
    private var endedAt = System.currentTimeMillis()

    /** The label of the timer that rang first, which names the ringing in all its notifications. */
    private var label: String? = null
    private lateinit var textConfiguration: TextConfiguration
    private var ringJob: Job? = null

    /** How many timers are still being looked up, see [ring], which keeps the service from ending meanwhile. */
    private var checkingTimers = 0

    /** The start that came in last, which decides whether the service may end, see [shutDown]. */
    private var lastStartId = 0
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        textConfiguration = TextConfiguration(resources.configuration)
        container.alarmRunStore.alarmSoundListener = {
            audio.stop()
            vibration.stop()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        when (intent?.action) {
            ACTION_RING -> {
                // First of all, as the system ends the app if a service started this way takes too long to do it.
                // The buttons come in through a plain start, which needs no notification.
                goForeground()
                ring(intent.getLongExtra(EXTRA_TIMER_ID, -1))
            }
            ACTION_STOP -> finish(addTime = false)
            ACTION_ADD_TIME -> finish(addTime = true)
            // Restarted by the system without its intent. What is due gets its own system alarm again in TimerSync.
            else -> if (ringingIds.isEmpty()) shutDown()
        }
        return START_NOT_STICKY
    }

    /** The notification follows a change of the language or the font size while it rings (smart-sunrise#64). */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (textConfiguration.changesTo(newConfig) && ringJob != null) showRinging(popsUp = false)
    }

    override fun onDestroy() {
        container.alarmRunStore.alarmSoundListener = null
        container.alarmRunStore.setRingingTimers(emptySet())
        cancelGroupSummary()
        audio.stop()
        vibration.stop()
        wakeLock?.takeIf { it.isHeld }?.release()
        scope.cancel()
        super.onDestroy()
    }

    private fun goForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_RINGING,
                getString(R.string.notification_channel_timer_ringing),
                // High, to appear on top of what the user is doing. The sound comes from the player.
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                setSound(null, null)
                enableVibration(false)
            },
        )
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED
        } else {
            0
        }
        val notification = shownNotification ?: ringingNotification(popsUp = false).also { shownNotification = it }
        ServiceCompat.startForeground(this, NotificationIds.TIMER_RINGING, notification, type)

        if (wakeLock == null) {
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SmartSunrise:timer")
                .apply { acquire(WAKE_LOCK_TIMEOUT_MILLIS) }
        }
    }

    /**
     * Looks like the notification of the running timer it replaces (smart-sunrise#64): round buttons beside the time
     * since the timer ended, or as a live update plain buttons and a place in the status bar. HyperOS shows that one
     * on its island instead. Bundled with the watch alert, it has the round buttons in any case.
     *
     * @param popsUp Whether it shows over the app in use as well, see [timerPopsUp].
     */
    private fun ringingNotification(popsUp: Boolean): Notification {
        val add = ClockButton(R.drawable.ic_add, R.string.timer_add_time, actionIntent(ACTION_ADD_TIME), addText(this, addSeconds))
        val stop = ClockButton(R.drawable.ic_stop, R.string.timer_stop, actionIntent(ACTION_STOP))
        val builder = NotificationCompat.Builder(this, CHANNEL_RINGING)
            .setSmallIcon(R.drawable.ic_timer)
            .preferSmallIcon()
            .setColor(notificationAccent(this, themeColor))
            .setContentTitle(timerTitle(this, label))
            .setContentText(getString(R.string.timer_finished))
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            // The channel has no sound, so this only decides about the heads-up.
            .setSilent(!popsUp)
            .setOngoing(true)
            .setContentIntent(openScreenIntent(this, ROUTE_TIMER, NotificationIds.TIMER_RINGING))
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setWhen(endedAt)
            // Without plain buttons, Android holds the notification of a service back for up to 10 seconds.
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        if (isGrouped) builder.setGroup(GROUP_RINGING)
        if (isLive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            val hasIsland = HyperOsFocus.isAvailable(this)
            // Android takes a live update out of its bundle, which would leave two entries with the watch alert.
            if (hasIsland || !isGrouped) {
                listOf(add, stop).forEach { builder.addAction(it.icon, it.text(this), it.onClick) }
                if (hasIsland) builder.addExtras(islandExtras(add, stop)) else builder.setRequestPromotedOngoing(true)
                return builder.build()
            }
        }
        val view = clockNotificationView(
            context = this,
            themeColor = themeColor,
            // The view counts by the time since the phone started.
            base = SystemClock.elapsedRealtime() - (System.currentTimeMillis() - endedAt),
            isCounting = true,
            countsDown = false,
            text = getString(R.string.timer_finished),
            side = add,
            main = stop,
            isPause = false,
        )
        return builder
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomBigContentView(view)
            // The standard one would come without any buttons.
            .setCustomHeadsUpContentView(view)
            .build()
    }

    private fun showRinging(popsUp: Boolean) {
        val notification = ringingNotification(popsUp)
        shownNotification = notification
        getSystemService(NotificationManager::class.java).notify(NotificationIds.TIMER_RINGING, notification)
    }

    /**
     * Bundles the ringing with the alert for a watch. Android regroups two notifications of one app by itself in an
     * unpredictable way, so the bundle gets a summary of its own. It stays quiet, and as an ongoing one it is not
     * passed on to a watch.
     */
    private fun showGroupSummary() {
        val summary = NotificationCompat.Builder(this, CHANNEL_RINGING)
            .setSmallIcon(R.drawable.ic_timer)
            .setContentTitle(timerTitle(this, label))
            .setContentText(getString(R.string.timer_finished))
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setGroup(GROUP_RINGING)
            .setGroupSummary(true)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setOngoing(true)
            .setContentIntent(openScreenIntent(this, ROUTE_TIMER, NotificationIds.TIMER_GROUP_SUMMARY))
            .build()
        getSystemService(NotificationManager::class.java).notify(NotificationIds.TIMER_GROUP_SUMMARY, summary)
    }

    private fun cancelGroupSummary() {
        getSystemService(NotificationManager::class.java).cancel(NotificationIds.TIMER_GROUP_SUMMARY)
    }

    /** Keeps the island of HyperOS while the timer rings, where the user chose it for the running timer. */
    private fun islandExtras(add: ClockButton, stop: ClockButton): Bundle = HyperOsFocus.ringingTimerExtras(
        context = this,
        title = timerTitle(this, label),
        state = getString(R.string.timer_finished),
        endedAt = endedAt,
        now = System.currentTimeMillis(),
        accent = notificationAccent(this, themeColor),
        actions = listOf(HyperOsFocus.Action(add, isAccent = true), HyperOsFocus.Action(stop, isAccent = true)),
    )

    /** Ignores an outdated system alarm, for a timer that was reset, paused or extended in the meantime. */
    private fun ring(id: Long) {
        checkingTimers++
        scope.launch {
            val read = try {
                container.settingsRepository.readForRinging()
            } finally {
                checkingTimers--
            }
            val settings = read.settings
            val now = System.currentTimeMillis()
            val timer = timerForSystemAlarm(read, id, now)
            when {
                timer == null || !timer.hasEndedAt(now + DUE_TOLERANCE_MILLIS) -> Unit
                // A system alarm planned again before this service knew about the timer must change nothing.
                id in ringingIds -> AppLog.i(TAG, "Timer $id already rings")
                timer.isTooLateAt(now) -> {
                    AppLog.i(TAG, "Timer $id ended too long ago to ring")
                    container.settingsRepository.updateTimer(id) { null }
                }
                else -> {
                    AppLog.i(TAG, "Timer $id rings")
                    ringingIds += id
                    container.alarmRunStore.setRingingTimers(ringingIds.toSet())
                    TimerSync.cancelNotification(this@TimerRingService, id)
                    if (ringJob == null) {
                        startRinging(
                            AlarmSound(uri = settings.timerSoundUri, volumePercent = settings.timerVolumePercent),
                            settings.timerVibrates,
                            settings.timerRingMinutes,
                        )
                        isGrouped = settings.wearableAlerts
                        // The first notification went up before the settings were read, so it only had defaults.
                        addSeconds = settings.timerAddSeconds
                        themeColor = settings.themeColor
                        isLive = settings.timerLiveUpdate
                        endedAt = timer.endsAt ?: now
                        label = timer.label
                        val store = container.alarmRunStore
                        showRinging(
                            popsUp = timerPopsUp(
                                isTimerScreenVisible = store.isTimerScreenVisible.value,
                                isAlarmActive = store.isAlarmScreenVisible.value || store.isAlarmSounding.value,
                                hasIsland = isLive && HyperOsFocus.isAvailable(this@TimerRingService),
                            ),
                        )
                        if (isGrouped) {
                            showGroupSummary()
                            WearableAlert.showTimer(this@TimerRingService, actionIntent(ACTION_STOP), GROUP_RINGING, label)
                        }
                    }
                }
            }
            if (ringingIds.isEmpty()) shutDown()
        }
    }

    private fun startRinging(sound: AlarmSound, vibrates: Boolean, ringMinutes: Int) {
        ringJob = scope.launch {
            // Restarts with every change: silent while an alarm is audible, and on with the sound after it.
            launch {
                container.alarmRunStore.isAlarmSounding.collectLatest { isSounding ->
                    audio.stop()
                    vibration.stop()
                    if (isSounding) {
                        AppLog.i(TAG, "An alarm has priority, the timer waits")
                    } else {
                        audio.start(sound)
                        if (vibrates) vibration.start(VIBRATION_STRENGTH_PERCENT)
                    }
                }
            }
            // An unanswered timer ends after a while instead of draining the battery.
            delay(ringMinutes * MILLIS_PER_MINUTE)
            AppLog.i(TAG, "Nobody reacted to the timer")
            showMissed()
            finish(addTime = false)
        }
    }

    private fun showMissed() {
        val notification = NotificationCompat.Builder(this, CHANNEL_RINGING)
            .setSmallIcon(R.drawable.ic_timer)
            .setContentTitle(timerTitle(this, label))
            .setContentText(getString(R.string.timer_missed))
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setSilent(true)
            .setAutoCancel(true)
            .setContentIntent(openScreenIntent(this, ROUTE_TIMER, NotificationIds.TIMER_MISSED))
            .build()
        getSystemService(NotificationManager::class.java).notify(NotificationIds.TIMER_MISSED, notification)
    }

    /** Ends the ringing, and removes the timers unless they go on with added time. */
    private fun finish(addTime: Boolean) {
        ringJob?.cancel()
        ringJob = null
        audio.stop()
        vibration.stop()
        WearableAlert.cancelTimer(this)
        cancelGroupSummary()
        isGrouped = false
        val ids = ringingIds.toSet()
        ringingIds.clear()
        container.alarmRunStore.setRingingTimers(emptySet())
        shownNotification = null
        // Not in the scope of this service, which ends right after, and the change has to be saved anyway.
        val repository = container.settingsRepository
        CoroutineScope(Dispatchers.Default).launch {
            repository.saveEndOfRinging(ids, addTime, System.currentTimeMillis())
        }
        shutDown()
    }

    /**
     * Ends the service unless another timer is about to ring: one that is still being looked up, or whose start is on its
     * way. A plain [stopSelf] would take that one down as well, and it stayed silent (smart-sunrise#149).
     */
    private fun shutDown() {
        if (checkingTimers > 0 || !stopSelfResult(lastStartId)) {
            AppLog.i(TAG, "Another timer is on its way, the service goes on")
            return
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    private fun actionIntent(action: String): PendingIntent = PendingIntent.getService(
        this,
        action.hashCode(),
        Intent(this, TimerRingService::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        private const val TAG = "TimerRingService"
        private const val CHANNEL_RINGING = "timer_ringing"
        private const val GROUP_RINGING = "de.sununtouch.smartsunrise.TIMER_RINGING"
        private const val EXTRA_TIMER_ID = "timer_id"
        private const val ACTION_RING = "de.sununtouch.smartsunrise.action.TIMER_RING"
        private const val ACTION_STOP = "de.sununtouch.smartsunrise.action.TIMER_STOP"
        private const val ACTION_ADD_TIME = "de.sununtouch.smartsunrise.action.TIMER_RINGING_ADD_TIME"
        private const val MILLIS_PER_MINUTE = 60_000L
        private const val VIBRATION_STRENGTH_PERCENT = 60
        private const val WAKE_LOCK_TIMEOUT_MILLIS = 60 * MILLIS_PER_MINUTE

        fun ringIntent(context: Context, id: Long): Intent =
            Intent(context, TimerRingService::class.java).setAction(ACTION_RING).putExtra(EXTRA_TIMER_ID, id)

        /** For the screen, which needs no special start, as the app is in the foreground then. */
        fun stopIntent(context: Context): Intent = Intent(context, TimerRingService::class.java).setAction(ACTION_STOP)

        fun addTimeIntent(context: Context): Intent =
            Intent(context, TimerRingService::class.java).setAction(ACTION_ADD_TIME)
    }
}

/** The system may deliver the alarm of a timer a little early. */
internal const val DUE_TOLERANCE_MILLIS = 1_000L

/**
 * Whether a timer that starts to ring shows as a heads-up with its buttons over the app in use. Not over the timer
 * screen, which has the same buttons, not while an alarm is on the screen or can be heard, which must stay in front,
 * and not where the island of HyperOS already shows it.
 */
internal fun timerPopsUp(isTimerScreenVisible: Boolean, isAlarmActive: Boolean, hasIsland: Boolean): Boolean =
    !isTimerScreenVisible && !isAlarmActive && !hasIsland

/**
 * The timer that the system alarm for [id] stands for, or null for an outdated one. A timer the settings do not know
 * still rings when they could not be read (only defaults) or were just reset after a damaged file: the system alarm is
 * then all that is left of it, and a ring too many does less harm than a timer that stays silent (smart-sunrise#75).
 */
internal fun timerForSystemAlarm(read: RingingSettings, id: Long, now: Long): CountdownTimer? =
    read.settings.timers.firstOrNull { it.id == id }
        ?: if (read.isDefault || read.settings.settingsReset) CountdownTimer(id = id, durationMillis = 0, endsAt = now) else null
