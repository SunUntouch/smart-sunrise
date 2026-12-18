package de.sununtouch.smartsunrise.ui.games

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.domain.LightBeam
import de.sununtouch.smartsunrise.domain.MiniGame
import de.sununtouch.smartsunrise.domain.SheepCount
import de.sununtouch.smartsunrise.domain.StarSigns
import de.sununtouch.smartsunrise.domain.TimeSense
import de.sununtouch.smartsunrise.ui.theme.AppTheme
import kotlinx.coroutines.delay
import kotlin.math.hypot
import kotlin.math.pow


/** Stop a hidden watch at a given time, five times. Tapping the field starts and stops it. */
@Composable
internal fun TimeSenseGame(context: GameContext) {
    val session = context.session
    val game = rememberKept("TimeSenseGame.game", session.round) { TimeSense() }
    var frame by remember { mutableLongStateOf(0L) }
    var last by rememberKept("TimeSenseGame.last", session.round) { mutableStateOf<Int?>(null) }
    val locale = LocalConfiguration.current.locales[0]
    LaunchedEffect(session.phase) {
        if (!session.isPlaying) {
            game.cancel()
            frame++
        }
    }
    GameFrame(MiniGame.TIME_SENSE, session, secondsText(game.total).also { frame }, context.record, context.close) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                // The field grows lighter while the hidden watch runs.
                .background(if (game.isRunning) GamePalette.TIME_RUNNING.brush else gameColors(MiniGame.TIME_SENSE).brush)
                .pointerInput(game) {
                    detectTapGestures {
                        val now = System.currentTimeMillis()
                        when {
                            !session.isPlaying || game.isOver -> Unit
                            game.isRunning -> {
                                last = game.stop(now)
                                context.feedback.play(GameCue.POINT)
                                if (game.isOver) context.finish(game.total)
                            }
                            else -> game.start(now)
                        }
                        frame++
                    }
                },
        ) {
            frame.let { }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.padding(horizontal = 24.dp),
            ) {
                val field = MiniGame.TIME_SENSE
                FieldLabel(
                    stringResource(R.string.game_time_target, String.format(locale, "%.1f", game.targetMillis / MILLIS_PER_SECOND)),
                    field,
                    style = MaterialTheme.typography.headlineMedium,
                )
                FieldLabel(stringResource(if (game.isRunning) R.string.game_time_running else R.string.game_time_tap_start), field)
                last?.let { FieldLabel(stringResource(R.string.game_time_off, secondsText(it)), field, style = AppTheme.type.titleLarge) }
                FieldLabel(stringResource(R.string.game_duel_round, game.differences.size, TimeSense.ROUNDS), field, style = AppTheme.type.body)
            }
        }
    }
}

private const val MILLIS_PER_SECOND = 1000.0

