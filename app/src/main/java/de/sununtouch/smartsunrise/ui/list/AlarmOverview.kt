package de.sununtouch.smartsunrise.ui.list

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.TopAppBarState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.AlarmLock
import de.sununtouch.smartsunrise.domain.AlarmSort
import de.sununtouch.smartsunrise.domain.AlarmSortKey
import de.sununtouch.smartsunrise.domain.BuiltInTemplate
import de.sununtouch.smartsunrise.domain.HeroAlarm
import de.sununtouch.smartsunrise.domain.RemainingTime
import de.sununtouch.smartsunrise.domain.SunriseEffect
import de.sununtouch.smartsunrise.domain.TutorialTarget
import de.sununtouch.smartsunrise.ui.common.Sky
import de.sununtouch.smartsunrise.ui.common.UndoSnackbarHost
import de.sununtouch.smartsunrise.ui.common.formatTime
import de.sununtouch.smartsunrise.ui.common.rememberAnimationsEnabled
import de.sununtouch.smartsunrise.ui.common.remainingText
import de.sununtouch.smartsunrise.ui.theme.AppDimens
import de.sununtouch.smartsunrise.ui.theme.AppTheme
import de.sununtouch.smartsunrise.ui.tutorial.LocalTutorial
import de.sununtouch.smartsunrise.ui.tutorial.tutorialTarget
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

/** How the overview is arranged for the size of the window. */
enum class OverviewLayout {
    /** The horizon band above the list (Ü1), on a phone held upright and on a tall window such as a tablet upright. */
    PORTRAIT,

    /** The sky with the next alarm on the left and the list on the right, for a low, wide window (Ü8). */
    LANDSCAPE,

    /** The band and list on the left and the editor in a card on the right, for a large window (Ü9). */
    TWO_PANE,
    ;

    companion object {
        /** Below this height a wide window is a phone in landscape, which has no room for the band above the list. */
        const val LANDSCAPE_MAX_HEIGHT_DP = 480f

        /**
         * From this width on, a window that is not low has room for the editor beside the list. Above the 840 dp of the
         * Material class "expanded", as the editor needs about 420 dp for its seven weekday buttons beside the rail and
         * a list of at least 360 dp.
         */
        const val TWO_PANE_MIN_WIDTH_DP = 900f

        /** The arrangement for a window of [widthDp] x [heightDp]; below the width of the rail it is always upright. */
        fun of(widthDp: Float, heightDp: Float): OverviewLayout = when {
            widthDp < AppDimens.railMinWidth.value -> PORTRAIT
            heightDp < LANDSCAPE_MAX_HEIGHT_DP -> LANDSCAPE
            widthDp >= TWO_PANE_MIN_WIDTH_DP -> TWO_PANE
            else -> PORTRAIT
        }
    }
}

/** The [OverviewLayout] for the current window. */
@Composable
fun rememberOverviewLayout(): OverviewLayout {
    val size = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    return with(density) { OverviewLayout.of(size.width.toDp().value, size.height.toDp().value) }
}

/** Everything the overview can do, handed in by [AlarmListScreen] or a test. */
@Immutable
internal class OverviewActions(
    val onOpenAlarm: (Alarm) -> Unit,
    val onEnabledChange: (Alarm, Boolean) -> Unit,
    val onLockChange: (Alarm, AlarmLock) -> Unit,
    val onDuplicate: (Alarm) -> Unit,
    val onSaveTemplate: (Alarm) -> Unit,
    val onDelete: (Alarm) -> Unit,
    val onAddEmpty: () -> Unit,
    val onAddFromTemplate: (Long) -> Unit,
    val onAddFromBuiltIn: (BuiltInTemplate) -> Unit,
    val onDeleteTemplate: (Alarm) -> Unit,
    val onSortChange: (AlarmSort) -> Unit,
    val onOpenSettings: () -> Unit,
)

