package de.sununtouch.smartsunrise.ui.clock

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.alarm.TimerRingService
import de.sununtouch.smartsunrise.alarm.addText
import de.sununtouch.smartsunrise.alarm.updateTimer
import de.sununtouch.smartsunrise.data.SettingsRepository
import de.sununtouch.smartsunrise.data.savingSettings
import de.sununtouch.smartsunrise.domain.AppSettings
import de.sununtouch.smartsunrise.domain.CountdownTimer
import de.sununtouch.smartsunrise.ui.common.TopBarTitle
import de.sununtouch.smartsunrise.ui.theme.AppTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.atan2

/** Often enough to see the seconds change on time, and it only happens while this screen is on display. */
private const val TICK_MILLIS = 200L
private const val MILLIS_PER_SECOND = 1_000L
private const val MILLIS_PER_MINUTE = 60_000L
private const val MILLIS_PER_HOUR = 3_600_000L
private const val SECONDS_PER_MINUTE = 60L
private const val MINUTES_PER_HOUR = 60L
private const val HOURS_ON_WHEEL = 100
private const val MINUTES_ON_WHEEL = 60
private const val FULL_CIRCLE = 360f
private const val TOP_OF_CIRCLE = -90f
private const val SAVE_FAILURE = "Could not save a change of the timer"

/** The wheels show the chosen number with one neighbor above and below, as in the draft. */
private const val WHEEL_ROWS = 3
private val MIN_WHEEL_ROW_HEIGHT = 48.dp

/** The neighbors of the chosen number: 24 sp, growing to at most 130 %. */
private const val WHEEL_SIDE_SP = 24f
private const val WHEEL_SIDE_MAX_SCALE = 1.3f

/** So many rounds on each side that nobody reaches the end of a wheel that seems to have none. */
private const val WHEEL_ROUNDS = 1_000
private const val RECENT_ROWS = 2

/** The wheels stay together in the middle instead of spreading over a wide screen (V18). */
private val WHEELS_MAX_WIDTH = 300.dp
private val WHEELS_MAX_WIDTH_BESIDE = 320.dp
private val CONTROLS_MAX_WIDTH_BESIDE = 360.dp

/** The ring as large as in the draft, and the time inside grows with it (TB6). */
private val RING_SIZE = 280.dp
private val MIN_RING_SIZE = 160.dp

/**
 * What a running timer side by side needs besides the ring: the side padding, the gap and the widest control, the
 * switch "Screen on". A smaller ring than [MIN_RING_SIZE] would be needed below the minimum width.
 */
private val RUNNING_BESIDE_ROOM = 48.dp + 40.dp + 260.dp
internal val TIMER_SIDE_BY_SIDE_MIN_WIDTH = RUNNING_BESIDE_ROOM + MIN_RING_SIZE
private const val RING_STROKE_SHARE = 0.04f
private const val RING_TIME_SHARE = 0.24f
private const val RING_TIME_MAX_SCALE = 1.15f

/** Room the label in the ring keeps from its edge. */
private val RING_LABEL_INSET = 60.dp

/** Below the ring in portrait: the add button, the round buttons and the screen switch with their gaps. */
private val RUNNING_CONTROLS_HEIGHT = 320.dp

/** A phone held sideways is lower than this; the running timer then gives the top bar's room to the ring (UH4). */
private val LOW_SCREEN_HEIGHT = 480.dp