/** Watch the stars light up, then tap them in the same order, which draws their sign. */
@Composable
internal fun StarSignsGame(context: GameContext) {
    val session = context.session
    var fieldHeight by rememberKept("StarSignsGame.fieldHeight", null) { mutableFloatStateOf(FIELD_HEIGHT) }
    val game = rememberKept("StarSignsGame.game", session.round) { StarSigns(fieldHeight) }
    var frame by remember { mutableLongStateOf(0L) }
    var shown by rememberKept("StarSignsGame.shown", session.round) { mutableIntStateOf(0) }
    var lit by rememberKept("StarSignsGame.lit", session.round) { mutableStateOf<Int?>(null) }
    var isShowing by rememberKept("StarSignsGame.isShowing", session.round) { mutableStateOf(true) }
    var reported by rememberKept("StarSignsGame.reported", session.round) { mutableStateOf(false) }
    // Shows the sign again for every new round, and after a pause, star by star.
    LaunchedEffect(session.round, shown, session.isPlaying) {
        if (!session.isPlaying) return@LaunchedEffect
        isShowing = true
        delay(SIGN_START_MILLIS)
        for (star in game.sequence) {
            lit = star
            delay(STAR_LIT_MILLIS)
            lit = null
            delay(STAR_GAP_MILLIS)
        }
        isShowing = false
    }
    GameFrame(MiniGame.STAR_SIGNS, session, game.score.toString().also { frame }, context.record, context.close) {
        // The label never lies over the stars, as a hidden star could not be found: beside the field where there is
        // room (landscape), else in a strip below it. Both texts take their place at once, so that the strip keeps
        // its height and the stars their places when the text changes.
        val watch = stringResource(R.string.game_star_watch)
        val repeat = stringResource(R.string.game_star_repeat, game.progress, game.sequence.size)
        val label: @Composable () -> Unit = {
            Box(contentAlignment = Alignment.Center) {
                listOf(watch to isShowing, repeat to !isShowing).forEach { (text, isVisible) ->
                    FieldLabel(
                        text,
                        MiniGame.STAR_SIGNS,
                        modifier = if (isVisible) Modifier else Modifier.alpha(0f).clearAndSetSemantics {},
                    )
                }
            }
        }
        // The stars keep their places once placed, so the field keeps its proportion in landscape.
        val field: @Composable () -> Unit = {
            GameFieldBox(MiniGame.STAR_SIGNS, keepHeight = game.height) {
                Canvas(
                    Modifier
                        .fillMaxSize()
                        .clipToBounds()
                        .background(gameColors(MiniGame.STAR_SIGNS).brush)
                        .onSizeChanged {
                            fieldHeight = it.height.toFloat() / it.width
                            game.fit(fieldHeight)
                            frame++
                        }
                        .pointerInput(game) {
                            detectTapGestures { offset ->
                                if (!session.isPlaying || isShowing || game.isOver) return@detectTapGestures
                                val x = offset.x / size.width
                                val y = offset.y / size.width
                                val star = game.stars.indices.minByOrNull { hypot(game.stars[it].x - x, game.stars[it].y - y) }
                                    ?.takeIf { hypot(game.stars[it].x - x, game.stars[it].y - y) <= StarSigns.TOUCH_RADIUS }
                                    ?: return@detectTapGestures
                                when (game.press(star)) {
                                    StarSigns.Outcome.NEXT -> context.feedback.play(GameCue.POINT)
                                    StarSigns.Outcome.ROUND_DONE -> {
                                        context.feedback.play(GameCue.POINT)
                                        shown++
                                    }
                                    StarSigns.Outcome.WRONG -> if (!reported) {
                                        reported = true
                                        context.feedback.play(GameCue.HIT)
                                        context.finish(game.score)
                                    }
                                }
                                frame++
                            }
                        },
                ) {
                    frame.let { }
                    val unit = size.width
                    // The sign so far of this attempt, from star to star.
                    val drawn = game.sequence.take(game.progress)
                    drawn.zipWithNext().forEach { (from, to) ->
                        drawLine(
                            GamePalette.STAR_GOLD.copy(alpha = LINE_ALPHA),
                            Offset(game.stars[from].x * unit, game.stars[from].y * unit),
                            Offset(game.stars[to].x * unit, game.stars[to].y * unit),
                            unit * 0.008f,
                            StrokeCap.Round,
                        )
                    }
                    game.stars.forEachIndexed { index, star ->
                        val center = Offset(star.x * unit, star.y * unit)
                        val isLit = index == lit || index == drawn.lastOrNull()
                        drawStar(center, unit * if (isLit) 0.05f else 0.03f, if (isLit) GamePalette.STAR_GOLD else GamePalette.STAR)
                    }
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val side = (maxWidth - fieldBoxWidth(maxWidth, maxHeight, game.height)) / 2
            if (side >= SIDE_LABEL_MIN_WIDTH) {
                field()
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.align(Alignment.CenterEnd).width(side).padding(16.dp),
                ) { label() }
            } else {
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f)) { field() }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(gameColors(MiniGame.STAR_SIGNS).bottom)
                            .background(Color.Black.copy(alpha = FIELD_SIDE_DIM))
                            .padding(horizontal = 24.dp, vertical = 12.dp),
                    ) { label() }
                }
            }
        }
    }
}

/** A star of four points with a soft round glow. */
private fun DrawScope.drawStar(center: Offset, radius: Float, color: Color) {
    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = GLOW_ALPHA), Color.Transparent), center, radius * 1.8f), radius * 1.8f, center)
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        lineTo(center.x + radius * 0.3f, center.y - radius * 0.3f)
        lineTo(center.x + radius, center.y)
        lineTo(center.x + radius * 0.3f, center.y + radius * 0.3f)
        lineTo(center.x, center.y + radius)
        lineTo(center.x - radius * 0.3f, center.y + radius * 0.3f)
        lineTo(center.x - radius, center.y)
        lineTo(center.x - radius * 0.3f, center.y - radius * 0.3f)
        close()
    }
    drawPath(path, color)
}