/**
 * The overview of the alarms in the "Horizon band" look (variant C of the draft), without view model, so that it can
 * also be shown in a test.
 *
 * @param alarms The alarms in the chosen order, or null while they load.
 * @param hero The alarm that rings next, whose sky and time the hero shows; null if none is planned. See [heroAlarm].
 * @param newestAlarmId The card the tour explains, the alarm it has just helped to make.
 * @param editedAlarmId The alarm open in the editor pane, whose card does not swipe away under it.
 * @param isRail Whether the navigation is a rail, which then holds the button for a new alarm.
 * @param banners What stands above the cards: the running alarm (Ü7) and the setup card (Ü4). Each puts its own space
 * below itself, so that nothing leaves a gap when it is not shown.
 * @param editorPane The editor beside the list in [OverviewLayout.TWO_PANE], or a hint to choose an alarm.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AlarmOverview(
    alarms: List<Alarm>?,
    hero: HeroAlarm?,
    templates: List<Alarm>,
    sort: AlarmSort,
    layout: OverviewLayout,
    isRail: Boolean,
    newestAlarmId: Long?,
    addMenu: AddMenuState,
    snackbarHostState: SnackbarHostState,
    actions: OverviewActions,
    banners: @Composable () -> Unit,
    editorPane: @Composable () -> Unit,
    editedAlarmId: Long? = null,
    animated: Boolean = rememberAnimationsEnabled(),
) {
    val surface = MaterialTheme.colorScheme.surface
    val list: @Composable BoxScope.(bottomPadding: Dp) -> Unit = { bottomPadding ->
        OverviewList(alarms, templates, newestAlarmId, editedAlarmId, actions, banners, bottomPadding)
    }
    when (layout) {
        OverviewLayout.LANDSCAPE -> Row(Modifier.fillMaxSize().background(surface)) {
            HeroPane(hero, showsHero = alarms?.isNotEmpty() == true, animated = animated)
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.End)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(LANDSCAPE_HEADER_HEIGHT)
                        .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TopBarActions(sort, actions)
                }
                ListArea(isRail, addMenu, templates, actions, snackbarHostState, Modifier.weight(1f)) {
                    list(RAIL_LIST_BOTTOM)
                }
            }
        }
        OverviewLayout.PORTRAIT -> BandAndList(
            alarms, hero, templates, sort, isRail, addMenu, snackbarHostState, actions, animated,
            Modifier.fillMaxSize().background(surface), list,
        )
        OverviewLayout.TWO_PANE -> Row(Modifier.fillMaxSize().background(surface)) {
            BandAndList(
                alarms, hero, templates, sort, isRail, addMenu, snackbarHostState, actions, animated,
                Modifier.width(listPaneWidth()).fillMaxHeight(), list,
            )
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.End))
                    .padding(start = 8.dp, top = 16.dp, end = 16.dp, bottom = 16.dp),
            ) {
                val shape = RoundedCornerShape(PANE_CORNER)
                Box(
                    Modifier
                        .fillMaxSize()
                        .clip(shape)
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
                ) {
                    editorPane()
                }
            }
        }
    }
}

/** The band with the hero above the list, which folds the band away while the list scrolls up (Ü1). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BandAndList(
    alarms: List<Alarm>?,
    hero: HeroAlarm?,
    templates: List<Alarm>,
    sort: AlarmSort,
    isRail: Boolean,
    addMenu: AddMenuState,
    snackbarHostState: SnackbarHostState,
    actions: OverviewActions,
    animated: Boolean,
    modifier: Modifier,
    list: @Composable BoxScope.(bottomPadding: Dp) -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Column(modifier) {
        HorizonBand(
            hero = hero,
            showsHero = alarms?.isNotEmpty() == true,
            state = scrollBehavior.state,
            animated = animated,
            topBar = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = TOP_BAR_HEIGHT)
                        .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppTitle(Modifier.weight(1f))
                    TopBarActions(sort, actions)
                }
            },
        )
        ListArea(
            isRail = isRail,
            addMenu = addMenu,
            templates = templates,
            actions = actions,
            snackbarHostState = snackbarHostState,
            modifier = Modifier
                .weight(1f)
                .nestedScroll(scrollBehavior.nestedScrollConnection),
        ) {
            list(if (isRail) RAIL_LIST_BOTTOM else AppDimens.fabClearance)
        }
    }
}

/**
 * The area of the list with what lies over it: the fade at the lower edge, the button for a new alarm on a phone, its
 * menu and the snackbar. Keeps clear of the system bars at the side and below, which the navigation bar does not take.
 */
