package de.sununtouch.smartsunrise.ui.games

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.SmartSunriseApplication
import de.sununtouch.smartsunrise.data.SettingsRepository
import de.sununtouch.smartsunrise.domain.AppSettings
import de.sununtouch.smartsunrise.domain.GameRecord
import de.sununtouch.smartsunrise.domain.GameRecords
import de.sununtouch.smartsunrise.domain.GameSort
import de.sununtouch.smartsunrise.domain.GameSortKey
import de.sununtouch.smartsunrise.domain.MiniGame
import de.sununtouch.smartsunrise.domain.TypeGrowth
import de.sununtouch.smartsunrise.ui.theme.AppTheme
import kotlinx.coroutines.launch
import java.text.Collator
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** The longest step of a frame, so that a game does not jump after a pause of the screen. */
private const val MAX_FRAME_SECONDS = 0.05f
private const val NANOS_PER_SECOND = 1e9f
private const val RECORD_PULSE_MILLIS = 600
private const val RECORD_PULSE_SCALE = 1.12f

@StringRes
internal fun MiniGame.titleRes(): Int = when (this) {
    MiniGame.SUN_HOPPER -> R.string.game_sun_hopper
    MiniGame.SNOOZE_HUNT -> R.string.game_snooze_hunt
    MiniGame.EARLY_BIRD -> R.string.game_early_bird
    MiniGame.ROOSTER_DUEL -> R.string.game_rooster_duel
    MiniGame.SUN_2048 -> R.string.game_sun_2048
    MiniGame.TIME_SENSE -> R.string.game_time_sense
    MiniGame.STAR_SIGNS -> R.string.game_star_signs
    MiniGame.SHEEP_COUNT -> R.string.game_sheep
    MiniGame.LIGHT_BEAM -> R.string.game_light_beam
    MiniGame.TRAIN_MATH -> R.string.training_math
    MiniGame.TRAIN_SUN -> R.string.training_sun
    MiniGame.TRAIN_MEMORY -> R.string.training_memory
    MiniGame.TRAIN_SHAKE -> R.string.training_shake
}

@StringRes
private fun MiniGame.descriptionRes(): Int = when (this) {
    MiniGame.SUN_HOPPER -> R.string.game_sun_hopper_text
    MiniGame.SNOOZE_HUNT -> R.string.game_snooze_hunt_text
    MiniGame.EARLY_BIRD -> R.string.game_early_bird_text
    MiniGame.ROOSTER_DUEL -> R.string.game_rooster_duel_text
    MiniGame.SUN_2048 -> R.string.game_sun_2048_text
    MiniGame.TIME_SENSE -> R.string.game_time_sense_text
    MiniGame.STAR_SIGNS -> R.string.game_star_signs_text
    MiniGame.SHEEP_COUNT -> R.string.game_sheep_text
    MiniGame.LIGHT_BEAM -> R.string.game_light_beam_text
    MiniGame.TRAIN_MATH -> R.string.training_math_text
    MiniGame.TRAIN_SUN -> R.string.training_sun_text
    MiniGame.TRAIN_MEMORY -> R.string.training_memory_text
    MiniGame.TRAIN_SHAKE -> R.string.training_shake_text
}

/**
 * A result as it is shown: in milliseconds for a reaction time, in seconds for the time sense, whose results add up to
 * seconds, and as points for all others.
 */
@Composable
internal fun scoreText(game: MiniGame, score: Int): String = when {
    game == MiniGame.ROOSTER_DUEL -> stringResource(R.string.game_score_ms, score)
    // A training is timed from the start of the task to its end.
    game == MiniGame.TIME_SENSE || game.isTraining -> secondsText(score)
    else -> score.toString()
}

/** Milliseconds as seconds with two decimals, in the format of the language, such as "1,25 s". */
@Composable
internal fun secondsText(millis: Int): String {
    val locale = LocalConfiguration.current.locales[0]
    return stringResource(R.string.game_score_seconds, String.format(locale, "%.2f", millis / MILLIS_PER_SECOND))
}

