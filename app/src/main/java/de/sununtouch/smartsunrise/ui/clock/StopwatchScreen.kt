package de.sununtouch.smartsunrise.ui.clock

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.data.SettingsRepository
import de.sununtouch.smartsunrise.data.savingSettings
import de.sununtouch.smartsunrise.domain.AppSettings
import de.sununtouch.smartsunrise.domain.Stopwatch
import de.sununtouch.smartsunrise.domain.StopwatchEffect
import de.sununtouch.smartsunrise.domain.StopwatchEffectRule
import de.sununtouch.smartsunrise.ui.common.TopBarTitle
import de.sununtouch.smartsunrise.ui.common.UndoSnackbarHost
import de.sununtouch.smartsunrise.ui.common.offerUndo
import de.sununtouch.smartsunrise.ui.theme.AppTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** About 20 updates per second are enough for the eye, and they only happen while this screen is on display. */
private const val TICK_MILLIS = 50L

/** The time is 48 instead of 64 sp beside the laps in landscape, as in the draft. */
private const val LANDSCAPE_TIME_SHARE = 0.75f

private val BUTTON_SPACING = 20.dp

/** Around and between time, laps and buttons when they stand above each other. */
private val STACK_PADDING = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp)
private val STACK_SPACING = 20.dp

/** The lap table stays narrow on wide screens, so that its columns stay together (T3, TB6). */
private val TABLE_MAX_WIDTH = 360.dp
private val LAP_COLUMN_WIDTH = 48.dp
private const val LAP_COLUMN_MAX_SCALE = 1.3f

/** Below this, time, laps and buttons do not fit above each other, and the screen scrolls. */
private val LOW_STACK_HEIGHT = 420.dp

/** The main button and the padding below it. */
private val PORTRAIT_BUTTONS_CLEARANCE = 112.dp

private const val SAVE_FAILURE = "Could not save a change of the stopwatch"