@Composable
private fun ListArea(
    isRail: Boolean,
    addMenu: AddMenuState,
    templates: List<Alarm>,
    actions: OverviewActions,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    Box(
        modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .onSizeChanged { size = it },
    ) {
        content()
        val surface = MaterialTheme.colorScheme.surface
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(FADE_HEIGHT)
                .background(Brush.verticalGradient(listOf(Color.Transparent, surface))),
        )
        if (!isRail) {
            AddAlarmButton(
                onClick = { addMenu.isOpen = true },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(AppDimens.screenMargin)
                    // The lowest button of the open menu takes its place, as in the draft. It stays in the layout, as
                    // the tour points at it and would go on by itself if it vanished.
                    .alpha(if (addMenu.isOpen) 0f else 1f),
            )
        }
        AddAlarmStack(
            state = addMenu,
            templates = templates,
            bottomPadding = if (isRail) RAIL_STACK_BOTTOM else AppDimens.screenMargin,
            areaSize = size,
            onAddEmpty = actions.onAddEmpty,
            onAddFromTemplate = actions.onAddFromTemplate,
            onAddFromBuiltIn = actions.onAddFromBuiltIn,
            onDeleteTemplate = actions.onDeleteTemplate,
            snackbar = { clearance ->
                UndoSnackbarHost(snackbarHostState, PaddingValues(0.dp), hasAddButton = false, bottomClearance = clearance)
            },
        )
        // While the menu is open, its popup covers this and shows the snackbar itself.
        if (!addMenu.isOpen) UndoSnackbarHost(snackbarHostState, PaddingValues(0.dp), hasAddButton = !isRail)
    }
}

/** The banners, then the cards or the empty overview, in a column of at most the content width. */
@Composable
private fun OverviewList(
    alarms: List<Alarm>?,
    templates: List<Alarm>,
    newestAlarmId: Long?,
    editedAlarmId: Long?,
    actions: OverviewActions,
    banners: @Composable () -> Unit,
    bottomPadding: Dp,
) {
    val itemModifier = Modifier
        .widthIn(max = AppDimens.maxContentWidth)
        .fillMaxWidth()
    val listState = rememberLazyListState()
    // The tour points at the newest card, which may lie below the fold; it would go on by itself if it found no card.
    val tutorial = LocalTutorial.current
    val tourTarget = tutorial?.takeIf { it.showsTourStep }?.activeTarget
    val newestIndex = alarms?.indexOfFirst { it.id == newestAlarmId } ?: -1
    LaunchedEffect(tourTarget, newestIndex) {
        if ((tourTarget == TutorialTarget.ALARM_SWITCH || tourTarget == TutorialTarget.ALARM_CARD) && newestIndex >= 0) {
            // After the item of the banners.
            listState.animateScrollToItem(newestIndex + 1)
        }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = AppDimens.screenMargin,
            end = AppDimens.screenMargin,
            top = LIST_TOP,
            // Every item keeps the card spacing below itself.
            bottom = (bottomPadding - AppDimens.cardSpacing).coerceAtLeast(0.dp),
        ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item(key = "banners") { Column(itemModifier) { banners() } }
        if (alarms?.isEmpty() == true) {
            item(key = "empty") {
                EmptyOverview(
                    templates = templates,
                    onAddEmpty = actions.onAddEmpty,
                    onAddFromTemplate = actions.onAddFromTemplate,
                    onAddFromBuiltIn = actions.onAddFromBuiltIn,
                    modifier = itemModifier,
                )
            }
        }
        items(alarms.orEmpty(), key = Alarm::id) { alarm ->
            Box(itemModifier.padding(bottom = AppDimens.cardSpacing)) {
                // The alarm in the editor pane only goes by its menu, which asks about the draft first.
                SwipeToDelete(enabled = alarm.canBeDeleted && alarm.id != editedAlarmId, onDelete = { actions.onDelete(alarm) }) {
                    AlarmCard(
                        alarm = alarm,
                        // The tour explains the cards at the newest one, which is the alarm it has just helped to make.
                        isTutorialExample = alarm.id == newestAlarmId,
                        onClick = { actions.onOpenAlarm(alarm) },
                        onEnabledChange = { actions.onEnabledChange(alarm, it) },
                        onLockChange = { actions.onLockChange(alarm, it) },
                        onDuplicate = { actions.onDuplicate(alarm) },
                        onSaveTemplate = { actions.onSaveTemplate(alarm) },
                        onDelete = { actions.onDelete(alarm) },
                    )
                }
            }
        }
    }
}

