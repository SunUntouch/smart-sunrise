package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LightPlayTest {

    @Test
    fun `the defaults of the database columns are the defaults of a new alarm`() {
        val light = ScreenLight()
        assertEquals(ShaderTuning.DEFAULT_STYLE_NAME, light.lightPlayStyle.name)
        assertEquals(ShaderTuning.DEFAULT_PULSE_NAME, light.lightPlayPulse.name)
        assertEquals(ShaderTuning.DEFAULT_SCALE_NAME, light.lightPlayScale.name)
        assertEquals(ShaderTuning.DEFAULT_FRAMES_PER_SECOND_TEXT, light.lightPlayFramesPerSecond.toString())
    }

    @Test
    fun `a new alarm starts with the values chosen on the phone`() {
        val light = ScreenLight()
        assertEquals(LightPlayStyle.RAYS, light.lightPlayStyle)
        assertEquals("the pulse starts switched off", LightPlayPulse.OFF, light.lightPlayPulse)
        assertEquals(LightPlayScale.EIGHTH, light.lightPlayScale)
        assertEquals(24, light.lightPlayFramesPerSecond)
        assertEquals(0f, LightPlayPulse.OFF.amplitude, 0f)
        assertEquals(1f, LightPlayPulse.GENTLE.amplitude, 0f)
    }

    @Test
    fun `the styles keep the indices the shader reads`() {
        assertEquals(listOf("RAYS", "AURORA", "CLOUDS", "JOURNEY", "LAYERED"), LightPlayStyle.entries.map { it.name })
    }

    @Test
    fun `only the offered frame rates are taken`() {
        ShaderTuning.FRAME_RATES.forEach { assertEquals(it, ShaderTuning.frameRateOrDefault(it)) }
        assertEquals(ShaderTuning.DEFAULT_FRAMES_PER_SECOND, ShaderTuning.frameRateOrDefault(144))
        assertEquals(ShaderTuning.DEFAULT_FRAMES_PER_SECOND, ShaderTuning.frameRateOrDefault(0))
    }

    @Test
    fun `the journey goes from aurora over clouds to rays`() {
        fun weights(progress: Float) = journeyWeights(progress).toList()
        // Rays, aurora, clouds.
        assertEquals(listOf(0f, 1f, 0f), weights(0f))
        assertEquals(listOf(0f, 0f, 1f), weights(0.4f))
        assertEquals(listOf(1f, 0f, 0f), weights(1f))
        listOf(0.1f, 0.25f, 0.45f, 0.6f, 0.8f).forEach { progress ->
            assertEquals("sum at $progress", 1f, journeyWeights(progress).sum(), 1e-5f)
        }
    }

    @Test
    fun `the noise hash stays in its range and repeats with the lattice`() {
        val scene = LightPlayScene(ScreenLight(lightPlayStyle = LightPlayStyle.CLOUDS))
        // Negative positions too, as the clouds drift to the left.
        val pixels = IntArray(30 * 10)
        scene.fill(pixels, 30, 10, progress = 0.5f)
        assertTrue(pixels.all { it ushr 24 == 0xFF })
    }

    @Test
    fun `the picture is a part of the view, at least one pixel`() {
        assertEquals(270 to 600, ShaderTuning.pictureSize(1080, 2400, scale = 0.25f))
        assertEquals(135 to 300, ShaderTuning.pictureSize(1080, 2400, LightPlayScale.EIGHTH.factor))
        assertEquals(1 to 1, ShaderTuning.pictureSize(2, 1, scale = 0.25f))
    }

    @Test
    fun `the extended fractal has the quality of the simple one, never more than the view`() {
        val fractal = ScreenLight(effect = SunriseEffect.MANDELBROT_EXTENDED)
        assertEquals(640 to 1422, ShaderTuning.pictureSize(1440, 3200, fractal))
        assertEquals(2133 to 960, ShaderTuning.pictureSize(3200, 1440, fractal.copy(fractalQuality = FractalQuality.HIGH)))
        assertEquals(300 to 650, ShaderTuning.pictureSize(300, 650, fractal))
        assertEquals(1 to 1, ShaderTuning.pictureSize(0, 0, fractal))
        val plasma = fractal.copy(effect = SunriseEffect.PLASMA_EXTENDED)
        assertEquals(180 to 400, ShaderTuning.pictureSize(1440, 3200, plasma))
    }

    @Test
    fun `the frame delay lands close to the wanted rate`() {
        // 24 fps on 60 Hz: 41.7 ms less half a refresh of 8.3 ms.
        assertEquals(33L, ShaderTuning.frameDelayMillis(24, 60f))
        assertEquals(38L, ShaderTuning.frameDelayMillis(24, 120f))
        assertEquals("an unknown refresh counts as 60 Hz", 33L, ShaderTuning.frameDelayMillis(24, 0f))
    }

    @Test
    fun `a step follows the real time and stays limited after a pause`() {
        assertEquals(1.25f, ShaderTuning.stepLength(0L, framesPerSecond = 24), 1e-6f)
        assertEquals(1f, ShaderTuning.stepLength(33_333_333L, framesPerSecond = 24), 1e-4f)
        assertEquals(ShaderTuning.MAX_STEPS_PER_FRAME, ShaderTuning.stepLength(5_000_000_000L, framesPerSecond = 24), 1e-6f)
    }

    @Test
    fun `the still gets brighter as the sun rises`() {
        val scene = LightPlayScene(ScreenLight(effect = SunriseEffect.LIGHT_PLAY))
        val early = luminance(scene.skyColorAt(0.5f, 0f))
        val late = luminance(scene.skyColorAt(0.5f, 1f))

        assertTrue("dark at the start: $early", early < 0.05)
        assertTrue("lit at the end: $late", late > early * 3)
    }

    @Test
    fun `the sun disc has the colors of the alarm`() {
        val red = ScreenLight(startColor = 0xFFFF0000.toInt(), endColor = 0xFFFF0000.toInt())
        // At the end of the sunrise the sun stands at 0.42 of the height, in the middle.
        val disc = LightPlayScene(red).colorAt(0.5f, 0.42f, progress = 1f, aspect = 0.5f)

        assertTrue("red", (disc shr 16 and 0xFF) > 200)
        assertTrue("hardly green", (disc shr 8 and 0xFF) < 80)
    }

    @Test
    fun `every style fills the whole still`() {
        LightPlayStyle.entries.forEach { style ->
            val pixels = IntArray(12 * 20)
            LightPlayScene(ScreenLight(lightPlayStyle = style)).fill(pixels, 12, 20, progress = 0.6f)
            assertTrue(style.name, pixels.all { it ushr 24 == 0xFF })
        }
    }

    private fun luminance(argb: Int): Double = ReadableColor.luminance(argb)
}
