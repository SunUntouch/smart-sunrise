package de.sununtouch.smartsunrise.bridge.ui

import de.sununtouch.smartsunrise.bridge.BridgeState
import de.sununtouch.smartsunrise.bridge.CommandLogEntry
import java.time.ZoneId
import java.time.ZonedDateTime

/** Facts for the screen tests: a fixed evening, in the time zone of the test machine so that "today" holds. */
object UiTestFacts {
    /** 20.12.2026, 21:40 local time. */
    val now: Long = ZonedDateTime.of(2026, 12, 20, 21, 40, 0, 0, ZoneId.systemDefault()).toInstant().toEpochMilli()

    private const val MINUTE = 60_000L

    /** A few commands of an evening and one of yesterday, newest first as the log keeps them. */
    val commands = listOf(
        CommandLogEntry(now - 2 * MINUTE, "c5", "state.snapshot", "claude", "done", null, delivered = true),
        CommandLogEntry(now - 6 * MINUTE, "c4", "alarm.skip_next", "claude", "refused", "rejected", delivered = true),
        CommandLogEntry(now - 9 * MINUTE, "c3", "alarm.disable", "claude", "refused", "group_disabled", delivered = true),
        CommandLogEntry(now - 15 * MINUTE, "c2", "alarm.enable", "claude", "done", null, delivered = false),
        CommandLogEntry(now - 26 * 60 * MINUTE, "c1", "run.stop", null, "failed", null, delivered = true),
    )

    /** Paired, everything set up, the last fetch went well. */
    val ready = BridgeFacts(
        pairedHost = "sunrise.example.org",
        localNetwork = LocalNetworkAccess.GRANTED,
        batteryUnrestricted = true,
        autostart = AutostartCheck.ALLOWED,
        appInstalled = true,
        remoteControl = RemoteControlCheck.ON,
        lastState = BridgeState.OK,
        lastStateAt = now - 2 * MINUTE,
        lastContact = now - 2 * MINUTE,
        commands = commands,
        now = now,
    )

    /** Fresh install: not paired, nothing set up yet, on a Xiaomi with Android 17. */
    val fresh = BridgeFacts(
        pairedHost = null,
        localNetwork = LocalNetworkAccess.DENIED,
        batteryUnrestricted = false,
        autostart = AutostartCheck.UNKNOWN,
        appInstalled = true,
        remoteControl = RemoteControlCheck.OFF,
        lastState = null,
        lastStateAt = null,
        lastContact = null,
        commands = emptyList(),
        now = now,
    )
}

/** A [BridgeFactsSource] with facts set by the test; it counts the actions. */
class FakeFactsSource(var facts: BridgeFacts) : BridgeFactsSource {
    /** How often [unpair] ran. */
    var unpairs = 0

    /** How often [requestPoll] ran. */
    var polls = 0

    /** How often [read] ran. */
    var reads = 0

    /** How often [readProgress] ran. */
    var progressReads = 0

    /** The callback of [observe], null once closed. */
    var listener: (() -> Unit)? = null

    override fun read(): BridgeFacts {
        reads++
        return facts
    }

    override fun readProgress(): BridgeProgress {
        progressReads++
        return BridgeProgress(facts.lastState, facts.lastStateAt, facts.lastContact, facts.commands, facts.now)
    }

    override fun unpair() {
        unpairs++
        facts = facts.copy(pairedHost = null, lastState = null, lastStateAt = null, lastContact = null)
    }

    override fun requestPoll() {
        polls++
    }

    override fun observe(onChange: () -> Unit): AutoCloseable {
        listener = onChange
        return AutoCloseable { listener = null }
    }
}
