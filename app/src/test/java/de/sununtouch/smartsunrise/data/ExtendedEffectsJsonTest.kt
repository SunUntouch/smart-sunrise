package de.sununtouch.smartsunrise.data

import android.app.Application
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.ExtendedEffects
import de.sununtouch.smartsunrise.domain.Landscape
import de.sununtouch.smartsunrise.domain.LandscapeStyle
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.SunriseEffect
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.LocalTime

/** The service that rings the alarm reads this text, so nothing in it may ever throw. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class ExtendedEffectsJsonTest {

    private val changed = ExtendedEffects(
        lastSimpleEffect = SunriseEffect.MANDELBROT,
        plasmaSwirlPercent = 73,
        sunRaysPercent = 11,
        sunShimmerPercent = 12,
        sunGlowPercent = 13,
        sunLandscape = Landscape.SEA,
        sunLandscapeStyle = LandscapeStyle.SILHOUETTE,
        sunLandscapeHeightPercent = 44,
        sunLandscapeHazePercent = 14,
        sunLandscapeMotionPercent = 16,
        fractalDepthPercent = 85,
        gradientCloudsPercent = 15,
        gradientCloudSpeedPercent = 180,
    )

    @Test
    fun `every setting survives writing and reading`() {
        assertEquals(changed, ExtendedEffectsJson.decode(ExtendedEffectsJson.encode(changed)))
    }

    /** Else a default changed in a later version would change the look of existing alarms. */
    @Test
    fun `the defaults are written out too`() {
        assertEquals(
            """{"lastSimpleEffect":"PLASMA","plasmaSwirlPercent":40,"sunRaysPercent":40,"sunShimmerPercent":30,"sunGlowPercent":40,""" +
                """"sunLandscape":"NONE","sunLandscapeStyle":"HAZE","sunLandscapeHeightPercent":29,"sunLandscapeHazePercent":50,""" +
                """"sunLandscapeMotionPercent":50,"fractalDepthPercent":40,"gradientCloudsPercent":25,"gradientCloudSpeedPercent":100}""",
            ExtendedEffectsJson.encode(ExtendedEffects()),
        )
    }

    @Test
    fun `a broken text gives the defaults`() {
        listOf("", " ", "{", "null", "[]", "42", "{\"plasmaSwirlPercent\":", "not json").forEach { text ->
            assertEquals("text: $text", ExtendedEffects(), ExtendedEffectsJson.decode(text))
        }
    }

    @Test
    fun `missing and unreadable values take their default, and unknown keys are ignored`() {
        listOf(
            "{}",
            """{"plasmaSwirlPercent":null,"lastSimpleEffect":null}""",
            """{"plasmaSwirlPercent":"much","lastSimpleEffect":7}""",
            """{"plasmaSwirlPercent":{},"lastSimpleEffect":"LASER"}""",
            """{"fractalDepthPercent":"deep"}""",
            """{"fromTheFuture":{"a":[1,2]}}""",
        ).forEach { text -> assertEquals("text: $text", ExtendedEffects(), ExtendedEffectsJson.decode(text)) }
        assertEquals(
            ExtendedEffects(plasmaSwirlPercent = 60),
            ExtendedEffectsJson.decode("""{"plasmaSwirlPercent":60,"lastSimpleEffect":"PLASMA_EXTENDED","new":1}"""),
        )
    }

    @Test
    fun `values out of range take the nearest one`() {
        fun swirl(value: String) = ExtendedEffectsJson.decode("""{"plasmaSwirlPercent":$value}""").plasmaSwirlPercent

        assertEquals(100, swirl("101"))
        assertEquals(100, swirl("1e300"))
        assertEquals(0, swirl("-5"))
        assertEquals(
            ExtendedEffects(gradientCloudsPercent = 100, gradientCloudSpeedPercent = 50),
            ExtendedEffectsJson.decode("""{"gradientCloudsPercent":700,"gradientCloudSpeedPercent":0}"""),
        )
        assertEquals(100, ExtendedEffectsJson.decode("""{"fractalDepthPercent":900}""").fractalDepthPercent)
    }

    @Test
    fun `the settings of the sun are read each on its own`() {
        assertEquals(
            ExtendedEffects(sunRaysPercent = 100, sunShimmerPercent = 0),
            ExtendedEffectsJson.decode("""{"plasmaSwirlPercent":40,"sunRaysPercent":200,"sunShimmerPercent":-1,"sunGlowPercent":"a"}"""),
        )
    }

    /** Also one that has a name already but cannot be chosen, as nothing draws it yet. */
    @Test
    fun `an unknown landscape is none`() {
        val unknown = listOf("MOON", "sea", "") + (Landscape.entries - Landscape.AVAILABLE.toSet()).map { it.name }
        unknown.forEach { name ->
            assertEquals(name, ExtendedEffects(), ExtendedEffectsJson.decode("""{"sunLandscape":"$name","sunLandscapeStyle":"$name"}"""))
        }
        assertEquals(ExtendedEffects(), ExtendedEffectsJson.decode("""{"sunLandscape":null,"sunLandscapeStyle":3}"""))
    }

    @Test
    fun `the settings of a landscape out of range take the nearest value`() {
        assertEquals(
            ExtendedEffects(
                sunLandscape = Landscape.SEA,
                sunLandscapeHeightPercent = 12,
                sunLandscapeHazePercent = 100,
                sunLandscapeMotionPercent = 0,
            ),
            ExtendedEffectsJson.decode(
                """{"sunLandscape":"SEA","sunLandscapeHeightPercent":0,"sunLandscapeHazePercent":101,"sunLandscapeMotionPercent":-1}""",
            ),
        )
    }

    @Test
    fun `an alarm with a broken text in the column is still read`() {
        val alarm = Alarm(id = 3, time = LocalTime.of(7, 0), screenLight = ScreenLight(effect = SunriseEffect.PLASMA_EXTENDED))

        val read = alarm.toEntity().copy(screenExtendedEffects = "{broken").toDomain()

        assertEquals(alarm, read)
    }

    @Test
    fun `the look of a weekday carries its own settings`() {
        val looks = mapOf(DayOfWeek.MONDAY to ScreenLight(effect = SunriseEffect.PLASMA_EXTENDED, extendedEffects = changed))

        assertEquals(changed, DayLooksJson.decode(DayLooksJson.encode(looks)).getValue(DayOfWeek.MONDAY).extendedEffects)
    }

    @Test
    fun `a look from before the extended effects, or a broken part of it, gives the defaults`() {
        listOf("""{"MONDAY":{"effect":"SUN"}}""", """{"MONDAY":{"extendedEffects":"broken"}}""").forEach { text ->
            assertEquals(ExtendedEffects(), DayLooksJson.decode(text).getValue(DayOfWeek.MONDAY).extendedEffects)
        }
    }
}
