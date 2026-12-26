package de.sununtouch.smartsunrise.alarm

import de.sununtouch.smartsunrise.domain.DismissTask
import de.sununtouch.smartsunrise.domain.RunningAlarm
import de.sununtouch.smartsunrise.domain.SunriseTimeline
import de.sununtouch.smartsunrise.domain.VolumeKeyAction
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Whether a run is still in its quiet light phase or rings by now. */
enum class RunPhase { LIGHT, RINGING }

/** What follows while no run is published, so that the alarm screen knows whether to close or to wait. */
enum class NextRun {
    /**
     * The service has not told anything since the app started. After Android ended the app during a run, the alarm
     * screen may come back before the service does (smart-sunrise#62).
     */
    UNKNOWN,

    /** A run whose screen is due is being set up and gets published in a moment (smart-sunrise#71). */
    COMING,

    /** Nothing that needs the alarm screen now. */
    NONE,
}

/**
 * What the alarm screen shows.
 *
 * @property timeline The sunrise, or null if the alarm has no screen light.
 * @property dismissTask What stopping needs, which the screen asks for before it sends the stop.
 * @property pulseSoundUris The sounds of this run whose loudness the screen works out ahead of time, for a light play
 * that pulses with them, see [pulseSoundUris]; empty otherwise.
 */
data class ActiveRun(
    val alarmId: Long,
    val name: String,
    val phase: RunPhase,
    val canSnooze: Boolean,
    val timeline: SunriseTimeline?,
    val dismissTask: DismissTask = DismissTask(),
    val pulseSoundUris: List<String> = emptyList(),
)

/**
 * Returns the action for [SunriseService] when a volume key is pressed on the alarm screen, or null if
 * there is nothing to do. Snoozing a light ends only the light, so the alarm still rings. An alarm that
 * does not allow snoozing ignores the key while ringing, as a key held by accident must not stop it.
 */
internal fun volumeKeyCommand(action: VolumeKeyAction, phase: RunPhase, canSnooze: Boolean): String? = when (action) {
    VolumeKeyAction.NONE -> null
    VolumeKeyAction.STOP -> SunriseService.ACTION_STOP
    VolumeKeyAction.SNOOZE -> when {
        phase == RunPhase.LIGHT -> SunriseService.ACTION_END_LIGHT
        canSnooze -> SunriseService.ACTION_SNOOZE
        else -> null
    }
}

/** Publishes the run performed by [SunriseService] to the UI. */
class AlarmRunStore {
    private val mutableActiveRun = MutableStateFlow<ActiveRun?>(null)
    val activeRun: StateFlow<ActiveRun?> = mutableActiveRun.asStateFlow()

    private val mutableNextRun = MutableStateFlow(NextRun.UNKNOWN)

    /** What follows while [activeRun] is null. */
    val nextRun: StateFlow<NextRun> = mutableNextRun.asStateFlow()

    private val mutableIsAlarmScreenVisible = MutableStateFlow(false)

    /**
     * Whether the alarm screen is on display. Tells the service when it got covered by something, and when a heads-up
     * would lie over it.
     */
    val isAlarmScreenVisible: StateFlow<Boolean> = mutableIsAlarmScreenVisible.asStateFlow()

    /** Only for the alarm screen. */
    fun setAlarmScreenVisible(isVisible: Boolean) {
        mutableIsAlarmScreenVisible.value = isVisible
    }

    private val mutableIsTimerScreenVisible = MutableStateFlow(false)

    /** Whether the timer screen is on display, which has the buttons of a ringing timer itself. */
    val isTimerScreenVisible: StateFlow<Boolean> = mutableIsTimerScreenVisible.asStateFlow()

    /** Only for the timer screen. */
    fun setTimerScreenVisible(isVisible: Boolean) {
        mutableIsTimerScreenVisible.value = isVisible
    }

    private val mutableRunningAlarmId = MutableStateFlow<Long?>(null)

    /** The alarm the service is running, also while nothing is published yet, as in a lead with sound only. */
    val runningAlarmId: StateFlow<Long?> = mutableRunningAlarmId.asStateFlow()

    /** Only for [SunriseService], which owns the run. */
    internal fun setRunningAlarm(id: Long?) {
        mutableRunningAlarmId.value = id
    }

    /**
     * The alarm whose run snoozes in the dark, or null. It counts as not running for calling it off, as before
     * smart-sunrise#49 such a snooze had ended its run: switching it off or skipping ends the snooze without the task.
     */
    @Volatile
    var darkSnoozeAlarmId: Long? = null
        internal set

