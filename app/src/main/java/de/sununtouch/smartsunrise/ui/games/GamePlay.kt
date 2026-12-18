package de.sununtouch.smartsunrise.ui.games

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.data.SettingsRepository
import de.sununtouch.smartsunrise.domain.AppSettings
import de.sununtouch.smartsunrise.domain.DismissTaskLevel
import de.sununtouch.smartsunrise.domain.EarlyBird
import de.sununtouch.smartsunrise.domain.GameRecord
import de.sununtouch.smartsunrise.domain.GameRecords
import de.sununtouch.smartsunrise.domain.MiniGame
import de.sununtouch.smartsunrise.domain.RoosterDuel
import de.sununtouch.smartsunrise.domain.RoosterMatch
import de.sununtouch.smartsunrise.domain.SnoozeHunt
import de.sununtouch.smartsunrise.domain.Sun2048
import de.sununtouch.smartsunrise.domain.SunHopper
import de.sununtouch.smartsunrise.ui.theme.AppTheme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val SUN = Color(0xFFFFC93C)
private val CLOUD = Color(0xFFF4F6FA)
private const val SCORE_FOR_FULL_DAY = 20f
private const val SWIPE_DISTANCE = 40f

/**
 * A first height of the field, in the units of the games, until the canvas has measured the real one. Nothing moves
 * before that, and later rounds start with the measured height.
 */
private const val FIRST_HEIGHT = 2f

/** What every game gets: its visit with the cards, its stored results, the sounds, and how a round ends. */
internal class GameContext(
    val session: GameSession,
    val record: GameRecord?,
    val feedback: GameFeedback,
    /** Ends the round with its result, which shows the end card and stores the result. */
    val finish: (Int) -> Unit,
    /** Stores a result and leaves, for a game that can be left in the middle, such as Sun 2048. */
    val finishAndClose: (Int) -> Unit,
    val close: () -> Unit,
    val settings: AppSettings,
    /** Keeps the highest tile of Sun 2048 reached so far. */
    val recordHighest: (Int) -> Unit,
    val setTilt: (Boolean) -> Unit,
    val setTrainingLevel: (DismissTaskLevel) -> Unit,
    /** A board for the first round of Sun 2048 instead of two random tiles, for the screenshots. */
    val startBoard: IntArray? = null,
)

/**
 * One of the games, which stores each finished round with its day among the best. The visit of the game lives in a
 * [GameVisit] of the navigation entry, so a rotation keeps the round (#66): a running game comes back paused, as the
 * app was left for a moment, and a finished one shows its end card again.
 */
@Composable
fun GameScreen(game: MiniGame, repository: SettingsRepository, onClose: () -> Unit) {
    val visit: GameVisit = viewModel()
    CompositionLocalProvider(LocalGameVisit provides visit) {
        GameScreen(game, repository, onClose, visit.session, storeScope = visit.viewModelScope)
    }
}

/**
 * [GameScreen] with a given [session], and for Sun 2048 a [startBoard] of levels, so that the screenshots can show a
 * game in the middle of a round.
 *
 * @param storeScope Where results are stored; the scope of the [GameVisit], so that a rotation does not lose one.
 */
@Composable
internal fun GameScreen(
    game: MiniGame,
    repository: SettingsRepository,
    onClose: () -> Unit,
    session: GameSession,
    startBoard: IntArray? = null,
    storeScope: CoroutineScope? = null,
) {
    val settings by repository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val compositionScope = rememberCoroutineScope()
    val scope = storeScope ?: compositionScope
    val feedback = rememberGameFeedback(settings.gameSounds, settings.gameVibration)
    val context = GameContext(
        session = session,
        // A training keeps its best times per level, so that an easy round does not beat a hard one.
        record = if (game.isTraining) {
            settings.trainingRecords[GameRecords.trainingKey(game, settings.trainingLevel)]
        } else {
            settings.gameRecords[game]
        },
        feedback = feedback,
        finish = { score ->
            session.end(score)
            val level = settings.trainingLevel
            scope.launch {
                // Stored to the end even when the game is left in this moment, so that no result gets lost.
                val place = withContext(NonCancellable) {
                    if (game.isTraining) repository.recordTrainingScore(game, level, score) else repository.recordGameScore(game, score)
                }
                session.placed(place)
                feedback.play(if (place == 0) GameCue.RECORD else GameCue.OVER)
            }
        },
        finishAndClose = { score ->
            scope.launch {
                withContext(NonCancellable) { repository.recordGameScore(game, score) }
                onClose()
            }
        },
        close = onClose,
        settings = settings,
        recordHighest = { level ->
            if (level > settings.sun2048BestLevel) scope.launch { repository.recordSun2048Level(level) }
        },
        setTilt = { tilt -> scope.launch { repository.setEarlyBirdTilt(tilt) } },
        setTrainingLevel = { level -> scope.launch { repository.setTrainingLevel(level) } },
        startBoard = startBoard,
    )
    when (game) {
        MiniGame.SUN_HOPPER -> SunHopperGame(context)
        MiniGame.SNOOZE_HUNT -> SnoozeHuntGame(context)
        MiniGame.EARLY_BIRD -> EarlyBirdGame(context)
        MiniGame.ROOSTER_DUEL -> RoosterDuelGame(context)
        MiniGame.SUN_2048 -> Sun2048Game(context)
        MiniGame.TIME_SENSE -> TimeSenseGame(context)
        MiniGame.STAR_SIGNS -> StarSignsGame(context)
        MiniGame.SHEEP_COUNT -> SheepCountGame(context)
        MiniGame.LIGHT_BEAM -> LightBeamGame(context)
        MiniGame.TRAIN_MATH, MiniGame.TRAIN_SUN, MiniGame.TRAIN_MEMORY, MiniGame.TRAIN_SHAKE -> TrainingGame(game, context)
    }
}

