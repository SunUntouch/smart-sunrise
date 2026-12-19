package de.sununtouch.smartsunrise.ui.clock

import android.content.Context
import android.content.res.Resources
import android.icu.text.TimeZoneNames
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.SwipeToDismissBoxDefaults
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.em
import de.sununtouch.smartsunrise.ui.common.TopBarTitle
import de.sununtouch.smartsunrise.ui.common.formatTime
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.data.SettingsRepository
import de.sununtouch.smartsunrise.domain.AppSettings
import de.sununtouch.smartsunrise.domain.City
import de.sununtouch.smartsunrise.domain.WorldCities
import de.sununtouch.smartsunrise.domain.ReadableColor
import de.sununtouch.smartsunrise.domain.WorldClock
import de.sununtouch.smartsunrise.domain.WorldClockDial
import de.sununtouch.smartsunrise.domain.WorldClockLayout
import de.sununtouch.smartsunrise.domain.WorldTime
import de.sununtouch.smartsunrise.ui.common.BelowLogo
import de.sununtouch.smartsunrise.ui.common.UndoSnackbarHost
import de.sununtouch.smartsunrise.ui.common.logoBackdrop
import de.sununtouch.smartsunrise.ui.common.offerUndo
import de.sununtouch.smartsunrise.ui.editor.ColorPickerDialog
import de.sununtouch.smartsunrise.ui.theme.AppDimens
import de.sununtouch.smartsunrise.ui.theme.AppTheme
import java.text.CollationKey
import java.text.Collator
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MILLIS_PER_MINUTE = 60_000L
private const val MAP_KEY = "world_map"
private const val MAP_LEGEND_KEY = "world_map_legend"
private const val MAP_ROWS_KEY = "world_map_rows"
private const val TILES_HINT_KEY = "world_tiles_hint"
private const val MINUTES_PER_HOUR = 60
private val TILE_SPACING = 12.dp
private val TILE_PADDING_HORIZONTAL = 16.dp
private val TILE_PADDING_VERTICAL = 14.dp
private val CARD_BORDER = 1.dp

/** Tiles are at least this wide at 100 % font, which gives two columns on a phone and four on a wider screen (UH2). */
private val MIN_TILE_WIDTH = 140.dp
private const val MAX_TILE_COLUMNS = 4
private val MAP_ROW_SPACING = 2.dp
private val SUN_LEGEND_SIZE = 12.dp
private const val HOUR_MARKS = 12

