package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.sqrt

/** The way of the extended fractal, and whether the distance to its orbit gives the right picture at any depth. */
class MandelbrotCourseTest {

    private val light = ScreenLight(effect = SunriseEffect.MANDELBROT_EXTENDED)

    private fun ScreenLight.withDepth(percent: Int) = copy(extendedEffects = ExtendedEffects(fractalDepthPercent = percent))

    /** Runs to [millis] in the steps of a slow display, from [from] on. */
    private fun MandelbrotCourse.run(millis: Long, from: Long = 0L) = apply {
        for (time in from..millis step 100L) advance(time)
    }

    /** The deepest level the course reaches at each of the first [places] places. */
    private fun deepest(light: ScreenLight, seed: Int, places: Int = 6): Map<MandelbrotPoint, Double> {
        val course = MandelbrotCourse(light, seed)
        val levels = LinkedHashMap<MandelbrotPoint, Double>()
        for (time in 0L until course.millisFor(places) step 1_000L) {
            course.advance(time)
            levels[course.target] = maxOf(levels[course.target] ?: 0.0, course.level)
        }
        return levels
    }

    @Test
    fun `at depth 0 it follows the zoom of the simple fractal`() {
        val zoom = MandelbrotZoom(seed = 3)
        val course = MandelbrotCourse(light.withDepth(0), seed = 3)

        // The middle of each picture of the simple zoom, over more than all places.
        for (time in 0L..40 * 20_000L step 1_000L) {
            course.advance(time)
            if (time % 20_000L != 10_000L) continue
            val view = zoom.viewAt((time / 20_000L).toInt())
            assertEquals(view.target, course.target)
            assertEquals(view.level + 0.5, course.level, 1e-6)
        }
    }

    @Test
    fun `the depth lets it go deeper, at most as deep as each place allows`() {
        (0..5).forEach { seed -> deepest(light.withDepth(0), seed).values.forEach { assertEquals(7.0, it, 0.1) } }
        deepest(light.withDepth(40), seed = 0).values.forEach { assertTrue("$it", it > 11.8 && it < 16.1) }
        deepest(light.withDepth(100), seed = 0).forEach { (target, level) -> assertEquals(target.deepestLevel.toDouble(), level, 0.1) }
    }

    /** Else a deep start of the simple fractal would end at once here. */
    @Test
    fun `it never stays shorter at a place than the simple fractal`() {
        val deep = light.copy(fractalStartLevel = 10, fractalJumps = 10)

        deepest(deep.withDepth(0), seed = 0).values.forEach { assertEquals(20.0, it, 0.1) }
        assertTrue(deepest(deep.withDepth(100), seed = 0).values.all { it > 19.9 })
    }

    @Test
    fun `it fades out before it leaves a place and in at the next one, without a step`() {
        val course = MandelbrotCourse(light.withDepth(0), seed = 1)
        assertEquals("the first place is there at once", 1f, course.contrast, 0f)
        val first = course.target
        var last = course.contrast
        for (time in 0L..120_000L step 50L) {
            course.advance(time)
            assertTrue("step at $time", abs(course.contrast - last) < 0.02f)
            last = course.contrast
            if (time == 100_000L) assertTrue(course.contrast < 0.001f)
        }
        assertNotEquals(first, course.target)
        assertEquals(1f, course.contrast, 0f)
    }

    @Test
    fun `without animations the picture stands still and is clear`() {
        val course = MandelbrotCourse(light.copy(fractalRotation = true), seed = 1)
        repeat(100) { course.advance(0L) }

        assertEquals(2.0, course.level, 0.0)
        assertEquals(1f, course.contrast, 0f)
        assertEquals(0f, course.angle, 0f)
    }

    @Test
    fun `a pause and a clock set back do not make it jump`() {
        val course = MandelbrotCourse(light, seed = 1).run(5_000L)
        val before = course.level
        course.advance(9_000_000L)
        course.advance(100L)

        assertTrue(course.level - before < 0.06)
        assertTrue(course.level >= before)
    }