@Composable
private fun SunHopperGame(context: GameContext) {
    val session = context.session
    var frame by remember { mutableLongStateOf(0L) }
    var fieldHeight by rememberKept("SunHopperGame.fieldHeight", null) { mutableFloatStateOf(FIRST_HEIGHT) }
    val game = rememberKept("SunHopperGame.game", session.round) { SunHopper(fieldHeight) }
    var isReported by rememberKept("SunHopperGame.isReported", session.round) { mutableStateOf(false) }
    var points by rememberKept("SunHopperGame.points", session.round) { mutableIntStateOf(0) }
    // G5: "Los" and "Nochmal" are the first hop, so a round needs no second tap to start.
    LaunchedEffect(game, session.phase) {
        if (session.isPlaying && !game.isStarted) {
            game.flap()
            frame++
        }
    }
    GameLoop(isRunning = session.isPlaying && game.isStarted && !game.isOver) { seconds ->
        game.step(seconds)
        frame++
        if (game.score > points) {
            points = game.score
            context.feedback.play(GameCue.POINT)
        }
        if (game.isOver && !isReported) {
            isReported = true
            context.feedback.play(GameCue.HIT)
            context.finish(game.score)
        }
    }
    GameFrame(MiniGame.SUN_HOPPER, session, game.score.toString().also { frame }, context.record, context.close) {
        GameFieldBox(MiniGame.SUN_HOPPER, keepHeight = if (game.isStarted) game.height else null) {
            Canvas(
                Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .onSizeChanged {
                        fieldHeight = it.height.toFloat() / it.width
                        game.fit(fieldHeight)
                        frame++
                    }
                    .pointerInput(game) {
                        detectTapGestures {
                            if (session.isPlaying && !game.isOver) game.flap()
                            frame++
                        }
                    },
            ) {
                // Reads the frame, so that the field is drawn again on every step.
                frame.let { }
                val unit = size.width
                // The sky grows lighter with every point, from night to day above the warm horizon, and the stars fade.
                val day = (game.score / SCORE_FOR_FULL_DAY).coerceAtMost(1f)
                val sky = gameColors(MiniGame.SUN_HOPPER)
                drawRect(Brush.verticalGradient(listOf(lerp(sky.top, GamePalette.HOPPER_DAY_TOP, day), sky.bottom)))
                STARS.forEach { star ->
                    drawCircle(Color.White.copy(alpha = (1 - day) * STAR_ALPHA), star.z * unit, Offset(star.x * unit, star.y * size.height))
                }
                // Far clouds move at a part of the speed, which makes the sky look deep.
                FAR_CLOUDS.forEach { far ->
                    val x = ((far.x - game.distance * FAR_SPEED) % FAR_SPAN + FAR_SPAN) % FAR_SPAN - FAR_MARGIN
                    drawOval(CLOUD.copy(alpha = FAR_ALPHA), Offset(x * unit, far.y * size.height), Size(far.z * unit, far.z * FAR_HEIGHT * unit))
                }
                // Each column of clouds is white above and lit by the sun below, with a dark rim against the warm horizon.
                val cloudLight = Brush.verticalGradient(listOf(GamePalette.HOPPER_CLOUD.fill, GamePalette.HOPPER_CLOUD_LIT))
                val rim = rimWidth(SunHopper.CLOUD_HALF_WIDTH * unit)
                game.clouds.forEach { clouds ->
                    val left = (clouds.x - SunHopper.CLOUD_HALF_WIDTH) * unit
                    val width = SunHopper.CLOUD_HALF_WIDTH * 2 * unit
                    val gapTop = (clouds.gapCenter - SunHopper.GAP / 2) * unit
                    val gapBottom = (clouds.gapCenter + SunHopper.GAP / 2) * unit
                    listOf(GamePalette.HOPPER_CLOUD.rim to rim, null to 0f).forEach { (rimColor, grow) ->
                        val corner = CornerRadius(width / 2 + grow)
                        val topLeft = Offset(left - grow, -width - grow)
                        val bottomLeft = Offset(left - grow, gapBottom - grow)
                        val topSize = Size(width + 2 * grow, gapTop + width + 2 * grow)
                        val bottomSize = Size(width + 2 * grow, size.height - gapBottom + width + 2 * grow)
                        if (rimColor != null) {
                            drawRoundRect(rimColor, topLeft, topSize, corner)
                            drawRoundRect(rimColor, bottomLeft, bottomSize, corner)
                        } else {
                            drawRoundRect(cloudLight, topLeft, topSize, corner)
                            drawRoundRect(cloudLight, bottomLeft, bottomSize, corner)
                        }
                        // Puffs at the ends that face the gap, so that the columns look like clouds.
                        drawPuffs(left + width / 2, gapTop - width * PUFF_DEPTH, width, grow, rimColor ?: GamePalette.HOPPER_CLOUD.fill)
                        drawPuffs(left + width / 2, gapBottom + width * PUFF_DEPTH, width, grow, rimColor ?: GamePalette.HOPPER_CLOUD_LIT)
                    }
                }
                drawSun(Offset(SunHopper.SUN_X * unit, game.sunY * unit), SunHopper.RADIUS * unit)
            }
        }
    }
}

private const val PUFF_DEPTH = 0.15f

/** A point of the background: where it is, in fractions of the field, and its size. */
private class BackPoint(val x: Float, val y: Float, val z: Float)

private val STARS = Random(STAR_SEED).let { random ->
    List(STAR_COUNT) { BackPoint(random.nextFloat(), random.nextFloat() * STAR_DEPTH, STAR_SIZE * (1 + random.nextFloat())) }
}
private val FAR_CLOUDS = Random(FAR_SEED).let { random ->
    List(FAR_COUNT) { index -> BackPoint(index * FAR_SPAN / FAR_COUNT, random.nextFloat() * FAR_DEPTH, FAR_WIDTH * (1 + random.nextFloat())) }
}
private const val STAR_SEED = 7
private const val STAR_COUNT = 40
private const val STAR_DEPTH = 0.8f
private const val STAR_SIZE = 0.003f
private const val STAR_ALPHA = 0.8f
private const val FAR_SEED = 11
private const val FAR_COUNT = 5
private const val FAR_SPAN = 1.6f
private const val FAR_MARGIN = 0.3f
private const val FAR_DEPTH = 0.7f
private const val FAR_WIDTH = 0.2f
private const val FAR_HEIGHT = 0.3f
private const val FAR_SPEED = 0.3f
private const val FAR_ALPHA = 0.18f
private const val RAYS = 8

/** Three round puffs in [color], each [grow] larger than the cloud itself, for drawing its rim below it. */
private fun DrawScope.drawPuffs(centerX: Float, centerY: Float, width: Float, grow: Float, color: Color) {
    drawCircle(color, width * 0.42f + grow, Offset(centerX - width * 0.42f, centerY))
    drawCircle(color, width * 0.55f + grow, Offset(centerX, centerY))
    drawCircle(color, width * 0.42f + grow, Offset(centerX + width * 0.42f, centerY))
}

/** The sun of the hopper: rays and a disc with a soft glow inside, all with a rim against the warm horizon. */
private fun DrawScope.drawSun(center: Offset, radius: Float) {
    val colors = GamePalette.HOPPER_SUN
    val rim = rimWidth(radius)
    listOf(colors.rim to rim, colors.fill to 0f).forEach { (color, grow) ->
        repeat(RAYS) { index ->
            rotate(360f / RAYS * index, center) {
                drawLine(color, Offset(center.x, center.y - radius * 1.3f), Offset(center.x, center.y - radius * 1.7f), radius * 0.25f + 2 * grow, StrokeCap.Round)
            }
        }
    }
    drawCircle(colors.rim, radius + rim, center)
    drawCircle(Brush.radialGradient(listOf(SUN_CORE, colors.fill), center, radius), radius, center)
}