    /** The alarm whose run snoozes, in the dark or with its light on, or null. */
    @Volatile
    internal var snoozingAlarmId: Long? = null

    /**
     * Whether the run of [alarmId] rings or snoozes after it rang. If not, it still has to ring for the first time. The
     * phase of [activeRun] alone does not tell: a snooze that keeps its light on counts as [RunPhase.LIGHT] there, and
     * once a light was ended, nothing is published at all.
     */
    fun hasRung(alarmId: Long): Boolean = snoozingAlarmId == alarmId ||
        activeRun.value?.let { it.alarmId == alarmId && it.phase == RunPhase.RINGING } == true

    private val mutableRunningAlarm = MutableStateFlow<RunningAlarm?>(null)

    /**
     * What the run in progress does and which buttons it offers, the same as its notification tells, for showing it
     * in the app. Null while no run is set up, also for a moment between two steps of a run.
     */
    val runningAlarm: StateFlow<RunningAlarm?> = mutableRunningAlarm.asStateFlow()

    /** Only for [SunriseService], which owns the run. */
    internal fun publishStatus(running: RunningAlarm?) {
        mutableRunningAlarm.value = running
    }

    /**
     * Ends the run of the current alarm: [settle] brings the alarm up to date (next run, snooze, off) while it still
     * counts as running, and only then [nextAlarmId] takes over. In the other order the notification about coming
     * alarms briefly showed the alarm that had just been stopped (smart-sunrise#29).
     *
     * @param nextAlarmId Read once settling is done, as another run may have started meanwhile.
     */
    internal suspend fun endRun(nextAlarmId: () -> Long?, settle: suspend () -> Unit) {
        try {
            settle()
        } finally {
            mutableRunningAlarmId.value = nextAlarmId()
        }
    }

    private val mutableRingingTimerIds = MutableStateFlow(emptySet<Long>())

    /** The timers that ring right now, so that nothing plans them again. */
    val ringingTimerIds: StateFlow<Set<Long>> = mutableRingingTimerIds.asStateFlow()

    /** Only for [TimerRingService], which rings them. */
    internal fun setRingingTimers(ids: Set<Long>) {
        mutableRingingTimerIds.value = ids
    }

    private val mutableIsAlarmSounding = MutableStateFlow(false)

    /** Whether an alarm can be heard, in its lead or while it rings. A timer stays silent during that time. */
    val isAlarmSounding: StateFlow<Boolean> = mutableIsAlarmSounding.asStateFlow()

    /** Set by the ringing timer, to stop its sound in [alarmSoundBegins]. Only used on the main thread. */
    internal var alarmSoundListener: (() -> Unit)? = null

    /** Stops the sound of a timer right away, as it has to be off before an alarm raises the volume for itself. */
    internal fun alarmSoundBegins() {
        mutableIsAlarmSounding.value = true
        alarmSoundListener?.invoke()
    }

    /** Lets a timer that waits for the alarm ring on. */
    internal fun alarmSoundEnded() {
        mutableIsAlarmSounding.value = false
    }

    /**
     * Only for [SunriseService], which owns the run. Null means that no alarm screen is needed, unless [isNextComing]:
     * then the next run follows at once, and an open screen stays for it.
     */
    internal fun publish(run: ActiveRun?, isNextComing: Boolean = false) {
        // Before the run goes away, or the screen could close in between.
        if (run == null) expectRun(isNextComing)
        mutableActiveRun.value = run
        if (run == null) mutableIsTaskRequested.value = false else expectRun(false)
    }

    /** Only for [SunriseService]: whether a run that needs the alarm screen now is being set up. */
    internal fun expectRun(isComing: Boolean) {
        mutableNextRun.value = if (isComing) NextRun.COMING else NextRun.NONE
    }

    private val mutableIsTaskRequested = MutableStateFlow(false)

    /**
     * Whether a stop came in from outside the alarm screen, such as a notification or the volume keys, for an alarm
     * whose stop needs its task. The screen then shows the task.
     */
    val isTaskRequested: StateFlow<Boolean> = mutableIsTaskRequested.asStateFlow()

    /** Only for [SunriseService]. */
    internal fun requestTask() {
        mutableIsTaskRequested.value = true
    }

    /** Called by the screen once it shows the task. */
    fun taskShown() {
        mutableIsTaskRequested.value = false
    }
}
