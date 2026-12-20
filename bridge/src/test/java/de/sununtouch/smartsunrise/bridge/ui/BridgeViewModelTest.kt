package de.sununtouch.smartsunrise.bridge.ui

import android.app.Application
import android.content.pm.PackageInfo
import android.os.Looper
import android.os.PowerManager
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.bridge.BridgeNames
import de.sununtouch.smartsunrise.bridge.BridgeState
import de.sununtouch.smartsunrise.bridge.FakeApp
import de.sununtouch.smartsunrise.bridge.LogCapture
import de.sununtouch.smartsunrise.bridge.PrefsStatusStore
import kotlinx.coroutines.Dispatchers
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** The model of the screen (smart-sunrise#88): which state and which readiness lines the facts lead to. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BridgeViewModelTest {
    private val log = LogCapture()

    @After
    fun tearDown() {
        log.assertClean()
        log.uninstall()
    }

    private fun modelOf(facts: BridgeFacts): Pair<BridgeViewModel, FakeFactsSource> {
        val source = FakeFactsSource(facts)
        val model = BridgeViewModel(source, work = Dispatchers.Unconfined)
        model.refresh()
        idle()
        return model to source
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun idleFor(millis: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))

    private fun stateOf(facts: BridgeFacts): BridgeUiState = modelOf(facts).first.state.value!!

    private fun BridgeUiState.check(item: ReadinessItem): Boolean? = checks.single { it.item == item }.isDone

    private fun BridgeUiState.has(item: ReadinessItem): Boolean = checks.any { it.item == item }

    @Test
    fun `paired and set up is ready, with host, times and commands`() {
        val state = stateOf(UiTestFacts.ready)
        assertEquals("sunrise.example.org", state.pairedHost)
        assertEquals(StatusView.OK, state.status)
        assertEquals(UiTestFacts.ready.lastStateAt, state.statusAt)
        assertEquals(UiTestFacts.ready.lastContact, state.lastContact)
        assertEquals(0, state.openChecks)
        assertTrue(state.canFetchNow)
        assertEquals(UiTestFacts.commands, state.commands)
        assertEquals(
            listOf(
                ReadinessItem.APP_INSTALLED,
                ReadinessItem.REMOTE_CONTROL,
                ReadinessItem.LOCAL_NETWORK,
                ReadinessItem.BATTERY,
                ReadinessItem.AUTOSTART,
            ),
            state.checks.map { it.item },
        )
    }

    @Test
    fun `not paired wins over a stored state and allows no fetch`() {
        val state = stateOf(UiTestFacts.ready.copy(pairedHost = null))
        assertNull(state.pairedHost)
        assertEquals(StatusView.NOT_PAIRED, state.status)
        assertNull(state.statusAt)
        assertFalse(state.canFetchNow)
    }

    @Test
    fun `battery restricted is an open line, unrestricted a done one`() {
        assertEquals(false, stateOf(UiTestFacts.ready.copy(batteryUnrestricted = false)).check(ReadinessItem.BATTERY))
        assertEquals(true, stateOf(UiTestFacts.ready).check(ReadinessItem.BATTERY))
        assertEquals(1, stateOf(UiTestFacts.ready.copy(batteryUnrestricted = false)).openChecks)
    }

    @Test
    fun `a missing local network permission blocks the state, the line and fetching`() {
        val state = stateOf(UiTestFacts.ready.copy(localNetwork = LocalNetworkAccess.DENIED))
        assertEquals(StatusView.LOCAL_NETWORK_DENIED, state.status)
        assertEquals(false, state.check(ReadinessItem.LOCAL_NETWORK))
        assertFalse(state.canFetchNow)
    }

    @Test
    fun `below Android 17 there is no network line`() {
        assertFalse(stateOf(UiTestFacts.ready.copy(localNetwork = LocalNetworkAccess.NOT_NEEDED)).has(ReadinessItem.LOCAL_NETWORK))
    }

    @Test
    fun `a stored denial is stale once the permission is granted, the bridge waits for its next call`() {
        val state = stateOf(UiTestFacts.ready.copy(lastState = BridgeState.LOCAL_NETWORK_DENIED))
        assertEquals(StatusView.WAITING, state.status)
        assertNull(state.statusAt)
        assertTrue(state.canFetchNow)
        assertEquals(StatusView.WAITING, stateOf(UiTestFacts.ready.copy(lastState = null)).status)
    }

    @Test
    fun `a missing app is an open line, and the remote control line is left out`() {
        val state = stateOf(UiTestFacts.ready.copy(appInstalled = false, remoteControl = RemoteControlCheck.UNKNOWN))
        assertEquals(false, state.check(ReadinessItem.APP_INSTALLED))
        assertFalse(state.has(ReadinessItem.REMOTE_CONTROL))
        assertFalse(state.has(ReadinessItem.APP_ACCEPTS_BRIDGE))
    }

    @Test
    fun `remote control off in the app is an open line`() {
        assertEquals(false, stateOf(UiTestFacts.ready.copy(remoteControl = RemoteControlCheck.OFF)).check(ReadinessItem.REMOTE_CONTROL))
        assertNull(stateOf(UiTestFacts.ready.copy(remoteControl = RemoteControlCheck.UNKNOWN)).check(ReadinessItem.REMOTE_CONTROL))
    }

    @Test
    fun `an app that refuses the bridge shows that instead of the remote control line`() {
        val state = stateOf(UiTestFacts.ready.copy(remoteControl = RemoteControlCheck.NOT_ALLOWED))
        assertEquals(false, state.check(ReadinessItem.APP_ACCEPTS_BRIDGE))
        assertFalse(state.has(ReadinessItem.REMOTE_CONTROL))
    }

    @Test
    fun `autostart shows on Xiaomi only, unknown as a hint`() {
        assertFalse(stateOf(UiTestFacts.ready.copy(autostart = AutostartCheck.NOT_APPLICABLE)).has(ReadinessItem.AUTOSTART))
        assertEquals(false, stateOf(UiTestFacts.ready.copy(autostart = AutostartCheck.BLOCKED)).check(ReadinessItem.AUTOSTART))
        assertNull(stateOf(UiTestFacts.ready.copy(autostart = AutostartCheck.UNKNOWN)).check(ReadinessItem.AUTOSTART))
    }

    @Test
    fun `every stored state of the bridge has its view`() {
        val expected = mapOf(
            BridgeState.OK to StatusView.OK,
            BridgeState.UNAUTHORIZED to StatusView.UNAUTHORIZED,
            BridgeState.SERVER_UNREACHABLE to StatusView.SERVER_UNREACHABLE,
            BridgeState.APP_UNREACHABLE to StatusView.APP_UNREACHABLE,
            BridgeState.NOT_PAIRED to StatusView.WAITING,
            BridgeState.LOCAL_NETWORK_DENIED to StatusView.WAITING,
        )
        assertEquals(BridgeState.entries.toSet(), expected.keys)
        expected.forEach { (stored, view) ->
            assertEquals(stored.code, view, stateOf(UiTestFacts.ready.copy(lastState = stored)).status)
        }
    }

    @Test
    fun `unpairing forgets the pairing and reads again`() {
        val (model, source) = modelOf(UiTestFacts.ready)
        model.unpair()
        idle()
        assertEquals(1, source.unpairs)
        assertEquals(StatusView.NOT_PAIRED, model.state.value!!.status)
        assertNull(model.state.value!!.lastContact)
    }

    @Test
    fun `fetch now asks for a fetch and says so until the bridge reports back`() {
        val (model, source) = modelOf(UiTestFacts.ready.copy(lastState = null))
        model.startWatching()
        model.fetchNow()
        assertEquals(1, source.polls)
        assertTrue(model.state.value!!.isFetching)

        source.facts = UiTestFacts.ready
        source.listener!!.invoke()
        idleFor(BridgeViewModel.PROGRESS_DEBOUNCE_MS)
        assertEquals(StatusView.OK, model.state.value!!.status)
        assertFalse(model.state.value!!.isFetching)
    }

    @Test
    fun `fetch now without any answer ends its feedback after a while`() {
        val (model, _) = modelOf(UiTestFacts.ready)
        model.fetchNow()
        idleFor(BridgeViewModel.FETCH_FEEDBACK_MS)
        assertFalse(model.state.value!!.isFetching)
    }

    @Test
    fun `several status writes in a row cost one cheap read, without asking the app`() {
        val (model, source) = modelOf(UiTestFacts.ready)
        model.startWatching()
        repeat(5) { source.listener!!.invoke() }
        idleFor(BridgeViewModel.PROGRESS_DEBOUNCE_MS)
        assertEquals(1, source.progressReads)
        assertEquals(1, source.reads)
    }

    @Test
    fun `the screen follows the bridge only while it is in front`() {
        val (model, source) = modelOf(UiTestFacts.ready)
        assertNull(source.listener)
        model.startWatching()
        model.startWatching()
        assertTrue(source.listener != null)
        model.stopWatching()
        assertNull(source.listener)
    }

    @Test
    fun `a good state without contact for more than a day is no longer green`() {
        val day = BridgeUiState.STALE_AFTER_MS
        val old = UiTestFacts.ready.copy(lastContact = UiTestFacts.now - day - 1, lastStateAt = UiTestFacts.now - day - 1)
        assertEquals(StatusView.STALE, stateOf(old).status)
        assertEquals(StatusView.OK, stateOf(old.copy(lastContact = UiTestFacts.now - day + 60_000)).status)
        val failed = old.copy(lastState = BridgeState.SERVER_UNREACHABLE)
        assertEquals(StatusView.SERVER_UNREACHABLE, stateOf(failed).status)
    }

    @Test
    fun `the snapshot answer of the app tells whether the remote control is on`() {
        fun answer(status: String, reason: String?) = JSONObject()
            .put("id", "").put("status", status).put("reason", reason ?: JSONObject.NULL)
            .put("snapshot", if (status == "done") JSONObject().put("alarms", org.json.JSONArray()) else JSONObject.NULL)
            .put("outcome", JSONObject.NULL).toString()

        assertEquals(RemoteControlCheck.ON, AndroidBridgeFacts.remoteControlCheck(FakeApp(snapshotAnswer = answer("done", null))))
        assertEquals(
            RemoteControlCheck.OFF,
            AndroidBridgeFacts.remoteControlCheck(FakeApp(snapshotAnswer = answer("refused", "group_disabled"))),
        )
        assertEquals(RemoteControlCheck.UNKNOWN, AndroidBridgeFacts.remoteControlCheck(FakeApp(snapshotAnswer = answer("failed", null))))
        assertEquals(RemoteControlCheck.UNKNOWN, AndroidBridgeFacts.remoteControlCheck(FakeApp(snapshotAnswer = null)))
        assertEquals(
            RemoteControlCheck.NOT_ALLOWED,
            AndroidBridgeFacts.remoteControlCheck(FakeApp().apply { failWith = SecurityException("no") }),
        )
        assertEquals(
            RemoteControlCheck.UNKNOWN,
            AndroidBridgeFacts.remoteControlCheck(FakeApp().apply { failWith = IllegalStateException("gone") }),
        )
    }

    @Test
    fun `the facts of the phone are app, battery, pairing and stored status`() {
        val context: Application = ApplicationProvider.getApplicationContext()
        val app = FakeApp(snapshotAnswer = null)
        val facts = AndroidBridgeFacts(context, app)

        val before = facts.read()
        assertNull(before.pairedHost)
        assertFalse(before.appInstalled)
        assertFalse(before.batteryUnrestricted)
        assertEquals(LocalNetworkAccess.NOT_NEEDED, before.localNetwork)
        assertEquals(AutostartCheck.NOT_APPLICABLE, before.autostart)
        assertEquals(0, app.snapshotCalls)

        shadowOf(context.packageManager).installPackage(PackageInfo().apply { packageName = BridgeNames.targetAppId })
        shadowOf(context.getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(context.packageName, true)
        PrefsStatusStore(context).apply {
            record(BridgeState.SERVER_UNREACHABLE, 42)
            recordContact(41)
        }

        val after = facts.read()
        assertTrue(after.appInstalled)
        assertTrue(after.batteryUnrestricted)
        assertEquals(1, app.snapshotCalls)
        assertEquals(RemoteControlCheck.UNKNOWN, after.remoteControl)
        assertEquals(BridgeState.SERVER_UNREACHABLE, after.lastState)
        assertEquals(42L, after.lastStateAt)
        assertEquals(41L, after.lastContact)

        facts.unpair()
        assertNull(facts.read().lastState)
    }

    @Test
    fun `the screen hears when a fetch or report ended`() {
        val context: Application = ApplicationProvider.getApplicationContext()
        var changes = 0
        val watch = AndroidBridgeFacts(context, FakeApp()).observe { changes++ }
        PrefsStatusStore(context).record(BridgeState.OK, 1)
        idle()
        assertTrue(changes > 0)

        watch.close()
        val seen = changes
        PrefsStatusStore(context).record(BridgeState.OK, 2)
        idle()
        assertEquals(seen, changes)
    }
}