private const val FIELD_HEIGHT = 1.6f

/** The least room beside the star field for its label to stand there; below it, the label gets a strip under the field. */
private val SIDE_LABEL_MIN_WIDTH = 160.dp
private const val SIGN_START_MILLIS = 700L
private const val STAR_LIT_MILLIS = 600L
private const val STAR_GAP_MILLIS = 250L
private const val LINE_ALPHA = 0.7f
private const val GLOW_ALPHA = 0.25f

/** Tap when a sheep is right over the fence, to a beat that grows a little quicker. */
@Composable
internal fun SheepCountGame(context: GameContext) {
    val session = context.session
    val game = rememberKept("SheepCountGame.game", session.round) { SheepCount() }
    var frame by remember { mutableLongStateOf(0L) }
    var judgement by rememberKept("SheepCountGame.judgement", session.round) { mutableStateOf<SheepCount.Judgement?>(null) }
    var reported by rememberKept("SheepCountGame.reported", session.round) { mutableStateOf(false) }
    var lastTick by rememberKept("SheepCountGame.lastTick", session.round) { mutableFloatStateOf(0f) }
    GameLoop(isRunning = session.isPlaying && !game.isOver) { seconds ->
        if (game.step(seconds)) {
            judgement = SheepCount.Judgement.MISS
            context.feedback.play(GameCue.HIT)
        }
        // A soft tick at each jump helps to keep the beat.
        if (game.time >= game.nextBeat && lastTick < game.nextBeat) {
            lastTick = game.nextBeat
            context.feedback.play(GameCue.BEAT)
        }
        if (game.isOver && !reported) {
            reported = true
            context.finish(game.score)
        }
        frame++
    }
    GameFrame(MiniGame.SHEEP_COUNT, session, game.score.toString().also { frame }, context.record, context.close) {
        GameFieldBox(MiniGame.SHEEP_COUNT) {
            Canvas(
                Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .pointerInput(game) {
                        detectTapGestures {
                            if (!session.isPlaying || game.isOver) return@detectTapGestures
                            judgement = game.tap()
                            context.feedback.play(if (judgement == SheepCount.Judgement.MISS) GameCue.HIT else GameCue.POINT)
                            frame++
                        }
                    },
            ) {
                frame.let { }
                val unit = size.width
                val ground = size.height * GROUND_SHARE
                // The sky in the colors of the game down to the ground line, and the meadow below in its own gradient.
                val sky = gameColors(MiniGame.SHEEP_COUNT)
                drawRect(Brush.verticalGradient(listOf(sky.top, sky.bottom), endY = ground), size = Size(size.width, ground))
                val meadow = GamePalette.SHEEP_MEADOW
                drawRect(
                    Brush.verticalGradient(listOf(meadow.top, meadow.bottom), startY = ground, endY = size.height),
                    topLeft = Offset(0f, ground),
                    size = Size(size.width, size.height - ground),
                )
                drawCircle(
                    Brush.radialGradient(listOf(Color.White, GamePalette.STAR), Offset(unit * 0.8f, ground * 0.25f), unit * 0.06f),
                    unit * 0.06f,
                    Offset(unit * 0.8f, ground * 0.25f),
                )
                // The fence in the middle, where a sheep has to be at its beat.
                val fenceX = unit * 0.5f
                val fence = GamePalette.SHEEP_FENCE
                drawLine(fence, Offset(fenceX - unit * 0.12f, ground - unit * 0.12f), Offset(fenceX + unit * 0.12f, ground - unit * 0.12f), unit * 0.02f)
                drawLine(fence, Offset(fenceX - unit * 0.1f, ground), Offset(fenceX - unit * 0.1f, ground - unit * 0.16f), unit * 0.025f)
                drawLine(fence, Offset(fenceX + unit * 0.1f, ground), Offset(fenceX + unit * 0.1f, ground - unit * 0.16f), unit * 0.025f)
                // The sheep around the current jump, each over the fence exactly at its beat.
                for (offset in -1..2) {
                    val beat = game.nextBeat + offset * game.interval
                    val phase = (game.time - beat) / game.interval
                    val x = fenceX + phase * unit * SHEEP_SPACING
                    if (x < -unit * 0.2f || x > unit * 1.2f) continue
                    val lift = (1 - (phase / JUMP_SHARE).pow(2)).coerceAtLeast(0f) * unit * JUMP_HEIGHT
                    drawSheep(Offset(x, ground - unit * 0.07f - lift), unit * 0.07f)
                }
            }
            val text = when (judgement) {
                SheepCount.Judgement.PERFECT -> stringResource(R.string.game_sheep_perfect)
                SheepCount.Judgement.GOOD -> stringResource(R.string.game_sheep_good)
                SheepCount.Judgement.MISS -> stringResource(R.string.game_sheep_miss)
                null -> stringResource(R.string.game_sheep_hint)
            }
            FieldLabel(
                text,
                MiniGame.SHEEP_COUNT,
                modifier = Modifier.align(Alignment.TopCenter).padding(24.dp),
                style = AppTheme.type.titleLarge,
            )
            FieldLabel(
                stringResource(R.string.game_misses, game.misses, SheepCount.MAX_MISSES).also { frame },
                MiniGame.SHEEP_COUNT,
                modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                style = AppTheme.type.body,
            )
        }
    }
}