private val SUN_CORE = Color(0xFFFFF3C4)

/**
 * A small alarm clock with two bells, which shakes harder as its time runs out: the body in the fill of [colors], with
 * a rim and hands in its rim color around a white face.
 */
private fun DrawScope.drawClock(center: Offset, radius: Float, colors: ObjectColors, shake: Float = 0f) {
    val rim = rimWidth(radius)
    val bellLeft = Offset(center.x - radius * 0.62f, center.y - radius * 0.72f)
    val bellRight = Offset(center.x + radius * 0.62f, center.y - radius * 0.72f)
    rotate(shake, center) {
        listOf(colors.rim to rim, colors.fill to 0f).forEach { (color, grow) ->
            drawCircle(color, radius * 0.32f + grow, bellLeft)
            drawCircle(color, radius * 0.32f + grow, bellRight)
            drawCircle(color, radius + grow, center)
        }
        drawCircle(Color.White, radius * 0.72f, center)
        drawLine(colors.rim, center, Offset(center.x, center.y - radius * 0.5f), radius * 0.12f, StrokeCap.Round)
        drawLine(colors.rim, center, Offset(center.x + radius * 0.38f, center.y), radius * 0.12f, StrokeCap.Round)
    }
}

/** A sleeping cat, which wants no tap: a round head with ears, and closed eyes, with a rim around it. */
private fun DrawScope.drawCat(center: Offset, radius: Float, colors: ObjectColors) {
    val rim = rimWidth(radius)
    drawCatShape(center, radius + rim, colors.rim)
    drawCatShape(center, radius, colors.fill)
    val eye = radius * 0.3f
    listOf(-1f, 1f).forEach { side ->
        drawArc(
            color = colors.rim,
            startAngle = 20f,
            sweepAngle = 140f,
            useCenter = false,
            topLeft = Offset(center.x + side * radius * 0.4f - eye / 2, center.y - eye / 2),
            size = Size(eye, eye),
            style = Stroke(radius * 0.08f, cap = StrokeCap.Round),
        )
    }
}

private fun DrawScope.drawCatShape(center: Offset, radius: Float, color: Color) {
    val ear = Path().apply {
        moveTo(center.x - radius * 0.85f, center.y - radius * 0.3f)
        lineTo(center.x - radius * 0.6f, center.y - radius * 1.15f)
        lineTo(center.x - radius * 0.15f, center.y - radius * 0.75f)
        close()
        moveTo(center.x + radius * 0.85f, center.y - radius * 0.3f)
        lineTo(center.x + radius * 0.6f, center.y - radius * 1.15f)
        lineTo(center.x + radius * 0.15f, center.y - radius * 0.75f)
        close()
    }
    drawPath(ear, color)
    drawCircle(color, radius, center)
}

private const val SHAKE_FROM = 0.6f
private const val SHAKE_SPEED = 40f
private const val SHAKE_DEGREES = 12f

@Composable
private fun SnoozeHuntGame(context: GameContext) {
    val session = context.session
    var frame by remember { mutableLongStateOf(0L) }
    var fieldHeight by rememberKept("SnoozeHuntGame.fieldHeight", null) { mutableFloatStateOf(FIRST_HEIGHT) }
    val game = rememberKept("SnoozeHuntGame.game", session.round) { SnoozeHunt(fieldHeight) }
    var isReported by rememberKept("SnoozeHuntGame.isReported", session.round) { mutableStateOf(false) }
    var misses by rememberKept("SnoozeHuntGame.misses", session.round) { mutableIntStateOf(0) }
    GameLoop(isRunning = session.isPlaying && !game.isOver) { seconds ->
        game.step(seconds)
        frame++
        if (game.misses > misses) {
            misses = game.misses
            context.feedback.play(GameCue.HIT)
        }
        if (game.isOver && !isReported) {
            isReported = true
            context.finish(game.score)
        }
    }
    GameFrame(MiniGame.SNOOZE_HUNT, session, game.score.toString().also { frame }, context.record, context.close) {
        GameFieldBox(MiniGame.SNOOZE_HUNT, keepHeight = if (session.phase != GamePhase.READY) game.height else null) {
            Canvas(
                Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .onSizeChanged {
                        fieldHeight = it.height.toFloat() / it.width
                        game.fit(fieldHeight)
                        frame++
                    }
                    .pointerInput(game) {
                        detectTapGestures { offset ->
                            if (session.isPlaying && !game.isOver) {
                                val before = game.score
                                game.tap(offset.x / size.width, offset.y / size.width)
                                if (game.score > before) context.feedback.play(GameCue.POINT)
                            }
                            frame++
                        }
                    },
            ) {
                // Reads the frame, so that the field is drawn again on every step.
                frame.let { }
                drawRect(gameColors(MiniGame.SNOOZE_HUNT).brush)
                val unit = size.width
                game.clocks.forEach { clock ->
                    val center = Offset(clock.x * unit, clock.y * unit)
                    val radius = SnoozeHunt.RADIUS * unit
                    if (clock.kind == SnoozeHunt.Kind.CAT) {
                        drawCat(center, radius * 0.8f, GamePalette.HUNT_CAT)
                        return@forEach
                    }
                    val colors = if (clock.kind == SnoozeHunt.Kind.GOLDEN) GamePalette.HUNT_GOLDEN else GamePalette.HUNT_CLOCK
                    val color = lerp(colors.fill, GamePalette.HUNT_WARNING.fill, clock.share)
                    // A ring shows the time left, and the clock shakes once it is about to ring out.
                    val ring = radius * 0.12f
                    listOf(colors.rim to ring + 2 * rimWidth(ring), color to ring).forEach { (ringColor, width) ->
                        drawArc(
                            color = ringColor,
                            startAngle = -90f,
                            sweepAngle = 360f * (1 - clock.share),
                            useCenter = false,
                            topLeft = Offset(center.x - radius * 1.25f, center.y - radius * 1.25f),
                            size = Size(radius * 2.5f, radius * 2.5f),
                            style = Stroke(width, cap = StrokeCap.Round),
                        )
                    }
                    val shake = if (clock.share > SHAKE_FROM) sin(clock.age * SHAKE_SPEED) * SHAKE_DEGREES else 0f
                    drawClock(center, radius * 0.8f, ObjectColors(color, colors.rim), shake)
                }
            }
            FieldLabel(
                stringResource(R.string.game_misses, game.misses, SnoozeHunt.MAX_MISSES).also { frame },
                MiniGame.SNOOZE_HUNT,
                modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                style = AppTheme.type.body,
            )
            if (game.multiplier > 1) {
                FieldLabel(
                    stringResource(R.string.game_combo, game.multiplier).also { frame },
                    MiniGame.SNOOZE_HUNT,
                    modifier = Modifier.align(Alignment.TopCenter).padding(16.dp),
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                )
            }
        }
    }
}

