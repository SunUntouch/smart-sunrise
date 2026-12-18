package de.sununtouch.smartsunrise.ui.games

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.toArgb
import de.sununtouch.smartsunrise.domain.MiniGame
import de.sununtouch.smartsunrise.domain.ReadableColor
import de.sununtouch.smartsunrise.ui.theme.AppTheme
import kotlin.math.min

/**
 * The two colors of the world of a game, the top and the bottom of its vertical gradient, from the picture of the game
 * in the design draft. The playing fields look the same in light and dark, as the world of a game has its own colors.
 */
@Immutable
internal data class GameColors(val top: Color, val bottom: Color) {

    /** The background of the field: from [top] at the top to [bottom] at the bottom. */
    val brush: Brush get() = Brush.verticalGradient(listOf(top, bottom))
}

/** The gradient of [game], for its picture in the overview and the background of its field. */
internal fun gameColors(game: MiniGame): GameColors = when (game) {
    MiniGame.SUN_HOPPER -> GameColors(Color(0xFF1B1C4A), Color(0xFFFF8A5C))
    MiniGame.SNOOZE_HUNT -> GameColors(Color(0xFF3A1C55), Color(0xFFE0567A))
    MiniGame.EARLY_BIRD -> GameColors(Color(0xFF0F5A66), Color(0xFF9FE0A0))
    MiniGame.ROOSTER_DUEL -> GameColors(Color(0xFF6A1D2B), Color(0xFFFFB35C))
    MiniGame.SUN_2048 -> GameColors(Color(0xFF241A4A), Color(0xFFFFD25A))
    MiniGame.TIME_SENSE -> GameColors(Color(0xFF12324F), Color(0xFF66C4FF))
    MiniGame.STAR_SIGNS -> GameColors(Color(0xFF05061A), Color(0xFF4A4FA0))
    MiniGame.SHEEP_COUNT -> GameColors(Color(0xFF2C3A6E), Color(0xFFB9C6FF))
    MiniGame.LIGHT_BEAM -> GameColors(Color(0xFF2A0F3A), Color(0xFFFFD9A0))
    // The trainings are not in the draft; their pairs follow the same idea, a night color above a warm or light one.
    MiniGame.TRAIN_MATH -> GameColors(Color(0xFF20284F), Color(0xFFFF9E6B))
    MiniGame.TRAIN_SUN -> GameColors(Color(0xFF3A1F4F), Color(0xFFFFC46B))
    MiniGame.TRAIN_MEMORY -> GameColors(Color(0xFF0F3D4A), Color(0xFF7FE0D0))
    MiniGame.TRAIN_SHAKE -> GameColors(Color(0xFF2B1D4A), Color(0xFFC9A0FF))
}

/**
 * The fixed colors of the things in the games. A thing that moves over a whole gradient, from its dark top to its
 * light bottom, has a light [ObjectColors.fill] and a dark [ObjectColors.rim] (or the other way round), so that one of
 * them stands out against every part of the field.
 */
internal object GamePalette {
    /** The text on a field stands on a small plate in the top color of the game, see [FieldLabel]. */
    val FIELD_TEXT = Color.White

    val HOPPER_DAY_TOP = Color(0xFF3D6FB6)
    val HOPPER_SUN = ObjectColors(Color(0xFFFFD25A), Color(0xFF7A3A00))
    val HOPPER_CLOUD = ObjectColors(Color(0xFFF4F6FA), Color(0xFF1B1C4A))

    /** The sunlit underside of a cloud, the end of its own soft gradient. */
    val HOPPER_CLOUD_LIT = Color(0xFFFFE3D6)

    val HUNT_RIM = Color(0xFF1E0D2E)
    val HUNT_CLOCK = ObjectColors(Color(0xFFFFD9A0), HUNT_RIM)
    val HUNT_WARNING = ObjectColors(Color(0xFFFF5A5A), HUNT_RIM)
    val HUNT_GOLDEN = ObjectColors(Color(0xFFFFC93C), HUNT_RIM)
    val HUNT_CAT = ObjectColors(Color(0xFFF2E6D8), HUNT_RIM)