/** A round sheep of wool with a dark rim, a dark head and legs. */
private fun DrawScope.drawSheep(center: Offset, radius: Float) {
    val colors = GamePalette.SHEEP
    drawLine(colors.rim, Offset(center.x - radius * 0.5f, center.y + radius * 0.5f), Offset(center.x - radius * 0.5f, center.y + radius * 1.1f), radius * 0.18f)
    drawLine(colors.rim, Offset(center.x + radius * 0.5f, center.y + radius * 0.5f), Offset(center.x + radius * 0.5f, center.y + radius * 1.1f), radius * 0.18f)
    val rim = rimWidth(radius)
    val puffs = listOf(
        center to radius,
        Offset(center.x - radius * 0.7f, center.y - radius * 0.2f) to radius * 0.6f,
        Offset(center.x + radius * 0.5f, center.y - radius * 0.5f) to radius * 0.6f,
    )
    puffs.forEach { (at, size) -> drawCircle(colors.rim, size + rim, at) }
    puffs.forEach { (at, size) -> drawCircle(colors.fill, size, at) }
    drawCircle(colors.rim, radius * 0.45f, Offset(center.x + radius * 1.05f, center.y - radius * 0.1f))
}

private const val GROUND_SHARE = 0.7f
private const val SHEEP_SPACING = 0.55f
private const val JUMP_SHARE = 0.35f
private const val JUMP_HEIGHT = 0.18f