private const val MILLIS_PER_SECOND = 1000.0

@Composable
internal fun bestText(game: MiniGame, best: Int?): String = when {
    best == null -> stringResource(R.string.game_no_best)
    game.lowerIsBetter -> stringResource(R.string.game_best_time, scoreText(game, best))
    else -> stringResource(R.string.game_best, best)
}

/** The labels of the orders of the list, see [GameSortKey]. */
private val GameSortKey.label: Int
    get() = when (this) {
        GameSortKey.NAME -> R.string.games_sort_name
        GameSortKey.LAST_PLAYED -> R.string.games_sort_last_played
        GameSortKey.PLAYS -> R.string.games_sort_plays
    }

/** The two tabs of the overview: the games, and the training of the tasks that stop an alarm. */
private enum class GamesTab(@StringRes val label: Int) {
    GAMES(R.string.games_tab_games),
    TRAINING(R.string.training_title),
}

/**
 * The games in the order of [sort]: by name, by the last round or by the number of rounds, the latter two with the
 * games never played last and by name among equals. The trainings are not part of it.
 */
internal fun sortedGames(sort: GameSort, records: Map<MiniGame, GameRecord>, titleOf: (MiniGame) -> String, collator: Collator): List<MiniGame> {
    val byName = compareBy<MiniGame, String>(collator) { titleOf(it) }
    val games = MiniGame.entries.filterNot { it.isTraining }
    val ordered = when (sort.key) {
        GameSortKey.NAME -> games.sortedWith(byName)
        // Games never played come last, as they have no moment and no rounds yet.
        GameSortKey.LAST_PLAYED -> games.sortedWith(
            compareByDescending<MiniGame> { records[it]?.lastPlayedMillis ?: Long.MIN_VALUE }.then(byName),
        )
        GameSortKey.PLAYS -> games.sortedWith(compareByDescending<MiniGame> { records[it]?.plays ?: 0 }.then(byName))
    }
    return if (sort.isDescending) ordered.asReversed() else ordered
}

/**
 * The menu of the small games, found by tapping the logo in the about dialog five times (SP1): the tabs "Games" and
 * "Training", the switches for sounds and vibration, the order of the games, and a grid of tiles with a small picture
 * each. The games need nothing but the screen, make sounds and vibrate only if switched on here, and pause as soon as
 * the app is not in front, for example when an alarm opens its screen.
 */
@Composable
fun GamesScreen(repository: SettingsRepository, onOpenGame: (MiniGame) -> Unit, onClose: () -> Unit) {
    GamesScreen(repository, onOpenGame, onClose, startsWithTraining = false)
}

