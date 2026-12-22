package de.sununtouch.smartsunrise.domain.landscape

import de.sununtouch.smartsunrise.domain.ExtendedEffects
import de.sununtouch.smartsunrise.domain.ExtendedSunScene
import de.sununtouch.smartsunrise.domain.Landscape
import de.sununtouch.smartsunrise.domain.LandscapeStyle
import de.sununtouch.smartsunrise.domain.ScreenLight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class StillLandscapeTest {

    private val sea = ScreenLight(extendedEffects = ExtendedEffects(sunLandscape = Landscape.SEA))
    private val land = requireNotNull(StillLandscape.of(sea))

    private fun channels(color: Int) = listOf((color shr 16) and 0xFF, (color shr 8) and 0xFF, color and 0xFF)

    private fun shades(first: Int, second: Int) = channels(first).zip(channels(second)).maxOf { (a, b) -> abs(a - b) }

    @Test
    fun `without a landscape there is nothing to compute`() {
        assertNull(StillLandscape.of(ScreenLight()))
    }

    @Test
    fun `the picture is small and covers the land from edge to edge`() {
        listOf(1080 to 2400, 2400 to 1080, 1440 to 3200, 720 to 1600, 1081 to 2399).forEach { (width, height) ->
            val size = land.sizeFor(width, height)

            assertTrue("$size", size.columns * size.scale in width until width + size.scale)
            assertTrue("$size", minOf(width, height) / size.scale <= 540)
            // A third of a portrait screen and a little more for the headlands.
            assertTrue("$size", size.rows * size.scale in (height * 0.29).toInt()..height)
        }
        assertEquals(StillLandscape.Size(1080, 2400, 540, 456, 2), land.sizeFor(1080, 2400))
    }

    @Test
    fun `over the simple sun it is the picture of the stills`() {
        val width = 90
        val height = 200
        for (style in LandscapeStyle.entries) {
            val light = sea.copy(extendedEffects = sea.extendedEffects.copy(sunLandscapeStyle = style))
            val landscape = requireNotNull(StillLandscape.of(light))
            val size = landscape.sizeFor(width, height)
            listOf(24, 72, 108).forEach { step ->
                val progress = step / StillLandscape.STEPS.toFloat()
                fun picture(light: ScreenLight) = IntArray(width * height).also { ExtendedSunScene(light).fill(it, width, height, progress) }
                val whole = picture(light)
                val sun = picture(ScreenLight())
                val layer = landscape.picture(step, size)
                for (index in whole.indices) {
                    val row = index / width - (height - size.rows)
                    val over = if (row < 0) 0 else layer[row * width + index % width]
                    val alpha = (over ushr 24) / 255f
                    val mixed = channels(over).zip(channels(sun[index])) { top, below -> below + (top - below) * alpha }
                    assertTrue("$style $step $index", channels(whole[index]).zip(mixed).all { (a, b) -> abs(a - b) <= 2 })
                }
            }
        }
    }

    /** The screen fades between two steps, so what matters is that none of them is a jump. */
    @Test
    fun `from one step to the next the light changes only a little`() {
        val size = land.sizeFor(90, 200)
        val pictures = (0..StillLandscape.STEPS).map { land.picture(it, size) }

        pictures.zipWithNext().forEachIndexed { step, (first, second) ->
            val mean = first.indices.sumOf { shades(first[it], second[it]) }.toDouble() / first.size
            assertTrue("$step: $mean", mean < 5)
            // The shape stays.
            assertTrue("$step", first.indices.all { first[it] ushr 24 == second[it] ushr 24 })
        }
    }

    @Test
    fun `the steps lead through the whole sunrise`() {
        assertEquals(0, StillLandscape.stepAt(0f))
        assertEquals(60, StillLandscape.stepAt(0.501f))
        assertEquals(StillLandscape.STEPS - 1, StillLandscape.stepAt(1f))
    }

    @Test
    fun `a picture nobody waits for any more stops early`() {
        var rows = 0
        assertThrows(IllegalStateException::class.java) {
            land.picture(1, land.sizeFor(90, 200)) { check(++rows < 3) }
        }
        assertEquals(3, rows)
    }
}