@Composable
private fun EarlyBirdGame(context: GameContext) {
    val session = context.session
    var frame by remember { mutableLongStateOf(0L) }
    var fieldHeight by rememberKept("EarlyBirdGame.fieldHeight", null) { mutableFloatStateOf(FIRST_HEIGHT) }
    val game = rememberKept("EarlyBirdGame.game", session.round) { EarlyBird(fieldHeight) }
    var isReported by rememberKept("EarlyBirdGame.isReported", session.round) { mutableStateOf(false) }
    var points by rememberKept("EarlyBirdGame.points", session.round) { mutableIntStateOf(0) }
    var lives by rememberKept("EarlyBirdGame.lives", session.round) { mutableIntStateOf(game.lives) }
    GameLoop(isRunning = session.isPlaying && !game.isOver) { seconds ->
        game.step(seconds)
        frame++
        if (game.score > points) {
            points = game.score
            context.feedback.play(GameCue.POINT)
        }
        if (game.lives < lives) {
            lives = game.lives
            context.feedback.play(GameCue.HIT)
        }
        if (game.isOver && !isReported) {
            isReported = true
            context.finish(game.score)
        }
    }
    GameFrame(MiniGame.EARLY_BIRD, session, game.score.toString().also { frame }, context.record, context.close) {
        GameFieldBox(MiniGame.EARLY_BIRD, keepHeight = if (session.phase != GamePhase.READY) game.height else null) {
            Canvas(
                Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .onSizeChanged {
                        fieldHeight = it.height.toFloat() / it.width
                        game.fit(fieldHeight)
                        frame++
                    }
                    .pointerInput(game) {
                        detectTapGestures { offset ->
                            if (session.isPlaying) game.moveBird(offset.x / size.width)
                            frame++
                        }
                    }
                    .pointerInput(game) {
                        detectDragGestures { change, _ ->
                            if (session.isPlaying) game.moveBird(change.position.x / size.width)
                            frame++
                        }
                    },
            ) {
                // Reads the frame, so that the field is drawn again on every step.
                frame.let { }
                val unit = size.width
                drawRect(gameColors(MiniGame.EARLY_BIRD).brush)
                game.items.forEach { item ->
                    val center = Offset(item.x * unit, item.y * unit)
                    val radius = EarlyBird.ITEM_RADIUS * unit
                    when (item.kind) {
                        EarlyBird.Kind.WORM -> drawWorm(center, radius, GamePalette.BIRD_WORM)
                        EarlyBird.Kind.BIG_WORM -> drawWorm(center, radius * BIG_WORM_SIZE, GamePalette.BIRD_BIG_WORM)
                        EarlyBird.Kind.CLOCK -> drawClock(center, radius, GamePalette.BIRD_CLOCK)
                        EarlyBird.Kind.COFFEE -> drawCoffee(center, radius)
                    }
                }
                drawBird(Offset(game.birdX * unit, game.birdY * unit), EarlyBird.BIRD_HALF_WIDTH * unit)
                if (game.slowSeconds > 0f) drawRect(SLOW_TINT)
            }
            if (game.slowSeconds > 0f) {
                FieldLabel(
                    stringResource(R.string.game_slow_motion).also { frame },
                    MiniGame.EARLY_BIRD,
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                )
            }
            // Lives and the tilt switch below each other, so that they also fit side by side in a narrow field.
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
            ) {
                FieldLabel(
                    stringResource(R.string.game_lives, game.lives).also { frame },
                    MiniGame.EARLY_BIRD,
                    style = AppTheme.type.body,
                )
                FilterChip(
                    selected = context.settings.earlyBirdTilt,
                    onClick = { context.setTilt(!context.settings.earlyBirdTilt) },
                    label = { Text(stringResource(R.string.game_tilt)) },
                    // The chip keeps the colors of the theme on a filled ground, as the field behind it is the game's own.
                    colors = FilterChipDefaults.filterChipColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                )
            }
            if (context.settings.earlyBirdTilt) TiltSteering(session.isPlaying) { dx -> game.nudgeBird(dx) }
        }
    }
}

