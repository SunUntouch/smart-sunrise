package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import kotlin.math.hypot
import kotlin.random.Random

class AlarmScreenLookTest {

    private val lights = listOf(
        "default" to ScreenLight(),
        "warm" to ScreenLight(startColor = 0xFFFF9A3C.toInt(), endColor = 0xFFFFE7A8.toInt()),
        "pure red" to ScreenLight(startColor = 0xFFFF0000.toInt(), endColor = 0xFFFF0000.toInt()),
        "mid grey" to ScreenLight(startColor = 0xFF777777.toInt(), endColor = 0xFF767676.toInt()),
        "violet to blue" to ScreenLight(startColor = 0xFFB8368F.toInt(), endColor = 0xFF5FA0FF.toInt()),
        "white" to ScreenLight(startColor = 0xFFFFFFFF.toInt(), endColor = 0xFFFFFFFF.toInt(), fadeBetweenColors = false),
    )

    /** Checks the limits of AL1 for one pair of backgrounds. */
    private fun assertLimits(textBehind: Int, buttonBehind: Int, where: String) {
        val colors = AlarmScreenColors.of(textBehind, buttonBehind)
        val text = listOf(textBehind)
        val buttons = listOf(buttonBehind)
        assertTrue("time at $where", ContrastRule.worstContrast(colors.time, text) >= ContrastRule.TEXT)
        assertTrue("date, name and status at $where", ContrastRule.isReadableText(colors.secondary, text))
        assertTrue("Stop fill at $where", ContrastRule.isVisibleGraphic(colors.stopFill, buttons))
        assertTrue("outline at $where", ContrastRule.isVisibleGraphic(colors.outline, buttons))
        // The text on the filled Stop is the light behind it, so it stands out from the fill as much as the fill does.
        assertTrue("text on Stop at $where", ReadableColor.contrast(colors.stopText, colors.stopFill) >= ContrastRule.GRAPHIC)
    }

    @Test
    fun `the plain light keeps the limits over the whole light phase`() {
        val start = Instant.parse("2026-12-16T05:00:00Z")
        val end = start.plus(Duration.ofMinutes(30))
        for ((name, light) in lights) {
            val timeline = SunriseTimeline(light, start, end, brightnessSteps = 100)
            for (percent in 0..100) {
                val color = timeline.frameAt(start.plusMillis(Duration.ofMinutes(30).toMillis() * percent / 100)).color
                assertLimits(color, color, "$name $percent %")
            }
        }
    }

    @Test
    fun `the rising sun keeps the limits behind the texts and the buttons over the whole light phase`() {
        val width = 1080f
        val height = 2340f
        for ((name, light) in lights) {
            val scene = SunScene(light)
            for (percent in 0..100) {
                val frame = scene.frameAt(percent / 100f, width, height)
                for (flat in listOf(0f, 1f)) {
                    val flatFrame = scene.frameAt(percent / 100f, width, height, flat)
                    assertLimits(
                        scene.skyColorAt(flatFrame, width / 2, height * 0.2f),
                        scene.skyColorAt(flatFrame, width / 2, height * 0.85f),
                        "$name sun $percent % flat $flat",
                    )
                }
                assertLimits(
                    scene.skyColorAt(frame, width * 0.25f, height / 2),
                    scene.skyColorAt(frame, width * 0.75f, height / 2),
                    "$name sun landscape $percent %",
                )
            }
        }
    }

    @Test
    fun `the waves keep the limits wherever a valley or a crest passes`() {
        for ((name, light) in lights) {
            val palette = WavePalette(light.copy(effect = SunriseEffect.PLASMA))
            for (percent in 0..100) {
                val progress = percent / 100f
                val behind = palette.colorsAt(progress)
                val typical = palette.typicalColorAt(progress)
                val colors = AlarmScreenColors.of(behind, behind, typical, typical)
                // Finer than the steps of colorsAt, so that a color between two of them counts as well.
                for (step in 0..200) {
                    val wave = palette.colorAt(step / 200f, progress)
                    fun veiled(scrim: Int, alpha: Float) = listOf(ContrastRule.composite(scrim, alpha.toDouble(), wave))
                    val texts = veiled(colors.textScrim, colors.textScrimAlpha)
                    val buttons = veiled(colors.buttonScrim, colors.buttonScrimAlpha)
                    val where = "$name $percent % at wave $step"
                    assertTrue("time at $where", ContrastRule.worstContrast(colors.time, texts) >= ContrastRule.TEXT)
                    assertTrue("texts at $where", ContrastRule.worstContrast(colors.secondary, texts) >= ContrastRule.TEXT)
                    assertTrue("outline at $where", ContrastRule.worstContrast(colors.outline, buttons) >= ContrastRule.GRAPHIC)
                }
            }
        }
    }

