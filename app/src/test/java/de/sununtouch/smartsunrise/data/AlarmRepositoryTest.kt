package de.sununtouch.smartsunrise.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.AlarmLock
import de.sununtouch.smartsunrise.domain.AutoLight
import de.sununtouch.smartsunrise.domain.AutoLightFallback
import de.sununtouch.smartsunrise.domain.AutoLightLevel
import de.sununtouch.smartsunrise.domain.DismissTask
import de.sununtouch.smartsunrise.domain.DismissTaskKind
import de.sununtouch.smartsunrise.domain.DismissTaskLevel
import de.sununtouch.smartsunrise.domain.AlarmSound
import de.sununtouch.smartsunrise.domain.AlarmVibration
import de.sununtouch.smartsunrise.domain.ExtendedEffects
import de.sununtouch.smartsunrise.domain.FractalQuality
import de.sununtouch.smartsunrise.domain.LeadSound
import de.sununtouch.smartsunrise.domain.LedLight
import de.sununtouch.smartsunrise.domain.RingBehavior
import de.sununtouch.smartsunrise.domain.LightPlayPulse
import de.sununtouch.smartsunrise.domain.LightPlayScale
import de.sununtouch.smartsunrise.domain.LightPlayStyle
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.SunDirection
import de.sununtouch.smartsunrise.domain.SunSizeMode
import de.sununtouch.smartsunrise.domain.ShaderTuning
import de.sununtouch.smartsunrise.domain.SunStyle
import de.sununtouch.smartsunrise.domain.SunriseEffect
import de.sununtouch.smartsunrise.domain.SunriseVariation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class AlarmRepositoryTest {

    private lateinit var database: AlarmDatabase
    private lateinit var repository: AlarmRepository

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Application>(),
            AlarmDatabase::class.java,
        ).build()
        repository = AlarmRepository(database.alarmDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun alarm(name: String, hour: Int = 7) = Alarm(name = name, time = LocalTime.of(hour, 0))

    @Test
    fun `every field survives storing and loading`() = runTest {
        val alarm = Alarm(
            name = "Work",
            time = LocalTime.of(6, 45),
            repeatDays = setOf(DayOfWeek.MONDAY, DayOfWeek.SUNDAY),
            enabled = true,
            snoozeMinutes = 7,
            sound = AlarmSound(
                uri = "content://media/audio/1",
                startOffsetSeconds = 12,
                volumePercent = 80,
                blendRepeats = false,
                fadeInEnabled = true,
                fadeInSeconds = 90,
            ),
            vibration = AlarmVibration(enabled = true, strengthPercent = 55),
            screenLight = ScreenLight(
                enabled = false,
                brightnessPercent = 40,
                leadMinutes = 15,
                startColor = 0xFF112233.toInt(),
                endColor = 0xFF445566.toInt(),
                fadeBetweenColors = false,
                effect = SunriseEffect.GRADIENT,
                sunSizePercent = 70,
                glowPercent = 20,
                sunSmallSizePercent = 30,
                sunSizeMode = SunSizeMode.SHRINKING,
                sunDirection = SunDirection.FROM_TOP,
                sunStyle = SunStyle.CLASSIC,
                plasmaSizePercent = 150,
                plasmaSpeedPercent = 75,
                fractalSpeedPercent = 60,
                fractalRingsPercent = 180,
                fractalQuality = FractalQuality.HIGH,
                fractalRotation = true,
                fractalStartLevel = 7,
                fractalJumps = 11,
                variation = SunriseVariation.ROTATE_EFFECTS,
                rotationEffects = setOf(SunriseEffect.PLASMA, SunriseEffect.MANDELBROT),
                randomColors = true,
                randomSeed = 7,
                lightPlayStyle = LightPlayStyle.CLOUDS,
                lightPlayPulse = LightPlayPulse.STRONG,
                lightPlayScale = LightPlayScale.HALF,
                lightPlayFramesPerSecond = 60,
                extendedEffects = ExtendedEffects(lastSimpleEffect = SunriseEffect.RISING_SUN, plasmaSwirlPercent = 65),
                dayLooks = mapOf(
                    DayOfWeek.FRIDAY to ScreenLight(
                        startColor = 0xFF010203.toInt(),
                        endColor = 0xFF040506.toInt(),
                        fadeBetweenColors = false,
                        effect = SunriseEffect.MANDELBROT,
                        sunStyle = SunStyle.CLASSIC,
                        sunDirection = SunDirection.FROM_TOP,
                        sunSizeMode = SunSizeMode.GROWING,
                        sunSizePercent = 77,
                        sunSmallSizePercent = 11,
                        glowPercent = 12,
                        plasmaSizePercent = 130,
                        plasmaSpeedPercent = 140,
                        fractalSpeedPercent = 450,
                        fractalRingsPercent = 160,
                        fractalQuality = FractalQuality.LOW,
                        fractalRotation = true,
                        fractalStartLevel = 9,
                        fractalJumps = 3,
                        variation = SunriseVariation.RANDOM,
                        randomColors = true,
                        randomSeed = 42,
                        lightPlayStyle = LightPlayStyle.JOURNEY,
                        lightPlayPulse = LightPlayPulse.MEDIUM,
                        lightPlayScale = LightPlayScale.QUARTER,
                        lightPlayFramesPerSecond = 30,
                        extendedEffects = ExtendedEffects(lastSimpleEffect = SunriseEffect.MANDELBROT, plasmaSwirlPercent = 5),
                    ),
                ),
            ),
            ledLight = LedLight(enabled = true, leadMinutes = 5, gradual = true),
            leadSound = LeadSound(
                enabled = true,
                uri = "content://birds",
                blendRepeats = false,
                leadMinutes = 7,
                fades = false,
                startVolumePercent = 2,
                endVolumePercent = 40,
            ),
            snoozedUntil = Instant.ofEpochMilli(1_800_000_000_000),
            plannedWakeAt = Instant.ofEpochMilli(1_800_000_600_000),
            ringing = RingBehavior(ringMinutes = 3, repeatCount = RingBehavior.UNTIL_STOPPED, pauseMinutes = 4),
            unansweredRuns = 2,
            deleteAfterRinging = true,
            lock = AlarmLock.FULL,
            autoLight = AutoLight(enabled = true, level = AutoLightLevel.VERY_BRIGHT, fallback = AutoLightFallback.TIME_ZONE),
            dismissTask = DismissTask(DismissTaskKind.MEMORY, DismissTaskLevel.HARD, count = 3, sounds = true, soundVolumePercent = 70),
            lastRotationEffect = SunriseEffect.PLASMA,
            lastRotationDay = LocalDate.of(2026, 11, 2),
            skippedDate = LocalDate.of(2026, 11, 3),
            snoozeKeepsLight = true,
            snoozeLimit = 3,
            snoozeCount = 2,
        )

        val id = repository.add(alarm)

        assertEquals(alarm.copy(id = id), repository.get(id))
    }

    @Test
    fun `broken looks of the days fall back to none`() {
        assertEquals(emptyMap<DayOfWeek, ScreenLight>(), DayLooksJson.decode("{not json"))
        assertEquals(emptyMap<DayOfWeek, ScreenLight>(), DayLooksJson.decode(""))
        assertEquals(emptyMap<DayOfWeek, ScreenLight>(), DayLooksJson.decode("""{"MONDAY":{"sunSizePercent":5}}"""))
    }

    @Test
    fun `unknown names in the looks of the days fall back to the default`() {
        val looks = DayLooksJson.decode("""{"MONDAY":{"effect":"LASER","lightPlayStyle":"STROBE","lightPlayPulse":"WILD","lightPlayScale":"FULL","lightPlayFramesPerSecond":144}}""")

        assertEquals(ScreenLight().effect, looks.getValue(DayOfWeek.MONDAY).effect)
        assertEquals(ShaderTuning.DEFAULT_STYLE, looks.getValue(DayOfWeek.MONDAY).lightPlayStyle)
        assertEquals(ShaderTuning.DEFAULT_PULSE, looks.getValue(DayOfWeek.MONDAY).lightPlayPulse)
        assertEquals(ShaderTuning.DEFAULT_SCALE, looks.getValue(DayOfWeek.MONDAY).lightPlayScale)
        assertEquals(ShaderTuning.DEFAULT_FRAMES_PER_SECOND, looks.getValue(DayOfWeek.MONDAY).lightPlayFramesPerSecond)
    }

    @Test
    fun `looks of the days written before the light play get its defaults`() {
        val look = DayLooksJson.decode("""{"MONDAY":{"effect":"PLASMA"}}""").getValue(DayOfWeek.MONDAY)

        assertEquals(ShaderTuning.DEFAULT_STYLE, look.lightPlayStyle)
        assertEquals(LightPlayPulse.OFF, look.lightPlayPulse)
        assertEquals(ShaderTuning.DEFAULT_SCALE, look.lightPlayScale)
    }

    @Test
    fun `the light play and its settings survive storing and loading`() = runTest {
        val alarm = alarm("Light").copy(
            screenLight = ScreenLight(effect = SunriseEffect.LIGHT_PLAY, lightPlayStyle = LightPlayStyle.LAYERED, lightPlayPulse = LightPlayPulse.GENTLE),
        )

        val id = repository.add(alarm)

        assertEquals(alarm.copy(id = id), repository.get(id))
    }

    @Test
    fun `storing the rotation changes nothing else`() = runTest {
        val id = repository.add(alarm("a"))
        val day = LocalDate.of(2026, 11, 2)

        repository.saveRotation(id, SunriseEffect.MANDELBROT, day)

        assertEquals(
            alarm("a").copy(id = id, lastRotationEffect = SunriseEffect.MANDELBROT, lastRotationDay = day),
            repository.get(id),
        )
    }

    /** Legacy bug: deleting shifted the remaining alarms, losing or resetting some of them. */
    @Test
    fun `deleting an alarm leaves all others unchanged`() = runTest {
        val ids = listOf("a", "b", "c", "d").map { name -> repository.add(alarm(name)) to name }
        val (deletedId, _) = ids.first()

        repository.delete(deletedId)

        assertNull(repository.get(deletedId))
        ids.drop(1).forEach { (id, name) ->
            assertEquals(alarm(name).copy(id = id), repository.get(id))
        }
    }

    /** A stale system alarm must not be able to fire for an alarm created later. */
    @Test
    fun `days outside the calendar cost only themselves and not all alarms`() = runTest {
        val broken = alarm("broken").toEntity().copy(skippedEpochDay = 99_999_999_999_999, lastRotationEpochDay = Long.MIN_VALUE)
        database.alarmDao().insert(broken)

        val read = repository.alarms.first().single()

        assertEquals("broken", read.name)
        assertNull(read.skippedDate)
        assertNull(read.lastRotationDay)
    }

    @Test
    fun `IDs of deleted alarms are not reused`() = runTest {
        val first = repository.add(alarm("a"))
        val second = repository.add(alarm("b"))

        repository.delete(second)
        val third = repository.add(alarm("c"))

        assertTrue(third > second)
        assertTrue(second > first)
    }

    @Test
    fun `update changes only the given alarm`() = runTest {
        val first = repository.add(alarm("a"))
        val second = repository.add(alarm("b"))

        repository.update(alarm("renamed").copy(id = first))

        assertEquals("renamed", repository.get(first)?.name)
        assertEquals("b", repository.get(second)?.name)
    }

    @Test
    fun `add ignores a preset ID`() = runTest {
        val existing = repository.add(alarm("a"))

        val added = repository.add(alarm("b").copy(id = existing))

        assertTrue(added != existing)
        assertEquals("a", repository.get(existing)?.name)
    }

    @Test
    fun `alarms are sorted by time of day and reflect changes`() = runTest {
        repository.add(alarm("late", hour = 9))
        val earlyId = repository.add(alarm("early", hour = 6))

        assertEquals(listOf("early", "late"), repository.alarms.first().map { it.name })

        repository.delete(earlyId)

        assertEquals(listOf("late"), repository.alarms.first().map { it.name })
    }
}