private fun DrawScope.drawWorm(center: Offset, radius: Float, colors: ObjectColors) {
    val path = Path()
    val segments = 4
    for (segment in 0..segments) {
        val x = center.x - radius + 2 * radius * segment / segments
        val y = center.y + sin(segment * PI / 2).toFloat() * radius * 0.35f
        if (segment == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    val width = radius * 0.55f
    drawPath(path, colors.rim, style = Stroke(width + 2 * rimWidth(width), cap = StrokeCap.Round))
    drawPath(path, colors.fill, style = Stroke(width, cap = StrokeCap.Round))
}

/** A cup of coffee with steam, which slows everything down; a light rim keeps the dark cup visible on the dark sky. */
private fun DrawScope.drawCoffee(center: Offset, radius: Float) {
    val colors = GamePalette.BIRD_COFFEE
    val rim = rimWidth(radius)
    listOf(colors.rim to rim, colors.fill to 0f).forEach { (color, grow) ->
        drawRoundRect(
            color,
            Offset(center.x - radius * 0.7f - grow, center.y - radius * 0.5f - grow),
            Size(radius * 1.4f + 2 * grow, radius * 1.2f + 2 * grow),
            CornerRadius(radius * 0.3f + grow),
        )
        drawCircle(color, radius * 0.35f, Offset(center.x + radius * 0.8f, center.y), style = Stroke(radius * 0.18f + 2 * grow))
    }
    drawLine(colors.rim, Offset(center.x - radius * 0.2f, center.y - radius * 0.7f), Offset(center.x - radius * 0.1f, center.y - radius * 1.1f), radius * 0.12f, StrokeCap.Round)
    drawLine(colors.rim, Offset(center.x + radius * 0.2f, center.y - radius * 0.7f), Offset(center.x + radius * 0.3f, center.y - radius * 1.1f), radius * 0.12f, StrokeCap.Round)
}

/** Moves the bird as the phone is tilted, while the game runs, from the acceleration sensor. */
@Composable
private fun TiltSteering(isRunning: Boolean, onNudge: (Float) -> Unit) {
    val context = LocalContext.current
    val nudge by rememberUpdatedState(onNudge)
    DisposableEffect(isRunning) {
        val sensors = context.getSystemService(SensorManager::class.java)
        val accelerometer = sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                // Tilting to the right makes the first value negative.
                nudge(-event.values[0] * TILT_FACTOR)
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
        }
        if (isRunning && accelerometer != null) sensors.registerListener(listener, accelerometer, SensorManager.SENSOR_DELAY_GAME)
        onDispose { sensors?.unregisterListener(listener) }
    }
}

private const val TILT_FACTOR = 0.004f
private const val BIG_WORM_SIZE = 1.4f
private val SLOW_TINT = Color(0x2A4FC3F7)
private val BIRD_WING = Color(0xFFFFE08A)
private val BIRD_BEAK = Color(0xFFEF8354)

/** The bird: a round body with a soft light, a wing and a beak, and a rim against the light ground. */
private fun DrawScope.drawBird(center: Offset, halfWidth: Float) {
    val colors = GamePalette.BIRD
    val body = halfWidth * 0.7f
    val beak = Path().apply {
        moveTo(center.x + body * 0.85f, center.y - body * 0.2f)
        lineTo(center.x + body * 1.45f, center.y)
        lineTo(center.x + body * 0.85f, center.y + body * 0.2f)
        close()
    }
    drawPath(beak, colors.rim, style = Stroke(rimWidth(body) * 2, join = StrokeJoin.Round))
    drawPath(beak, BIRD_BEAK)
    drawRimmedCircle(colors, body, center)
    drawCircle(
        Brush.radialGradient(listOf(BIRD_WING, colors.fill), Offset(center.x - body * 0.35f, center.y - body * 0.05f), body * 0.55f),
        body * 0.55f,
        Offset(center.x - body * 0.35f, center.y - body * 0.05f),
    )
    drawCircle(colors.rim, body * 0.12f, Offset(center.x + body * 0.35f, center.y - body * 0.3f))
}

@Composable
private fun RoosterDuelGame(context: GameContext) {
    val session = context.session
    var isTwo by rememberSaveable { mutableStateOf(false) }
    val duel = rememberKept("RoosterDuelGame.duel", session.round) { RoosterDuel() }
    val match = rememberKept("RoosterDuelGame.match.$isTwo", session.round) { RoosterMatch() }
    var frame by remember { mutableLongStateOf(0L) }
    var shakeTime by remember { mutableFloatStateOf(0f) }
    val state = duel.state.also { frame }
    val matchState = match.state.also { frame }
    // A pause ends a wait, as the clock must not ring while nobody looks, and the round starts again by a tap.
    LaunchedEffect(session.phase) {
        if (!session.isPlaying) {
            duel.cancel()
            match.cancel()
            frame++
        }
    }
    val isActive = session.isPlaying && if (isTwo) {
        matchState is RoosterMatch.State.Waiting || matchState is RoosterMatch.State.Ringing
    } else {
        state is RoosterDuel.State.Waiting || state is RoosterDuel.State.Ringing
    }
    GameLoop(isRunning = isActive) { seconds ->
        val now = System.currentTimeMillis()
        val wasRinging = duel.state is RoosterDuel.State.Ringing || match.state is RoosterMatch.State.Ringing
        if (isTwo) match.update(now) else duel.update(now)
        val isRinging = duel.state is RoosterDuel.State.Ringing || match.state is RoosterMatch.State.Ringing
        if (!wasRinging && isRinging) context.feedback.play(GameCue.POINT)
        shakeTime += seconds
        frame++
    }
    val score = when {
        // As the lower player counts, the only one who reads the app bar the right way up.
        isTwo -> stringResource(R.string.game_duel_two_score, match.wins[0], match.wins[1])
        duel.times.isEmpty() -> ""
        else -> stringResource(R.string.game_score_ms, duel.average)
    }
    GameFrame(MiniGame.ROOSTER_DUEL, session, score.also { frame }, context.record, context.close) {
        // The choice between alone and two, only before the first round, as it starts the game anew.
        val isFresh = if (isTwo) {
            match.wins.sum() == 0 && matchState is RoosterMatch.State.Idle
        } else {
            duel.times.isEmpty() && state is RoosterDuel.State.Idle
        }
        val showsChoice = session.isPlaying && isFresh
        var choiceHeight by remember { mutableStateOf(0.dp) }
        val reserve = if (showsChoice) choiceHeight else 0.dp
        if (isTwo) {
            TwoPlayerField(match, matchState, shakeTime, session.isPlaying, reserve, context.feedback) { frame++ }
        } else {
            SoloField(duel, state, shakeTime, session.isPlaying, reserve, context) { frame++ }
        }
        if (showsChoice) {
            val labels = listOf(stringResource(R.string.game_duel_alone), stringResource(R.string.game_duel_two))
            // Both segments as wide as the longer label needs on one line, with the check mark, where the field has
            // room (the row's own measure leaves out the check mark and wrapped "Zu zweit" at 200 %), and both as
            // high as the higher one when a label still has to wrap.
            val measurer = rememberTextMeasurer()
            val labelStyle = MaterialTheme.typography.labelLarge
            val density = LocalDensity.current
            val segmentWidth = with(density) {
                labels.maxOf { measurer.measure(it, labelStyle, maxLines = 1).size.width }.toDp()
            } + SEGMENT_EXTRA_WIDTH
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .onSizeChanged { choiceHeight = with(density) { it.height.toDp() } }
                    .padding(16.dp)
                    .width(segmentWidth * 2)
                    .height(IntrinsicSize.Min),
            ) {
                listOf(false, true).forEachIndexed { index, two ->
                    SegmentedButton(
                        modifier = Modifier.fillMaxHeight(),
                        selected = isTwo == two,
                        onClick = {
                            isTwo = two
                            frame++
                        },
                        shape = SegmentedButtonDefaults.itemShape(index, 2),
                        // A filled ground, as the field behind it has the game's own colors.
                        colors = SegmentedButtonDefaults.colors(inactiveContainerColor = MaterialTheme.colorScheme.surfaceContainer),
                    ) { Text(labels[index], textAlign = TextAlign.Center) }
                }
            }
        }
    }
}

