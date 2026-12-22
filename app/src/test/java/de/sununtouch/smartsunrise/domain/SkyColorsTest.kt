package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SkyColorsTest {

    private val samples = listOf(
        0xFFE03000, 0xFFDDEEFF, 0xFFFF9A3C, 0xFFFFE7A8, 0xFFB8368F, 0xFF5FA0FF,
        0xFFFFFFFF, 0xFF000000, 0xFFFFFF00, 0xFF00FF00, 0xFF0000FF, 0xFF808080,
    ).map { it.toInt() }

    @Test
    fun `dark limit keeps every color at most 16 percent luminance`() {
        samples.forEach { color ->
            val limited = SkyColors.limit(color, dark = true)
            assertTrue("%08X".format(color), ReadableColor.luminance(limited) <= SkyColors.DARK_MAX_LUMINANCE)
        }
    }

    @Test
    fun `light limit keeps every color at least 55 percent luminance`() {
        samples.forEach { color ->
            val limited = SkyColors.limit(color, dark = false)
            assertTrue("%08X".format(color), ReadableColor.luminance(limited) >= SkyColors.LIGHT_MIN_LUMINANCE)
        }
    }

    @Test
    fun `a color within the limit stays as it is`() {
        val darkRed = 0xFF601000.toInt()
        assertEquals(darkRed, SkyColors.limit(darkRed, dark = true))
        val paleBlue = 0xFFDDEEFF.toInt()
        assertEquals(paleBlue, SkyColors.limit(paleBlue, dark = false))
    }

    @Test
    fun `the limit mixes only as much as needed`() {
        // Just past the limit: a bright color lands close to it instead of far below.
        val limited = SkyColors.limit(0xFFE03000.toInt(), dark = true)
        assertTrue(ReadableColor.luminance(limited) > SkyColors.DARK_MAX_LUMINANCE - 0.01)
    }

    @Test
    fun `the limit ignores the alpha of the input`() {
        val transparent = 0x00E03000
        assertEquals(SkyColors.limit(0xFFE03000.toInt(), dark = true), SkyColors.limit(transparent, dark = true))
    }

    @Test
    fun `the sky keeps start and horizon within the limit`() {
        listOf(true, false).forEach { dark ->
            val surface = if (dark) 0xFF1A1215.toInt() else 0xFFFFF8F6.toInt()
            val sky = SkyColors.of(0xFFE03000.toInt(), 0xFFDDEEFF.toInt(), surface, dark)
            listOf(sky.start, sky.horizon).forEach {
                val luminance = ReadableColor.luminance(it)
                val isWithin = if (dark) {
                    luminance <= SkyColors.DARK_MAX_LUMINANCE
                } else {
                    luminance >= SkyColors.LIGHT_MIN_LUMINANCE
                }
                assertTrue(isWithin)
            }
        }
    }

    @Test
    fun `the dark sun disc does not glare`() {
        val sky = SkyColors.of(0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFF1A1215.toInt(), dark = true)
        assertTrue(ReadableColor.luminance(sky.disc) <= SkyColors.DARK_DISC_MAX_LUMINANCE)
    }

    @Test
    fun `light text on the upper dark sky reaches the text contrast`() {
        // The text color of the dark theme over the brightest possible colors. Text sits in the upper part of the sky.
        val sky = SkyColors.of(0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFF1A1215.toInt(), dark = true)
        val onSurface = 0xFFF1E0DA.toInt()
        assertTrue(ContrastRule.isReadableText(onSurface, listOf(sky.twilight, sky.middle)))
        // At the horizon, 16 % luminance still leaves enough for icons and outlines (about 3.9:1).
        assertTrue(ContrastRule.isVisibleGraphic(onSurface, listOf(sky.horizon, sky.start)))
    }

    @Test
    fun `dark text on the light sky reaches the text contrast`() {
        val sky = SkyColors.of(0xFF000000.toInt(), 0xFF000080.toInt(), 0xFFFFF8F6.toInt(), dark = false)
        val onSurface = 0xFF231918.toInt()
        assertTrue(ContrastRule.isReadableText(onSurface, listOf(sky.twilight, sky.middle, sky.horizon)))
    }

    @Test
    fun `the content color reaches the text contrast at the brightest point of every sky`() {
        val darkSurface = 0xFF1A1215.toInt()
        val lightSurface = 0xFFFFF8F6.toInt()
        samples.forEach { start ->
            samples.forEach { end ->
                val darkSky = SkyColors.of(start, end, darkSurface, dark = true)
                val darkText = SkyColors.contentColor(darkSky, 0xFFF1E0DA.toInt(), dark = true)
                assertTrue(ReadableColor.contrast(darkText, darkSky.horizon) >= ContrastRule.TEXT)
                assertTrue(ContrastRule.isReadableText(darkText, listOf(darkSky.twilight, darkSky.start, darkSky.low)))

                val lightSky = SkyColors.of(start, end, lightSurface, dark = false)
                val lightText = SkyColors.contentColor(lightSky, 0xFF231918.toInt(), dark = false)
                val lightStops = listOf(lightSky.twilight, lightSky.start, lightSky.horizon)
                assertTrue(ContrastRule.isReadableText(lightText, lightStops))
            }
        }
    }

    @Test
    fun `the text color of the theme stays where it is readable`() {
        val sky = SkyColors.of(0xFF300800.toInt(), 0xFF300800.toInt(), 0xFF1A1215.toInt(), dark = true)
        val onSurface = 0xFFF1E0DA.toInt()
        assertEquals(onSurface, SkyColors.contentColor(sky, onSurface, dark = true))
    }

    @Test
    fun `the dimmed text color gives way to white on a bright dark sky`() {
        val sky = SkyColors.of(0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFF1A1215.toInt(), dark = true)
        assertEquals(0xFFFFFFFF.toInt(), SkyColors.contentColor(sky, 0xFFD4BFB8.toInt(), dark = true))
    }

    @Test
    fun `the status bar icons stay readable on the horizon band`() {
        // The overview draws the sky behind the status bar (Ü1, S4). Its icons follow the theme: white in the dark one,
        // near black in the light one, and need the 3:1 of a graphic against every color of the sky there.
        val lightIcons = 0xFFFFFFFF.toInt()
        val darkIcons = 0xFF1F1F1F.toInt()
        listOf(true, false).forEach { dark ->
            val surface = if (dark) 0xFF1A1215.toInt() else 0xFFFFF8F6.toInt()
            val icons = if (dark) lightIcons else darkIcons
            samples.forEach { start ->
                samples.forEach { end ->
                    val sky = SkyColors.of(start, end, surface, dark)
                    // Plasma and fractal fill the band, in the limited alarm colors.
                    val behind = listOf(sky.twilight, sky.middle, sky.start, sky.horizon, sky.low) +
                        listOf(start, end).map { SkyColors.limit(it, dark) }
                    behind.forEach { color ->
                        val contrast = ReadableColor.contrast(icons, color)
                        assertTrue("%08X on %08X: %.2f".format(icons, color, contrast), contrast >= ContrastRule.GRAPHIC)
                    }
                }
            }
        }
    }

    @Test
    fun `a limited picture keeps the order of its brightness`() {
        val picture = intArrayOf(0xFF201008.toInt(), 0xFFA08070.toInt(), 0xFFF0D0C0.toInt(), 0xFFFFFFFF.toInt())
        for (dark in listOf(true, false)) {
            val limited = picture.copyOf().also { SkyColors.limitPicture(it, dark) }
            val luminances = limited.map { ReadableColor.luminance(it) }
            assertTrue("dark $dark: $luminances", luminances.zipWithNext().all { (first, second) -> first < second })
            if (dark) {
                assertTrue(luminances.last() <= SkyColors.DARK_MAX_LUMINANCE)
            } else {
                assertTrue(luminances.first() >= SkyColors.LIGHT_MIN_LUMINANCE)
            }
        }
    }

    @Test
    fun `a picture within the limit stays as it is`() {
        val picture = intArrayOf(0xFF201008.toInt(), 0xFF302010.toInt())
        assertArrayEquals(picture, picture.copyOf().also { SkyColors.limitPicture(it, dark = true) })
    }
}
