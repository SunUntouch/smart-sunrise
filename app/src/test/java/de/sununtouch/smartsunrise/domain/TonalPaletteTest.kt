package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TonalPaletteTest {

    private val seeds = listOf(
        0xFFFF8C00, 0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF, 0xFF0000FF, 0xFFFF00FF,
        0xFFFFFFFF, 0xFF000000, 0xFF808080, 0xFF7B1FA2, 0xFF8B0000, 0xFFFFF3E0,
    ).map { it.toInt() }

    /** The pairs of tones that the theme puts on top of each other, in its light and dark form. */
    private val pairs = listOf(40 to 100, 90 to 10, 80 to 20, 30 to 90, 98 to 10, 94 to 10, 88 to 10, 88 to 30, 8 to 90, 22 to 90, 90 to 30)

    @Test
    fun `text stays readable on every shade of every color`() {
        seeds.forEach { seed ->
            val set = TonalPalette.Set(seed)
            listOf(set.primary, set.secondary, set.tertiary, set.neutral, set.neutralVariant).forEach { palette ->
                pairs.forEach { (background, content) ->
                    val contrast = ReadableColor.contrast(palette.tone(background), palette.tone(content))
                    assertTrue("seed ${seed.toUInt().toString(16)} $background/$content: $contrast", contrast >= 4.5)
                }
            }
        }
    }

    @Test
    fun `higher tones are lighter`() {
        seeds.forEach { seed ->
            val palette = TonalPalette.Set(seed).primary
            val contrasts = listOf(10, 30, 50, 70, 90).map { ReadableColor.contrast(palette.tone(it), 0xFF000000.toInt()) }

            assertEquals(contrasts.sorted(), contrasts)
        }
    }

    @Test
    fun `the ends of the scale are black and white`() {
        val palette = TonalPalette.Set(0xFFFF8C00.toInt()).primary

        assertEquals(0xFF000000.toInt(), palette.tone(0))
        assertEquals(0xFFFFFFFF.toInt(), palette.tone(100))
    }

    @Test
    fun `the primary shades keep the character of the color`() {
        val blue = TonalPalette.Set(0xFF0000FF.toInt()).primary.tone(40)

        assertTrue((blue and 0xFF) > (blue shr 16 and 0xFF))
        assertTrue((blue and 0xFF) > (blue shr 8 and 0xFF))
    }

    @Test
    fun `a gray color gives gray shades`() {
        val shade = TonalPalette.Set(0xFF808080.toInt()).primary.tone(50)

        assertEquals(shade shr 16 and 0xFF, shade and 0xFF)
    }
}