/** Every button saves the state at once, so the stopwatch survives closing the app. See [Stopwatch]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StopwatchScreen(repository: SettingsRepository, onOpenSettings: () -> Unit) {
    val settings by repository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val watch = settings.stopwatch
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val resetMessage = stringResource(R.string.stopwatch_was_reset)
    val undoLabel = stringResource(R.string.action_undo)
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var effectRun by remember { mutableStateOf<EffectRun?>(null) }
    val currentWatch by rememberUpdatedState(watch)
    val effectRules by rememberUpdatedState(settings.stopwatchEffects)
    val playsTogether by rememberUpdatedState(settings.stopwatchEffectsTogether)
    val colorMode by rememberUpdatedState(settings.stopwatchEffectColorMode)
    val customColor by rememberUpdatedState(settings.stopwatchEffectColor)
    val keepScreenOn = rememberKeepScreenOn()

    // Each tick checks whether an interval was passed on the way. The time that passed while the screen was away
    // plays nothing, as it starts again from the current time.
    LaunchedEffect(watch.isRunning) {
        now = System.currentTimeMillis()
        while (watch.isRunning) {
            delay(TICK_MILLIS)
            val before = currentWatch.elapsedAt(now)
            now = System.currentTimeMillis()
            val effects = StopwatchEffectRule.effectsFor(effectRules, before, currentWatch.elapsedAt(now), playsTogether)
            if (effects.isNotEmpty()) {
                effectRun = EffectRun(StopwatchEffect.resolved(effects), now, effectColorOf(colorMode, customColor))
            }
        }
    }
    fun save(change: (Long) -> Stopwatch) {
        scope.launch { savingSettings(SAVE_FAILURE) { repository.setStopwatch(change(System.currentTimeMillis())) } }
    }

    val buttons = @Composable { modifier: Modifier ->
        StopwatchButtons(
            watch = watch,
            isScreenKeptOn = keepScreenOn.value,
            onScreenChange = { keepScreenOn.value = it },
            onSave = ::save,
            onReset = {
                scope.launch {
                    savingSettings(SAVE_FAILURE) {
                        repository.setStopwatch(Stopwatch())
                        // Time cannot be measured again, so an accidental tap must not lose it.
                        if (snackbarHostState.offerUndo(resetMessage, undoLabel, settings.undoSeconds)) {
                            repository.setStopwatch(watch)
                        }
                    }
                }
            },
            modifier = modifier,
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { TopBarTitle(stringResource(R.string.nav_stopwatch)) },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.settings_title))
                    }
                },
            )
        },
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val isLandscape = isSideBySide(maxWidth, maxHeight)
            val time = Stopwatch.format(watch.elapsedAt(now))
            // Too low for the laps between time and buttons, such as a small phone held sideways or split screen.
            val isLow = !isLandscape && maxHeight < LOW_STACK_HEIGHT
            if (isLandscape) {
                // Landscape: time and buttons on the left, the laps on the right.
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(32.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        val large = AppTheme.type.timeLarge
                        EffectTime(
                            text = time,
                            run = effectRun,
                            style = large.copy(fontSize = large.fontSize * LANDSCAPE_TIME_SHARE, lineHeight = large.lineHeight * LANDSCAPE_TIME_SHARE)
                                .merge(EVEN_DIGITS),
                        )
                        buttons(Modifier)
                    }
                    Box(Modifier.weight(1f).fillMaxSize().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                        if (watch.laps.isNotEmpty()) LapTable(watch.laps)
                    }
                }
            } else if (isLow) {
                // The whole screen scrolls, with the laps below the buttons.
                Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(STACK_PADDING),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(STACK_SPACING),
                ) {
                    EffectTime(text = time, run = effectRun, style = AppTheme.type.timeLarge.merge(EVEN_DIGITS))
                    buttons(Modifier)
                    if (watch.laps.isNotEmpty()) LapTable(watch.laps, isLazy = false)
                }
            } else {
                StopwatchStack(time, effectRun, watch.laps, maxHeight, buttons)
            }
            // Above the buttons, which stand at the bottom of an upright screen, so that it never covers them.
            UndoSnackbarHost(
                snackbarHostState,
                PaddingValues(0.dp),
                hasAddButton = false,
                bottomClearance = if (isLandscape || isLow) 0.dp else PORTRAIT_BUTTONS_CLEARANCE,
            )
        }
    }
}

/**
 * The upright screen: the buttons stay at the bottom. The time stands in the middle of [height] until the first lap,
 * then moves to the top to make room for the laps (smart-sunrise#182).
 */
@Composable
private fun StopwatchStack(
    time: String,
    effectRun: EffectRun?,
    laps: List<Long>,
    height: Dp,
    buttons: @Composable (Modifier) -> Unit,
) {
    val moved by animateFloatAsState(if (laps.isEmpty()) 0f else 1f, label = "timeMoved")
    val style = AppTheme.type.timeLarge.merge(EVEN_DIGITS)
    val timeHeight = with(LocalDensity.current) { style.lineHeight.toDp() }
    val middle = (height - timeHeight) / 2 - STACK_PADDING.calculateTopPadding()
    Column(
        modifier = Modifier.fillMaxSize().padding(STACK_PADDING),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height((middle * (1 - moved)).coerceAtLeast(0.dp)))
        EffectTime(text = time, run = effectRun, style = style)
        Box(Modifier.weight(1f).padding(vertical = STACK_SPACING), contentAlignment = Alignment.TopCenter) {
            if (laps.isNotEmpty()) LapTable(laps)
        }
        buttons(Modifier)
    }
}