/** Deletes on a swipe to the left. The other direction is free, as it could be hit by accident. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeToDelete(enabled: Boolean, onDelete: () -> Unit, content: @Composable () -> Unit) {
    val state = rememberSwipeToDismissBoxState()
    SwipeToDismissBox(
        state = state,
        enableDismissFromStartToEnd = false,
        // A locked alarm does not move at all, which tells at once that it cannot go.
        enableDismissFromEndToStart = enabled,
        onDismiss = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) onDelete()
        },
        backgroundContent = {
            // Only while it moves, as a switched off card is a little transparent and would show it through.
            if (state.dismissDirection != SwipeToDismissBoxValue.EndToStart) return@SwipeToDismissBox
            Box(
                contentAlignment = Alignment.CenterEnd,
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.errorContainer, AppTheme.shapes.card)
                    .padding(horizontal = 24.dp),
            ) {
                Text(
                    text = stringResource(R.string.action_delete),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        },
        content = { content() },
    )
}

/**
 * The horizon band (Ü1): the sky of the next alarm with its effect, the top bar and the hero "Next alarm in …". The hero
 * folds away while the list scrolls up and comes back at its top; the sun then sets behind the hills of the band. The
 * band reaches behind the status bar, whose icons keep their contrast as every sky color is limited in brightness.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HorizonBand(
    hero: HeroAlarm?,
    showsHero: Boolean,
    state: TopAppBarState,
    animated: Boolean,
    topBar: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val light = hero?.alarm?.nextRunLight()?.takeIf { it.enabled }
    // The small sun beside the texts; one with a landscape stands behind them.
    val hasSun = light?.effect?.simpleVariant == SunriseEffect.RISING_SUN && !light.hasLandscape
    var bandCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var sunTop by remember { mutableStateOf(DEFAULT_SUN_TOP) }
    LaunchedEffect(showsHero) {
        if (!showsHero) {
            state.heightOffsetLimit = 0f
            state.heightOffset = 0f
        }
    }
    Sky(
        light = light,
        modifier = Modifier
            .fillMaxWidth()
            .clipToBounds()
            .onPlaced { bandCoordinates = it },
        seed = skySeed(hero?.alarm),
        sunTop = sunTop,
        animated = animated,
    ) {
        Column(Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
            topBar()
            if (showsHero) {
                Box(
                    Modifier
                        .clipToBounds()
                        .layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
                            val offset = state.heightOffset.roundToInt()
                            layout(placeable.width, (placeable.height + offset).coerceAtLeast(0)) {
                                placeable.place(0, offset)
                            }
                        }
                        .onSizeChanged { state.heightOffsetLimit = -it.height.toFloat() }
                        .graphicsLayer { alpha = 1f - state.collapsedFraction },
                ) {
                    Hero(
                        hero = hero,
                        sunClearance = if (hasSun) SUN_CLEARANCE else 0.dp,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                        onTitlePlaced = { title ->
                            val band = bandCoordinates ?: return@Hero
                            if (!band.isAttached || !title.isAttached) return@Hero
                            // Measured as if unfolded, so that the sun stays where it is and sets behind the hills.
                            val bottom = band.localPositionOf(title, Offset(0f, title.size.height.toFloat())).y -
                                state.heightOffset
                            val top = with(density) { bottom.toDp() } - SUN_ABOVE_TITLE_BOTTOM
                            val rounded = top.value.roundToInt().dp
                            if (rounded != sunTop) sunTop = rounded
                        },
                    )
                }
            }
            Spacer(Modifier.height(BAND_BOTTOM))
        }
    }
}

/**
 * The sky with the next alarm on the left in landscape (Ü8): the title of the app and the hero, the sun below it, and
 * the hills at the lower edge.
 */