    val BIRD_RIM = Color(0xFF0B2A30)
    val BIRD = ObjectColors(Color(0xFFFFC93C), BIRD_RIM)
    val BIRD_WORM = ObjectColors(Color(0xFFE88FA0), BIRD_RIM)
    val BIRD_BIG_WORM = ObjectColors(Color(0xFFFFC93C), BIRD_RIM)
    val BIRD_CLOCK = ObjectColors(Color(0xFFFF7A7A), BIRD_RIM)
    val BIRD_COFFEE = ObjectColors(Color(0xFF8D5A3B), Color(0xFFFFF1DC))

    /** The field of the rooster duel while the clock rings: light, so that the moment cannot be missed. */
    val ROOSTER_RINGING = GameColors(Color(0xFFFFD25A), Color(0xFFFFF3C4))

    /** The half of the player who won the round. */
    val ROOSTER_WON = GameColors(Color(0xFF1F5A3A), Color(0xFF9FE0A0))
    val ROOSTER_CLOCK = Color(0xFF6A1D2B)

    /** The field of the time sense while the hidden watch runs. */
    val TIME_RUNNING = GameColors(Color(0xFF1D4A73), Color(0xFFA8E0FF))

    val STAR = Color(0xFFFFE9A8)
    val STAR_GOLD = Color(0xFFFFC93C)

    val SHEEP = ObjectColors(Color(0xFFF4F1EA), Color(0xFF3A3A52))
    val SHEEP_FENCE = Color(0xFF5A3E28)
    val SHEEP_MEADOW = GameColors(Color(0xFF4F8A4A), Color(0xFF1F3B2A))

    /** The plate under the grid of the light beam, on which the light, the mirrors and the window are drawn. */
    val BEAM_PLATE = Color(0xFF1A0826)
    val BEAM_LIGHT = Color(0xFFFFC93C)
    val BEAM_MIRROR = Color.White
    val BEAM_GLASS = Color(0xFF9FD3F5)
    val BEAM_FRAME = Color(0xFF8D6E52)

    /** The sun on the highest tile of Sun 2048, as in the draft. */
    val SUN_2048_SYMBOL = Color(0xFF7A3A00)

    /**
     * The tiles of Sun 2048 for the levels 1 (2) to 11 (2048), each a gradient at 150 degrees, from night through dawn
     * to the full sun.
     */
    val TILES = listOf(
        Color(0xFF2B2350) to Color(0xFF3B2D6B),
        Color(0xFF3B2D6B) to Color(0xFF56398A),
        Color(0xFF56398A) to Color(0xFF8A3F8F),
        Color(0xFF8A3F8F) to Color(0xFFB94474),
        Color(0xFFB94474) to Color(0xFFE05A3A),
        Color(0xFFD9502C) to Color(0xFFF07A32),
        Color(0xFFF07A32) to Color(0xFFFF9D3C),
        Color(0xFFFF9D3C) to Color(0xFFFFB94A),
        Color(0xFFFFB94A) to Color(0xFFFFD25A),
        Color(0xFFFFD25A) to Color(0xFFFFE68A),
        Color(0xFFFFE68A) to Color(0xFFFFF6C8),
    )
}

/** A thing on a field: its [fill], and its [rim], which keeps it visible where the field has the fill's brightness. */
@Immutable
internal data class ObjectColors(val fill: Color, val rim: Color)

/** The two colors of the tile of [level] (1 for 2, up to 11 for 2048 and above). */
internal fun sun2048TileColors(level: Int): Pair<Color, Color> =
    GamePalette.TILES[(level - 1).coerceIn(0, GamePalette.TILES.lastIndex)]

/** Black or white, whichever is better to read on the middle of the gradient of the tile of [level]. */
internal fun sun2048TileText(level: Int): Color {
    val (from, to) = sun2048TileColors(level)
    val middle = middleOf(from, to)
    return if (contrastOf(Color.White, middle) >= contrastOf(Color.Black, middle)) Color.White else Color.Black
}

/** The minimum WCAG contrast a pair needs (rule B2 of the design base). */
internal enum class ContrastNeed(val minimum: Double) {
    /** Running text. */
    TEXT(4.5),