/** [GamesScreen] that opens on the tab "Training" when [startsWithTraining], for the screenshots. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun GamesScreen(
    repository: SettingsRepository,
    onOpenGame: (MiniGame) -> Unit,
    onClose: () -> Unit,
    startsWithTraining: Boolean,
) {
    val settings by repository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val scope = rememberCoroutineScope()
    val locale = LocalConfiguration.current.locales[0]
    val resources = LocalResources.current
    val sort = settings.gameSort
    var tab by rememberSaveable { mutableStateOf(if (startsWithTraining) GamesTab.TRAINING else GamesTab.GAMES) }
    val games = remember(sort, settings.gameRecords, locale, resources) {
        val collator = Collator.getInstance(locale).apply { strength = Collator.SECONDARY }
        sortedGames(sort, settings.gameRecords, { resources.getString(it.titleRes()) }, collator)
    }
    // The trainings keep the fixed order of their tasks.
    val trainings = remember { MiniGame.entries.filter { it.isTraining } }
    BackHandler(onBack = onClose)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.games_title)) },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(painterResource(R.drawable.ic_back), stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            verticalArrangement = Arrangement.spacedBy(OVERVIEW_GAP),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 24.dp),
        ) {
            SegmentGroup(
                options = GamesTab.entries,
                isSelected = { it == tab },
                label = { stringResource(it.label) },
                onSelect = { tab = it },
                role = Role.Tab,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SwitchChip(stringResource(R.string.games_sounds), settings.gameSounds) { enabled ->
                    scope.launch { repository.setGameSounds(enabled) }
                }
                SwitchChip(stringResource(R.string.games_vibration), settings.gameVibration) { enabled ->
                    scope.launch { repository.setGameVibration(enabled) }
                }
            }
            when (tab) {
                GamesTab.GAMES -> {
                    // Choosing the chosen order again turns it around, which its arrow shows, as in the place list.
                    SegmentGroup(
                        options = GameSortKey.entries,
                        isSelected = { it == sort.key },
                        label = { stringResource(it.label) },
                        onSelect = { key ->
                            val changed = if (sort.key == key) sort.copy(isDescending = !sort.isDescending) else GameSort(key)
                            scope.launch { repository.setGameSort(changed) }
                        },
                        role = Role.RadioButton,
                        selectedIcon = {
                            Icon(
                                painterResource(if (sort.isLargestFirst) R.drawable.ic_arrow_down else R.drawable.ic_arrow_up),
                                contentDescription = stringResource(
                                    if (sort.isLargestFirst) R.string.alarm_sort_descending else R.string.alarm_sort_ascending,
                                ),
                                modifier = Modifier.size(SORT_ICON_SIZE),
                            )
                        },
                    )
                    TileGrid(games) { game -> GameTile(game, settings.gameRecords[game]) { onOpenGame(game) } }
                }
                GamesTab.TRAINING -> {
                    Text(
                        stringResource(R.string.training_hint),
                        style = AppTheme.type.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    TileGrid(trainings) { game ->
                        GameTile(game, settings.trainingRecords[GameRecords.trainingKey(game, settings.trainingLevel)]) {
                            onOpenGame(game)
                        }
                    }
                }
            }
        }
    }
}

/**
 * The tiles in as many columns of at least [TILE_MIN_WIDTH] as fit (draft `.gm`), the tiles of a row as high as the
 * highest of them, as in the draft's CSS grid. A large font widens the columns, so that a long word such as
 * "Reihenfolge" still fits on its line.
 */