/**
 * Sets and shows the one timer that the screen supports for now, while the technique below allows several. All buttons
 * only change what is saved, and `TimerSync` lets the system follow that. See [CountdownTimer].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimerScreen(repository: SettingsRepository, onOpenSettings: () -> Unit) {
    val settings by repository.settings.collectAsStateWithLifecycle(initialValue = null as AppSettings?)
    val timer = settings?.timers?.firstOrNull()
    val scope = rememberCoroutineScope()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val window = LocalWindowInfo.current.containerSize
    val windowHeight = with(LocalDensity.current) { window.height.toDp() }
    val isLowLandscape = windowHeight < LOW_SCREEN_HEIGHT && window.width > window.height

    LaunchedEffect(timer?.isRunning) {
        now = System.currentTimeMillis()
        while (timer?.isRunning == true) {
            delay(TICK_MILLIS)
            now = System.currentTimeMillis()
        }
    }

    Scaffold(
        topBar = {
            if (timer == null || !isLowLandscape) {
                TopAppBar(
                    // A label from another app, such as "Pizza", names the timer here as in its notification.
                    title = { TopBarTitle(timer?.label ?: stringResource(R.string.nav_timer)) },
                    actions = {
                        IconButton(onClick = onOpenSettings) {
                            Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.timer_settings_title))
                        }
                    },
                )
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            // Nothing before the saved state arrives: the default settings have no timer and would flash the wheels.
            val loaded = settings ?: return@Box
            if (timer == null) {
                TimerSetup(
                    settings = loaded,
                    onChange = { millis ->
                        scope.launch { repository.setTimerDuration(millis) }
                    },
                    onStart = {
                        scope.launch {
                            val id = System.currentTimeMillis()
                            val millis = loaded.timerDurationMillis
                            savingSettings(SAVE_FAILURE) {
                                repository.setTimers(listOf(CountdownTimer.start(id, millis, id)))
                                repository.setTimerRecents(CountdownTimer.withRecent(loaded.timerRecents, millis))
                            }
                        }
                    },
                )
            } else {
                RunningTimer(
                    timer = timer,
                    now = now,
                    addMillis = loaded.timerAddSeconds * MILLIS_PER_SECOND,
                    onChange = { change ->
                        scope.launch { savingSettings(SAVE_FAILURE) { repository.updateTimer(timer.id, change) } }
                    },
                )
            }
        }
    }
}

/**
 * The time on three wheels in a limited width, and below them, or beside them on a wide screen, the fixed times as
 * large buttons, those used last in as many as fit in two rows, and the start button.
 */
@Composable
private fun TimerSetup(settings: AppSettings, onChange: (Long) -> Unit, onStart: () -> Unit) {
    val millis = settings.timerDurationMillis
    val wheels = @Composable { modifier: Modifier -> TimerWheels(millis, onChange, modifier) }
    val controls = @Composable {
        QuickTimes(settings, onChange)
        ClockMainButton(R.drawable.ic_play, R.string.timer_start, enabled = millis > 0, onClick = onStart)
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (isSideBySide(maxWidth, maxHeight, TIMER_SIDE_BY_SIDE_MIN_WIDTH)) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                wheels(Modifier.weight(1f, fill = false).widthIn(max = WHEELS_MAX_WIDTH_BESIDE).fillMaxWidth())
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .widthIn(max = CONTROLS_MAX_WIDTH_BESIDE)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) { controls() }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                wheels(Modifier.widthIn(max = WHEELS_MAX_WIDTH).fillMaxWidth())
                controls()
            }
        }
    }
}

@Composable
private fun TimerWheels(millis: Long, onChange: (Long) -> Unit, modifier: Modifier) {
    val hours = (millis / MILLIS_PER_HOUR).toInt()
    val minutes = (millis / MILLIS_PER_MINUTE % MINUTES_PER_HOUR).toInt()
    val seconds = (millis / MILLIS_PER_SECOND % SECONDS_PER_MINUTE).toInt()
    fun total(h: Int, m: Int, s: Int) = h * MILLIS_PER_HOUR + m * MILLIS_PER_MINUTE + s * MILLIS_PER_SECOND
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val wheel = Modifier.weight(1f)
        NumberWheel(hours, HOURS_ON_WHEEL, stringResource(R.string.timer_hours), wheel) { onChange(total(it, minutes, seconds)) }
        NumberWheel(minutes, MINUTES_ON_WHEEL, stringResource(R.string.timer_minutes), wheel) { onChange(total(hours, it, seconds)) }
        NumberWheel(seconds, MINUTES_ON_WHEEL, stringResource(R.string.timer_seconds), wheel) { onChange(total(hours, minutes, it)) }
    }
}

/**
 * The fixed times as large tonal buttons in a row that wraps (T2, F2), and below them the times used last in as many
 * as fit in two rows, oldest left out first.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickTimes(settings: AppSettings, onChange: (Long) -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        settings.timerPresetMinutes.forEach { minutesOfPreset ->
            FilledTonalButton(
                onClick = { onChange(minutesOfPreset * MILLIS_PER_MINUTE) },
                modifier = Modifier.heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 18.dp),
            ) {
                Text(stringResource(R.string.timer_quick_minutes, minutesOfPreset), maxLines = 1, softWrap = false)
            }
        }
    }
    if (settings.timerRecents.isEmpty()) return
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        maxLines = RECENT_ROWS,
    ) {
        settings.timerRecents.forEach { recent ->
            RecentTime(CountdownTimer.format(recent)) { onChange(recent) }
        }
    }
}

/** A time used before, outlined and calmer than the fixed times. */
@Composable
private fun RecentTime(text: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Text(
            text = text,
            style = AppTheme.type.body.merge(EVEN_DIGITS),
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .border(1.dp, MaterialTheme.colorScheme.outline, shape)
                .heightIn(min = 40.dp)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        )
    }
}