@Composable
private fun HeroPane(hero: HeroAlarm?, showsHero: Boolean, animated: Boolean) {
    val density = LocalDensity.current
    val light = hero?.alarm?.nextRunLight()?.takeIf { it.enabled }
    var paneCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var sunTop by remember { mutableStateOf(LANDSCAPE_SUN_TOP) }
    Sky(
        light = light,
        modifier = Modifier
            .width(HERO_PANE_WIDTH)
            .fillMaxHeight()
            .onPlaced { paneCoordinates = it },
        seed = skySeed(hero?.alarm),
        sunSize = LANDSCAPE_SUN_SIZE,
        sunTop = sunTop,
        sunEnd = LANDSCAPE_SUN_END,
        animated = animated,
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .verticalScroll(rememberScrollState()),
        ) {
            Box(Modifier.heightIn(min = TOP_BAR_HEIGHT).padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) {
                AppTitle()
            }
            if (showsHero) {
                Hero(
                    hero = hero,
                    sunClearance = 0.dp,
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .onPlaced { placed ->
                            val pane = paneCoordinates ?: return@onPlaced
                            if (!pane.isAttached || !placed.isAttached) return@onPlaced
                            // Below the hero, so that no text lies on the sun, but not higher than in the draft.
                            val bottom = pane.localPositionOf(placed, Offset(0f, placed.size.height.toFloat())).y
                            val top = maxOf(LANDSCAPE_SUN_TOP, with(density) { bottom.toDp() } - SUN_ABOVE_HERO_BOTTOM)
                            val rounded = top.value.roundToInt().dp
                            if (rounded != sunTop) sunTop = rounded
                        },
                    onTitlePlaced = {},
                )
            }
        }
    }
}

/**
 * "Next alarm in 7 h 12 min", the time, the name and the repetition of the next alarm, in the color the sky gives. The
 * lines below the title keep [sunClearance] free at the end, where the sun stands.
 */
@Composable
private fun Hero(
    hero: HeroAlarm?,
    sunClearance: Dp,
    modifier: Modifier,
    onTitlePlaced: (LayoutCoordinates) -> Unit,
) {
    val wakeAt = hero?.wakeAt
    var now by remember { mutableStateOf(Instant.now()) }
    // The text only shows whole minutes, so it does not need to update more often than this.
    LaunchedEffect(wakeAt) {
        while (true) {
            now = Instant.now()
            delay(HERO_UPDATE_INTERVAL_MILLIS)
        }
    }
    Column(modifier) {
        val title = when {
            hero == null || wakeAt == null -> stringResource(R.string.alarm_next_none)
            hero.isRinging -> stringResource(R.string.running_banner_ringing)
            else -> stringResource(R.string.alarm_next_in, remainingText(RemainingTime.between(now, wakeAt)))
        }
        Text(
            text = title,
            style = AppTheme.type.titleMedium,
            modifier = Modifier
                .padding(bottom = 2.dp)
                .onPlaced(onTitlePlaced)
                .semantics { heading() },
        )
        if (hero == null || wakeAt == null) return@Column
        val alarm = hero.alarm
        val lines = Modifier.padding(end = sunClearance)
        Text(
            text = formatTime(wakeAt.atZone(ZoneId.systemDefault()).toLocalTime()),
            style = AppTheme.type.timeLarge,
            modifier = lines,
        )
        if (alarm.name.isNotEmpty()) {
            Text(alarm.name, style = AppTheme.type.titleMedium, modifier = lines.padding(top = 2.dp))
        }
        Text(repeatText(alarm), style = AppTheme.type.body, modifier = lines)
    }
}

/** "Smart Sunrise" in the top bar, on one line. */
@Composable
private fun AppTitle(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.app_name),
        style = AppTheme.type.titleLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.semantics { heading() },
    )
}

/** Sorting and settings, in the band or above the list in landscape. */
@Composable
private fun TopBarActions(sort: AlarmSort, actions: OverviewActions) {
    SortButton(sort, actions.onSortChange)
    IconButton(onClick = actions.onOpenSettings, modifier = Modifier.tutorialTarget(TutorialTarget.SETTINGS_BUTTON)) {
        Icon(painterResource(R.drawable.ic_settings), contentDescription = stringResource(R.string.settings_title))
    }
}

/** The sort button with its menu, which stays open so that the list can be seen changing and the direction turned. */
@Composable
private fun SortButton(sort: AlarmSort, onSortChange: (AlarmSort) -> Unit) {
    var showsMenu by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { showsMenu = true }) {
            Icon(painterResource(R.drawable.ic_sort), contentDescription = stringResource(R.string.alarm_sort))
        }
        DropdownMenu(expanded = showsMenu, onDismissRequest = { showsMenu = false }) {
            AlarmSortKey.entries.forEach { key ->
                SortMenuItem(key = key, sort = sort, onClick = { onSortChange(sort.choose(key)) })
            }
        }
    }
}