@Composable
private fun TileGrid(games: List<MiniGame>, tile: @Composable (MiniGame) -> Unit) {
    val minWidth = TILE_MIN_WIDTH * maxOf(1f, LocalDensity.current.fontScale * TILE_FONT_WIDENING)
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val columns = ((maxWidth + OVERVIEW_GAP) / (minWidth + OVERVIEW_GAP)).toInt().coerceAtLeast(1)
        Column(verticalArrangement = Arrangement.spacedBy(OVERVIEW_GAP)) {
            games.chunked(columns).forEach { row ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(OVERVIEW_GAP),
                    modifier = Modifier.height(IntrinsicSize.Min),
                ) {
                    row.forEach { game ->
                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) { key(game) { tile(game) } }
                    }
                    // Keeps the tiles of a short last row as wide as the others.
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

private val TILE_MIN_WIDTH = 150.dp

/** From 134 % on, the columns grow with the font: at 200 % they need 225 dp instead of 150. */
private const val TILE_FONT_WIDENING = 0.75f
private val OVERVIEW_GAP = 10.dp
private val SORT_ICON_SIZE = 16.dp
private val TILE_ART_HEIGHT = 84.dp
private val TILE_CORNER = 20.dp

/**
 * A tile of the grid: the picture of the game, its name and its best result. A screen reader reads it as one button
 * with the name and the best, as the picture is decorative.
 */
@Composable
private fun GameTile(game: MiniGame, record: GameRecord?, onClick: () -> Unit) {
    val shape = RoundedCornerShape(TILE_CORNER)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        GameArt(game, Modifier.fillMaxWidth().height(TILE_ART_HEIGHT))
        Column(modifier = Modifier.padding(start = 12.dp, top = 8.dp, end = 12.dp, bottom = 12.dp)) {
            Text(gameTitle(game), style = AppTheme.type.titleMedium.copy(lineBreak = LineBreak.Heading))
            Text(bestText(game, record?.best), style = AppTheme.type.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * The name of [game], with a break allowed after each hyphen: Android lays out a word with a hyphen such as
 * "Sonnenaufgang-Hüpfer" as one word, and would break it anywhere at a large font (#45).
 */
@Composable
internal fun gameTitle(game: MiniGame): String = stringResource(game.titleRes()).replace("-", "-$ZERO_WIDTH_SPACE")

private const val ZERO_WIDTH_SPACE = "\u200B"

/** A pill with a label and a switch (draft `.chipA`); the whole pill switches and is read as one switch. */
@Composable
private fun SwitchChip(label: String, isOn: Boolean, onChange: (Boolean) -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .clip(shape)
            .border(1.dp, MaterialTheme.colorScheme.outline, shape)
            .toggleable(value = isOn, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 40.dp)
            .padding(start = 14.dp, end = 4.dp),
    ) {
        Text(label, style = AppTheme.type.body)
        // Null, as the whole pill takes the touch.
        Switch(checked = isOn, onCheckedChange = null)
    }
}

/**
 * A connected choice of a few options (draft `.segm`): segments of equal width, the chosen one filled in the theme
 * color and with [selectedIcon] before its label. The labels grow with the font only up to 130 % and break into a
 * second line instead of being cut off.
 */
@Composable
internal fun <T> SegmentGroup(
    options: List<T>,
    isSelected: (T) -> Boolean,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    role: Role,
    selectedIcon: (@Composable () -> Unit)? = null,
) {
    val density = LocalDensity.current
    val labelSize = with(density) {
        minOf((SEGMENT_LABEL_SP * TypeGrowth.cappedFactor(density.fontScale)).dp, SEGMENT_LABEL_SP.sp.toDp()).toSp()
    }
    val labelStyle = AppTheme.type.label.copy(fontSize = labelSize, lineHeight = labelSize * SEGMENT_LINE_HEIGHT)
    val colors = MaterialTheme.colorScheme
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .selectableGroup(),
    ) {
        options.forEachIndexed { index, option ->
            val selected = isSelected(option)
            val content = if (selected) colors.onPrimary else colors.onSurface
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .heightIn(min = SEGMENT_MIN_HEIGHT)
                    .clip(AppTheme.shapes.groupSegment(index, options.size))
                    .background(if (selected) colors.primary else colors.surfaceContainerHigh)
                    .selectable(selected = selected, role = role, onClick = { onSelect(option) })
                    .padding(4.dp),
            ) {
                CompositionLocalProvider(LocalContentColor provides content) {
                    if (selected) selectedIcon?.invoke()
                    Text(text = label(option), style = labelStyle, color = content, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

private val SEGMENT_MIN_HEIGHT = 40.dp
private const val SEGMENT_LABEL_SP = 13f
private const val SEGMENT_LINE_HEIGHT = 1.15f

/** Whether a timer has started to ring since [before]; one that stops is no reason to give way. */
internal fun startsRinging(before: Set<Long>, now: Set<Long>): Boolean = (now - before).isNotEmpty()

/**
 * Pauses the round when an alarm starts to sound or a timer starts to ring (#65). Only reads the run store of the app;
 * outside the app, such as in the screenshots, nothing rings. Alarm and timers are watched apart, so that an alarm
 * that starts while a timer still rings pauses again.
 */
@Composable
private fun PauseWhenRinging(session: GameSession) {
    val store = (LocalContext.current.applicationContext as? SmartSunriseApplication)?.container?.alarmRunStore
        ?: return
    val isAlarmSounding by store.isAlarmSounding.collectAsStateWithLifecycle()
    val ringingTimerIds by store.ringingTimerIds.collectAsStateWithLifecycle()
    var seenTimerIds by remember { mutableStateOf(emptySet<Long>()) }
    LaunchedEffect(isAlarmSounding) { if (isAlarmSounding) session.pause() }
    LaunchedEffect(ringingTimerIds) {
        if (startsRinging(seenTimerIds, ringingTimerIds)) session.pause()
        seenTimerIds = ringingTimerIds
    }
}

/** Where a round stands: before it starts, while it runs, paused because the app was left, and after it ended. */
internal enum class GamePhase { READY, PLAYING, PAUSED, OVER }

/**
 * One visit of a game, from its start card to its end card. [round] counts up for every new round, so that a game
 * remembers its state per round, and [place] is where the last result got into the best of the game.
 *
 * @param startPhase The phase of a new visit; only the screenshots start in another phase than [GamePhase.READY].
 */
@Stable
internal class GameSession(startPhase: GamePhase = GamePhase.READY) {
    var phase by mutableStateOf(startPhase)
        private set
    var round by mutableIntStateOf(0)
        private set
    var lastScore by mutableStateOf<Int?>(null)
        private set
    var place by mutableStateOf<Int?>(null)
        private set

    val isPlaying: Boolean get() = phase == GamePhase.PLAYING

    fun start() {
        phase = GamePhase.PLAYING
    }

    /** A new round right away, without the start card again. */
    fun again() {
        round++
        place = null
        lastScore = null
        phase = GamePhase.PLAYING
    }

    fun pause() {
        if (phase == GamePhase.PLAYING) phase = GamePhase.PAUSED
    }

    fun end(score: Int) {
        lastScore = score
        phase = GamePhase.OVER
    }

    /** Arrives a moment after [end], once the result is stored. */
    fun placed(place: Int?) {
        this.place = place
    }
}

/**
 * The frame of a game: its name, its best if there is one, and its score, the field below, and over the field the
 * cards for the start, a pause and the end, with the best results. A game that runs by itself pauses when the app is
 * left, as when an alarm opens its screen, and goes on only when the user is back and taps "Weiter".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GameFrame(
    game: MiniGame,
    session: GameSession,
    score: String,
    record: GameRecord?,
    onClose: () -> Unit,
    pausesWhenLeft: Boolean = true,
    startExtra: (@Composable () -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Pauses right in the callback of leaving the app, not one frame later: on a rotation no frame comes before the
    // screen is built anew, and the kept round (#66) must come back paused. Also when the frame itself goes away.
    DisposableEffect(lifecycle, session, pausesWhenLeft) {
        val observer = LifecycleEventObserver { _, event ->
            if (pausesWhenLeft && event == Lifecycle.Event.ON_PAUSE) session.pause()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (pausesWhenLeft) session.pause()
        }
    }
    // #65: an alarm or a timer that starts to ring pauses the game as well, also when it only shows as a heads-up
    // notification over the app. Only the change to ringing pauses, so that "Weiter" goes on while it still rings.
    if (pausesWhenLeft) PauseWhenRinging(session)
    BackHandler(onBack = onClose)
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            gameTitle(game),
                            style = AppTheme.type.titleLarge.copy(lineBreak = LineBreak.Heading),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        // G3: no "no result yet" here, the start card says it once.
                        record?.best?.let { best ->
                            Text(
                                bestText(game, best),
                                style = AppTheme.type.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(painterResource(R.drawable.ic_back), stringResource(R.string.action_back))
                    }
                },
                actions = {
                    Text(score, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(end = 16.dp))
                },
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            content()
            when (session.phase) {
                GamePhase.PLAYING -> Unit
                GamePhase.READY -> GameCard(stringResource(R.string.game_start), session::start) {
                    CardTitle(gameTitle(game))
                    Text(
                        stringResource(game.descriptionRes()),
                        style = AppTheme.type.body,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    startExtra?.invoke()
                    BestList(game, record, highlight = null)
                }
                GamePhase.PAUSED -> GameCard(
                    stringResource(R.string.game_resume),
                    session::start,
                    stringResource(R.string.game_to_list),
                    onClose,
                ) {
                    CardTitle(stringResource(R.string.game_paused))
                }
                GamePhase.OVER -> GameCard(
                    stringResource(R.string.game_again),
                    session::again,
                    stringResource(R.string.game_to_list),
                    onClose,
                ) {
                    val place = session.place
                    if (place == 0) RecordBanner() else CardTitle(stringResource(R.string.game_over))
                    session.lastScore?.let { result ->
                        Text(
                            stringResource(R.string.game_result, scoreText(game, result)),
                            style = AppTheme.type.titleMedium,
                            textAlign = TextAlign.Center,
                        )
                    }
                    if (place != null && place > 0) Text(stringResource(R.string.game_place, place + 1))
                    BestList(game, record, highlight = place)
                }
            }
        }
    }
}

/**
 * The playing field of a game whose rules measure the field in its width, such as the hopper: in landscape it runs in
 * a centred box of a portrait-like proportion, so that the field is not too flat to play and its things not too large.
 * The rules, hit zones and speed are the same, only the box is narrower. Beside the box the game's gradient is dimmed.
 *
 * @param keepHeight The height of the field in widths that a round in progress was laid out for, so that a rotation
 * into landscape keeps that proportion and nothing ends up outside the field (#66); null before a round.
 */
@Composable
internal fun GameFieldBox(game: MiniGame, keepHeight: Float? = null, content: @Composable BoxScope.() -> Unit) {
    BoxWithConstraints(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
        val boxWidth = fieldBoxWidth(maxWidth, maxHeight, keepHeight)
        if (boxWidth < maxWidth) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(gameColors(game).brush)
                    .background(Color.Black.copy(alpha = FIELD_SIDE_DIM)),
            )
        }
        Box(
            modifier = Modifier
                .width(boxWidth)
                .fillMaxHeight()
                .clipToBounds(),
            content = content,
        )
    }
}

/**
 * The width of the field in [GameFieldBox]: all of [width], but in landscape at most [FIELD_RATIO] of [height], and
 * never so wide that the field gets less high than [keepHeight] widths.
 */
internal fun fieldBoxWidth(width: Dp, height: Dp, keepHeight: Float? = null): Dp {
    val kept = keepHeight?.takeIf { it > 0f }?.let { height / it } ?: width
    // Upright, the field keeps the whole width unless a kept round needs more height than it has.
    if (width <= height) return minOf(width, kept)
    return minOf(width, height * FIELD_RATIO, kept)
}

/** Width to height of the field in landscape, close to a phone held upright. */
private const val FIELD_RATIO = 0.75f

/** How much the game's gradient is dimmed beside and below a field, where nothing of the game happens. */
internal const val FIELD_SIDE_DIM = 0.4f

/** The filled main button of a card (G6): "Los", "Weiter" and "Nochmal", 56 dp high and as wide as the card. */
@Composable
private fun MainButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(MAIN_BUTTON_HEIGHT / 2),
        modifier = modifier
            .heightIn(min = MAIN_BUTTON_HEIGHT),
    ) { Text(text, style = AppTheme.type.label, textAlign = TextAlign.Center) }
}

private val MAIN_BUTTON_HEIGHT = 56.dp
private val CARD_MAX_WIDTH = 320.dp
private val CARD_CORNER = 28.dp

/**
 * A card in the middle of the field, on a dimmed field, so that it is readable over any game (SP2). Only its [content]
 * scrolls; the main button "[mainText]" and the optional second one "[secondText]" stay below it, so that "Los" is
 * visible in landscape as well (K5). In a low field, such as a phone in landscape, the card grows wider, its margins
 * smaller, and the two buttons stand side by side, so that the scrolling part (the best list) keeps some room.
 */
@Composable
private fun BoxScope.GameCard(
    mainText: String,
    onMain: () -> Unit,
    secondText: String? = null,
    onSecond: () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .matchParentSize()
            .background(Color.Black.copy(alpha = DIM_ALPHA))
            .clickable(enabled = false) {},
    ) {
        val isLow = maxHeight < CARD_LOW_HEIGHT
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (isLow) 8.dp else 12.dp),
            modifier = Modifier
                .padding(horizontal = 24.dp, vertical = if (isLow) 8.dp else 24.dp)
                .widthIn(max = if (isLow) CARD_LOW_MAX_WIDTH else CARD_MAX_WIDTH)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(CARD_CORNER))
                .padding(horizontal = 20.dp, vertical = if (isLow) 12.dp else 20.dp),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (isLow) 8.dp else 12.dp),
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                content = content,
            )
            val second: (@Composable (Modifier) -> Unit)? = secondText?.let { text ->
                { modifier -> SecondButton(text, onSecond, modifier) }
            }
            if (isLow && second != null) {
                // Both as high as the higher one, the main button on the side of the thumb.
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                ) {
                    second(Modifier.weight(1f).fillMaxHeight())
                    MainButton(mainText, onMain, Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                MainButton(mainText, onMain, Modifier.fillMaxWidth())
                second?.invoke(Modifier.fillMaxWidth())
            }
        }
    }
}