/** The saved clocks. New clocks go to the end of the list, and nothing here affects the alarms. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorldClockScreen(repository: SettingsRepository, onOpenSettings: () -> Unit) {
    val settings by repository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val scope = rememberCoroutineScope()
    var isAdding by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val deletedMessage = stringResource(R.string.world_clock_deleted)
    val undoLabel = stringResource(R.string.action_undo)
    val zones = WorldClock.knownZones(settings.worldClocks)
    val resources = LocalResources.current
    val locale = LocalConfiguration.current.locales[0]
    LaunchedEffect(locale) { withContext(Dispatchers.Default) { PlaceCatalog.sorted(resources, locale) } }
    val now by produceState(ZonedDateTime.now()) {
        while (true) {
            // Wakes up right at the change of the minute, so that the clocks are not late.
            delay(MILLIS_PER_MINUTE - System.currentTimeMillis() % MILLIS_PER_MINUTE)
            value = ZonedDateTime.now()
        }
    }

    fun delete(zone: String) {
        val position = zones.indexOf(zone)
        val color = settings.worldClockColors[zone]
        val dial = settings.worldClockDials[zone]
        scope.launch {
            repository.setWorldClocks(zones - zone)
            repository.setWorldClockColor(zone, null)
            repository.setWorldClockDial(zone, null)
            if (snackbarHostState.offerUndo(deletedMessage, undoLabel, settings.undoSeconds)) {
                // From the saved list, as another clock may have been added in the meantime.
                val saved = repository.settings.first().worldClocks.toMutableList()
                saved.add(position.coerceAtMost(saved.size), zone)
                repository.setWorldClocks(saved)
                repository.setWorldClockColor(zone, color)
                repository.setWorldClockDial(zone, dial)
            }
        }
    }

    @Composable
    fun Clock(zone: String, layout: WorldClockLayout, shape: Shape = AppTheme.shapes.card) {
        ClockItem(
            time = WorldClock.timeAt(zone, now),
            layout = layout,
            dial = settings.worldClockDials[zone] ?: WorldClockDial.DIGITAL,
            onDialChange = { dial -> scope.launch { repository.setWorldClockDial(zone, dial) } },
            color = settings.worldClockColors[zone],
            onColorChange = { color -> scope.launch { repository.setWorldClockColor(zone, color) } },
            onDelete = { delete(zone) },
            shape = shape,
        )
    }

    Scaffold(
        modifier = Modifier.logoBackdrop(MaterialTheme.colorScheme.background),
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = { TopBarTitle(stringResource(R.string.nav_world_clock)) },
                actions = {
                    LayoutMenu(settings.worldClockLayout) { layout ->
                        scope.launch { repository.setWorldClockLayout(layout) }
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.settings_title))
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { isAdding = true }, shape = AppTheme.shapes.fab) {
                Icon(painterResource(R.drawable.ic_add), stringResource(R.string.world_clock_add))
            }
        },
    ) { padding ->
        val layout = settings.worldClockLayout
        val isMap = layout == WorldClockLayout.MAP
        // The map shows the place of the phone even without clocks, so it needs no hint.
        if (zones.isEmpty() && !isMap) {
            BelowLogo(padding) {
                Text(
                    stringResource(R.string.world_clock_empty),
                    style = AppTheme.type.body,
                    textAlign = TextAlign.Center,
                )
            }
        }
        // In landscape, the buttons of the system lie beside the clocks, which must not run below them.
        val direction = LocalLayoutDirection.current
        val start = padding.calculateStartPadding(direction) + AppDimens.screenMargin
        val end = padding.calculateEndPadding(direction) + AppDimens.screenMargin
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val columns = if (layout == WorldClockLayout.TILES) {
                tileColumns(maxWidth - start - end, LocalDensity.current.fontScale)
            } else {
                1
            }
            // A staggered grid, also known as masonry, has no rows. Like bricks in a wall, each clock goes into the
            // column that is shortest at that moment, so two small tiles fill the room next to a large one by
            // themselves. The order can therefore jump between columns. With one column it is a plain list.
            LazyVerticalStaggeredGrid(
                columns = StaggeredGridCells.Fixed(columns),
                contentPadding = PaddingValues(
                    start = start,
                    end = end,
                    top = padding.calculateTopPadding() + 4.dp,
                    // The add button must not cover the menu of the last clock (V1).
                    bottom = padding.calculateBottomPadding() + AppDimens.fabClearance,
                ),
                verticalItemSpacing = TILE_SPACING,
                horizontalArrangement = Arrangement.spacedBy(TILE_SPACING),
            ) {
                if (isMap) {
                    item(key = MAP_KEY, span = StaggeredGridItemSpan.FullLine) {
                        WorldMapView(
                            marks = mapMarks(zones, now),
                            now = now.toInstant(),
                            description = stringResource(R.string.world_clock_map_description),
                        )
                    }
                    item(key = MAP_LEGEND_KEY, span = StaggeredGridItemSpan.FullLine) { SunLegend() }
                    // One group of rows below the map, as in the draft.
                    if (zones.isNotEmpty()) {
                        item(key = MAP_ROWS_KEY, span = StaggeredGridItemSpan.FullLine) {
                            Column(verticalArrangement = Arrangement.spacedBy(MAP_ROW_SPACING)) {
                                zones.forEachIndexed { index, zone ->
                                    key(zone) { Clock(zone, layout, AppTheme.shapes.groupSegment(index, zones.size)) }
                                }
                            }
                        }
                    }
                } else {
                    items(zones, key = { it }) { zone -> Clock(zone, layout) }
                    if (layout == WorldClockLayout.TILES && zones.isNotEmpty()) {
                        item(key = TILES_HINT_KEY, span = StaggeredGridItemSpan.FullLine) {
                            Text(
                                stringResource(R.string.world_clock_tiles_hint),
                                style = AppTheme.type.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                    }
                }
            }
        }
        UndoSnackbarHost(snackbarHostState, padding)
    }

    if (isAdding) {
        AddClockDialog(
            saved = zones,
            onAdd = { zone ->
                isAdding = false
                scope.launch { repository.setWorldClocks(zones + zone) }
            },
            onDismiss = { isAdding = false },
        )
    }
}

/**
 * How many tile columns fit into [width]: tiles grow with the font, so a large font gives fewer and at 200 % on a phone
 * a single column (F6), and a wide screen at most four, as in the draft.
 */
internal fun tileColumns(width: Dp, fontScale: Float): Int {
    val tile = MIN_TILE_WIDTH * fontScale.coerceAtLeast(1f)
    val fitting = ((width + TILE_SPACING) / (tile + TILE_SPACING)).toInt()
    return fitting.coerceIn(1, MAX_TILE_COLUMNS)
}

