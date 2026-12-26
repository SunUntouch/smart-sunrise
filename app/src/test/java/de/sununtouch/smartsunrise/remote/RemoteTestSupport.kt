package de.sununtouch.smartsunrise.remote

import android.app.AlarmManager
import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.alarm.AlarmController
import de.sununtouch.smartsunrise.alarm.RunControl
import de.sununtouch.smartsunrise.alarm.SystemAlarmScheduler
import de.sununtouch.smartsunrise.data.AlarmDatabase
import de.sununtouch.smartsunrise.data.AlarmRepository
import de.sununtouch.smartsunrise.domain.AppSettings
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager
import java.io.File
import java.nio.file.Files
import java.time.ZoneId
import java.time.ZonedDateTime

/** A run port that records what it was asked to do. */
class FakeRunPort : RemoteRunPort {
    var running: CurrentRun? = null
    val calls = mutableListOf<String>()

    /** Whether the service takes a call, which Android can refuse from the background. */
    var isReachable = true

    override fun currentRun() = running

    override fun snooze(alarmId: Long) = call("snooze $alarmId")

    override fun endLight(alarmId: Long) = call("endLight $alarmId")

    override fun stop(alarmId: Long) = call("stop $alarmId")

    private fun call(name: String): Boolean {
        if (isReachable) calls += name
        return isReachable
    }
}

/**
 * The executor on a real in-memory database and the real [SystemAlarmScheduler] under Robolectric, so that every test can
 * check the stored alarms and the system alarms of [ShadowAlarmManager] together.
 *
 * @param reachesRun Whether the controller sees the run of [runPort] too and can stop it, like in the app.
 */
class RemoteHarness(reachesRun: Boolean = false) {
    private val berlin: ZoneId = ZoneId.of("Europe/Berlin")

    /** Monday 1 June 2026, 06:00. */
    var now: ZonedDateTime = ZonedDateTime.of(2026, 6, 1, 6, 0, 0, 0, berlin)

    var settings = AppSettings(
        remoteGroup1Enabled = true,
        remoteGroup2Enabled = true,
        remoteGroup3Enabled = true,
        remoteGroup4Enabled = true,
        remoteGuardHours = 0,
    )

    private val context = ApplicationProvider.getApplicationContext<Application>()
    val database: AlarmDatabase = Room.inMemoryDatabaseBuilder(context, AlarmDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    val repository = AlarmRepository(database.alarmDao())
    private val alarmManager: AlarmManager = context.getSystemService(AlarmManager::class.java)
    val runPort = FakeRunPort()

    /** The alarms whose run the controller stopped, which a test has to settle like the service does a moment later. */
    val stoppedRuns = mutableListOf<Long>()
    private val runControl = object : RunControl {
        // Like SunriseRunControl, which counts a snooze in the dark as none.
        override fun isRunning(alarmId: Long) =
            runPort.running?.let { it.alarmId == alarmId && (it.phase != CurrentRun.SNOOZED || it.canEndLight) } == true

        override fun stop(alarmId: Long) {
            stoppedRuns += alarmId
        }
    }
    val controller = AlarmController(repository, SystemAlarmScheduler(context), if (reachesRun) runControl else RunControl.NONE) { now }
    val directory: File = Files.createTempDirectory("remote").toFile()
    var executor = newExecutor()

    init {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    /** A new executor on the same files, as after a restart of the app. */
    fun newExecutor() = RemoteCommandExecutor(controller, repository, runPort, RemoteStateStore(directory), { settings }) { now }

    private var counter = 0

    /** The JSON text of a command issued now. */
    fun command(op: String, args: Map<String, Any?> = emptyMap(), id: String = "t-${++counter}"): String {
        val issued = now.toInstant().toEpochMilli()
        return JSONObject()
            .put("id", id)
            .put("op", op)
            .put("args", JSONObject(args))
            .put("issuedAt", issued)
            .put("expiresAt", issued + 90_000)
            .put("client", "test")
            .toString()
    }

    /** Everything a command could change: the stored alarms and the system alarms. */
    suspend fun fingerprint(): Pair<Any, Any> =
        repository.alarms.first().sortedBy { it.id } to systemAlarms()

    /** The system alarms as type, time and target. */
    fun systemAlarms(): List<String> = shadowOf(alarmManager).scheduledAlarms
        .map { "${it.type} ${it.triggerAtTime} ${shadowOf(it.operation).savedIntent.data}" }
        .sorted()

    fun close() {
        database.close()
        directory.deleteRecursively()
    }
}