/**
 * One number that turns like a wheel with a vertical swipe and starts over at its end. It only reports when it has come
 * to rest, as saving each number passing by would be pointless. A new [value] from outside, such as from a fixed time,
 * turns it there. The label stands below it.
 */
@Composable
private fun NumberWheel(value: Int, size: Int, label: String, modifier: Modifier, onChange: (Int) -> Unit) {
    val state = rememberLazyListState(initialFirstVisibleItemIndex = WHEEL_ROUNDS / 2 * size + value)
    val currentOnChange by rememberUpdatedState(onChange)
    val centerIndex by remember {
        derivedStateOf {
            val info = state.layoutInfo
            val center = (info.viewportStartOffset + info.viewportEndOffset) / 2
            info.visibleItemsInfo.minByOrNull { kotlin.math.abs(it.offset + it.size / 2 - center) }?.index
        }
    }
    val shown = (centerIndex ?: 0) % size

    LaunchedEffect(value) {
        val center = centerIndex
        if (center != null && !state.isScrollInProgress && center % size != value) {
            state.animateScrollToItem(center - center % size + value)
        }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.isScrollInProgress }.collect { isScrolling ->
            val center = centerIndex
            if (!isScrolling && center != null) currentOnChange(center % size)
        }
    }

    val density = LocalDensity.current
    val chosenStyle = AppTheme.type.timeCard.merge(EVEN_DIGITS).copy(fontWeight = FontWeight.Normal)
    val sideStyle = with(density) {
        AppTheme.type.body.merge(EVEN_DIGITS).copy(
            fontSize = (WHEEL_SIDE_SP * minOf(fontScale, WHEEL_SIDE_MAX_SCALE)).dp.toSp(),
            lineHeight = (WHEEL_SIDE_SP * minOf(fontScale, WHEEL_SIDE_MAX_SCALE) * 1.2f).dp.toSp(),
        )
    }
    val rowHeight = wheelRowHeight(with(density) { chosenStyle.lineHeight.toDp() } + 8.dp)
    val valueText = shown.toString().padStart(2, '0')
    val moreLabel = stringResource(R.string.timer_more, label)
    val lessLabel = stringResource(R.string.timer_less, label)
    Column(
        modifier = modifier.clearAndSetSemantics {
            contentDescription = "$label: $valueText"
            customActions = listOf(
                CustomAccessibilityAction(moreLabel) { currentOnChange((value + 1) % size); true },
                CustomAccessibilityAction(lessLabel) { currentOnChange((value + size - 1) % size); true },
            )
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(rowHeight * WHEEL_ROWS), contentAlignment = Alignment.Center) {
            // Marks the row that counts.
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(rowHeight)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(12.dp)),
            )
            LazyColumn(
                state = state,
                flingBehavior = rememberSnapFlingBehavior(state, SnapPosition.Center),
                contentPadding = PaddingValues(vertical = rowHeight * (WHEEL_ROWS / 2)),
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                items(WHEEL_ROUNDS * size) { index ->
                    val isChosen = index == centerIndex
                    Box(Modifier.height(rowHeight).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            text = (index % size).toString().padStart(2, '0'),
                            style = if (isChosen) chosenStyle else sideStyle,
                            color = if (isChosen) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
        // A label in a fixed width, which grows less with the font, so that "Seconds" stays in one piece.
        Text(
            label,
            style = AppTheme.type.navigationLabel.copy(fontWeight = FontWeight.Normal),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** For example "1 hour 30 minutes". Leaves out what is zero, as with a timer of exactly five minutes. */
@Composable
private fun durationInWords(millis: Long): String {
    val hours = (millis / MILLIS_PER_HOUR).toInt()
    val minutes = (millis / MILLIS_PER_MINUTE % MINUTES_PER_HOUR).toInt()
    val seconds = (millis / MILLIS_PER_SECOND % SECONDS_PER_MINUTE).toInt()
    return buildList {
        if (hours > 0) add(pluralStringResource(R.plurals.timer_hours_words, hours, hours))
        if (minutes > 0) add(pluralStringResource(R.plurals.timer_minutes_words, minutes, minutes))
        if (seconds > 0 || (hours == 0 && minutes == 0)) add(pluralStringResource(R.plurals.timer_seconds_words, seconds, seconds))
    }.joinToString(" ")
}

/**
 * The height of one wheel row: [wanted], but never below [MIN_WHEEL_ROW_HEIGHT]. A height of 0 would make the list
 * take every one of its many thousand rows as visible and build them all until memory runs out (#30).
 */
internal fun wheelRowHeight(wanted: Dp): Dp =
    if (wanted.value.isFinite()) maxOf(wanted, MIN_WHEEL_ROW_HEIGHT) else MIN_WHEEL_ROW_HEIGHT

/**
 * The size of the ring of a running timer: the size of the draft, but smaller where [available] room is less, and
 * never below a size that still holds the time.
 */
internal fun timerRingSize(available: Dp): Dp =
    if (available.value.isFinite()) available.coerceIn(MIN_RING_SIZE, RING_SIZE) else RING_SIZE

/**
 * A ring that empties with the remaining time and can be set by touch, and the buttons that fit the current state:
 * below the ring when held upright, and to its right on a wide screen (UH4).
 */
@Composable
private fun RunningTimer(
    timer: CountdownTimer,
    now: Long,
    addMillis: Long,
    onChange: ((CountdownTimer) -> CountdownTimer?) -> Unit,
) {
    val context = LocalContext.current
    val hasEnded = timer.hasEndedAt(now)
    val share = if (timer.durationMillis > 0) timer.remainingAt(now).toFloat() / timer.durationMillis else 0f
    // Only shown while a finger is on the ring, and saved when it lifts.
    var touchedShare by remember { mutableStateOf<Float?>(null) }
    val shownShare = touchedShare ?: share
    val shownRemaining = touchedShare?.let { (it * timer.durationMillis).toLong() } ?: timer.remainingAt(now)
    val keepScreenOn = rememberKeepScreenOn()

    val ring = @Composable { size: Dp ->
        RingWithTime(
            size = size,
            share = shownShare,
            remaining = CountdownTimer.format(shownRemaining),
            label = if (hasEnded) {
                stringResource(R.string.timer_finished)
            } else {
                stringResource(R.string.timer_total, durationInWords(timer.durationMillis))
            },
            isTouchable = !hasEnded,
            onTouch = { touchedShare = it },
            onRelease = { value ->
                touchedShare = null
                onChange { it.withRemainingAt(System.currentTimeMillis(), (value * it.durationMillis).toLong()) }
            },
        )
    }
    val controls = @Composable {
        FilledTonalButton(
            onClick = {
                if (hasEnded) {
                    context.startService(TimerRingService.addTimeIntent(context))
                } else {
                    onChange { it.withAddedTimeAt(System.currentTimeMillis(), addMillis) }
                }
            },
            modifier = Modifier.heightIn(min = 56.dp),
            shape = RoundedCornerShape(28.dp),
            contentPadding = PaddingValues(horizontal = 28.dp),
            colors = ButtonDefaults.filledTonalButtonColors(),
        ) {
            Text(addTimeLabel(addMillis), maxLines = 1, softWrap = false)
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                // Through the service, which also ends the sound. It clears a timer that no sound belongs to as well.
                hasEnded -> {
                    // Keeps the main button where it is in all other states.
                    Spacer(Modifier.size(CLOCK_SIDE_BUTTON_SIZE))
                    ClockMainButton(R.drawable.ic_stop, R.string.timer_stop) {
                        context.startService(TimerRingService.stopIntent(context))
                    }
                }
                timer.isRunning -> {
                    ClockSideButton(R.drawable.ic_stop, R.string.timer_reset) { onChange { null } }
                    ClockMainButton(R.drawable.ic_pause, R.string.timer_pause) {
                        onChange { it.pausedAt(System.currentTimeMillis()) }
                    }
                }
                else -> {
                    ClockSideButton(R.drawable.ic_stop, R.string.timer_reset) { onChange { null } }
                    ClockMainButton(R.drawable.ic_play, R.string.timer_resume) {
                        onChange { it.resumedAt(System.currentTimeMillis()) }
                    }
                }
            }
        }
        ScreenOnSwitch(isOn = keepScreenOn.value, onChange = { keepScreenOn.value = it })
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = maxWidth
        val height = maxHeight
        if (isSideBySide(width, height, TIMER_SIDE_BY_SIDE_MIN_WIDTH)) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(40.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ring(timerRingSize(minOf(height - 32.dp, width - RUNNING_BESIDE_ROOM)))
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) { controls() }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                ring(timerRingSize(minOf(width - 32.dp, height - RUNNING_CONTROLS_HEIGHT)))
                controls()
            }
        }
    }
}

/** The same text as on the add button of the notification, such as "+1 min", "+30 s" or "+1:30". */
@Composable
private fun addTimeLabel(addMillis: Long): String = addText(LocalContext.current, (addMillis / MILLIS_PER_SECOND).toInt())

/** The ring with the remaining time in its middle, which grows with the ring (TB6). */
@Composable
@Suppress("LongParameterList")
private fun RingWithTime(
    size: Dp,
    share: Float,
    remaining: String,
    label: String,
    isTouchable: Boolean,
    onTouch: (Float) -> Unit,
    onRelease: (Float) -> Unit,
) {
    val density = LocalDensity.current
    val timeSize = with(density) { (size.value * RING_TIME_SHARE * minOf(fontScale, RING_TIME_MAX_SCALE)).dp.toSp() }
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        TimerRing(share = share, isTouchable = isTouchable, onTouch = onTouch, onRelease = onRelease)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = remaining,
                style = AppTheme.type.timeLarge.merge(EVEN_DIGITS).copy(fontSize = timeSize, lineHeight = timeSize),
                maxLines = 1,
                softWrap = false,
            )
            Text(
                text = label,
                style = AppTheme.type.bodySmall.merge(EVEN_DIGITS),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = size - RING_LABEL_INSET),
            )
        }
    }
}