    @Test
    fun `it turns once in three minutes, only when asked to`() {
        assertEquals(0f, MandelbrotCourse(light, seed = 1).run(45_000L).angle, 0f)
        assertEquals((Math.PI / 2).toFloat(), MandelbrotCourse(light.copy(fractalRotation = true), seed = 1).run(45_000L).angle, 1e-3f)
    }

    @Test
    fun `values out of range in the database do no harm`() {
        val broken = light.copy(fractalJumps = 0, fractalStartLevel = -3, fractalSpeedPercent = 0, fractalRingsPercent = 0)
        val course = MandelbrotCourse(broken, seed = 1).run(100_000L)

        assertTrue(course.width.isFinite() && course.width > 0f)
        assertTrue(course.stepsPerRing.isFinite())
    }

    /**
     * Runs the loop of the shader in 32-bit floats and compares it with doubles. Pixels whose rings are too fine to see are
     * left out, as the shader takes their mean.
     */
    @Test
    fun `the distance to the orbit gives the right picture at every place and depth`() {
        (0 until 60).map { MandelbrotCourse(light, seed = it) }.distinctBy { it.target }.also { assertEquals(6, it.size) }
            .forEach { course ->
                (2..course.target.deepestLevel step 4).forEach { level -> checkPicture(course, level) }
                checkPicture(course, course.target.deepestLevel)
            }
    }

    private fun checkPicture(course: MandelbrotCourse, level: Int) {
        val pixel = 3.0 / (1L shl level) / 135
        var compared = 0
        for (row in -150..150 step 15) {
            for (column in -67..67 step 6) {
                val x = column * pixel
                val y = row * pixel
                val (exact, rings) = exactSteps(course.target.x + x, course.target.y + y, pixel) ?: continue
                if (rings > 0.5) continue
                compared++
                assertEquals("${course.target} level $level at $column, $row", exact, shaderSteps(course, x.toFloat(), y.toFloat()), 1.0)
            }
        }
        assertTrue("${course.target} level $level shows too little: $compared", compared > 60)
    }

    /** The steps with their fraction and the rings per pixel, or null for a point inside the set. */
    private fun exactSteps(x: Double, y: Double, pixel: Double): Pair<Double, Double>? {
        var real = 0.0
        var imaginary = 0.0
        var slopeReal = 0.0
        var slopeImaginary = 0.0
        for (step in 1..MandelbrotCourse.MAX_STEPS) {
            val nextSlope = 2 * (real * slopeReal - imaginary * slopeImaginary) + pixel
            slopeImaginary = 2 * (real * slopeImaginary + imaginary * slopeReal)
            slopeReal = nextSlope
            val next = real * real - imaginary * imaginary + x
            imaginary = 2 * real * imaginary + y
            real = next
            val square = real * real + imaginary * imaginary
            if (square > 256) {
                val slope = hypot(slopeReal, slopeImaginary)
                return smooth(step, square) to slope / (sqrt(square) * ln(square) / 2 * ln(2.0)) / 24
            }
        }
        return null
    }

    private fun shaderSteps(course: MandelbrotCourse, x: Float, y: Float): Double {
        val orbit = course.orbit
        var index = 0
        var referenceX = 0f
        var referenceY = 0f
        var deltaX = 0f
        var deltaY = 0f
        var zX = 0f
        var zY = 0f
        for (step in 1..MandelbrotCourse.MAX_STEPS) {
            val sumX = referenceX + zX
            val sumY = referenceY + zY
            val nextDelta = sumX * deltaX - sumY * deltaY + x
            deltaY = sumX * deltaY + sumY * deltaX + y
            deltaX = nextDelta
            index++
            referenceX = orbit[2 * index]
            referenceY = orbit[2 * index + 1]
            zX = referenceX + deltaX
            zY = referenceY + deltaY
            val square = zX * zX + zY * zY
            if (square > 256f) return smooth(step, square.toDouble())
            if (square < deltaX * deltaX + deltaY * deltaY || index == course.orbitLength - 1) {
                deltaX = zX
                deltaY = zY
                index = 0
                referenceX = 0f
                referenceY = 0f
            }
        }
        return Double.NaN
    }

    private fun smooth(step: Int, square: Double) = step + 1 - ln(ln(square) / 2 / ln(2.0)) / ln(2.0)
}