    @Test
    fun `the light play keeps the limits wherever its light and its sun pass`() {
        val texts = Box(60f, 60f, 300f, 230f)
        val buttons = Box(24f, 560f, 336f, 756f)
        for ((name, light) in lights) for (style in LightPlayStyle.entries) {
            val scene = LightPlayScene(light.copy(effect = SunriseEffect.LIGHT_PLAY, lightPlayStyle = style))
            for (percent in 0..100 step 4) {
                val progress = percent / 100f
                fun behind(box: Box) = scene.colorsBehind(progress, 360f, 780f, box.left, box.top, box.right, box.bottom)
                fun sky(box: Box) = scene.skyColorAt(1f - (box.top + box.bottom) / 2 / 780f, progress)
                val colors = AlarmScreenColors.of(behind(texts), behind(buttons), sky(texts), sky(buttons))
                fun assertReadable(box: Box, content: Int, scrim: Int, alpha: Float, limit: Double) {
                    var y = box.top
                    while (y <= box.bottom) {
                        var x = box.left
                        while (x <= box.right) {
                            val pixel = scene.colorAt(x / 360f, 1f - y / 780f, progress, 360f / 780f)
                            val veiled = listOf(ContrastRule.composite(scrim, alpha.toDouble(), pixel))
                            assertTrue("$name $style $percent % at $x, $y", ContrastRule.worstContrast(content, veiled) >= limit)
                            x += 12f
                        }
                        y += 7f
                    }
                }
                assertReadable(texts, colors.time, colors.textScrim, colors.textScrimAlpha, ContrastRule.TEXT)
                assertReadable(texts, colors.secondary, colors.textScrim, colors.textScrimAlpha, ContrastRule.TEXT)
                assertReadable(buttons, colors.outline, colors.buttonScrim, colors.buttonScrimAlpha, ContrastRule.GRAPHIC)
            }
        }
    }

    @Test
    fun `the light play stays dim at night with its sun behind the buttons`() {
        val scene = LightPlayScene(ScreenLight(effect = SunriseEffect.LIGHT_PLAY, lightPlayStyle = LightPlayStyle.RAYS))
        val texts = scene.colorsBehind(0f, 360f, 780f, 40f, 76f, 320f, 230f)
        val buttons = scene.colorsBehind(0f, 360f, 780f, 24f, 660f, 336f, 756f)
        val sky = scene.skyColorAt(0.5f, 0f)
        assertTrue("the sun is behind the buttons", buttons.any { ReadableColor.luminance(it) > AlarmScreenColors.NIGHT_LUMINANCE })
        val colors = AlarmScreenColors.of(texts, buttons, sky, sky, nightBackgrounds = texts + sky)
        assertTrue("the clock is dimmed", ReadableColor.luminance(colors.time) < 0.6)
        assertTrue(ContrastRule.worstContrast(colors.time, texts.toList()) >= ContrastRule.TEXT)
        // The outline keeps its limit in front of the sun as well, on the veil it gets.
        val behind = buttons.map { ContrastRule.composite(colors.buttonScrim, colors.buttonScrimAlpha.toDouble(), it) }
        assertTrue(ContrastRule.worstContrast(colors.outline, behind) >= ContrastRule.GRAPHIC)
    }

