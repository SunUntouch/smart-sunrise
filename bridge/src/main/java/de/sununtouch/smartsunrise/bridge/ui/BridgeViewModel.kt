package de.sununtouch.smartsunrise.bridge.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import de.sununtouch.smartsunrise.bridge.BridgeState
import de.sununtouch.smartsunrise.bridge.CommandLogEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext

/**
 * The state shown at the top: the last contact in plain words. Built from [BridgeState], plus [WAITING] for a pairing
 * that has not reached the server yet.
 */
enum class StatusView {
    OK,

    /** [OK] as last outcome, but the server has not been in touch for more than [BridgeUiState.STALE_AFTER_MS]. */
    STALE,

    /** Paired and allowed into the network, but no fetch or report since (or only failed checks before). */
    WAITING,
    NOT_PAIRED,
    LOCAL_NETWORK_DENIED,
    UNAUTHORIZED,
    SERVER_UNREACHABLE,
    APP_UNREACHABLE,
}

/** One line of the readiness card. */
enum class ReadinessItem {
    /** Smart Sunrise is installed (the app of the same build type). */
    APP_INSTALLED,

    /** Reading is switched on in the remote control settings of Smart Sunrise. */
    REMOTE_CONTROL,

    /** Smart Sunrise lets this bridge in (signature and certificate list); shown in place of [REMOTE_CONTROL]. */
    APP_ACCEPTS_BRIDGE,

    /** `ACCESS_LOCAL_NETWORK` is granted (Android 17 and later only). */
    LOCAL_NETWORK,

    /** The battery setting is "no restrictions". */
    BATTERY,

    /** Autostart is allowed (Xiaomi only). */
    AUTOSTART,
}

/**
 * One line of the readiness card.
 *
 * @property isDone true when fine, false when the user has to act, null when the bridge cannot tell (then it says what
 *   to look for).
 */
data class ReadinessCheck(val item: ReadinessItem, val isDone: Boolean?)

/**
 * What the screen shows.
 *
 * @property pairedHost the host of the paired server, or null.
 * @property status the state at the top, reached at [statusAt] (null when it is derived from the present).
 * @property lastContact when the server last took a request, or null.
 * @property checks the readiness lines in their fixed order.
 * @property commands the last commands, newest first.
 * @property canFetchNow whether "Fetch now" makes sense: paired and allowed into the network.
 * @property isFetching "Fetch now" was tapped and the bridge has not reported back yet.
 * @property now the time the facts were read, for "today".
 */
data class BridgeUiState(
    val pairedHost: String?,
    val status: StatusView,
    val statusAt: Long?,
    val lastContact: Long?,
    val checks: List<ReadinessCheck>,
    val commands: List<CommandLogEntry>,
    val canFetchNow: Boolean,
    val now: Long,
    val isFetching: Boolean = false,
) {
    /** The number of readiness lines that need the user. */
    val openChecks: Int get() = checks.count { it.isDone != true }

    /** Building the state. */
    companion object {
        /** After this long without an answer of the server, an [StatusView.OK] reads as [StatusView.STALE]. */
        const val STALE_AFTER_MS = 24 * 60 * 60 * 1000L

        /**
         * The state of [facts]. What the bridge would find at once on its next call wins over the stored outcome: no
         * pairing, or no network permission. A stored outcome of exactly these two is stale once they are fixed, so it
         * reads as [StatusView.WAITING].
         */
        fun from(facts: BridgeFacts): BridgeUiState {
            val paired = facts.pairedHost != null
            val networkDenied = facts.localNetwork == LocalNetworkAccess.DENIED
            val stored = facts.lastState
            val status = when {
                !paired -> StatusView.NOT_PAIRED
                networkDenied -> StatusView.LOCAL_NETWORK_DENIED
                stored == null || stored == BridgeState.NOT_PAIRED || stored == BridgeState.LOCAL_NETWORK_DENIED ->
                    StatusView.WAITING
                stored == BridgeState.OK ->
                    if (facts.now - (facts.lastContact ?: facts.lastStateAt ?: facts.now) > STALE_AFTER_MS) {
                        StatusView.STALE
                    } else {
                        StatusView.OK
                    }
                stored == BridgeState.UNAUTHORIZED -> StatusView.UNAUTHORIZED
                stored == BridgeState.SERVER_UNREACHABLE -> StatusView.SERVER_UNREACHABLE
                else -> StatusView.APP_UNREACHABLE
            }
            val fromStore = status in STORED_VIEWS
            return BridgeUiState(
                pairedHost = facts.pairedHost,
                status = status,
                statusAt = if (fromStore) facts.lastStateAt else null,
                lastContact = facts.lastContact,
                checks = checksOf(facts),
                commands = facts.commands,
                canFetchNow = paired && !networkDenied,
                now = facts.now,
            )
        }

        private val STORED_VIEWS = setOf(
            StatusView.OK,
            StatusView.STALE,
            StatusView.UNAUTHORIZED,
            StatusView.SERVER_UNREACHABLE,
            StatusView.APP_UNREACHABLE,
        )

        private fun checksOf(facts: BridgeFacts): List<ReadinessCheck> = buildList {
            add(ReadinessCheck(ReadinessItem.APP_INSTALLED, facts.appInstalled))
            if (facts.appInstalled) {
                add(
                    when (facts.remoteControl) {
                        RemoteControlCheck.ON -> ReadinessCheck(ReadinessItem.REMOTE_CONTROL, true)
                        RemoteControlCheck.OFF -> ReadinessCheck(ReadinessItem.REMOTE_CONTROL, false)
                        RemoteControlCheck.UNKNOWN -> ReadinessCheck(ReadinessItem.REMOTE_CONTROL, null)
                        RemoteControlCheck.NOT_ALLOWED -> ReadinessCheck(ReadinessItem.APP_ACCEPTS_BRIDGE, false)
                    },
                )
            }
            if (facts.localNetwork != LocalNetworkAccess.NOT_NEEDED) {
                add(ReadinessCheck(ReadinessItem.LOCAL_NETWORK, facts.localNetwork == LocalNetworkAccess.GRANTED))
            }
            add(ReadinessCheck(ReadinessItem.BATTERY, facts.batteryUnrestricted))
            when (facts.autostart) {
                AutostartCheck.NOT_APPLICABLE -> Unit
                AutostartCheck.ALLOWED -> add(ReadinessCheck(ReadinessItem.AUTOSTART, true))
                AutostartCheck.BLOCKED -> add(ReadinessCheck(ReadinessItem.AUTOSTART, false))
                AutostartCheck.UNKNOWN -> add(ReadinessCheck(ReadinessItem.AUTOSTART, null))
            }
        }
    }
}