/**
 * The remaining time as a part of a circle, which empties clockwise from the top, like the hand of a clock passing
 * over it. A tap or a drag sets the time to the place under the finger, so the whole circle stands for the full length
 * of the timer: right after the top nearly all of it is left, and right before the top almost nothing.
 */
@Composable
private fun TimerRing(share: Float, isTouchable: Boolean, onTouch: (Float) -> Unit, onRelease: (Float) -> Unit) {
    val color = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.outlineVariant
    val description = stringResource(R.string.timer_ring)
    val currentOnTouch by rememberUpdatedState(onTouch)
    val currentOnRelease by rememberUpdatedState(onRelease)
    val touch = if (!isTouchable) {
        Modifier
    } else {
        Modifier
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    var last = shareAt(down.position, size.width.toFloat(), size.height.toFloat())
                    currentOnTouch(last)
                    down.consume()
                    drag(down.id) { change ->
                        change.consume()
                        last = shareAt(change.position, size.width.toFloat(), size.height.toFloat())
                        currentOnTouch(last)
                    }
                    currentOnRelease(last)
                }
            }
            .semantics {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(share, 0f..1f)
                setProgress { value ->
                    currentOnRelease(value.coerceIn(0f, 1f))
                    true
                }
            }
    }
    Canvas(Modifier.fillMaxSize().then(touch)) {
        // As thick as in the draft, 8 of 200, so that it grows with the ring.
        val width = size.minDimension * RING_STROKE_SHARE
        val inset = width / 2
        val arcSize = Size(size.width - width, size.height - width)
        drawArc(
            track,
            0f,
            FULL_CIRCLE,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(width),
        )
        drawArc(
            color,
            TOP_OF_CIRCLE + FULL_CIRCLE * (1 - share.coerceIn(0f, 1f)),
            FULL_CIRCLE * share.coerceIn(0f, 1f),
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(width, cap = StrokeCap.Round),
        )
    }
}

/** Which share of the time is left at a point of the circle, as it empties clockwise from the top. */
private fun shareAt(position: Offset, width: Float, height: Float): Float {
    val angle = atan2((position.x - width / 2).toDouble(), (height / 2 - position.y).toDouble())
    return 1 - (((angle + 2 * PI) % (2 * PI)) / (2 * PI)).toFloat()
}