/** Five rounds alone, with the times so far below the clock and clear of the lowest [reserve] of the field. */
@Composable
private fun SoloField(
    duel: RoosterDuel,
    state: RoosterDuel.State,
    shakeTime: Float,
    isPlaying: Boolean,
    reserve: Dp,
    context: GameContext,
    onChange: () -> Unit,
) {
    // While the clock rings the field turns light, so that the moment cannot be missed.
    val field = if (state is RoosterDuel.State.Ringing) GamePalette.ROOSTER_RINGING else gameColors(MiniGame.ROOSTER_DUEL)
    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(field.brush)
            .pointerInput(duel) {
                detectTapGestures {
                    val now = System.currentTimeMillis()
                    when {
                        !isPlaying || duel.isOver -> Unit
                        duel.state is RoosterDuel.State.Waiting || duel.state is RoosterDuel.State.Ringing -> {
                            duel.tap(now)
                            if (duel.state is RoosterDuel.State.TooEarly) context.feedback.play(GameCue.HIT)
                            if (duel.isOver) context.finish(duel.average)
                        }
                        else -> duel.start(now)
                    }
                    onChange()
                }
            },
    ) {
        val clockSize = maxWidth * SOLO_CLOCK_SHARE
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
            modifier = Modifier.centeredAbove(reserve).fillMaxWidth().padding(vertical = 16.dp),
        ) {
            if (state is RoosterDuel.State.Ringing) RingingClock(clockSize, shakeTime)
            val next = duel.times.size + 1
            val text = when (state) {
                is RoosterDuel.State.Waiting -> stringResource(R.string.game_duel_wait)
                is RoosterDuel.State.Ringing -> stringResource(R.string.game_duel_now)
                is RoosterDuel.State.Done -> stringResource(R.string.game_duel_result, state.millis, next)
                RoosterDuel.State.TooEarly -> stringResource(R.string.game_duel_too_early, RoosterDuel.FALSE_START_MILLIS, next)
                RoosterDuel.State.Idle -> if (duel.times.isEmpty()) {
                    stringResource(R.string.game_duel_start)
                } else {
                    stringResource(R.string.game_duel_next, next)
                }
            }
            FieldLabel(text, MiniGame.ROOSTER_DUEL, Modifier.padding(horizontal = 24.dp), style = AppTheme.type.titleLarge)
            FieldLabel(
                stringResource(R.string.game_duel_round, duel.times.size.coerceAtMost(RoosterDuel.ROUNDS), RoosterDuel.ROUNDS),
                MiniGame.ROOSTER_DUEL,
                style = AppTheme.type.body,
            )
            if (duel.times.isNotEmpty()) {
                FieldLabel(
                    duel.times.map { stringResource(R.string.game_score_ms, it) }.joinToString("  ·  "),
                    MiniGame.ROOSTER_DUEL,
                    Modifier.padding(horizontal = 24.dp),
                    style = AppTheme.type.body,
                )
            }
        }
    }
}

/**
 * Two players face each other over the phone: the half of each one, the upper one turned around, shows the same
 * round from their side. The texts of the lower one keep clear of the lowest [reserve] of the field. The [state] of the
 * [match] is passed on its own, as the match stays the same object and a change in it alone would not be shown.
 */
@Composable
private fun TwoPlayerField(
    match: RoosterMatch,
    state: RoosterMatch.State,
    shakeTime: Float,
    isPlaying: Boolean,
    reserve: Dp,
    feedback: GameFeedback,
    onChange: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        // Player 1 sits on the far side, so that half is upside down for the one holding the phone.
        PlayerHalf(match, state, player = 1, shakeTime, isPlaying, 0.dp, feedback, onChange, Modifier.weight(1f).rotate(180f))
        HorizontalDivider(thickness = 2.dp)
        PlayerHalf(match, state, player = 0, shakeTime, isPlaying, reserve, feedback, onChange, Modifier.weight(1f))
    }
}

@Composable
private fun PlayerHalf(
    match: RoosterMatch,
    state: RoosterMatch.State,
    player: Int,
    shakeTime: Float,
    isPlaying: Boolean,
    reserve: Dp,
    feedback: GameFeedback,
    onChange: () -> Unit,
    modifier: Modifier,
) {
    val winner = match.winner
    val isWinnerHere = (state as? RoosterMatch.State.RoundWon)?.player == player
    val field = when {
        state is RoosterMatch.State.Ringing -> GamePalette.ROOSTER_RINGING
        isWinnerHere -> GamePalette.ROOSTER_WON
        else -> gameColors(MiniGame.ROOSTER_DUEL)
    }
    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .background(field.brush)
            .pointerInput(match) {
                detectTapGestures {
                    val now = System.currentTimeMillis()
                    when {
                        !isPlaying -> Unit
                        match.winner != null -> {
                            match.wins.fill(0)
                            match.start(now)
                        }
                        match.state is RoosterMatch.State.Waiting || match.state is RoosterMatch.State.Ringing -> {
                            match.tap(player, now)
                            val result = match.state as? RoosterMatch.State.RoundWon
                            feedback.play(if (result?.byFalseStart == true) GameCue.HIT else if (match.winner != null) GameCue.RECORD else GameCue.POINT)
                        }
                        else -> match.start(now)
                    }
                    onChange()
                }
            },
    ) {
        val clockSize = maxWidth * TWO_CLOCK_SHARE
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            modifier = Modifier.centeredAbove(reserve).fillMaxWidth().padding(vertical = 8.dp),
        ) {
            if (state is RoosterMatch.State.Ringing) RingingClock(clockSize, shakeTime)
            val mine = match.wins[player]
            val theirs = match.wins[1 - player]
            val text = when {
                winner == player -> stringResource(R.string.game_duel_two_winner, mine, theirs)
                winner != null -> stringResource(R.string.game_duel_two_loser, mine, theirs)
                state is RoosterMatch.State.Waiting -> stringResource(R.string.game_duel_wait)
                state is RoosterMatch.State.Ringing -> stringResource(R.string.game_duel_now)
                state is RoosterMatch.State.RoundWon && state.byFalseStart && !isWinnerHere -> stringResource(R.string.game_duel_two_false)
                state is RoosterMatch.State.RoundWon && isWinnerHere -> stringResource(R.string.game_duel_two_won)
                state is RoosterMatch.State.RoundWon -> stringResource(R.string.game_duel_two_lost)
                else -> stringResource(R.string.game_duel_two_start)
            }
            FieldLabel(text, MiniGame.ROOSTER_DUEL, Modifier.padding(horizontal = 24.dp), style = AppTheme.type.titleLarge)
            if (state !is RoosterMatch.State.Waiting && state !is RoosterMatch.State.Ringing) {
                FieldLabel(
                    if (winner != null) stringResource(R.string.game_duel_two_again) else stringResource(R.string.game_duel_two_score, mine, theirs),
                    MiniGame.ROOSTER_DUEL,
                    style = AppTheme.type.body,
                )
            }
        }
    }
}

/**
 * Places the content in the middle of the field, and higher where it would reach into the lowest [reserve], which
 * something else covers: at a large font in landscape the round lay below the alone / two choice.
 */