/** The legend to the yellow dot of the map (UH3). */
@Composable
private fun SunLegend() {
    Row(
        modifier = Modifier.padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Canvas(Modifier.size(SUN_LEGEND_SIZE)) { drawCircle(MAP_SUN_COLOR) }
        Text(
            stringResource(R.string.world_clock_map_legend),
            style = AppTheme.type.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LayoutMenu(current: WorldClockLayout, onChange: (WorldClockLayout) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { isOpen = true }) {
            Icon(painterResource(R.drawable.ic_view_layout), stringResource(R.string.world_clock_layout))
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            WorldClockLayout.entries.forEach { layout ->
                DropdownMenuItem(
                    text = { Text(stringResource(layout.label)) },
                    // Null, as the whole item reacts to a tap.
                    leadingIcon = { RadioButton(selected = layout == current, onClick = null) },
                    onClick = {
                        isOpen = false
                        onChange(layout)
                    },
                )
            }
        }
    }
}

private val WorldClockDial.label: Int
    get() = when (this) {
        WorldClockDial.DIGITAL -> R.string.world_clock_dial_digital
        WorldClockDial.DIGITAL_SMALL -> R.string.world_clock_dial_digital_small
        WorldClockDial.MARKS -> R.string.world_clock_dial_marks
        WorldClockDial.NUMBERS -> R.string.world_clock_dial_numbers
        WorldClockDial.PLAIN -> R.string.world_clock_dial_plain
    }

private val WorldClockLayout.label: Int
    get() = when (this) {
        WorldClockLayout.LIST -> R.string.world_clock_layout_list
        WorldClockLayout.COMPACT -> R.string.world_clock_layout_compact
        WorldClockLayout.TILES -> R.string.world_clock_layout_tiles
        WorldClockLayout.MAP -> R.string.world_clock_layout_map
    }

/** A mark for each clock with its name and time, and one for the phone itself if no clock stands for its zone. */
@Composable
private fun mapMarks(zones: List<String>, now: ZonedDateTime): List<MapMark> {
    val locale = LocalConfiguration.current.locales[0]
    val here = stringResource(R.string.world_clock_map_here)
    val names = remember(locale) { TimeZoneNames.getInstance(locale) }
    val ownZone = java.time.ZoneId.systemDefault().id
    val clocks = zones.map { clock ->
        val label = "${cityName(names, clock)} ${formatTime(WorldClock.timeAt(clock, now).time)}"
        MapMark(WorldClock.zoneOf(clock), label, place = WorldClock.placeOf(clock), key = clock)
    }
    return if (zones.any { WorldClock.zoneOf(it) == ownZone }) clocks else clocks + MapMark(ownZone, "$here ${formatTime(now.toLocalTime())}", isHere = true)
}

/**
 * One clock without lasting buttons (UH1, UH2): its actions are in a menu that opens on a long press, and in the list
 * views also from the overflow button. A swipe to the left removes it, with an offer to undo. A screen reader gets the
 * same actions directly, as swiping and long presses are hard with it.
 */
@Composable
@OptIn(ExperimentalMaterial3Api::class)
@Suppress("LongParameterList")
private fun ClockItem(
    time: WorldTime,
    layout: WorldClockLayout,
    dial: WorldClockDial,
    onDialChange: (WorldClockDial) -> Unit,
    color: Int?,
    onColorChange: (Int?) -> Unit,
    onDelete: () -> Unit,
    shape: Shape,
) {
    val locale = LocalConfiguration.current.locales[0]
    val city = rememberCityName(time.zoneId, locale)
    val clock = formatTime(time.time)
    val scheme = MaterialTheme.colorScheme
    val fill = color?.let { Color(it or 0xFF000000.toInt()) } ?: scheme.surfaceContainer
    val textColor = if (color == null) scheme.onSurface else Color(clockTextColor(color))
    val mutedColor = if (color == null) scheme.onSurfaceVariant else textColor
    // Where the menu opens: at its overflow button, or at the card after a long press.
    var menuAnchor by remember { mutableStateOf<MenuAnchor?>(null) }
    var isDialMenuOpen by remember { mutableStateOf(false) }
    var isWheelOpen by remember { mutableStateOf(false) }
    val moreLabel = stringResource(R.string.world_clock_more_actions, city)
    val colorLabel = stringResource(R.string.world_clock_color_pick)
    val removeLabel = stringResource(R.string.world_clock_remove)
    val isTile = layout == WorldClockLayout.TILES
    val isMapRow = layout == WorldClockLayout.MAP

    val menu = @Composable { anchor: MenuAnchor ->
        fun close() {
            menuAnchor = null
        }
        ClockMenu(
            isOpen = menuAnchor == anchor,
            hasColor = color != null,
            showsFace = isTile,
            onDismiss = ::close,
            onChooseFace = {
                close()
                isDialMenuOpen = true
            },
            onChooseColor = {
                close()
                isWheelOpen = true
            },
            onResetColor = {
                close()
                onColorChange(null)
            },
            onRemove = {
                close()
                onDelete()
            },
        )
    }

    SwipeToRemove(onRemove = onDelete, shape = shape) {
        Box {
            val surface = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(fill)
                .then(if (isMapRow) Modifier else Modifier.border(CARD_BORDER, scheme.outlineVariant, shape))
                .pointerInput(Unit) { detectTapGestures(onLongPress = { menuAnchor = MenuAnchor.CARD }) }
                .semantics(mergeDescendants = true) {
                    onLongClick(moreLabel) {
                        menuAnchor = MenuAnchor.CARD
                        true
                    }
                    customActions = listOf(
                        CustomAccessibilityAction(colorLabel) {
                            isWheelOpen = true
                            true
                        },
                        CustomAccessibilityAction(removeLabel) {
                            onDelete()
                            true
                        },
                    )
                }
            CompositionLocalProvider(LocalContentColor provides textColor) {
                if (isTile) {
                    ClockTile(time, city, clock, dial, mutedColor, surface)
                } else {
                    ClockRow(time, city, clock, layout, mutedColor, surface) {
                        if (!isMapRow) {
                            Box {
                                IconButton(onClick = { menuAnchor = MenuAnchor.BUTTON }) {
                                    Icon(painterResource(R.drawable.ic_more_vert), moreLabel)
                                }
                                menu(MenuAnchor.BUTTON)
                            }
                        }
                    }
                }
            }
            menu(MenuAnchor.CARD)
            DialMenu(isDialMenuOpen, dial, onDismiss = { isDialMenuOpen = false }) { option ->
                isDialMenuOpen = false
                onDialChange(option)
            }
        }
    }

    if (isWheelOpen) {
        // Kept from the opening of the wheel, as the color follows the wheel while it is open.
        val before = remember { color }
        val initial = remember { color ?: scheme.primary.toArgb() }
        ColorPickerDialog(
            initial = initial,
            onColorChange = onColorChange,
            onClose = { isWheelOpen = false },
            onCancel = { onColorChange(before) },
            isSeeThrough = false,
        )
    }
}

/** A row of the list views and below the map: city and difference on the left, the time on the right. */
@Composable
@Suppress("LongParameterList")
private fun ClockRow(
    time: WorldTime,
    city: String,
    clock: String,
    layout: WorldClockLayout,
    mutedColor: Color,
    modifier: Modifier,
    trailing: @Composable () -> Unit,
) {
    val isList = layout == WorldClockLayout.LIST
    Row(
        modifier = modifier.padding(
            start = TILE_PADDING_HORIZONTAL,
            end = if (layout == WorldClockLayout.MAP) TILE_PADDING_HORIZONTAL else 4.dp,
            top = if (isList) TILE_PADDING_VERTICAL else 10.dp,
            bottom = if (isList) TILE_PADDING_VERTICAL else 10.dp,
        ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(city, style = AppTheme.type.titleMedium)
            Text(differenceText(time, isShort = false), style = AppTheme.type.bodySmall, color = mutedColor)
        }
        ClockTimeText(clock, if (isList) AppTheme.type.timeCard else AppTheme.type.titleLarge)
        trailing()
    }
}

/**
 * A tile (UH2): city, time and difference. A face takes the room of two tiles and the gap between them, so that the
 * staggered grid stays filled, see [smallTileHeight].
 */
@Composable
@Suppress("LongParameterList")
private fun ClockTile(
    time: WorldTime,
    city: String,
    clock: String,
    dial: WorldClockDial,
    mutedColor: Color,
    modifier: Modifier,
) {
    val small = smallTileHeight()
    val isFace = dial != WorldClockDial.DIGITAL && dial != WorldClockDial.DIGITAL_SMALL
    Column(
        modifier = modifier
            .height(if (isFace) small * 2 + TILE_SPACING else small)
            .padding(horizontal = TILE_PADDING_HORIZONTAL, vertical = TILE_PADDING_VERTICAL),
    ) {
        Text(city, style = AppTheme.type.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        when (dial) {
            WorldClockDial.DIGITAL -> ClockTimeText(clock, AppTheme.type.timeCard, Modifier.fillMaxWidth())
            WorldClockDial.DIGITAL_SMALL -> Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                ClockTimeText(clock, AppTheme.type.titleLarge, Modifier.fillMaxWidth())
            }
            else -> ClockFace(
                time.time.hour,
                time.time.minute,
                dial,
                LocalContentColor.current,
                Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp).semantics { contentDescription = clock },
            )
        }
        Text(
            differenceText(time, isShort = true),
            style = AppTheme.type.bodySmall,
            color = mutedColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Black or white text on a clock of its own [color], whichever has the higher contrast, as the card is opaque now.
 * The ARGB of the text.
 */
internal fun clockTextColor(color: Int): Int {
    val black = 0xFF000000.toInt()
    val white = 0xFFFFFFFF.toInt()
    val opaque = color or 0xFF000000.toInt()
    return if (ReadableColor.contrast(black, opaque) >= ReadableColor.contrast(white, opaque)) black else white
}

/** Where the menu of a clock opens. */
private enum class MenuAnchor { BUTTON, CARD }

/**
 * A time on one line: "AM" or "PM" of the 12 hour format smaller than the digits, and the whole a little smaller where
 * it would not fit the width otherwise, such as "12:41 AM" on a narrow tile.
 */
@Composable
private fun ClockTimeText(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    val marker = text.indexOfLast { it.isWhitespace() }.takeIf { it > 0 && text.last().isLetter() }
    val annotated = buildAnnotatedString {
        append(text)
        if (marker != null) addStyle(SpanStyle(fontSize = AM_PM_SIZE), marker, text.length)
    }
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val width = with(LocalDensity.current) { maxWidth.toPx() }
        val natural = remember(annotated, style) { measurer.measure(annotated, style, softWrap = false).size.width }
        val scale = if (width.isFinite() && natural > width) width / natural else 1f
        Text(
            annotated,
            style = if (scale < 1f) style.copy(fontSize = style.fontSize * scale, lineHeight = style.lineHeight) else style,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** The size of "AM" and "PM" against the digits. */
private val AM_PM_SIZE = 0.45.em

/** The actions of a clock, the same from the overflow button and from a long press (UH1). */
@Composable
@Suppress("LongParameterList")
private fun ClockMenu(
    isOpen: Boolean,
    hasColor: Boolean,
    showsFace: Boolean,
    onDismiss: () -> Unit,
    onChooseFace: () -> Unit,
    onChooseColor: () -> Unit,
    onResetColor: () -> Unit,
    onRemove: () -> Unit,
) {
    DropdownMenu(expanded = isOpen, onDismissRequest = onDismiss) {
        // The faces of the tiles, which had their own button before.
        if (showsFace) MenuItem(stringResource(R.string.world_clock_face_choose), R.drawable.ic_clock_face, onClick = onChooseFace)
        MenuItem(stringResource(R.string.world_clock_color_pick), R.drawable.ic_palette, onClick = onChooseColor)
        MenuItem(stringResource(R.string.world_clock_color_reset), R.drawable.ic_reset, enabled = hasColor, onClick = onResetColor)
        MenuItem(stringResource(R.string.world_clock_remove), R.drawable.ic_delete, onClick = onRemove)
    }
}

@Composable
private fun MenuItem(text: String, @DrawableRes icon: Int, enabled: Boolean = true, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text) },
        leadingIcon = { Icon(painterResource(icon), contentDescription = null) },
        enabled = enabled,
        onClick = onClick,
    )
}

/** All faces, with the one shown marked, so that any of them is one choice away. */
@Composable
private fun DialMenu(isOpen: Boolean, dial: WorldClockDial, onDismiss: () -> Unit, onChoose: (WorldClockDial) -> Unit) {
    DropdownMenu(expanded = isOpen, onDismissRequest = onDismiss) {
        WorldClockDial.entries.forEach { option ->
            DropdownMenuItem(
                text = { Text(stringResource(option.label)) },
                // Null, as the whole item reacts to a tap.
                leadingIcon = { RadioButton(selected = option == dial, onClick = null) },
                onClick = { onChoose(option) },
                modifier = Modifier.semantics { selected = option == dial },
            )
        }
    }
}

/** Removes on a swipe to the left, as in the list of alarms. The other direction is free, as it could be hit by accident. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeToRemove(onRemove: () -> Unit, shape: Shape, content: @Composable () -> Unit) {
    // Not saveable, unlike the remembered state of Material: the grid would hand the swiped away state to a clock of the
    // same city that comes back, by undo or by adding it again, which removes it again at once.
    val positionalThreshold = SwipeToDismissBoxDefaults.positionalThreshold
    val state = remember { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, positionalThreshold) }
    SwipeToDismissBox(
        state = state,
        enableDismissFromStartToEnd = false,
        onDismiss = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) onRemove()
        },
        backgroundContent = {
            if (state.dismissDirection != SwipeToDismissBoxValue.EndToStart) return@SwipeToDismissBox
            Box(
                contentAlignment = Alignment.CenterEnd,
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.errorContainer, shape)
                    .padding(horizontal = 24.dp),
            ) {
                Text(stringResource(R.string.world_clock_remove), color = MaterialTheme.colorScheme.onErrorContainer)
            }
        },
        content = { content() },
    )
}

/** A plain face with hour marks. It has no second hand, as the screen only updates when the minute changes. */
@Composable
private fun ClockFace(hour: Int, minute: Int, dial: WorldClockDial, color: Color, modifier: Modifier = Modifier) {
    val (hourAngle, minuteAngle) = WorldClock.handAngles(hour, minute)
    val textMeasurer = rememberTextMeasurer()
    Canvas(modifier = modifier) {
        val radius = size.minDimension / 2
        val ringWidth = radius * 0.03f
        drawCircle(color, radius - ringWidth / 2, style = Stroke(ringWidth))
        when (dial) {
            WorldClockDial.MARKS -> for (mark in 0 until HOUR_MARKS) {
                rotate(mark * 360f / HOUR_MARKS) {
                    val length = if (mark % 3 == 0) 0.14f else 0.07f
                    drawLine(
                        color,
                        Offset(center.x, center.y - radius * 0.92f),
                        Offset(center.x, center.y - radius * (0.92f - length)),
                        strokeWidth = radius * 0.03f,
                        cap = StrokeCap.Round,
                    )
                }
            }
            WorldClockDial.NUMBERS -> for (number in 1..HOUR_MARKS) {
                val angle = 2 * PI * number / HOUR_MARKS
                val text = textMeasurer.measure(
                    number.toString(),
                    TextStyle(color = color, fontSize = (radius * 0.2f).toSp()),
                )
                drawText(
                    text,
                    topLeft = Offset(
                        center.x + radius * 0.76f * sin(angle).toFloat() - text.size.width / 2f,
                        center.y - radius * 0.76f * cos(angle).toFloat() - text.size.height / 2f,
                    ),
                )
            }
            WorldClockDial.DIGITAL, WorldClockDial.DIGITAL_SMALL, WorldClockDial.PLAIN -> Unit
        }
        rotate(hourAngle) {
            drawLine(color, center, Offset(center.x, center.y - radius * 0.5f), radius * 0.07f, StrokeCap.Round)
        }
        rotate(minuteAngle) {
            drawLine(color, center, Offset(center.x, center.y - radius * 0.76f), radius * 0.045f, StrokeCap.Round)
        }
        drawCircle(color, radius * 0.06f)
    }
}

/**
 * Tile heights are fixed, as two small tiles only fill the room next to a large one in the staggered grid if a large
 * tile is exactly two small ones and the gap between them. The lines are measured as the text really comes out, as
 * the system scales large fonts less than small ones, so this follows the font size that is set on the phone.
 */
@Composable
private fun smallTileHeight(): Dp {
    val type = AppTheme.type
    val measurer = rememberTextMeasurer()
    val lines = remember(type, measurer) {
        listOf(type.titleMedium, type.timeCard, type.bodySmall).sumOf { measurer.measure(TILE_SAMPLE, it).size.height }
    }
    return with(LocalDensity.current) { TILE_PADDING_VERTICAL * 2 + CARD_BORDER * 2 + lines.toDp() }
}

/** A line with high and low letters, for measuring the height of a line of text. */
private const val TILE_SAMPLE = "Ág"


/** For example "Tomorrow, 8 h ahead", or "Same time" if nothing differs. */
@Composable
private fun differenceText(time: WorldTime, isShort: Boolean): String {
    val day = when {
        time.dayDifference > 0 -> stringResource(R.string.world_clock_tomorrow)
        time.dayDifference < 0 -> stringResource(R.string.world_clock_yesterday)
        else -> stringResource(R.string.world_clock_today)
    }
    val minutes = abs(time.minutesFromHere)
    val amount = if (minutes % MINUTES_PER_HOUR == 0) {
        stringResource(R.string.world_clock_hours, minutes / MINUTES_PER_HOUR)
    } else {
        stringResource(R.string.world_clock_hours_minutes, minutes / MINUTES_PER_HOUR, minutes % MINUTES_PER_HOUR)
    }
    return when {
        time.minutesFromHere > 0 ->
            stringResource(if (isShort) R.string.world_clock_ahead_short else R.string.world_clock_ahead, day, amount)
        time.minutesFromHere < 0 ->
            stringResource(if (isShort) R.string.world_clock_behind_short else R.string.world_clock_behind, day, amount)
        else -> stringResource(R.string.world_clock_same_time)
    }
}

@Composable
private fun AddClockDialog(saved: List<String>, onAdd: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val locale = LocalConfiguration.current.locales[0]
    var search by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf(ChoiceSort.RELEVANCE) }
    var isDescending by rememberSaveable { mutableStateOf(false) }
    // Off the main thread, as the list has tens of thousands of cities.
    // Usually ready at once, as the world clock screen has read it in the background already.
    val catalog by produceState(PlaceCatalog.cached(locale), locale) {
        value = withContext(Dispatchers.Default) { PlaceCatalog.sorted(resources, locale) }
    }
    val savedSet = remember(saved) { saved.toSet() }
    // Names in both languages can be searched for the zones, so that "Moskau" and "Moscow" both find the city, and so
    // can the country, so that "Spanien" finds Madrid. Accents do not matter.
    val text = WorldCities.searchable(search.trim())
    val matches = remember(catalog, sort, isDescending, text, savedSet) {
        val ordered = catalog?.getValue(sort).orEmpty().filter { it.entry !in savedSet }
        // The best match first, such as Tokyo for "Tok", and the other orders just filtered.
        val found = if (sort == ChoiceSort.RELEVANCE) {
            WorldCities.byRelevance(ordered, text, { it.key }, { it.countryKey })
        } else {
            ordered.filter { WorldCities.matchRank(it.key, it.countryKey, text) != null }
        }
        if (isDescending) found.asReversed() else found
    }

    // Nearly as wide as the screen, as the row of four orders does not fit into the narrow default width of a dialog.
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.padding(horizontal = DIALOG_SIDE_MARGIN),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text(stringResource(R.string.world_clock_add)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    label = { Text(stringResource(R.string.world_clock_search)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    ChoiceSort.entries.forEachIndexed { index, option ->
                        // Choosing the chosen order again turns it around, which its arrow shows.
                        SegmentedButton(
                            selected = sort == option,
                            onClick = {
                                if (sort == option) isDescending = !isDescending else sort = option
                            },
                            shape = SegmentedButtonDefaults.itemShape(index, ChoiceSort.entries.size),
                            // Less than the default, which leaves too little room for the labels of four orders.
                            contentPadding = PaddingValues(horizontal = SORT_SEGMENT_PADDING),
                            icon = {
                                if (sort == option) {
                                    Icon(
                                        painterResource(if (isDescending) R.drawable.ic_arrow_down else R.drawable.ic_arrow_up),
                                        contentDescription = stringResource(
                                            if (isDescending) R.string.alarm_sort_descending else R.string.alarm_sort_ascending,
                                        ),
                                        modifier = Modifier.size(SegmentedButtonDefaults.IconSize),
                                    )
                                }
                            },
                        ) {
                            val style = AppTheme.type.labelLimited
                            // Shrinks instead of being cut off, as the arrow takes room from the chosen order.
                            Text(
                                text = stringResource(option.label),
                                style = style,
                                maxLines = 1,
                                autoSize = TextAutoSize.StepBased(
                                    minFontSize = style.fontSize * SORT_LABEL_MIN_SHARE,
                                    maxFontSize = style.fontSize,
                                ),
                            )
                        }
                    }
                }
                if (catalog == null) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                    items(matches, key = { it.entry }) { choice ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Button, onClick = { onAdd(choice.entry) })
                                .padding(vertical = 10.dp),
                        ) {
                            Text(choice.city, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "${choice.country} · ${offsetText(context, choice.offsetMinutes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

private val DIALOG_SIDE_MARGIN = 8.dp
private val SORT_SEGMENT_PADDING = 4.dp
private const val SORT_LABEL_MIN_SHARE = 0.7f

/** How the list of places to add is sorted. */
private enum class ChoiceSort(@param:StringRes val label: Int) {
    /** The best match for the search first, and the largest places first among those alike. */
    RELEVANCE(R.string.world_clock_sort_relevance),
    NAME(R.string.world_clock_sort_name),
    COUNTRY(R.string.world_clock_sort_country),
    OFFSET(R.string.world_clock_sort_offset),
}

/** A place to choose, with the names it is shown and found by, and its offset from UTC right now. */
private class ClockChoice(
    val entry: String,
    val city: String,
    val country: String,
    val offsetMinutes: Int,
    /** The people living there as the list knows it, or 0, for putting large places first among equal matches. */
    val population: Long,
    collator: Collator,
) {
    val key = WorldCities.searchable(city)
    val countryKey = WorldCities.searchable(country)

    /** The order of the language, without the marks some names start with, such as in 's-Hertogenbosch. */
    val nameOrder: CollationKey = collator.getCollationKey(city.dropWhile { !it.isLetterOrDigit() })
    val countryOrder: CollationKey = collator.getCollationKey(country)
}

/**
 * All places to add in every order, made once per language, as there are tens of thousands. The world clock screen
 * starts it in the background, so that the dialog has it at once.
 */
private object PlaceCatalog {
    @Volatile
    private var catalog: Pair<Locale, Map<ChoiceSort, List<ClockChoice>>>? = null

    fun cached(locale: Locale): Map<ChoiceSort, List<ClockChoice>>? = catalog?.takeIf { it.first == locale }?.second

    @Synchronized
    fun sorted(resources: Resources, locale: Locale): Map<ChoiceSort, List<ClockChoice>> = cached(locale) ?: run {
        val all = clockChoices(locale, bundledCities(resources))
        ChoiceSort.entries.associateWith { sort ->
            when (sort) {
                ChoiceSort.RELEVANCE -> all.sortedWith(compareByDescending<ClockChoice> { it.population }.thenBy { it.nameOrder })
                ChoiceSort.NAME -> all.sortedBy { it.nameOrder }
                ChoiceSort.COUNTRY -> all.sortedWith(compareBy({ it.countryOrder }, { it.nameOrder }))
                ChoiceSort.OFFSET -> all.sortedWith(compareBy({ it.offsetMinutes }, { it.nameOrder }))
            }
        }.also { catalog = locale to it }
    }
}

/**
 * The cities of the time zones, with the names the system knows in many languages, and the cities of the list that
 * are not one of those already.
 */
private fun clockChoices(locale: Locale, cities: List<City>): List<ClockChoice> {
    val names = TimeZoneNames.getInstance(locale)
    // Letters such as Ł or Ø in their place, and accents and case only telling apart names that are equal otherwise.
    val collator = Collator.getInstance(locale).apply { strength = Collator.SECONDARY }
    val now = Instant.now()
    val offsets = HashMap<String, Int>()
    fun offsetOf(zone: String) = offsets.getOrPut(zone) { ZoneId.of(zone).rules.getOffset(now).totalSeconds / SECONDS_PER_MINUTE }
    val countries = HashMap<String, String>()
    fun countryOf(code: String) = countries.getOrPut(code) { Locale.Builder().setRegion(code).build().getDisplayCountry(locale) }

    // The city of a zone is the same as one of the list with its name in the same zone, either in the language of the
    // phone or in that of the ID, which gives the zone the population of that city.
    val populations = HashMap<Pair<String, String>, Long>()
    cities.forEach { city ->
        populations.merge(WorldCities.searchable(city.name) to city.zone, city.population, ::maxOf)
    }
    val zones = WorldClock.selectableZones().map { zone ->
        val city = cityName(names, zone)
        val keys = listOf(WorldCities.searchable(city) to zone, WorldCities.searchable(WorldClock.cityOf(zone)) to zone)
        val population = keys.maxOf { populations[it] ?: 0 }
        ClockChoice(zone, city, countryName(zone, locale), offsetOf(zone), population, collator)
    }
    val zoneCities = zones.mapTo(HashSet()) { WorldCities.searchable(it.city) to WorldClock.zoneOf(it.entry) } +
        zones.map { WorldCities.searchable(WorldClock.cityOf(it.entry)) to WorldClock.zoneOf(it.entry) }
    val listed = cities
        .filter { (WorldCities.searchable(it.name) to it.zone) !in zoneCities }
        .map { city ->
            val country = runCatching { countryOf(city.country) }.getOrNull()?.takeIf { it.isNotBlank() } ?: city.country
            ClockChoice(city.entry, city.name, country, offsetOf(city.zone), city.population, collator)
        }
    return (zones + listed).distinctBy { it.entry }
}

/** Like "UTC+1" or "UTC−3:30", for telling apart places of the same name. */
private fun offsetText(context: Context, minutes: Int): String {
    val sign = if (minutes < 0) "−" else "+"
    val hours = abs(minutes) / MINUTES_PER_HOUR
    val rest = abs(minutes) % MINUTES_PER_HOUR
    val time = if (rest == 0) "$hours" else "$hours:${rest.toString().padStart(2, '0')}"
    return context.getString(R.string.world_clock_offset, "$sign$time")
}

/**
 * The country of a zone in the language of the phone, as the system knows it, or the region of the ID, such as
 * "Pacific", for the zones that belong to no country.
 */
private fun countryName(zoneId: String, locale: Locale): String {
    val region = try {
        android.icu.util.TimeZone.getRegion(zoneId)
    } catch (e: IllegalArgumentException) {
        null
    }
    val country = region?.takeIf { it.length == 2 }?.let { Locale.Builder().setRegion(it).build().getDisplayCountry(locale) }
    return country?.takeIf { it.isNotBlank() } ?: zoneId.substringBeforeLast('/').replace('_', ' ')
}

@Volatile
private var citiesCache: List<City>? = null

/** The cities of the list, read once, as it is large. */
private fun bundledCities(resources: Resources): List<City> = citiesCache ?: WorldCities.parse(
    resources.openRawResource(R.raw.world_cities).bufferedReader().use { it.readText() },
    ZoneId.getAvailableZoneIds(),
).also { citiesCache = it }

@Composable
private fun rememberCityName(clock: String, locale: Locale): String =
    remember(clock, locale) { cityName(TimeZoneNames.getInstance(locale), clock) }

/**
 * The name of a saved clock: that of a city of the list, or for a zone the one the system knows in many languages,
 * and the ID for those it does not.
 */
private fun cityName(names: TimeZoneNames, clock: String): String =
    WorldClock.customName(clock) ?: names.getExemplarLocationName(WorldClock.zoneOf(clock)) ?: WorldClock.cityOf(clock)

private const val SECONDS_PER_MINUTE = 60