/** The outlined second button of a card, "Zur Übersicht". */
@Composable
private fun SecondButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(onClick = onClick, modifier = modifier) { Text(text, textAlign = TextAlign.Center) }
}

/** Below this field height a card puts its buttons side by side (a phone in landscape). */
private val CARD_LOW_HEIGHT = 480.dp

/** The width a card may take in a low field, where width is plenty and height is short. */
private val CARD_LOW_MAX_WIDTH = 520.dp

@Composable
private fun CardTitle(text: String) {
    Text(
        text,
        style = AppTheme.type.titleLarge.copy(lineBreak = LineBreak.Heading),
        textAlign = TextAlign.Center,
        modifier = Modifier.semantics { heading() },
    )
}

/** Grows and shrinks, as a new best result deserves a bit of fuss. */
@Composable
private fun RecordBanner() {
    val pulse by rememberInfiniteTransition(label = "record").animateFloat(
        initialValue = 1f,
        targetValue = RECORD_PULSE_SCALE,
        animationSpec = infiniteRepeatable(tween(RECORD_PULSE_MILLIS), RepeatMode.Reverse),
        label = "pulse",
    )
    Text(
        text = stringResource(R.string.game_new_record),
        style = AppTheme.type.titleLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        modifier = Modifier.scale(pulse).semantics { heading() },
    )
}