private fun Modifier.centeredAbove(reserve: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minHeight = 0))
    val top = minOf((constraints.maxHeight - placeable.height) / 2, constraints.maxHeight - reserve.roundToPx() - placeable.height)
    layout(placeable.width, constraints.maxHeight) { placeable.place(0, top.coerceAtLeast(0)) }
}

/**
 * The shaking clock of the duel while it rings, a square at most [maxSize] wide. It takes only the height that the
 * texts below it leave in the field, so that in a low field (landscape, two halves) "Jetzt!" and the round stay in
 * view and the clocks of two halves never reach into each other.
 */
@Composable
private fun ColumnScope.RingingClock(maxSize: Dp, shakeTime: Float) {
    Canvas(
        Modifier
            .weight(1f, fill = false)
            .sizeIn(maxWidth = maxSize, maxHeight = maxSize)
            .aspectRatio(1f, matchHeightConstraintsFirst = true),
    ) {
        drawClock(center, size.minDimension * 0.4f, RINGING_CLOCK, sin(shakeTime * SHAKE_SPEED) * SHAKE_DEGREES)
    }
}

/** What a segment of the alone / two choice needs beside its label: check mark, gap, padding and border. */
private val SEGMENT_EXTRA_WIDTH = 60.dp

/** The ringing clock of the duel: dark on the light field, with a white face. */
private val RINGING_CLOCK = ObjectColors(GamePalette.ROOSTER_CLOCK, GamePalette.ROOSTER_CLOCK)

/** The width of the ringing clock in a share of the field width, alone and in a half of two players. */
private const val SOLO_CLOCK_SHARE = 0.5f
private const val TWO_CLOCK_SHARE = 0.3f

@Composable
private fun Sun2048Game(context: GameContext) {
    val session = context.session
    var frame by remember { mutableLongStateOf(0L) }
    val game = rememberKept("Sun2048Game.game", session.round) {
        Sun2048().apply { if (session.round == 0) context.startBoard?.let(::setBoard) }
    }
    var isReported by rememberKept("Sun2048Game.isReported", session.round) { mutableStateOf(false) }
    var isCelebrating by rememberKept("Sun2048Game.isCelebrating", session.round) { mutableStateOf(false) }
    var hasCelebrated by rememberKept("Sun2048Game.hasCelebrated", session.round) { mutableStateOf(false) }
    fun move(direction: Sun2048.Direction) {
        if (!session.isPlaying || isCelebrating) return
        val before = game.score
        if (!game.move(direction)) return
        frame++
        if (game.score > before) context.feedback.play(GameCue.POINT)
        context.recordHighest(game.highestLevel)
        if (game.hasSun && !hasCelebrated) {
            hasCelebrated = true
            isCelebrating = true
            context.feedback.play(GameCue.RECORD)
        }
        if (game.isOver && !isReported) {
            isReported = true
            context.finish(game.score)
        }
    }
    // A game of 2048 is often left in the middle, and its result still counts then.
    val leave = {
        if (game.score > 0 && !isReported && session.isPlaying) {
            isReported = true
            context.finishAndClose(game.score)
        } else {
            context.close()
        }
    }
    LaunchedEffect(isCelebrating) {
        if (isCelebrating) {
            delay(CELEBRATION_MILLIS)
            isCelebrating = false
        }
    }
    // Turn by turn, so that leaving the app does not need a pause.
    GameFrame(MiniGame.SUN_2048, session, game.score.toString().also { frame }, context.record, leave, pausesWhenLeft = false) {
        var drag = Offset.Zero
        BoxWithConstraints(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(game) {
                    detectDragGestures(
                        onDragStart = { drag = Offset.Zero },
                        onDragEnd = {
                            if (maxOf(abs(drag.x), abs(drag.y)) > SWIPE_DISTANCE) {
                                move(
                                    if (abs(drag.x) > abs(drag.y)) {
                                        if (drag.x > 0) Sun2048.Direction.RIGHT else Sun2048.Direction.LEFT
                                    } else {
                                        if (drag.y > 0) Sun2048.Direction.DOWN else Sun2048.Direction.UP
                                    },
                                )
                            }
                        },
                    ) { change, amount ->
                        change.consume()
                        drag += amount
                    }
                },
        ) {
            // Reads the frame, so that the board is shown again after every move.
            frame.let { }
            val highest = game.highestLevel
            val best = context.settings.sun2048BestLevel.coerceAtLeast(highest)
            val status = @Composable { style: TextStyle ->
                when {
                    game.hasSun -> Text(stringResource(R.string.game_2048_sun), style = style, textAlign = TextAlign.Center)
                    game.isOver -> Text(stringResource(R.string.game_2048_over), style = style, textAlign = TextAlign.Center)
                }
            }
            // Side by side, each half the width; below each other at a large font, where a word would break, but not
            // beside the board, where the height is short.
            val isLarge = LocalDensity.current.fontScale >= STACKED_BUTTONS_FONT_SCALE
            val buttons = @Composable { isStacked: Boolean ->
                SideBySide(isStacked) {
                    FilledTonalButton(
                        onClick = {
                            if (game.undo()) frame++
                        },
                        enabled = session.isPlaying && game.canUndo,
                        modifier = it,
                    ) { Text(stringResource(R.string.game_undo), textAlign = TextAlign.Center) }
                    // A new game ends this one, whose result counts as well.
                    Button(
                        onClick = {
                            if (game.score > 0 && !isReported) {
                                isReported = true
                                context.finish(game.score)
                            } else {
                                session.again()
                            }
                        },
                        modifier = it,
                    ) { Text(stringResource(R.string.game_new), textAlign = TextAlign.Center) }
                }
            }
            val contentWidth = minOf(maxWidth - 32.dp, SUN_2048_MAX_WIDTH)
            // K3/TB3: the board follows the shorter side. Where a column of board, text and buttons does not fit in
            // the height, as on a phone in landscape, the board stands on the left and the rest on the right.
            if (maxWidth > maxHeight && maxHeight < contentWidth + SUN_2048_COLUMN_RESERVE) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxSize().padding(16.dp),
                ) {
                    Sun2048Board(game.board, Modifier.fillMaxHeight().aspectRatio(1f, matchHeightConstraintsFirst = true))
                    // Scrolls only when it does not fit, so that it does not take the swipes meant for the board.
                    val scroll = rememberScrollState()
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .widthIn(max = SUN_2048_MAX_WIDTH)
                            .verticalScroll(scroll, enabled = scroll.maxValue > 0),
                    ) {
                        Sun2048Info(highest, best)
                        status(AppTheme.type.titleMedium)
                        buttons(false)
                    }
                }
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(contentWidth)
                        .padding(top = 8.dp, bottom = 16.dp),
                ) {
                    Sun2048Info(highest, best)
                    // As large as the width allows, and smaller where text and buttons need the height.
                    Sun2048Board(game.board, Modifier.weight(1f, fill = false).aspectRatio(1f))
                    status(AppTheme.type.titleLarge)
                    buttons(isLarge)
                }
            }
        }
        if (isCelebrating) SunCelebration(Modifier.matchParentSize())
    }
}

