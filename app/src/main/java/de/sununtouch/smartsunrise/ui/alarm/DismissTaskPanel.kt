package de.sununtouch.smartsunrise.ui.alarm

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.domain.DismissTask
import de.sununtouch.smartsunrise.domain.DismissTaskKind
import de.sununtouch.smartsunrise.domain.DismissTaskLevel
import de.sununtouch.smartsunrise.domain.MathProblem
import de.sununtouch.smartsunrise.domain.ShakeCounter
import de.sununtouch.smartsunrise.domain.SunGoal
import de.sununtouch.smartsunrise.domain.TileSequence
import de.sununtouch.smartsunrise.ui.theme.AppTheme
import de.sununtouch.smartsunrise.ui.theme.SmartSunriseTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * The task that stopping an alarm needs, on a dark card of its own, so that it stays readable on every effect of the
 * alarm screen and does not glare at night. It takes the dark variant of the theme of the app from [themeColor], so its
 * accents fit the app. [onSolved] is called once.
 *
 * The title and Back stand below each other, so that a large font does not squeeze the title into a narrow column next
 * to the button (smart-sunrise#55, AL6).
 *
 * @param notice A line below Back that explains why the task differs from the chosen one, such as the sum that stands
 * in for a gesture while a screen reader is on, or null for none.
 * @param availableHeight The height the card may take without scrolling, or null for the height of the screen. The
 * playing field and the tiles shrink to fit it, and on a wide card the task moves into a second column beside the
 * title, so that a phone in landscape shows the whole task at once.
 */
@Composable
internal fun DismissTaskPanel(
    task: DismissTask,
    themeColor: Int?,
    onSolved: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    notice: String? = null,
    availableHeight: Dp? = null,
) {
    SmartSunriseTheme(darkTheme = true, seedColor = themeColor) {
        val height = availableHeight ?: with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
        TaskCard(task, title ?: stringResource(R.string.task_title), notice, height, onSolved, onBack, modifier)
    }
}

@Composable
private fun TaskCard(
    task: DismissTask,
    title: String,
    notice: String?,
    availableHeight: Dp,
    onSolved: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier,
) {
    var isSolved by rememberSaveable { mutableStateOf(false) }
    val solve = {
        if (!isSolved) {
            isSolved = true
            onSolved()
        }
    }
    // A phone without an acceleration sensor gets a sum instead of shaking, so that the alarm can still be stopped.
    val context = LocalContext.current
    val hasAccelerometer = remember {
        context.getSystemService(SensorManager::class.java)?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null
    }
    val isShakeReplaced = task.kind == DismissTaskKind.SHAKE && !hasAccelerometer
    val kind = if (task.kind == DismissTaskKind.NONE || isShakeReplaced) DismissTaskKind.MATH else task.kind

    val notices = @Composable {
        if (notice != null) Hint(notice)
        if (isShakeReplaced) Hint(stringResource(R.string.task_no_sensor))
    }
    val header = @Composable { withNotices: Boolean ->
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = title,
                color = MaterialTheme.colorScheme.onSurface,
                style = AppTheme.type.titleMedium,
                modifier = Modifier.fillMaxWidth(),
            )
            // Starts at the edge of the title, where a Material button would centre it in its minimum width.
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = onBack),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(stringResource(R.string.task_back), color = MaterialTheme.colorScheme.primary, style = AppTheme.type.label)
            }
            if (withNotices) notices()
        }
    }
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = PANEL_ALPHA), RoundedCornerShape(24.dp))
            .padding(PANEL_PADDING),
    ) {
        // A wide, low card shows the task beside the title, so that a phone in landscape has it all in view.
        val isWide = maxWidth >= WIDE_MIN_WIDTH && maxWidth > availableHeight
        if (kind == DismissTaskKind.MATH) {
            val sums = rememberSaveable(saver = MathState.saver(task.level)) {
                MathState(task.level, if (isShakeReplaced) 1 else task.count)
            }
            // The keys never shrink, so a sum takes the height it needs and the screen scrolls if it must.
            if (isWide) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        // The notices come below the sum here, so that the sum stays in view beside the keys.
                        header(false)
                        MathHead(sums)
                        notices()
                    }
                    Box(modifier = Modifier.weight(1f)) { NumberPad(sums, solve) }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    header(true)
                    MathHead(sums)
                    NumberPad(sums, solve)
                }
            }
        } else {
            // The field and the tiles shrink to what is left of the height; their content keeps its size otherwise.
            val isFitted = kind == DismissTaskKind.SUN_DRAG || kind == DismissTaskKind.MEMORY
            val content = @Composable { contentModifier: Modifier ->
                Column(
                    modifier = if (isFitted) {
                        contentModifier.heightIn(max = (availableHeight - PANEL_PADDING * 2).coerceAtLeast(MIN_TASK_HEIGHT))
                    } else {
                        contentModifier
                    },
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    when (kind) {
                        DismissTaskKind.SUN_DRAG -> SunDragTask(task.level, solve)
                        DismissTaskKind.MEMORY -> MemoryTask(task.level, task.soundVolumePercent.takeIf { task.sounds }, solve)
                        else -> ShakeTask(task.level, solve)
                    }
                }
            }
            if (isWide) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Box(modifier = Modifier.weight(1f)) { header(true) }
                    content(Modifier.weight(1f))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    header(true)
                    content(Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/**
 * Takes the largest size of the [aspect] (width / height) that fits the width, of which it uses [widthFraction], and
 * the height it is given, as a playing field has to be seen whole.
 */
private fun Modifier.fitted(aspect: Float, widthFraction: Float = 1f): Modifier = layout { measurable, constraints ->
    var width = constraints.maxWidth * widthFraction
    var height = width / aspect
    if (constraints.hasBoundedHeight && height > constraints.maxHeight) {
        height = constraints.maxHeight.toFloat()
        width = height * aspect
    }
    val placeable = measurable.measure(Constraints.fixed(width.roundToInt(), height.roundToInt()))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

/**
 * The sums of a task, solved one after another: kept when the screen is rebuilt, so that the sums already solved still
 * count. A wrong answer brings a new sum, so that guessing through the numbers does not help.
 */
private class MathState(private val level: DismissTaskLevel, val count: Int, solved: Int = 0, problem: MathProblem = MathProblem.create(level)) {
    var solved by mutableIntStateOf(solved)
        private set
    var problem by mutableStateOf(problem)
        private set
    var input by mutableStateOf("")
        private set
    var isWrong by mutableStateOf(false)
        private set

    fun type(digit: Char) {
        if (input.length < MAX_DIGITS) input += digit
        isWrong = false
    }

    fun delete() {
        input = input.dropLast(1)
    }

    fun confirm(onSolved: () -> Unit) {
        if (problem.isSolvedBy(input)) {
            solved++
            if (solved >= count) onSolved() else problem = MathProblem.create(level)
        } else {
            isWrong = true
            problem = MathProblem.create(level)
        }
        input = ""
    }

    companion object {
        fun saver(level: DismissTaskLevel) = listSaver<MathState, Any>(
            save = { listOf(it.count, it.solved, it.problem.text, it.problem.answer) },
            restore = { MathState(level, it[0] as Int, it[1] as Int, MathProblem(it[2] as String, it[3] as Int)) },
        )
    }
}

/** How far the sums are, the sum itself and the line for a wrong answer. */
@Composable
private fun MathHead(sums: MathState) {
    if (sums.count > 1) Hint(stringResource(R.string.task_math_progress, sums.solved + 1, sums.count))
    Text(
        text = "${sums.problem.text} = ${sums.input.ifEmpty { "?" }}",
        color = MaterialTheme.colorScheme.onSurface,
        style = AppTheme.type.timeCard,
        textAlign = TextAlign.Center,
    )
    // Always there, only invisible, so that the keys do not move under the finger when it appears. A screen reader
    // announces it when it appears, as the new sum alone would not tell that the answer was wrong.
    val wrongText = stringResource(R.string.task_wrong)
    Hint(
        text = wrongText,
        color = if (sums.isWrong) MaterialTheme.colorScheme.error else Color.Transparent,
        modifier = Modifier.clearAndSetSemantics {
            liveRegion = LiveRegionMode.Polite
            if (sums.isWrong) contentDescription = wrongText
        },
    )
}

/** A number pad of its own, as the keyboard of the system would cover half of the alarm screen. */
@Composable
private fun NumberPad(sums: MathState, onSolved: () -> Unit) {
    val deleteLabel = stringResource(R.string.task_delete)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("123", "456", "789").forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { digit -> PadKey(onClick = { sums.type(digit) }) { PadText(digit.toString()) } }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PadKey(onClick = sums::delete, modifier = Modifier.semantics { contentDescription = deleteLabel }) {
                Icon(painterResource(R.drawable.ic_backspace), contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
            }
            PadKey(onClick = { sums.type('0') }) { PadText("0") }
            PadKey(onClick = { sums.confirm(onSolved) }, color = MaterialTheme.colorScheme.primary) {
                PadText(stringResource(R.string.task_confirm), color = MaterialTheme.colorScheme.onPrimary)
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.PadKey(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .weight(1f)
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(color)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** 20 sp in the draft, growing like a title with the font size of the system. */
@Composable
private fun PadText(text: String, color: Color = MaterialTheme.colorScheme.onSurface) {
    val title = AppTheme.type.titleLarge
    val size = title.fontSize * (PAD_TEXT_SP / TITLE_LARGE_SP)
    Text(text, color = color, style = title.copy(fontSize = size, lineHeight = size * PAD_LINE_HEIGHT, fontWeight = FontWeight.Medium))
}

/** The sun is dragged from below the horizon into a circle in the sky, once per round, with a new circle each time. */
@Composable
private fun ColumnScope.SunDragTask(level: DismissTaskLevel, onSolved: () -> Unit) {
    val rounds = SunGoal.rounds(level)
    var round by rememberSaveable { mutableIntStateOf(0) }
    var goal by remember { mutableStateOf(SunGoal.create(level)) }
    var sun by remember { mutableStateOf(SUN_START) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val goalColor = MaterialTheme.colorScheme.primary

    Hint(
        if (rounds > 1) {
            stringResource(R.string.task_sun_progress, round + 1, rounds)
        } else {
            stringResource(R.string.task_sun_hint)
        },
    )
    Canvas(
        modifier = Modifier
            .weight(1f, fill = false)
            .fitted(FIELD_ASPECT)
            .testTag(SUN_FIELD_TAG)
            .clip(RoundedCornerShape(16.dp))
            .onSizeChanged { size = it }
            .pointerInput(goal) {
                detectDragGestures(
                    onDragEnd = {
                        val aspect = size.height.toFloat() / size.width.coerceAtLeast(1)
                        if (goal.isHitBy(sun.x, sun.y, aspect)) {
                            round++
                            if (round >= rounds) onSolved() else goal = SunGoal.create(level)
                        }
                        sun = SUN_START
                    },
                    onDragCancel = { sun = SUN_START },
                ) { change, drag ->
                    change.consume()
                    sun = Offset(
                        (sun.x + drag.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                        (sun.y + drag.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f),
                    )
                }
            },
    ) {
        val horizon = this.size.height * SunGoal.HORIZON
        drawRect(Brush.verticalGradient(listOf(SKY_TOP, SKY_BOTTOM), endY = horizon), size = Size(this.size.width, horizon))
        drawRect(GROUND_COLOR, topLeft = Offset(0f, horizon), size = Size(this.size.width, this.size.height - horizon))
        drawCircle(
            color = goalColor,
            radius = goal.radius * this.size.width,
            center = Offset(goal.x * this.size.width, goal.y * this.size.height),
            style = Stroke(width = 3.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f))),
        )
        drawCircle(
            color = SUN_COLOR,
            radius = this.size.width * SUN_RADIUS,
            center = Offset(sun.x * this.size.width, sun.y * this.size.height),
        )
    }
}

/**
 * A sequence lights up on nine tiles and is tapped in again, with a note for each tile at [soundVolume] percent, or
 * none with null. A wrong tile shows the same sequence once more.
 */
@Composable
private fun ColumnScope.MemoryTask(level: DismissTaskLevel, soundVolume: Int?, onSolved: () -> Unit) {
    val sequence = remember { TileSequence.create(level) }
    var attempt by remember { mutableIntStateOf(0) }
    var isShowing by remember { mutableStateOf(true) }
    var lit by remember { mutableStateOf<Int?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    var isWrong by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val tones = remember(soundVolume) { soundVolume?.let(::TileTones) }
    var isDone by remember { mutableStateOf(false) }
    DisposableEffect(tones) { onDispose { tones?.release() } }

    LaunchedEffect(attempt) {
        isShowing = true
        delay(SEQUENCE_START_MILLIS)
        for (tile in sequence.tiles) {
            lit = tile
            tones?.play(tile)
            delay(TILE_LIT_MILLIS)
            lit = null
            delay(TILE_GAP_MILLIS)
        }
        isShowing = false
    }

    val press = { tile: Int ->
        if (!isShowing && !isDone) {
            tones?.play(tile)
            when (sequence.press(tile)) {
                TileSequence.Outcome.DONE -> {
                    // Lets the last tile light up and its note ring out before the task closes.
                    isDone = true
                    scope.launch {
                        delay(TileTones.NOTE_LENGTH_MILLIS)
                        onSolved()
                    }
                }
                TileSequence.Outcome.WRONG -> {
                    isWrong = true
                    attempt++
                }
                TileSequence.Outcome.NEXT -> isWrong = false
            }
            progress = sequence.progress
            scope.launch {
                lit = tile
                delay(TILE_TAP_MILLIS)
                if (lit == tile) lit = null
            }
        }
    }
    val currentPress by rememberUpdatedState(press)

    // Two lines always, so that the tiles do not move under the finger when the text changes.
    Hint(
        text = when {
            isShowing && isWrong -> stringResource(R.string.task_memory_wrong)
            isShowing -> stringResource(R.string.task_memory_watch)
            else -> stringResource(R.string.task_memory_repeat, progress, sequence.tiles.size)
        },
        color = if (isWrong && isShowing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        minLines = 2,
    )
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .weight(1f, fill = false)
            .fitted(aspect = 1f, widthFraction = GRID_WIDTH),
    ) {
        (0 until TileSequence.TILE_COUNT).chunked(GRID_COLUMNS).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                row.forEach { tile ->
                    val tileLabel = stringResource(R.string.task_memory_tile, tile + 1)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(12.dp))
                            .background(TILE_COLORS[tile].copy(alpha = if (lit == tile) 1f else TILE_REST_ALPHA))
                            .semantics {
                                // Named by its place, counted row by row, as the colors alone say nothing to a screen reader.
                                contentDescription = tileLabel
                                role = Role.Button
                                onClick {
                                    currentPress(tile)
                                    true
                                }
                            }
                            // On touching down, not on letting go, so that a quick tap half asleep is never lost.
                            .pointerInput(tile) {
                                awaitEachGesture {
                                    awaitFirstDown()
                                    currentPress(tile)
                                }
                            },
                    )
                }
            }
        }
    }
}

/** Counts shakes. */
@Composable
private fun ColumnScope.ShakeTask(level: DismissTaskLevel, onSolved: () -> Unit) {
    val context = LocalContext.current
    val sensors = remember { context.getSystemService(SensorManager::class.java) }
    val accelerometer = remember { sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) }
    // Only shown with a sensor, see TaskCard.
    if (sensors == null || accelerometer == null) return
    val counter = remember { ShakeCounter(ShakeCounter.needed(level)) }
    var count by remember { mutableIntStateOf(0) }
    val currentOnSolved by rememberUpdatedState(onSolved)
    DisposableEffect(accelerometer) {
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val values = event.values
                if (counter.onReading(values[0], values[1], values[2], SystemClock.elapsedRealtime())) {
                    count = counter.count
                    if (counter.isDone) currentOnSolved()
                }
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
        }
        sensors.registerListener(listener, accelerometer, SensorManager.SENSOR_DELAY_GAME)
        onDispose { sensors.unregisterListener(listener) }
    }

    Hint(stringResource(R.string.task_shake_hint))
    // The circle grows with its count, so that "10 of 10" stays inside it at a large font (smart-sunrise#45, F5).
    Box(
        modifier = Modifier
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f + 0.8f * count / counter.needed), CircleShape)
            .circleAround(minSize = 120.dp)
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.task_shake_progress, count, counter.needed),
            color = MaterialTheme.colorScheme.onSurface,
            style = AppTheme.type.titleLarge,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
    LinearProgressIndicator(
        progress = { count.toFloat() / counter.needed },
        color = MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * Makes the element a square of at least [minSize] whose inscribed circle holds its content: the side is the diagonal
 * of the content, so that the corners of a wide text stay inside the circle as well.
 */
private fun Modifier.circleAround(minSize: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    val diagonal = hypot(placeable.width.toFloat(), placeable.height.toFloat()).roundToInt()
    val side = maxOf(minSize.roundToPx(), diagonal).coerceAtMost(constraints.maxWidth)
    layout(side, side) {
        placeable.place((side - placeable.width) / 2, (side - placeable.height) / 2)
    }
}

@Composable
private fun Hint(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    minLines: Int = 1,
) {
    Text(text, color = color, style = AppTheme.type.body, minLines = minLines, modifier = modifier.fillMaxWidth())
}

/** The playing field of the sun task, for tests. */
internal const val SUN_FIELD_TAG = "task_sun_field"

private const val PANEL_ALPHA = 0.92f
private val PANEL_PADDING = 16.dp
private val WIDE_MIN_WIDTH = 560.dp
private val MIN_TASK_HEIGHT = 240.dp
private const val PAD_TEXT_SP = 20f
private const val TITLE_LARGE_SP = 22f
private const val PAD_LINE_HEIGHT = 1.2f

/** One color per tile, faint at rest and bright when it lights up, so that a tile is easier to remember. */
private val TILE_COLORS = listOf(
    Color(0xFFFFB300),
    Color(0xFFFF7043),
    Color(0xFFEC407A),
    Color(0xFFAB47BC),
    Color(0xFF5C6BC0),
    Color(0xFF29B6F6),
    Color(0xFF26A69A),
    Color(0xFF66BB6A),
    Color(0xFFD4E157),
)
private const val TILE_REST_ALPHA = 0.25f
private val SUN_COLOR = Color(0xFFFFB300)
private val SKY_TOP = Color(0xFF14213D)
private val SKY_BOTTOM = Color(0xFFE76F51)
private val GROUND_COLOR = Color(0xFF1B1B1B)
private val SUN_START = Offset(0.5f, 0.85f)
private const val SUN_RADIUS = 0.07f
private const val FIELD_ASPECT = 0.85f
private const val MAX_DIGITS = 4
private const val GRID_COLUMNS = 3
private const val GRID_WIDTH = 0.8f
private const val SEQUENCE_START_MILLIS = 700L
private const val TILE_LIT_MILLIS = 550L
private const val TILE_GAP_MILLIS = 250L
private const val TILE_TAP_MILLIS = 180L