/** Lap, pause or start, and the screen button, with the main button always in the middle. */
@Composable
@Suppress("LongParameterList")
private fun StopwatchButtons(
    watch: Stopwatch,
    isScreenKeptOn: Boolean,
    onScreenChange: (Boolean) -> Unit,
    onSave: ((Long) -> Stopwatch) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(BUTTON_SPACING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            watch.isRunning -> {
                ClockSideButton(R.drawable.ic_flag, R.string.stopwatch_lap) { onSave(watch::withLap) }
                ClockMainButton(R.drawable.ic_pause, R.string.stopwatch_pause) { onSave(watch::paused) }
            }
            watch.isReset -> {
                // Keeps the start button in the middle, opposite the button for the screen.
                Spacer(Modifier.size(CLOCK_SIDE_BUTTON_SIZE))
                ClockMainButton(R.drawable.ic_play, R.string.stopwatch_start) { onSave(watch::started) }
            }
            else -> {
                ClockSideButton(R.drawable.ic_reset, R.string.stopwatch_reset, onClick = onReset)
                ClockMainButton(R.drawable.ic_play, R.string.stopwatch_resume) { onSave(watch::started) }
            }
        }
        ClockSideButton(R.drawable.ic_screen_on, R.string.timer_keep_screen_on, isActive = isScreenKeptOn) {
            onScreenChange(!isScreenKeptOn)
        }
    }
}

/**
 * The laps as a table with a head (T3), newest first, as that is the one someone is looking for while the time runs.
 * Fixed columns keep each time on one line, also with large fonts (F8).
 */
@Composable
private fun LapTable(laps: List<Long>, modifier: Modifier = Modifier, isLazy: Boolean = true) {
    Column(modifier.widthIn(max = TABLE_MAX_WIDTH).fillMaxWidth()) {
        val muted = MaterialTheme.colorScheme.onSurfaceVariant
        // Labels in a fixed width, which grow less with the font, so that "Lap time" stays in one piece (F8).
        val head = AppTheme.type.navigationLabel.copy(fontWeight = FontWeight.Normal)
        LapRow(
            lap = stringResource(R.string.stopwatch_column_lap),
            lapTime = stringResource(R.string.stopwatch_column_lap_time),
            total = stringResource(R.string.stopwatch_column_total),
            lapStyle = head,
            timeStyle = head,
            color = muted,
            isHead = true,
        )
        val row = @Composable { index: Int ->
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            LapRow(
                lap = stringResource(R.string.stopwatch_lap_short, index + 1),
                lapTime = Stopwatch.format(laps[index] - (laps.getOrNull(index - 1) ?: 0)),
                total = Stopwatch.format(laps[index]),
                lapStyle = AppTheme.type.titleMedium,
                timeStyle = AppTheme.type.body.merge(EVEN_DIGITS),
                color = MaterialTheme.colorScheme.onSurface,
                isHead = false,
            )
        }
        // Inside a screen that scrolls as a whole, a lazy list cannot measure itself, so the rows are plain there.
        if (isLazy) {
            LazyColumn { items(laps.indices.reversed().toList(), key = { it }) { row(it) } }
        } else {
            laps.indices.reversed().forEach { row(it) }
        }
    }
}

@Composable
@Suppress("LongParameterList")
private fun LapRow(
    lap: String,
    lapTime: String,
    total: String,
    lapStyle: TextStyle,
    timeStyle: TextStyle,
    color: Color,
    isHead: Boolean,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = if (isHead) 4.dp else 10.dp)
            .semantics(mergeDescendants = !isHead) {},
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Grows with the font, so that the head and the rows keep the same columns.
        val lapWidth = LAP_COLUMN_WIDTH * minOf(LocalDensity.current.fontScale, LAP_COLUMN_MAX_SCALE)
        Text(lap, style = lapStyle, color = color, softWrap = false, modifier = Modifier.width(lapWidth))
        // A time never breaks inside its digits, while the words of the head may.
        Text(lapTime, style = timeStyle, color = color, textAlign = TextAlign.End, softWrap = isHead, modifier = Modifier.weight(1f))
        Text(total, style = timeStyle, color = color, textAlign = TextAlign.End, softWrap = isHead, modifier = Modifier.weight(1f))
    }
}