private val SUN_2048_MAX_WIDTH = 400.dp
private const val STACKED_BUTTONS_FONT_SCALE = 1.5f

/** Two buttons in a row, each half the width, or below each other at full width when [isStacked]. */
@Composable
private fun SideBySide(isStacked: Boolean, content: @Composable (Modifier) -> Unit) {
    if (isStacked) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            content(Modifier.fillMaxWidth())
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            content(Modifier.weight(1f))
        }
    }
}

/** The height that text and buttons need below and above the board, before the board moves to the side. */
private val SUN_2048_COLUMN_RESERVE = 200.dp

/** "Highest tile" and "Record" above the board, apart on one line, or below each other where they do not fit. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Sun2048Info(highest: Int, best: Int) {
    FlowRow(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
        val style = AppTheme.type.body
        val color = MaterialTheme.colorScheme.onSurfaceVariant
        Text(stringResource(R.string.game_2048_highest, tileText(highest)), style = style, color = color)
        Text(stringResource(R.string.game_2048_record, tileText(best)), style = style, color = color)
    }
}

/** The board of 4 by 4 tiles (SP3), on a raised ground with round corners. */
@Composable
private fun Sun2048Board(board: IntArray, modifier: Modifier) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(20.dp))
            .padding(10.dp),
    ) {
        for (row in 0 until Sun2048.SIZE) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                for (column in 0 until Sun2048.SIZE) {
                    Tile(board[row * Sun2048.SIZE + column], Modifier.weight(1f).fillMaxSize())
                }
            }
        }
    }
}

/** The number of a tile, and the word for the full sun. */
@Composable
private fun tileText(level: Int): String = when {
    level <= 0 -> "–"
    level >= Sun2048.SUN_LEVEL -> stringResource(R.string.game_2048_sun_name)
    else -> (1 shl level).toString()
}

/** Rays that turn around a sun in the middle, for a few seconds once the full sun is reached. */
@Composable
private fun SunCelebration(modifier: Modifier) {
    val turn by rememberInfiniteTransition(label = "celebration").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(CELEBRATION_TURN_MILLIS, easing = LinearEasing)),
        label = "turn",
    )
    Box(modifier = modifier.background(Color.Black.copy(alpha = 0.35f)), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxWidth(0.8f).aspectRatio(1f)) {
            val radius = size.minDimension / 2
            rotate(turn, center) {
                repeat(CELEBRATION_RAYS) { index ->
                    rotate(360f / CELEBRATION_RAYS * index, center) {
                        drawLine(SUN.copy(alpha = 0.8f), Offset(center.x, center.y - radius * 0.45f), Offset(center.x, center.y - radius), radius * 0.06f, StrokeCap.Round)
                    }
                }
            }
            drawCircle(SUN, radius * 0.35f, center)
        }
        Text(
            stringResource(R.string.game_2048_sun),
            style = MaterialTheme.typography.headlineMedium,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.BottomCenter).padding(48.dp),
        )
    }
}

private const val CELEBRATION_MILLIS = 3_000L
private const val CELEBRATION_TURN_MILLIS = 6_000
private const val CELEBRATION_RAYS = 16
private const val TILE_POP = 1.15f
private const val TILE_POP_MILLIS = 160

/**
 * Grows for a moment when its value changes, as after a merge or a new tile. A tile is a gradient at 150 degrees from
 * night through dawn to the full sun, with its number in black or white, and the full sun as the vector sun (S5).
 */
@Composable
private fun Tile(level: Int, modifier: Modifier) {
    val empty = MaterialTheme.colorScheme.surfaceContainer
    val pop = remember { Animatable(1f) }
    LaunchedEffect(level) {
        if (level > 0) {
            pop.snapTo(TILE_POP)
            pop.animateTo(1f, tween(TILE_POP_MILLIS))
        }
    }
    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .graphicsLayer {
                scaleX = pop.value
                scaleY = pop.value
            }
            .drawBehind {
                val corner = CornerRadius(TILE_CORNER.toPx())
                if (level == 0) {
                    drawRoundRect(empty, cornerRadius = corner)
                } else {
                    val (from, to) = sun2048TileColors(level)
                    drawRoundRect(tileGradient(from, to, size), cornerRadius = corner)
                }
            },
    ) {
        when {
            level <= 0 -> Unit
            level >= Sun2048.SUN_LEVEL -> Icon(
                painterResource(R.drawable.ic_sun),
                contentDescription = stringResource(R.string.game_2048_sun_name),
                tint = GamePalette.SUN_2048_SYMBOL,
                modifier = Modifier.size(minOf(TILE_SUN_SIZE, maxWidth * TILE_SUN_SHARE)),
            )
            else -> {
                val text = (1 shl level).toString()
                // As large as the role, but never wider than the tile, also at a large font.
                val style = AppTheme.type.titleLarge
                val fitting = with(LocalDensity.current) { (maxWidth * TILE_TEXT_SHARE / (text.length * DIGIT_WIDTH)).toSp() }
                val size = if (fitting < style.fontSize) fitting else style.fontSize
                Text(
                    text = text,
                    color = sun2048TileText(level),
                    fontWeight = FontWeight.Bold,
                    fontSize = size,
                    lineHeight = size,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/** A gradient at 150 degrees as in CSS: from the top a bit to the left, down to the bottom a bit to the right. */
private fun tileGradient(from: Color, to: Color, size: Size): Brush {
    val radians = Math.toRadians(TILE_GRADIENT_DEGREES)
    val dx = sin(radians).toFloat()
    val dy = -cos(radians).toFloat()
    val half = (abs(size.width * dx) + abs(size.height * dy)) / 2
    val center = Offset(size.width / 2, size.height / 2)
    return Brush.linearGradient(listOf(from, to), center - Offset(dx, dy) * half, center + Offset(dx, dy) * half)
}

private const val TILE_GRADIENT_DEGREES = 150.0
private val TILE_CORNER = 12.dp
private val TILE_SUN_SIZE = 34.dp
private const val TILE_SUN_SHARE = 0.6f
private const val TILE_TEXT_SHARE = 0.85f
private const val DIGIT_WIDTH = 0.62f
