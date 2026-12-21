package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LightPlayTest {

    @Test
    fun `the default style of the database column is the default of a new alarm`() {
        assertEquals(ShaderTuning.DEFAULT_STYLE.name, ShaderTuning.DEFAULT_STYLE_NAME)
        assertEquals(ShaderTuning.DEFAULT_STYLE, ScreenLight().lightPlayStyle)
        assertEquals("the pulse starts switched off", false, ScreenLight().lightPlayPulse)
    }

    @Test
    fun `the styles keep the indices the shader reads`() {
        assertEquals(listOf("RAYS", "AURORA", "CLOUDS"), LightPlayStyle.entries.map { it.name })
    }

    @Test
    fun `the picture is a part of the view, at least one pixel`() {
        assertEquals(270 to 600, ShaderTuning.pictureSize(1080, 2400, scale = 0.25f))
        assertEquals(1 to 1, ShaderTuning.pictureSize(2, 1, scale = 0.25f))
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
        assertEquals(1.25f, ShaderTuning.stepLength(null, framesPerSecond = 24), 1e-6f)
        assertEquals(1f, ShaderTuning.stepLength(33_333_333L), 1e-4f)
        assertEquals(ShaderTuning.MAX_STEPS_PER_FRAME, ShaderTuning.stepLength(5_000_000_000L), 1e-6f)
    }

    @Test
    fun `the still gets brighter as the sun rises`() {
        val scene = LightPlayScene(ScreenLight(effect = SunriseEffect.LIGHT_PLAY))
        val early = luminance(scene.typicalColorAt(0f))
        val late = luminance(scene.typicalColorAt(1f))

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