/** Turn the mirrors until the light of the sun reaches the window, before the time runs out. */
@Composable
internal fun LightBeamGame(context: GameContext) {
    val session = context.session
    val game = rememberKept("LightBeamGame.game", session.round) { LightBeam() }
    var frame by remember { mutableLongStateOf(0L) }
    var reported by rememberKept("LightBeamGame.reported", session.round) { mutableStateOf(false) }
    GameLoop(isRunning = session.isPlaying && !game.isOver) { seconds ->
        game.step(seconds)
        if (game.isOver && !reported) {
            reported = true
            context.finish(game.level)
        }
        frame++
    }
    GameFrame(MiniGame.LIGHT_BEAM, session, game.level.toString().also { frame }, context.record, context.close) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxSize()
                .background(gameColors(MiniGame.LIGHT_BEAM).brush)
                .padding(16.dp),
        ) {
            frame.let { }
            LinearProgressIndicator(
                progress = { if (game.levelSeconds > 0f) game.secondsLeft / game.levelSeconds else 0f },
                color = GamePalette.BEAM_LIGHT,
                trackColor = GamePalette.BEAM_PLATE,
                modifier = Modifier.fillMaxWidth(),
            )
            val levelLabel = @Composable {
                frame.let { }
                FieldLabel(stringResource(R.string.game_light_level, game.level + 1), MiniGame.LIGHT_BEAM)
            }
            val hintLabel = @Composable { FieldLabel(stringResource(R.string.game_light_hint), MiniGame.LIGHT_BEAM, style = AppTheme.type.body) }
            val board = @Composable { boardModifier: Modifier ->
                // The grid lies on a dark plate, on which light, mirrors and window stand out on every part of the field.
                Canvas(
                    boardModifier
                        .aspectRatio(1f)
                        .background(GamePalette.BEAM_PLATE, RoundedCornerShape(BEAM_PLATE_CORNER))
                        .pointerInput(game) {
                            detectTapGestures { offset ->
                                if (!session.isPlaying || game.isOver) return@detectTapGestures
                                val cell = size.width.toFloat() / (game.size + 2)
                                val column = (offset.x / cell).toInt() - 1
                                val row = (offset.y / cell).toInt() - 1
                                val level = game.level
                                if (game.tap(LightBeam.Cell(column, row))) {
                                    context.feedback.play(if (game.level > level) GameCue.RECORD else GameCue.POINT)
                                }
                                frame++
                            }
                        },
                ) {
                    frame.let { }
                    val cell = size.width / (game.size + 2)
                    fun centerOf(column: Int, row: Int) = Offset((column + 1.5f) * cell, (row + 1.5f) * cell)
                    for (column in 0 until game.size) {
                        for (row in 0 until game.size) {
                            drawRect(Color.White.copy(alpha = GRID_ALPHA), Offset((column + 1) * cell, (row + 1) * cell), Size(cell, cell), style = Stroke(1f))
                        }
                    }
                    // The light from the sun on the left, through the cells it passes, to where it leaves the grid.
                    val (passed, exit) = game.trace()
                    val points = listOf(centerOf(-1, game.sourceRow)) + passed.map { centerOf(it.column, it.row) } + centerOf(exit.column, exit.row)
                    points.zipWithNext().forEach { (from, to) -> drawLine(GamePalette.BEAM_LIGHT, from, to, cell * 0.12f, StrokeCap.Round) }
                    val source = centerOf(-1, game.sourceRow)
                    drawCircle(Brush.radialGradient(listOf(SUN_CORE, GamePalette.BEAM_LIGHT), source, cell * 0.38f), cell * 0.38f, source)
                    drawWindow(centerOf(game.window.column, game.window.row), cell * 0.36f)
                    game.mirrors.forEach { (at, slant) ->
                        val center = centerOf(at.column, at.row)
                        val reach = cell * 0.38f
                        val (start, end) = if (slant) {
                            Offset(center.x - reach, center.y + reach) to Offset(center.x + reach, center.y - reach)
                        } else {
                            Offset(center.x - reach, center.y - reach) to Offset(center.x + reach, center.y + reach)
                        }
                        drawLine(GamePalette.BEAM_MIRROR, start, end, cell * 0.1f, StrokeCap.Round)
                    }
                }
            }
            BoxWithConstraints(contentAlignment = Alignment.Center, modifier = Modifier.weight(1f).fillMaxWidth()) {
                // The grid takes the whole height where the texts have room beside it, as in landscape, else they stand
                // above and below it and it is as wide as the field.
                val side = (maxWidth - maxHeight) / 2
                if (side >= SIDE_LABEL_MIN_WIDTH) {
                    board(Modifier.fillMaxHeight())
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.align(Alignment.CenterEnd).width(side).padding(start = 16.dp),
                    ) {
                        levelLabel()
                        hintLabel()
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        levelLabel()
                        board(Modifier.weight(1f, fill = false))
                        hintLabel()
                    }
                }
            }
        }
    }
}

/** The window of the sleeping house, which the light has to reach. */
private fun DrawScope.drawWindow(center: Offset, half: Float) {
    val frame = GamePalette.BEAM_FRAME
    drawRect(
        Brush.verticalGradient(listOf(Color.White, GamePalette.BEAM_GLASS), center.y - half, center.y + half),
        Offset(center.x - half, center.y - half),
        Size(half * 2, half * 2),
    )
    drawRect(frame, Offset(center.x - half, center.y - half), Size(half * 2, half * 2), style = Stroke(half * 0.2f))
    drawLine(frame, Offset(center.x, center.y - half), Offset(center.x, center.y + half), half * 0.15f)
    drawLine(frame, Offset(center.x - half, center.y), Offset(center.x + half, center.y), half * 0.15f)
}

private const val GRID_ALPHA = 0.25f
private val BEAM_PLATE_CORNER = 16.dp
private val SUN_CORE = Color(0xFFFFF3C4)