/**
 * The best results with their day, the one at [highlight] set off as the one just reached. Without any, the neutral
 * "no result yet", the only place where a game says it (G3).
 */
@Composable
private fun BestList(game: MiniGame, record: GameRecord?, highlight: Int?) {
    val top = record?.top.orEmpty()
    if (top.isEmpty()) {
        Text(stringResource(R.string.game_no_best), style = AppTheme.type.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val formatter = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT) }
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.game_top), style = AppTheme.type.label)
        top.forEachIndexed { index, entry ->
            val isNew = index == highlight
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (isNew) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                        MaterialTheme.shapes.small,
                    )
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val color = if (isNew) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                Text("${index + 1}.  ${scoreText(game, entry.score)}", color = color, fontWeight = if (isNew) FontWeight.Bold else null)
                Text(entry.day?.format(formatter).orEmpty(), color = color, style = AppTheme.type.bodySmall)
            }
        }
    }
}

private const val DIM_ALPHA = 0.45f

/**
 * Calls [onFrame] with the seconds since the last frame while [isRunning] and the app is in front. Leaving the app
 * stops it at once, and [GameFrame] then shows its pause card.
 */
@Composable
internal fun GameLoop(isRunning: Boolean, onFrame: (Float) -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val state by lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    val runs = isRunning && state.isAtLeast(Lifecycle.State.RESUMED)
    val frame by rememberUpdatedState(onFrame)
    LaunchedEffect(runs) {
        if (!runs) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                frame(((now - last) / NANOS_PER_SECOND).coerceAtMost(MAX_FRAME_SECONDS))
                last = now
            }
        }
    }
}