    /** Large bold text, such as the numbers on the tiles of Sun 2048, for which WCAG asks 3:1. */
    LARGE_TEXT(3.0),

    /** Areas and symbols that are needed to play. */
    SYMBOL(3.0),
}

/**
 * A fixed color pair of the games that must stay readable: [colors] are the parts of one thing (such as a fill and
 * its rim), of which at least one must reach [need] against [background].
 */
internal data class ContrastCheck(val name: String, val colors: List<Color>, val background: Color, val need: ContrastNeed)

/**
 * All fixed color pairs of the games, for the contrast test: every thing against both ends of the gradient it moves
 * over, the text on its plates, and the numbers and the sun on the tiles of Sun 2048. The pictures of the overview are
 * decorative and not part of it.
 */
internal fun gameContrastChecks(): List<ContrastCheck> = buildList {
    fun objectOn(name: String, colors: ObjectColors, backgrounds: List<Color>) = backgrounds.forEach {
        add(ContrastCheck(name, listOf(colors.fill, colors.rim), it, ContrastNeed.SYMBOL))
    }
    fun symbolOn(name: String, color: Color, backgrounds: List<Color>) = backgrounds.forEach {
        add(ContrastCheck(name, listOf(color), it, ContrastNeed.SYMBOL))
    }
    MiniGame.entries.forEach { game ->
        add(ContrastCheck("${game.name} field text", listOf(GamePalette.FIELD_TEXT), gameColors(game).top, ContrastNeed.TEXT))
    }
    val hopper = gameColors(MiniGame.SUN_HOPPER)
    objectOn("hopper sun", GamePalette.HOPPER_SUN, listOf(hopper.top, GamePalette.HOPPER_DAY_TOP, hopper.bottom))
    objectOn("hopper cloud", GamePalette.HOPPER_CLOUD, listOf(hopper.top, GamePalette.HOPPER_DAY_TOP, hopper.bottom))
    val hunt = gameColors(MiniGame.SNOOZE_HUNT)
    objectOn("hunt clock", GamePalette.HUNT_CLOCK, listOf(hunt.top, hunt.bottom))
    objectOn("hunt warning", GamePalette.HUNT_WARNING, listOf(hunt.top, hunt.bottom))
    objectOn("hunt golden clock", GamePalette.HUNT_GOLDEN, listOf(hunt.top, hunt.bottom))
    objectOn("hunt cat", GamePalette.HUNT_CAT, listOf(hunt.top, hunt.bottom))
    val bird = gameColors(MiniGame.EARLY_BIRD)
    objectOn("bird", GamePalette.BIRD, listOf(bird.top, bird.bottom))
    objectOn("bird worm", GamePalette.BIRD_WORM, listOf(bird.top, bird.bottom))
    objectOn("bird big worm", GamePalette.BIRD_BIG_WORM, listOf(bird.top, bird.bottom))
    objectOn("bird clock", GamePalette.BIRD_CLOCK, listOf(bird.top, bird.bottom))
    objectOn("bird coffee", GamePalette.BIRD_COFFEE, listOf(bird.top, bird.bottom))
    symbolOn("rooster ringing clock", GamePalette.ROOSTER_CLOCK, listOf(GamePalette.ROOSTER_RINGING.top, GamePalette.ROOSTER_RINGING.bottom))
    val stars = gameColors(MiniGame.STAR_SIGNS)
    symbolOn("star", GamePalette.STAR, listOf(stars.top, stars.bottom))
    symbolOn("lit star", GamePalette.STAR_GOLD, listOf(stars.top, stars.bottom))
    val sheep = gameColors(MiniGame.SHEEP_COUNT)
    objectOn("sheep", GamePalette.SHEEP, listOf(sheep.top, sheep.bottom))
    // The fence stands on the ground line, where the sky has its bottom color.
    symbolOn("fence", GamePalette.SHEEP_FENCE, listOf(sheep.bottom))
    val beam = gameColors(MiniGame.LIGHT_BEAM)
    objectOn("beam time bar", ObjectColors(GamePalette.BEAM_LIGHT, GamePalette.BEAM_PLATE), listOf(beam.top, beam.bottom))
    symbolOn("beam light", GamePalette.BEAM_LIGHT, listOf(GamePalette.BEAM_PLATE))
    symbolOn("beam mirror", GamePalette.BEAM_MIRROR, listOf(GamePalette.BEAM_PLATE))
    symbolOn("beam window", GamePalette.BEAM_GLASS, listOf(GamePalette.BEAM_PLATE))
    for (level in 1..GamePalette.TILES.size) {
        val (from, to) = sun2048TileColors(level)
        val text = sun2048TileText(level)
        val middle = middleOf(from, to)
        add(ContrastCheck("2048 tile $level text on its middle", listOf(text), middle, ContrastNeed.TEXT))
        add(ContrastCheck("2048 tile $level text on its start", listOf(text), from, ContrastNeed.LARGE_TEXT))
        add(ContrastCheck("2048 tile $level text on its end", listOf(text), to, ContrastNeed.LARGE_TEXT))
    }
    val (sunFrom, sunTo) = sun2048TileColors(GamePalette.TILES.size)
    symbolOn("2048 sun symbol", GamePalette.SUN_2048_SYMBOL, listOf(sunFrom, sunTo))
}