/**
 * The screen of the bridge (smart-sunrise#88). [refresh] reads all [BridgeFacts] off the main thread (the activity
 * calls it on every resume): pairing, permissions, and the app through its provider. While the screen is in front
 * ([startWatching] to [stopWatching]) the end of a fetch or report reads only the cheap [BridgeProgress] again,
 * [PROGRESS_DEBOUNCE_MS] after the last change, so a round with several writes costs one read and never wakes the app.
 *
 * @param source the facts and actions; [AndroidBridgeFacts] on a phone.
 * @param work where the blocking reads run.
 */
class BridgeViewModel(
    private val source: BridgeFactsSource,
    private val work: CoroutineContext = Dispatchers.IO,
) : ViewModel() {
    private val mutableState = MutableStateFlow<BridgeUiState?>(null)

    /** The state of the screen, null until the first read. */
    val state: StateFlow<BridgeUiState?> = mutableState.asStateFlow()

    private var facts: BridgeFacts? = null
    private var fetching = false
    private var refreshJob: Job? = null
    private var progressJob: Job? = null
    private var fetchTimeout: Job? = null
    private var watch: AutoCloseable? = null

    /** Reads all facts again; a read still running is dropped. */
    fun refresh() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch { show(withContext(work) { source.read() }) }
    }

    /** Follows the fetches and reports of the bridge until [stopWatching]; for the time the screen is in front. */
    fun startWatching() {
        if (watch == null) watch = source.observe(::onProgress)
    }

    /** Stops following the bridge, so its work in the background no longer reaches the screen. */
    fun stopWatching() {
        watch?.close()
        watch = null
        progressJob?.cancel()
    }

    /** Forgets the pairing (the screen has asked before), then reads the facts again. */
    fun unpair() {
        viewModelScope.launch {
            withContext(work) { source.unpair() }
            refresh()
        }
    }

    /**
     * Fetches the waiting commands now. The screen says so until the bridge reports back, or at most
     * [FETCH_FEEDBACK_MS]: a fetch right after another one waits for the 5 s throttle first.
     */
    fun fetchNow() {
        source.requestPoll()
        fetching = true
        facts?.let(::show)
        fetchTimeout?.cancel()
        fetchTimeout = viewModelScope.launch {
            delay(FETCH_FEEDBACK_MS)
            endFetching()
        }
    }

    private fun onProgress() {
        progressJob?.cancel()
        progressJob = viewModelScope.launch {
            delay(PROGRESS_DEBOUNCE_MS)
            val progress = withContext(work) { source.readProgress() }
            fetchTimeout?.cancel()
            fetching = false
            facts?.let { show(it.with(progress)) }
        }
    }

    private fun endFetching() {
        fetching = false
        facts?.let(::show)
    }

    private fun show(newFacts: BridgeFacts) {
        facts = newFacts
        mutableState.value = BridgeUiState.from(newFacts).copy(isFetching = fetching)
    }

    override fun onCleared() {
        stopWatching()
    }

    /** Building the model, and its times. */
    companion object {
        /** The wait after the last change of the status before it is read. */
        const val PROGRESS_DEBOUNCE_MS = 300L

        /** The longest "Fetching…" shows without an answer of the bridge. */
        const val FETCH_FEEDBACK_MS = 30_000L

        /** The factory of the real model, on [AndroidBridgeFacts]. */
        fun factory(context: Context): ViewModelProvider.Factory = viewModelFactory {
            initializer { BridgeViewModel(AndroidBridgeFacts(context.applicationContext)) }
        }
    }
}