    @Test
    fun `any color keeps the limits`() {
        val random = Random(55)
        repeat(5_000) {
            val text = random.nextInt() or 0xFF000000.toInt()
            val button = if (it % 2 == 0) text else random.nextInt() or 0xFF000000.toInt()
            assertLimits(text, button, "#%08X / #%08X".format(text, button))
        }
        for (grey in 0..255) {
            val color = 0xFF000000.toInt() or (grey shl 16) or (grey shl 8) or grey
            assertLimits(color, color, "grey $grey")
        }
    }

    /** The color the screen shows at a point: the sky, with the sun disc drawn over it as SunSceneCanvas does. */
    private fun pixelAt(scene: SunScene, frame: SunFrame, x: Float, y: Float): Int {
        val sky = scene.skyColorAt(frame, x, y)
        val distance = hypot(x - frame.sunX, y - frame.sunY)
        if (distance >= frame.sunRadius) return sky
        val solid = 0.85f * frame.sunRadius
        val alpha = if (distance <= solid) 1.0 else ((frame.sunRadius - distance) / (frame.sunRadius - solid)).toDouble()
        return ReadableColor.mix(sky, frame.sunColor or BLACK, alpha)
    }

    /** A rectangle of a layout, in dp, which the test uses as pixels as well. */
    private data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float)

    /**
     * Checks every point of [texts] and [buttons] with the sun disc over the whole light phase: the time and the
     * outline on the veil they get must keep their limits against what is really behind them.
     */
    private fun assertLimitsWithDisc(light: ScreenLight, width: Float, height: Float, texts: Box, buttons: Box, where: String) {
        val scene = SunScene(light)
        for (percent in 0..100) {
            val frame = scene.frameAt(percent / 100f, width, height)
            fun behind(box: Box) = scene.colorsBehind(frame, box.left, box.top, box.right, box.bottom)
            fun sky(box: Box) = scene.skyColorAt(frame, (box.left + box.right) / 2, (box.top + box.bottom) / 2)
            val colors = AlarmScreenColors.of(behind(texts), behind(buttons), sky(texts), sky(buttons))
            fun points(box: Box) = sequence {
                var y = box.top
                while (y <= box.bottom) {
                    var x = box.left
                    while (x <= box.right) {
                        yield(x to y)
                        x += 4f
                    }
                    y += 4f
                }
            }
            for ((x, y) in points(texts)) {
                val seen = ContrastRule.composite(colors.textScrim, colors.textScrimAlpha.toDouble(), pixelAt(scene, frame, x, y))
                val contrast = ReadableColor.contrast(colors.time, seen)
                assertTrue("time at $where $percent % ($x, $y): $contrast", contrast >= ContrastRule.TEXT - 0.01)
            }
            for ((x, y) in points(buttons)) {
                val seen = ContrastRule.composite(colors.buttonScrim, colors.buttonScrimAlpha.toDouble(), pixelAt(scene, frame, x, y))
                val contrast = ReadableColor.contrast(colors.outline, seen)
                assertTrue("outline at $where $percent % ($x, $y): $contrast", contrast >= ContrastRule.GRAPHIC - 0.01)
                // The filled Stop is opaque: each point next to it stands out from its fill or from its edge.
                val pixel = pixelAt(scene, frame, x, y)
                val filled = maxOf(ReadableColor.contrast(colors.stopFill, pixel), ReadableColor.contrast(colors.stopEdge, pixel))
                assertTrue("filled Stop at $where $percent % ($x, $y): $filled", filled >= ContrastRule.GRAPHIC - 0.01)
            }
        }
    }

    @Test
    fun `the outlined Stop and the texts stay readable while the sun disc passes behind them`() {
        val portraitTexts = Box(40f, 76f, 320f, 330f)
        val portraitButtons = Box(24f, 660f, 336f, 756f)
        val landscapeTexts = Box(40f, 16f, 388f, 344f)
        val landscapeButtons = Box(412f, 132f, 760f, 228f)
        for ((name, light) in lights) {
            for (direction in SunDirection.entries) {
                for (size in listOf(20, 50, 100)) {
                    val sun = light.copy(sunDirection = direction, sunSizePercent = size)
                    assertLimitsWithDisc(sun, 360f, 780f, portraitTexts, portraitButtons, "$name $direction $size portrait")
                    assertLimitsWithDisc(sun, 800f, 360f, landscapeTexts, landscapeButtons, "$name $direction $size landscape")
                }
            }
        }
    }

    /** Without a landscape it is what the screen has always taken from the sky and the disc. */
    @Test
    fun `without a landscape the backdrop is the plain sun`() {
        for ((name, light) in lights) {
            val scene = SunScene(light)
            for (percent in 0..100 step 5) {
                for (flat in listOf(0f, 0.5f, 1f)) {
                    val frame = scene.frameAt(percent / 100f, 360f, 780f, flat)
                    val moment = SunBackdrop(light).at(percent / 100f, 360f, 780f, flat)
                    for (box in listOf(Box(40f, 76f, 320f, 330f), Box(24f, 660f, 336f, 756f))) {
                        assertEquals(
                            "$name $percent %",
                            scene.colorsBehind(frame, box.left, box.top, box.right, box.bottom),
                            moment.colorsBehind(box.left, box.top, box.right, box.bottom),
                        )
                        assertEquals(
                            "$name $percent %",
                            scene.skyColorAt(frame, (box.left + box.right) / 2, (box.top + box.bottom) / 2),
                            moment.typicalBehind(box.left, box.top, box.right, box.bottom),
                        )
                    }
                }
            }
        }
    }

    /** Checks every pixel of the still picture, drawn a quarter as large as the screen. */
    private fun assertLimitsWithLand(light: ScreenLight, width: Int, height: Int, texts: Box, buttons: Box, where: String) {
        val backdrop = SunBackdrop(light)
        val scene = ExtendedSunScene(light)
        val pixels = IntArray(width * height)
        // A little for the steps between which the colors behind are looked up, and for 8 bits per channel.
        val share = 0.99
        for (percent in 0..100 step 4) {
            scene.fill(pixels, width, height, percent / 100f)
            val moment = backdrop.at(percent / 100f, width.toFloat(), height.toFloat(), 0f)
            fun behind(box: Box) = moment.colorsBehind(box.left, box.top, box.right, box.bottom)
            fun typical(box: Box) = moment.typicalBehind(box.left, box.top, box.right, box.bottom)
            val colors = AlarmScreenColors.of(behind(texts), behind(buttons), typical(texts), typical(buttons))
            fun pixels(box: Box) = sequence {
                for (y in box.top.toInt() until box.bottom.toInt()) for (x in box.left.toInt() until box.right.toInt()) yield(pixels[y * width + x])
            }.toSet()
            for (pixel in pixels(texts)) {
                val seen = ContrastRule.composite(colors.textScrim, colors.textScrimAlpha.toDouble(), pixel)
                val contrast = ReadableColor.contrast(colors.time, seen)
                assertTrue("time at $where $percent %: $contrast", contrast >= ContrastRule.TEXT * share)
            }
            for (pixel in pixels(buttons)) {
                val seen = ContrastRule.composite(colors.buttonScrim, colors.buttonScrimAlpha.toDouble(), pixel)
                val contrast = ReadableColor.contrast(colors.outline, seen)
                assertTrue("outline at $where $percent %: $contrast", contrast >= ContrastRule.GRAPHIC * share)
                val filled = maxOf(ReadableColor.contrast(colors.stopFill, pixel), ReadableColor.contrast(colors.stopEdge, pixel))
                assertTrue("filled Stop at $where $percent %: $filled", filled >= ContrastRule.GRAPHIC * share)
            }
        }
    }

    @Test
    fun `the outlined Stop and the texts stay readable in front of a landscape`() {
        for (landscape in Landscape.AVAILABLE - Landscape.NONE) {
            for (style in LandscapeStyle.entries) {
                for ((name, light) in lights) {
                    for (landHeight in listOf(12, 29, 45)) {
                        for (effect in listOf(SunriseEffect.RISING_SUN, SunriseEffect.RISING_SUN_EXTENDED)) {
                            val sun = light.copy(
                                effect = effect,
                                // The rays are checked on their own, and here they would only hide the land.
                                extendedEffects = ExtendedEffects(
                                    sunRaysPercent = 0,
                                    sunLandscape = landscape,
                                    sunLandscapeStyle = style,
                                    sunLandscapeHeightPercent = landHeight,
                                ),
                                sunDirection = if (landHeight == 12) SunDirection.FROM_TOP else SunDirection.FROM_BOTTOM,
                            )
                            val where = "$landscape $style $landHeight $name $effect"
                            assertLimitsWithLand(sun, 90, 195, Box(10f, 19f, 80f, 83f), Box(6f, 165f, 84f, 189f), "$where portrait")
                            assertLimitsWithLand(sun, 200, 90, Box(10f, 4f, 97f, 86f), Box(103f, 33f, 190f, 57f), "$where landscape")
                        }
                    }
                }
            }
        }
    }

    @Test
    fun `the veil only comes where the disc needs it`() {
        val night = 0xFF0A0402.toInt()
        assertEquals(0f, AlarmScreenColors.of(night, night).buttonScrimAlpha)
        // A bright disc on a dark sky: neither black nor white reaches 3:1 against both.
        val colors = AlarmScreenColors.of(listOf(0xFF303030.toInt(), 0xFFF0E0D0.toInt()), listOf(0xFF303030.toInt(), 0xFFF0E0D0.toInt()), 0xFF303030.toInt(), 0xFF303030.toInt())
        assertTrue(colors.buttonScrimAlpha > 0f)
        assertTrue(colors.buttonScrimAlpha < 1f)
        assertEquals(WHITE, colors.outline)
    }

    @Test
    fun `the sun does not turn before the sensor knows the edge`() {
        val turn = SunTurn()
        // Opened while ringing on a screen the system shows in landscape, before the first reading.
        assertEquals(0, turn.update(knownEdge = null, displayTurns = 1, isRinging = true))
        // The first reading agrees with the system.
        assertEquals(0, turn.update(ScreenEdge.LEFT, displayTurns = 1, isRinging = true))
    }

    @Test
    fun `a flat phone in the light phase follows the last upright edge`() {
        val turn = SunTurn()
        assertEquals(0, turn.update(knownEdge = null, displayTurns = 0, isRinging = false))
        // Lying flat with auto-rotate off, last held with its left edge down.
        assertEquals(1, turn.update(ScreenEdge.LEFT, displayTurns = 0, isRinging = false))
    }

    @Test
    fun `the turn stays while ringing until the system turns the screen`() {
        val turn = SunTurn()
        assertEquals(1, turn.update(ScreenEdge.LEFT, displayTurns = 0, isRinging = false))
        // Picked up while ringing: the buttons stay where they are.
        assertEquals(1, turn.update(ScreenEdge.BOTTOM, displayTurns = 0, isRinging = true))
        // The system turns the screen: the content follows the phone until it stands upright on it.
        assertEquals(3, turn.update(ScreenEdge.BOTTOM, displayTurns = 1, isRinging = true))
        assertEquals(0, turn.update(ScreenEdge.LEFT, displayTurns = 1, isRinging = true))
        // And keeps that, also when the phone is turned over without the system turning the screen.
        assertEquals(0, turn.update(ScreenEdge.TOP, displayTurns = 1, isRinging = true))
        // A flip to the other landscape side is a new turn of the system.
        assertEquals(0, turn.update(ScreenEdge.RIGHT, displayTurns = 3, isRinging = true))
    }

    @Test
    fun `the turn comes back when the system turns the screen back while ringing`() {
        val turn = SunTurn()
        assertEquals(0, turn.update(ScreenEdge.BOTTOM, displayTurns = 0, isRinging = true))
        // The system turns the screen before the sensor has seen the phone turn.
        assertEquals(3, turn.update(ScreenEdge.BOTTOM, displayTurns = 1, isRinging = true))
        // And turns it back: the content stands upright again instead of staying sideways.
        assertEquals(0, turn.update(ScreenEdge.BOTTOM, displayTurns = 0, isRinging = true))
        // Then it keeps its turn again while the phone is picked up.
        assertEquals(0, turn.update(ScreenEdge.LEFT, displayTurns = 0, isRinging = true))
    }

    @Test
    fun `the first known edge is taken also while ringing`() {
        val turn = SunTurn()
        // Opened while ringing, auto-rotate off, the phone held on its side.
        assertEquals(0, turn.update(knownEdge = null, displayTurns = 0, isRinging = true))
        assertEquals(1, turn.update(ScreenEdge.LEFT, displayTurns = 0, isRinging = true))
        // From then on it keeps that turn.
        assertEquals(1, turn.update(ScreenEdge.BOTTOM, displayTurns = 0, isRinging = true))
    }

    @Test
    fun `content is plain black or white once the light is up`() {
        val dayColors = AlarmScreenColors.of(0xFFDDEEFF.toInt(), 0xFFDDEEFF.toInt())
        assertEquals(BLACK, dayColors.time)
        assertEquals(BLACK, dayColors.secondary)
        assertEquals(BLACK, dayColors.stopFill)
        assertEquals(BLACK, dayColors.outline)
        assertTrue(dayColors.darkStatusIcons)

        val red = AlarmScreenColors.of(0xFFA02000.toInt(), 0xFFA02000.toInt())
        assertEquals(WHITE, red.time)
        assertFalse(red.darkStatusIcons)
    }

    @Test
    fun `content is dimmed at night, but only down to its limit`() {
        val night = 0xFF0A0402.toInt()
        val colors = AlarmScreenColors.of(night, night)
        assertNotEquals(WHITE, colors.time)
        assertNotEquals(WHITE, colors.outline)
        assertTrue(ReadableColor.contrast(colors.time, night) >= AlarmScreenColors.NIGHT_TIME_CONTRAST)
        assertTrue(ReadableColor.contrast(colors.stopFill, night) >= AlarmScreenColors.NIGHT_FILL_CONTRAST)
        // One step dimmer would fall below the limit, so it is no dimmer than it may be.
        assertTrue(ReadableColor.contrast(colors.outline, night) < ContrastRule.GRAPHIC + 0.6)
        assertFalse(colors.darkStatusIcons)
    }

    @Test
    fun `Stop is an outline in the light phase and filled from the first ring on`() {
        assertFalse(isStopFilled(isRinging = false, status = RunStatusKind.LIGHT, hasRung = false))
        assertFalse(isStopFilled(isRinging = false, status = RunStatusKind.LIGHT_ENDED, hasRung = false))
        assertFalse(isStopFilled(isRinging = false, status = null, hasRung = false))
        assertTrue(isStopFilled(isRinging = true, status = null, hasRung = false))
        assertTrue(isStopFilled(isRinging = false, status = RunStatusKind.RINGING, hasRung = false))
        assertTrue(isStopFilled(isRinging = false, status = RunStatusKind.SNOOZED_WITH_LIGHT, hasRung = false))
        // The moment of a snooze in which the status is not known yet.
        assertTrue(isStopFilled(isRinging = false, status = null, hasRung = true))
    }

    @Test
    fun `a screen reader gets a sum instead of a task that needs sight or a gesture`() {
        for (kind in listOf(DismissTaskKind.SUN_DRAG, DismissTaskKind.MEMORY, DismissTaskKind.SHAKE)) {
            val task = DismissTask(kind, DismissTaskLevel.HARD, count = 3, sounds = true)
            val shown = task.forScreenReader(isScreenReaderOn = true)
            assertEquals(DismissTaskKind.MATH, shown.kind)
            assertEquals(DismissTaskLevel.HARD, shown.level)
            assertEquals(1, shown.count)
            assertEquals(task, task.forScreenReader(isScreenReaderOn = false))
        }
        val sums = DismissTask(DismissTaskKind.MATH, DismissTaskLevel.MEDIUM, count = 3)
        assertEquals(sums, sums.forScreenReader(isScreenReaderOn = true))
        val none = DismissTask()
        assertEquals(none, none.forScreenReader(isScreenReaderOn = true))
        assertFalse(none.forScreenReader(isScreenReaderOn = true).isEnabled)
    }

    private companion object {
        const val BLACK = 0xFF000000.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()
    }
}
