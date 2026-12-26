package de.sununtouch.smartsunrise.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.domain.DismissTask
import de.sununtouch.smartsunrise.domain.ExtendedEffects
import de.sununtouch.smartsunrise.domain.LightPlayPulse
import de.sununtouch.smartsunrise.domain.LightPlayScale
import de.sununtouch.smartsunrise.domain.LightPlayStyle
import de.sununtouch.smartsunrise.domain.RingBehavior
import de.sununtouch.smartsunrise.domain.ShaderTuning
import de.sununtouch.smartsunrise.domain.SunriseEffect
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Losing the alarms on an update would silently stop them from ringing. This checks the oldest path through the app's
 * own domain model; [DatabaseMigrationPathTest] covers every start version column by column.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class AlarmDatabaseMigrationTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    /** Creates a database file exactly as version 1 of the app left it, with the typical work alarm. */
    private fun createVersionOneDatabase(name: String) = ExportedSchema.load(AlarmDatabase::class.java, 1)
        .createDatabase(context, name, mapOf(TypicalAlarmRows.TABLE to listOf(TypicalAlarmRows.work)))

    @Test
    fun `existing alarms survive the migration and get the default ring behavior`() {
        val name = "migration-test.db"
        createVersionOneDatabase(name)

        val database = Room.databaseBuilder(context, AlarmDatabase::class.java, name).build()
        try {
            val alarm = runBlocking { AlarmRepository(database.alarmDao()).get(4) }!!

            assertEquals("Work", alarm.name)
            assertEquals("content://song", alarm.sound.uri)
            assertEquals(16, alarm.sound.volumePercent)
            assertEquals(1800000000000, alarm.plannedWakeAt?.toEpochMilli())
            assertEquals(RingBehavior(), alarm.ringing)
            assertEquals(0, alarm.unansweredRuns)
            assertEquals(false, alarm.deleteAfterRinging)
            assertEquals(SunriseEffect.GRADIENT, alarm.screenLight.effect)
            assertEquals(ShaderTuning.DEFAULT_STYLE, alarm.screenLight.lightPlayStyle)
            assertEquals(ShaderTuning.DEFAULT_PULSE, alarm.screenLight.lightPlayPulse)
            assertEquals(ShaderTuning.DEFAULT_SCALE, alarm.screenLight.lightPlayScale)
            assertEquals(ShaderTuning.DEFAULT_FRAMES_PER_SECOND, alarm.screenLight.lightPlayFramesPerSecond)
            assertEquals(DismissTask(), alarm.dismissTask)
        } finally {
            database.close()
            context.deleteDatabase(name)
        }
    }

    /** Version 23 is on phones already: a light play alarm of it keeps its look and gets the defaults of the new column. */
    @Test
    fun `a light play alarm of version 23 keeps its look`() {
        val name = "migration-test-23.db"
        val row = TypicalAlarmRows.work + ("screenEffect" to "LIGHT_PLAY")
        ExportedSchema.load(AlarmDatabase::class.java, 23)
            .createDatabase(context, name, mapOf(TypicalAlarmRows.TABLE to listOf(row)))

        val database = Room.databaseBuilder(context, AlarmDatabase::class.java, name).build()
        try {
            val light = runBlocking { AlarmRepository(database.alarmDao()).get(4) }!!.screenLight

            assertEquals(SunriseEffect.LIGHT_PLAY, light.effect)
            assertEquals(LightPlayStyle.AURORA, light.lightPlayStyle)
            assertEquals(LightPlayPulse.STRONG, light.lightPlayPulse)
            assertEquals(LightPlayScale.HALF, light.lightPlayScale)
            assertEquals(30, light.lightPlayFramesPerSecond)
            assertEquals(setOf(SunriseEffect.GRADIENT, SunriseEffect.PLASMA), light.rotationEffects)
            assertEquals(ExtendedEffects(), light.extendedEffects)
        } finally {
            database.close()
            context.deleteDatabase(name)
        }
    }

    /** Version 24 is on phones already: its alarms ring as planned, and none counts as set during a run. */
    @Test
    fun `a planned alarm of version 24 stays planned and has no time after a run`() {
        val name = "migration-test-24.db"
        ExportedSchema.load(AlarmDatabase::class.java, 24)
            .createDatabase(context, name, mapOf(TypicalAlarmRows.TABLE to listOf(TypicalAlarmRows.work)))

        val database = Room.databaseBuilder(context, AlarmDatabase::class.java, name).build()
        try {
            val alarm = runBlocking { AlarmRepository(database.alarmDao()).get(4) }!!

            assertEquals(true, alarm.enabled)
            assertEquals(1800000000000, alarm.plannedWakeAt?.toEpochMilli())
            assertEquals(null, alarm.wakeAtAfterRun)
        } finally {
            database.close()
            context.deleteDatabase(name)
        }
    }
}
