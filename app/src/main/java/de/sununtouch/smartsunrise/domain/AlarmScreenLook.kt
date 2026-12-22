package de.sununtouch.smartsunrise.domain

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * The colors of the alarm screen over the real light behind it (smart-sunrise#55, AL1). The background is never dimmed,
 * as it is the light that wakes. Instead, the content takes whichever of black and white stands out best against
 * everything behind it, the sky as well as the sun disc rising through it. Only at night, while all of that is still
 * dark, the content is mixed back towards the light, and only as far as its limit allows, so that it does not glare.
 *
 * Where what lies behind one element is so different that neither black nor white reaches the limit against all of it,
 * such as the sun disc and the sky or the valleys and crests of the plasma, the element gets the smallest possible veil
 * in the color of the sky behind it ([textScrim], [buttonScrim]), or in the typical color of the waves, so that it stays
 * readable while they pass.
 *
 * All colors are opaque ARGB.
 *
 * @property time The large clock: at least [ContrastRule.TEXT], at night at least [NIGHT_TIME_CONTRAST].
 * @property secondary Date, name and status: at least [ContrastRule.TEXT].
 * @property stopFill The fill of Stop once the alarm rings: at least [ContrastRule.GRAPHIC] against the sky behind the
 * buttons, at night at least [NIGHT_FILL_CONTRAST]. Its text takes [stopText].
 * @property stopEdge The 2 dp edge of the filled Stop: the fill itself, or the opposite of the fill where the sun disc
 * behind the buttons is too close to the fill, so that every point behind the button stands out from the fill or the
 * edge by at least [ContrastRule.GRAPHIC].
 * @property stopText The text on the filled Stop: the sky behind the buttons where that reads well on the fill, as in
 * the draft, and otherwise the opposite of the fill.
 * @property outline The 2 dp outlines of Stop in the light phase and of Snooze, and their text: at least
 * [ContrastRule.GRAPHIC] against everything behind the buttons, with the veil where needed.
 * @property textScrim The color of the veil behind the texts: the sky or the typical color of the waves behind them.
 * @property textScrimAlpha How opaque that veil is, 0 for none.
 * @property buttonScrim The color of the veil inside the outlined buttons, the sky behind them.
 * @property buttonScrimAlpha How opaque that veil is, 0 for none.
 * @property darkStatusIcons Whether the icons of the status bar have to be dark, as the light behind them is bright
 * (AL5).
 */
data class AlarmScreenColors(
    val time: Int,
    val secondary: Int,
    val stopFill: Int,
    val stopEdge: Int,
    val stopText: Int,
    val outline: Int,
    val darkStatusIcons: Boolean,
    val textScrim: Int = BLACK,
    val textScrimAlpha: Float = 0f,
    val buttonScrim: Int = BLACK,
    val buttonScrimAlpha: Float = 0f,
) {
    companion object {
        /** Below this luminance behind both texts and buttons, it counts as night and the content is dimmed. */
        const val NIGHT_LUMINANCE = 0.05

        /** Above this luminance behind the status bar, its icons turn dark. */
        const val DARK_ICONS_LUMINANCE = 0.18

        /** The clock keeps more than the text level at night, as it is what a sleepy eye looks for first. */
        const val NIGHT_TIME_CONTRAST = 7.0

        /** The fill of Stop keeps a little more than the level for graphics at night, as it carries its text. */
        const val NIGHT_FILL_CONTRAST = 3.5

        private const val BLACK = 0xFF000000.toInt()
        private const val WHITE = 0xFFFFFFFF.toInt()
        private const val DIM_STEPS = 40
        private const val SCRIM_STEPS = 40

        /** The colors for a light that is one plain color behind the texts and one behind the buttons. */
        fun of(textBackground: Int, buttonBackground: Int): AlarmScreenColors =
            of(listOf(textBackground), listOf(buttonBackground), textBackground, buttonBackground)

        /**
         * The colors for a light that shows [textBackgrounds] somewhere behind the clock, date, name and status, and
         * [buttonBackgrounds] behind the buttons, such as the sky and the sun disc. [textSky] and [buttonSky] are the sky
         * at the middle of each, which the veils take and which the status bar follows.
         *
         * @param nightBackgrounds The colors that have to be dark for the content to be dimmed.
         */
        fun of(
            textBackgrounds: Collection<Int>,
            buttonBackgrounds: Collection<Int>,
            textSky: Int,
            buttonSky: Int,
            nightBackgrounds: Collection<Int> = textBackgrounds + buttonBackgrounds + textSky + buttonSky,
        ): AlarmScreenColors {
            val textBehind = (textBackgrounds + textSky).map { it or BLACK }
            val buttonBehind = (buttonBackgrounds + buttonSky).map { it or BLACK }
            val textScrim = textSky or BLACK
            val buttonScrim = buttonSky or BLACK
            val isNight = nightBackgrounds.all { ReadableColor.luminance(it) < NIGHT_LUMINANCE }

            val text = readable(textBehind, textScrim, ContrastRule.TEXT)
            val outline = readable(buttonBehind, buttonScrim, ContrastRule.GRAPHIC)
            // The filled Stop is opaque, so only its edge stands against the light: it has to stand out from the sky.
            val fill = bestOfBlackAndWhite(buttonScrim)
            // Where the sun disc behind it is too close to the fill, the edge takes the opposite, so that the button
            // keeps its shape: the fill stands out from the sky, the edge from the disc.
            val stopEdge = if (ContrastRule.worstContrast(fill, buttonBehind) >= ContrastRule.GRAPHIC) null else opposite(fill)
            fun dimmed(content: Int, behind: List<Int>, scrim: Int, alpha: Float, target: Double) =
                if (isNight && alpha == 0f) dimTo(content, behind, scrim, target) else content
            val stopFill = dimmed(fill, buttonBehind, buttonScrim, 0f, NIGHT_FILL_CONTRAST)
            return AlarmScreenColors(
                time = dimmed(text.first, textBehind, textScrim, text.second, NIGHT_TIME_CONTRAST),
                secondary = dimmed(text.first, textBehind, textScrim, text.second, ContrastRule.TEXT),
                stopFill = stopFill,
                stopEdge = stopEdge ?: stopFill,
                stopText = buttonScrim.takeIf { ReadableColor.contrast(it, fill) >= ContrastRule.TEXT } ?: opposite(fill),
                outline = dimmed(outline.first, buttonBehind, buttonScrim, outline.second, ContrastRule.GRAPHIC),
                darkStatusIcons = ReadableColor.luminance(textScrim) > DARK_ICONS_LUMINANCE,
                textScrim = textScrim,
                textScrimAlpha = text.second,
                buttonScrim = buttonScrim,
                buttonScrimAlpha = outline.second,
            )
        }

        /** Black or white, whichever stands out more on [background]. A tie goes to white. */
        fun bestOfBlackAndWhite(background: Int): Int =
            if (ReadableColor.contrast(WHITE, background) >= ReadableColor.contrast(BLACK, background)) WHITE else BLACK

        /**
         * Black or white with the opacity of the veil in [scrim] it needs to reach [limit] against all [backgrounds].
         * Without a veil, the one that stands out more against the worst of them; with one, the one for [scrim], which
         * at full opacity reaches at least 4.58:1.
         */
        private fun readable(backgrounds: List<Int>, scrim: Int, limit: Double): Pair<Int, Float> {
            val plain = listOf(WHITE, BLACK).maxBy { ContrastRule.worstContrast(it, backgrounds) }
            if (ContrastRule.worstContrast(plain, backgrounds) >= limit) return plain to 0f
            val content = bestOfBlackAndWhite(scrim)
            for (step in 1..SCRIM_STEPS) {
                val alpha = step.toFloat() / SCRIM_STEPS
                // Checked a little below the opacity itself, as the screen draws it in 256 steps.
                val drawn = (alpha.toDouble() - 1.0 / 255).coerceAtLeast(0.0)
                val veiled = backgrounds.map { ContrastRule.composite(scrim, drawn, it) }
                if (ContrastRule.worstContrast(content, veiled) >= limit) return content to alpha
            }
            return content to 1f
        }

        private fun opposite(color: Int): Int = if (color == WHITE) BLACK else WHITE

        /**
         * Mixes [content] as far towards [towards] as possible while it still reaches [target] against all
         * [backgrounds], in steps of 1/[DIM_STEPS]. Content that does not reach [target] even at full strength stays.
         */
        private fun dimTo(content: Int, backgrounds: List<Int>, towards: Int, target: Double): Int {
            for (step in DIM_STEPS downTo 0) {
                val mixed = ReadableColor.mix(content, towards, step.toDouble() / DIM_STEPS)
                if (ContrastRule.worstContrast(mixed, backgrounds) >= target) return mixed
            }
            return content
        }
    }
}

private const val SKY_STEPS = 32

/**
 * The colors of the rising sun behind the rectangle from ([left], [top]) to ([right], [bottom]) in the coordinates of
 * [frame]: the sky at the nearest and the farthest point from the sun, at every stop of the sky and in small steps in
 * between, and the sun disc if it reaches into the rectangle. The sky only changes with the distance from the sun, so
 * these hold its brightest and its darkest color there; the steps catch a blend of two hues that is darker or brighter
 * than both of its ends.
 */
fun SunScene.colorsBehind(frame: SunFrame, left: Float, top: Float, right: Float, bottom: Float): List<Int> {
    val nearestX = frame.sunX.coerceIn(left, right)
    val nearestY = frame.sunY.coerceIn(top, bottom)
    val nearest = hypot(nearestX - frame.sunX, nearestY - frame.sunY)
    val farthest = hypot(max(frame.sunX - left, right - frame.sunX), max(frame.sunY - top, bottom - frame.sunY))
    fun skyAt(distance: Float) = skyColorAt(frame, frame.sunX + distance, frame.sunY)
    return buildList {
        add(skyAt(nearest))
        add(skyAt(farthest))
        val glow = max(frame.glowRadius, 1f)
        frame.sky
            .filter { it.fraction * glow in nearest..min(farthest, glow) }
            .forEach { add(it.color) }
        val end = min(farthest, glow)
        if (end > nearest) {
            for (step in 1 until SKY_STEPS) add(skyAt(nearest + (end - nearest) * step / SKY_STEPS))
        }
        if (nearest < frame.sunRadius) add(frame.sunColor or 0xFF000000.toInt())
    }
}

/**
 * Whether Stop on the alarm screen is filled. In the light phase before the first ring it is only an outline, so that
 * it does not glare in a dark room; from the first ring on it is filled, also while snoozing, so that it never looks
 * disabled (smart-sunrise#55, AL1).
 *
 * @param isRinging Whether the alarm rings now.
 * @param status What the run does as its notification tells it, or null while that is still being set up.
 * @param hasRung Whether this screen has already seen the alarm ring, which bridges the moment of a snooze in which the
 * status is not known yet.
 */
fun isStopFilled(isRinging: Boolean, status: RunStatusKind?, hasRung: Boolean): Boolean =
    isRinging || hasRung || status == RunStatusKind.RINGING ||
        status == RunStatusKind.SNOOZED_WITH_LIGHT || status == RunStatusKind.SNOOZED

/** The tasks that need sight or a gesture, which a screen reader such as TalkBack cannot get through. */
val DismissTaskKind.needsSightOrGesture: Boolean
    get() = this == DismissTaskKind.SUN_DRAG || this == DismissTaskKind.MEMORY || this == DismissTaskKind.SHAKE

/**
 * The task the alarm screen asks for: with a screen reader on, a task that needs sight or a gesture is replaced by a
 * single sum of the same level, so that someone using TalkBack can still stop the alarm (smart-sunrise#59, A7). The
 * alarm itself keeps its task; this only changes what the screen shows.
 */
fun DismissTask.forScreenReader(isScreenReaderOn: Boolean): DismissTask =
    if (isScreenReaderOn && kind.needsSightOrGesture) copy(kind = DismissTaskKind.MATH, count = 1) else this