private fun contrastOf(first: Color, second: Color): Double = ReadableColor.contrast(first.toArgb(), second.toArgb())

/** The color halfway along a gradient, mixed in sRGB as the draft does. */
internal fun middleOf(from: Color, to: Color): Color = Color(ReadableColor.mix(from.toArgb(), to.toArgb(), HALF))

private const val HALF = 0.5

/**
 * A text on a playing field, on a small plate in the top color of [game], so that it stays readable over every part
 * of the gradient and over the things that move behind it.
 */
@Composable
internal fun FieldLabel(
    text: String,
    game: MiniGame,
    modifier: Modifier = Modifier,
    style: TextStyle = AppTheme.type.titleMedium,
) {
    Text(
        text = text,
        color = GamePalette.FIELD_TEXT,
        style = style,
        textAlign = TextAlign.Center,
        modifier = modifier
            .background(gameColors(game).top, RoundedCornerShape(FIELD_LABEL_CORNER))
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

private val FIELD_LABEL_CORNER = 12.dp

/** Draws a circle of [colors]: the fill with a rim around it. */
internal fun DrawScope.drawRimmedCircle(colors: ObjectColors, radius: Float, center: Offset) {
    drawCircle(colors.rim, radius + rimWidth(radius), center)
    drawCircle(colors.fill, radius, center)
}

/** The width of the rim of a thing of [size]: thin, but never below a pixel and a half. */
internal fun rimWidth(size: Float): Float = maxOf(size * RIM_SHARE, MIN_RIM)

private const val RIM_SHARE = 0.12f
private const val MIN_RIM = 1.5f

/** The size of the drawing space of the pictures in the draft, which is scaled to cover the picture. */
private const val ART_WIDTH = 160f
private const val ART_HEIGHT = 84f

/**
 * The small picture of [game] in the overview: its gradient and its motif from the design draft, drawn as vectors and
 * the gradient filling the whole picture and the motif scaled to fit, whole and centred, so that a wide tile does not
 * cut it. Decorative, as the tile names the game.
 */
@Composable
internal fun GameArt(game: MiniGame, modifier: Modifier = Modifier) {
    val colors = gameColors(game)
    // Clipped, so that the soft edges of a motif (glows, round caps) never paint beyond the picture.
    Canvas(modifier.clipToBounds()) {
        drawRect(colors.brush)
        val factor = artFitFactor(size.width, size.height)
        translate((size.width - ART_WIDTH * factor) / 2, (size.height - ART_HEIGHT * factor) / 2) {
            scale(factor, factor, pivot = Offset.Zero) { drawMotif(game) }
        }
    }
}

/**
 * The scale of the 160 x 84 motif space in a picture of [width] x [height]: as large as fits whole, so that the motif
 * is never cut, however wide or high the tile is.
 */
internal fun artFitFactor(width: Float, height: Float): Float = min(width / ART_WIDTH, height / ART_HEIGHT)

private val ART_SUN = Color(0xFFFFD25A)
private val ART_ORANGE = Color(0xFFFF8A5C)
private val ART_RED = Color(0xFFFF5A5A)
private val ART_DARK = Color(0xFF3A3A52)
private val ART_GLASS = Color(0xFF9FE0FF)
private const val ART_CLOUD_ALPHA = 0.85f
private const val ART_FAINT_ALPHA = 0.7f

/** The motif of [game] in the 160 x 84 space of the draft. */
private fun DrawScope.drawMotif(game: MiniGame) {
    val white = Color.White
    fun line(path: Path, width: Float, color: Color = white, alpha: Float = 1f) =
        drawPath(path, color, alpha, Stroke(width, cap = StrokeCap.Butt))
    when (game) {
        MiniGame.SUN_HOPPER -> {
            drawCircle(ART_SUN, 14f, Offset(62f, 42f))
            val cloud = Path().apply {
                moveTo(96f, 60f)
                relativeCubicTo(4f, -10f, 20f, -10f, 24f, -2f)
                relativeCubicTo(8f, -2f, 14f, 4f, 12f, 10f)
                lineTo(94f, 68f)
                relativeCubicTo(-6f, -2f, -4f, -8f, 2f, -8f)
                close()
            }
            drawPath(cloud, white, ART_CLOUD_ALPHA)
        }
        MiniGame.SNOOZE_HUNT -> {
            drawCircle(white, 16f, Offset(50f, 44f), style = Stroke(4f))
            drawCircle(white, 12f, Offset(108f, 38f), style = Stroke(4f))
            line(Path().apply { moveTo(50f, 34f); relativeLineTo(0f, 10f); relativeLineTo(8f, 4f) }, 3f)
            line(Path().apply { moveTo(108f, 30f); relativeLineTo(0f, 8f); relativeLineTo(6f, 3f) }, 3f)
        }
        MiniGame.EARLY_BIRD -> {
            val bird = Path().apply {
                moveTo(54f, 46f)
                relativeCubicTo(4f, -14f, 24f, -14f, 28f, 0f)
                relativeLineTo(14f, -6f)
                relativeLineTo(-6f, 12f)
                relativeCubicTo(-4f, 12f, -28f, 16f, -36f, -6f)
                close()
            }
            drawPath(bird, white)
            line(Path().apply { moveTo(110f, 62f); relativeCubicTo(8f, -10f, 14f, 6f, 24f, -4f) }, 5f, ART_ORANGE)
        }
        MiniGame.ROOSTER_DUEL -> {
            val body = Path().apply {
                moveTo(54f, 60f)
                relativeCubicTo(0f, -20f, 26f, -24f, 32f, -8f)
                relativeLineTo(12f, -8f)
                relativeLineTo(-2f, 16f)
                relativeCubicTo(-4f, 14f, -36f, 16f, -42f, 0f)
                close()
            }
            drawPath(body, white)
            val comb = Path().apply {
                moveTo(64f, 42f)
                relativeLineTo(4f, -10f)
                relativeLineTo(6f, 8f)
                relativeLineTo(4f, -10f)
                relativeLineTo(4f, 12f)
                close()
            }
            drawPath(comb, ART_RED)
        }
        MiniGame.SUN_2048 -> listOf(Color(0xFF3B2D6B), Color(0xFFE05A3A), ART_SUN).forEachIndexed { index, color ->
            drawRoundRect(color, Offset(34f + index * 34f, 26f - index * 4f), Size(26f, 26f), CornerRadius(6f))
        }
        MiniGame.TIME_SENSE -> {
            drawCircle(white, 24f, Offset(80f, 42f), style = Stroke(4f))
            line(Path().apply { moveTo(80f, 26f); relativeLineTo(0f, 16f); relativeLineTo(12f, 8f) }, 4f)
        }
        MiniGame.STAR_SIGNS -> {
            val points = listOf(Offset(28f, 56f), Offset(56f, 26f), Offset(86f, 48f), Offset(110f, 18f), Offset(134f, 48f))
            val sign = Path().apply {
                moveTo(points.first().x, points.first().y)
                points.drop(1).forEach { lineTo(it.x, it.y) }
            }
            line(sign, 1.5f, alpha = ART_FAINT_ALPHA)
            points.forEach { drawCircle(white, 3.5f, it) }
        }
        MiniGame.SHEEP_COUNT -> {
            drawCircle(white, 14f, Offset(70f, 44f))
            drawCircle(white, 14f, Offset(84f, 40f))
            drawCircle(white, 12f, Offset(96f, 46f))
            drawCircle(ART_DARK, 9f, Offset(108f, 42f))
            drawLine(ART_DARK, Offset(72f, 58f), Offset(72f, 70f), 4f)
            drawLine(ART_DARK, Offset(92f, 58f), Offset(92f, 70f), 4f)
        }
        MiniGame.LIGHT_BEAM -> {
            line(Path().apply { moveTo(0f, 66f); lineTo(70f, 40f); lineTo(160f, 8f) }, 6f)
            line(Path().apply { moveTo(70f, 40f); relativeLineTo(90f, 24f) }, 3f, alpha = ART_FAINT_ALPHA)
            rotate(30f, Offset(65f, 43f)) {
                drawRoundRect(ART_GLASS, Offset(62f, 30f), Size(6f, 26f), CornerRadius(3f))
            }
        }
        MiniGame.TRAIN_MATH -> {
            // Plus, times and equals, as a sum to solve.
            drawLine(white, Offset(36f, 42f), Offset(60f, 42f), 5f, StrokeCap.Round)
            drawLine(white, Offset(48f, 30f), Offset(48f, 54f), 5f, StrokeCap.Round)
            drawLine(white, Offset(72f, 32f), Offset(90f, 52f), 5f, StrokeCap.Round)
            drawLine(white, Offset(90f, 32f), Offset(72f, 52f), 5f, StrokeCap.Round)
            drawLine(ART_SUN, Offset(102f, 36f), Offset(124f, 36f), 5f, StrokeCap.Round)
            drawLine(ART_SUN, Offset(102f, 48f), Offset(124f, 48f), 5f, StrokeCap.Round)
        }
        MiniGame.TRAIN_SUN -> {
            // A slider with the sun as its knob, part of the way up.
            drawLine(white, Offset(30f, 50f), Offset(130f, 50f), 4f, StrokeCap.Round, alpha = ART_FAINT_ALPHA)
            drawLine(white, Offset(30f, 50f), Offset(94f, 50f), 6f, StrokeCap.Round)
            drawCircle(ART_SUN, 13f, Offset(94f, 50f))
        }
        MiniGame.TRAIN_MEMORY -> {
            // A row of dots, one of them lit, joined in their order.
            val dots = listOf(Offset(40f, 52f), Offset(66f, 32f), Offset(94f, 50f), Offset(120f, 30f))
            val order = Path().apply {
                moveTo(dots.first().x, dots.first().y)
                dots.drop(1).forEach { lineTo(it.x, it.y) }
            }
            line(order, 2f, alpha = ART_FAINT_ALPHA)
            dots.forEachIndexed { index, dot ->
                if (index == 2) drawCircle(ART_SUN, 9f, dot) else drawCircle(white, 7f, dot)
            }
        }
        MiniGame.TRAIN_SHAKE -> {
            // A phone with waves on both sides.
            drawRoundRect(white, Offset(68f, 18f), Size(24f, 48f), CornerRadius(5f), style = Stroke(4f))
            drawLine(white, Offset(76f, 58f), Offset(84f, 58f), 3f, StrokeCap.Round)
            listOf(-1f, 1f).forEach { side ->
                val x = 80f + side * 22f
                val wave = Path().apply {
                    moveTo(x, 30f)
                    relativeQuadraticTo(side * 6f, 12f, 0f, 24f)
                }
                line(wave, 3f)
                val outer = Path().apply {
                    moveTo(x + side * 8f, 24f)
                    relativeQuadraticTo(side * 9f, 18f, 0f, 36f)
                }
                line(outer, 3f, alpha = ART_FAINT_ALPHA)
            }
        }
    }
}