/** One way to sort: the chosen one with a check mark (V11) and an arrow for its direction. */
@Composable
private fun SortMenuItem(key: AlarmSortKey, sort: AlarmSort, onClick: () -> Unit) {
    val isChosen = sort.key == key
    val label = when (key) {
        AlarmSortKey.TIME -> R.string.alarm_sort_time
        AlarmSortKey.NEXT_RING -> R.string.alarm_sort_next_ring
        AlarmSortKey.NAME -> R.string.alarm_sort_name
        AlarmSortKey.CREATED -> R.string.alarm_sort_created
    }
    val primary = MaterialTheme.colorScheme.primary
    DropdownMenuItem(
        text = { Text(stringResource(label), color = if (isChosen) primary else Color.Unspecified) },
        leadingIcon = {
            // An empty place of the same size keeps the labels in line.
            if (isChosen) {
                Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = primary)
            } else {
                Spacer(Modifier.size(MENU_ICON_SIZE))
            }
        },
        trailingIcon = if (isChosen) {
            {
                Icon(
                    painterResource(if (sort.isDescending) R.drawable.ic_arrow_down else R.drawable.ic_arrow_up),
                    contentDescription = stringResource(
                        if (sort.isDescending) R.string.alarm_sort_descending else R.string.alarm_sort_ascending,
                    ),
                    tint = primary,
                )
            }
        } else {
            null
        },
        onClick = onClick,
        modifier = Modifier.semantics { selected = isChosen },
    )
}

/** The hint in the editor pane while no alarm is chosen. */
@Composable
internal fun ChooseAlarmHint() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
    ) {
        Icon(painterResource(R.drawable.ic_alarm), contentDescription = null, modifier = Modifier.size(40.dp))
        Text(stringResource(R.string.pane_select_title), style = AppTheme.type.titleLarge, textAlign = TextAlign.Center)
        Text(
            stringResource(R.string.pane_select_text),
            style = AppTheme.type.body,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 300.dp),
        )
    }
}

/** The pattern of plasma and fractal stays the same for an alarm, and changes with its random seed. */
private fun skySeed(alarm: Alarm?): Int = alarm?.let { it.id.hashCode() + it.nextRunLight().randomSeed } ?: 0

private const val HERO_UPDATE_INTERVAL_MILLIS = 15_000L
private val TOP_BAR_HEIGHT = 56.dp
private val LANDSCAPE_HEADER_HEIGHT = 48.dp
private val LIST_TOP = 8.dp
private val RAIL_LIST_BOTTOM = 24.dp
private val RAIL_STACK_BOTTOM = 24.dp
private val FADE_HEIGHT = 56.dp
private val MENU_ICON_SIZE = 24.dp

/** The space below the hero where the hills lie. */
private val BAND_BOTTOM = 30.dp

/** The sun of the band: 88 dp at 18 dp from the end, its box 11 dp above the end of the title as in the draft. */
private val DEFAULT_SUN_TOP = 96.dp
private val SUN_ABOVE_TITLE_BOTTOM = 11.dp

/** The end of the lines below the title stays clear of the sun: its size and distance from the end, less the margin. */
private val SUN_CLEARANCE = 90.dp

/** The landscape pane of the draft: 300 dp wide, a sun of 100 dp at 14 dp from the end and at least 150 dp down. */
private val HERO_PANE_WIDTH = 300.dp
private val LANDSCAPE_SUN_SIZE = 100.dp
private val LANDSCAPE_SUN_END = 14.dp
private val LANDSCAPE_SUN_TOP = 150.dp
private val SUN_ABOVE_HERO_BOTTOM = 16.dp

/** The list pane on a tablet: 460 dp as in the draft, less on a narrower window so that the editor keeps its room. */
private val LIST_PANE_WIDTH = 460.dp
private val LIST_PANE_MIN_WIDTH = 360.dp
private const val LIST_PANE_SHARE = 0.45f

/** The width of the list beside the editor: its share of the window, between the smallest and the draft's width. */
@Composable
private fun listPaneWidth(): Dp {
    val width = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    return (width * LIST_PANE_SHARE).coerceIn(LIST_PANE_MIN_WIDTH, LIST_PANE_WIDTH)
}
private val PANE_CORNER = 28.dp
