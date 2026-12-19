package de.sununtouch.smartsunrise.ui.widget

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MultiChoiceSegmentedButtonRow
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Typeface
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.data.SettingsRepository
import de.sununtouch.smartsunrise.domain.AppSettings
import de.sununtouch.smartsunrise.domain.SliderMarks
import de.sununtouch.smartsunrise.domain.ClockWidgetAlignment
import de.sununtouch.smartsunrise.domain.ClockWidgetDateSize
import de.sununtouch.smartsunrise.domain.ClockWidgetFont
import de.sununtouch.smartsunrise.domain.ClockWidgetGradient
import de.sununtouch.smartsunrise.domain.ClockWidgetNotePosition
import de.sununtouch.smartsunrise.domain.ClockWidgetStyle
import de.sununtouch.smartsunrise.domain.ClockWidgetText
import de.sununtouch.smartsunrise.domain.ClockWidgetTimeSize
import de.sununtouch.smartsunrise.domain.WorldClock
import de.sununtouch.smartsunrise.ui.common.LabeledSlider
import de.sununtouch.smartsunrise.ui.common.LabeledSwitch
import de.sununtouch.smartsunrise.ui.common.TopBarTitle
import de.sununtouch.smartsunrise.ui.editor.ChoiceRow
import de.sununtouch.smartsunrise.ui.editor.ColorPickerDialog
import de.sununtouch.smartsunrise.ui.editor.ColorSwatch
import de.sununtouch.smartsunrise.ui.editor.EditorCard
import kotlinx.coroutines.launch
import android.graphics.Typeface as AndroidTypeface

private const val PREVIEW_TIME_SP = 56f
private const val MAX_NOTE_LENGTH = 60
private const val TENTHS_PER_UNIT = 10f
private const val PREVIEW_WORLDS = 3

/**
 * Sets the look of all clock widgets, with a preview on top. Each change is saved right away, and the widgets on the
 * home screen follow by themselves through `SmartSunriseApplication`.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ClockWidgetSettingsScreen(repository: SettingsRepository, onClose: () -> Unit) {
    val settings by repository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val style = settings.clockWidgetStyle
    val scope = rememberCoroutineScope()
    fun change(update: (ClockWidgetStyle) -> ClockWidgetStyle) {
        scope.launch { repository.setClockWidgetStyle(update(style)) }
    }
    // Kept here while typing, as what comes back from saving would lag behind and move the cursor.
    var typedNote by rememberSaveable { mutableStateOf<String?>(null) }
    val shownNote = typedNote ?: settings.clockWidgetNote
    BackHandler(onBack = onClose)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { TopBarTitle(stringResource(R.string.clock_widget_settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(painterResource(R.drawable.ic_back), stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp, vertical = 8.dp)) {
            // Stays in place above the cards, so that it can be seen while they change it.
            WidgetPreview(style, shownNote, settings.worldClocks)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(top = 12.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                EditorCard(
                    icon = R.drawable.ic_palette,
                    title = stringResource(R.string.clock_widget_background),
                    // "0 %" left open whether it is the color or the background that is missing (#51 WS2).
                    summary = if (style.backgroundOpacityPercent == 0) {
                        stringResource(R.string.clock_widget_background_none)
                    } else {
                        stringResource(R.string.value_percent, style.backgroundOpacityPercent)
                    },
                ) {
                    ColorRow(stringResource(R.string.clock_widget_color), style.backgroundColor) { color ->
                        change { it.copy(backgroundColor = color) }
                    }
                    LabeledSwitch(
                        label = stringResource(R.string.clock_widget_gradient),
                        checked = style.hasGradient,
                        onCheckedChange = { enabled -> change { it.copy(hasGradient = enabled) } },
                    )
                    if (style.hasGradient) {
                        ColorRow(stringResource(R.string.clock_widget_color2), style.backgroundColor2) { color ->
                            change { it.copy(backgroundColor2 = color) }
                        }
                        GradientDirections(style.gradient) { gradient -> change { it.copy(gradient = gradient) } }
                    }
                    HorizontalDivider()
                    LabeledSlider(
                        label = stringResource(R.string.clock_widget_opacity),
                        value = style.backgroundOpacityPercent,
                        range = 0..100,
                        marks = SliderMarks.of(ClockWidgetStyle().backgroundOpacityPercent, minor = SliderMarks.PERCENT_QUARTERS),
                        valueText = stringResource(R.string.value_percent, style.backgroundOpacityPercent),
                        onValueChange = { percent -> change { it.copy(backgroundOpacityPercent = percent) } },
                    )
                }
                EditorCard(
                    icon = R.drawable.ic_view_layout,
                    title = stringResource(R.string.clock_widget_position),
                    summary = listOf(
                        stringResource(style.timeSize.label),
                        stringResource(style.dateSize.label),
                        style.commonAlignment?.let { stringResource(it.label) }
                            ?: stringResource(R.string.clock_widget_position_separate),
                    ).joinToString(", "),
                ) {
                    Text(stringResource(R.string.clock_widget_time_size), style = MaterialTheme.typography.bodyLarge)
                    ChoiceRow(
                        options = ClockWidgetTimeSize.entries,
                        selected = style.timeSize,
                        label = { stringResource(it.label) },
                        onSelect = { size -> change { it.copy(timeSize = size) } },
                    )
                    HorizontalDivider()
                    Text(stringResource(R.string.clock_widget_date_size), style = MaterialTheme.typography.bodyLarge)
                    ChoiceRow(
                        options = ClockWidgetDateSize.entries,
                        selected = style.dateSize,
                        label = { stringResource(it.label) },
                        onSelect = { size -> change { it.copy(dateSize = size) } },
                    )
                    HorizontalDivider()
                    Text(stringResource(R.string.clock_widget_position_common), style = MaterialTheme.typography.bodyLarge)
                    // Nothing is selected while time and date each have an alignment of their own.
                    ChoiceRow<ClockWidgetAlignment?>(
                        options = ClockWidgetAlignment.entries,
                        selected = style.commonAlignment,
                        label = { it?.let { alignment -> stringResource(alignment.label) }.orEmpty() },
                        onSelect = { alignment -> alignment?.let { common -> change { it.withCommonAlignment(common) } } },
                    )
                }
                EditorCard(
                    icon = R.drawable.ic_clock_face,
                    title = stringResource(R.string.clock_widget_time),
                    summary = textSummary(style.time),
                ) {
                    TextControls(style.time) { text -> change { it.copy(time = text) } }
                }
                EditorCard(
                    icon = R.drawable.ic_calendar,
                    title = stringResource(R.string.clock_widget_date),
                    summary = textSummary(style.date),
                ) {
                    TextControls(style.date) { text -> change { it.copy(date = text) } }
                }
                EditorCard(
                    icon = R.drawable.ic_note,
                    title = stringResource(R.string.clock_widget_note),
                    summary = shownNote.ifBlank { stringResource(R.string.clock_widget_note_none) },
                ) {
                    OutlinedTextField(
                        value = shownNote,
                        onValueChange = { text ->
                            typedNote = text.take(MAX_NOTE_LENGTH)
                            scope.launch { repository.setClockWidgetNote(text.take(MAX_NOTE_LENGTH)) }
                        },
                        label = { Text(stringResource(R.string.clock_widget_note)) },
                        supportingText = { Text(stringResource(R.string.clock_widget_note_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    LabeledSlider(
                        label = stringResource(R.string.clock_widget_note_size),
                        value = style.noteSize,
                        range = ClockWidgetStyle.NOTE_SIZE_RANGE,
                        marks = SliderMarks.of(ClockWidgetStyle().noteSize),
                        valueText = style.noteSize.toString(),
                        onValueChange = { size -> change { it.copy(noteSize = size) } },
                    )
                    HorizontalDivider()
                    ChoiceRow(
                        options = ClockWidgetNotePosition.entries,
                        selected = style.notePosition,
                        label = { stringResource(it.label) },
                        onSelect = { position -> change { it.withNotePosition(position) } },
                    )
                    HorizontalDivider()
                    TextControls(style.note) { text -> change { it.copy(note = text) } }
                }
                EditorCard(
                    icon = R.drawable.ic_world,
                    title = stringResource(R.string.nav_world_clock),
                    // "Closed" read like a state of the section instead of the widget (#51 WS2).
                    summary = settings.worldClocks.size.let { count ->
                        if (style.showsWorldClocks && count > 0) {
                            pluralStringResource(R.plurals.clock_widget_worlds_count, count, count)
                        } else {
                            stringResource(R.string.clock_widget_worlds_none)
                        }
                    },
                ) {
                    LabeledSwitch(
                        label = stringResource(R.string.clock_widget_worlds_show),
                        checked = style.showsWorldClocks,
                        onCheckedChange = { shown -> change { it.withWorldClocks(shown) } },
                    )
                    Text(
                        text = stringResource(R.string.clock_widget_worlds_hint),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (style.showsWorldClocks) {
                        HorizontalDivider()
                        LabeledSlider(
                            label = stringResource(R.string.clock_widget_note_size),
                            value = style.worldsSize,
                            range = ClockWidgetStyle.NOTE_SIZE_RANGE,
                            marks = SliderMarks.of(ClockWidgetStyle().worldsSize),
                            valueText = style.worldsSize.toString(),
                            onValueChange = { size -> change { it.copy(worldsSize = size) } },
                        )
                        HorizontalDivider()
                        ChoiceRow(
                            options = ClockWidgetNotePosition.entries,
                            selected = style.worldsPosition,
                            label = { stringResource(it.label) },
                            onSelect = { position -> change { it.withWorldsPosition(position) } },
                        )
                        HorizontalDivider()
                        TextControls(style.worlds) { text -> change { it.copy(worlds = text) } }
                    }
                }
            }
        }
    }
}

/** For example "Serif, Bold, 80 %". */
@Composable
private fun textSummary(text: ClockWidgetText): String = listOfNotNull(
    stringResource(text.font.label),
    stringResource(R.string.clock_widget_bold).takeIf { text.isBold },
    stringResource(R.string.value_percent, text.opacityPercent),
).joinToString(", ")

/**
 * Decorative, as it only repeats what the controls below say. It has a fixed size, while the real widget fills whatever
 * size it has on the home screen, so that the proportions are the same but the room can differ.
 */
@Composable
internal fun WidgetPreview(style: ClockWidgetStyle, note: String, zones: List<String>) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(170.dp)
            .clip(RoundedCornerShape(24.dp))
            // Stands in for a wallpaper, which the opacity lets through. Dark in both themes, as the texts of the
            // widget are light by default and would vanish on a light surface.
            .background(Brush.verticalGradient(PREVIEW_WALLPAPER))
            .background(backgroundBrush(style), alpha = style.backgroundOpacityPercent / 100f),
        contentAlignment = Alignment.Center,
    ) {
        val noteText = @Composable { modifier: Modifier ->
            if (note.isNotBlank()) {
                PreviewText(note, style.note, style.noteSize.toFloat(), modifier, maxLines = 3)
            }
        }
        val shownZones = if (style.showsWorldClocks) zones.take(PREVIEW_WORLDS) else emptyList()
        val worldText = @Composable { zone: String ->
            PreviewText("12:34 ${WorldClock.cityOf(zone)}", style.worlds, style.worldsSize.toFloat(), Modifier)
        }
        val worldsBeside = @Composable {
            Column(horizontalAlignment = horizontalOf(style.worlds.alignment)) { shownZones.forEach { worldText(it) } }
        }
        val worldsLine = @Composable {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, horizontalOf(style.worlds.alignment)),
            ) {
                shownZones.forEach { worldText(it) }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (style.worldsPosition == ClockWidgetNotePosition.LEFT) worldsBeside()
            val besideClock = Modifier.widthIn(max = 96.dp)
            if (style.notePosition == ClockWidgetNotePosition.LEFT) noteText(besideClock)
            Column(modifier = Modifier.weight(1f)) {
                val noteLine = Modifier.align(horizontalOf(style.note.alignment))
                if (style.notePosition == ClockWidgetNotePosition.ABOVE) noteText(noteLine)
                if (style.worldsPosition == ClockWidgetNotePosition.ABOVE) worldsLine()
                PreviewText(
                    "12:34",
                    style.time,
                    PREVIEW_TIME_SP * style.timeSize.shareOfRoom,
                    Modifier.align(horizontalOf(style.time.alignment)),
                )
                PreviewText(
                    stringResource(R.string.clock_widget_preview_date),
                    style.date,
                    PREVIEW_TIME_SP * style.timeSize.shareOfRoom * style.dateSize.shareOfTime,
                    Modifier.align(horizontalOf(style.date.alignment)),
                )
                if (style.notePosition == ClockWidgetNotePosition.BELOW) noteText(noteLine)
                if (style.worldsPosition == ClockWidgetNotePosition.BELOW) worldsLine()
            }
            if (style.notePosition == ClockWidgetNotePosition.RIGHT) noteText(besideClock)
            if (style.worldsPosition == ClockWidgetNotePosition.RIGHT) worldsBeside()
        }
    }
}

/** The text shadow of the widget, see `res/values/widget_shadow.xml`. */
private val PREVIEW_SHADOW_COLOR = Color(0xA6000000)
private val PREVIEW_SHADOW_DY = 1.dp
private val PREVIEW_SHADOW_BLUR = 4.dp

/** A dusky sky, as a typical dark wallpaper behind the preview. */
private val PREVIEW_WALLPAPER = listOf(Color(0xFF1A1033), Color(0xFF3A2A5C), Color(0xFF5C3A4E))

/**
 * A text as on the widget, with copies at the corners behind it for its outline, and the same symbols hidden in them.
 * Its size is in dp as on the widget, which does not grow with the font size of the phone either, so that a large
 * font size does not cut the date off here alone (#45 F6). Below it lies the shadow of the widget (#58 WM1).
 */
@Composable
private fun PreviewText(text: String, look: ClockWidgetText, sizeSp: Float, modifier: Modifier, maxLines: Int = 1) {
    val fontFamily = fontFamilyOf(look)
    val density = LocalDensity.current
    val fontSize = with(density) { sizeSp.dp.toSp() }
    val shadow = with(density) {
        Shadow(PREVIEW_SHADOW_COLOR, Offset(0f, PREVIEW_SHADOW_DY.toPx()), PREVIEW_SHADOW_BLUR.toPx())
    }
    Box(modifier) {
        if (look.hasOutline) {
            val width = (look.outlineWidthTenths / TENTHS_PER_UNIT).dp
            val copy = buildAnnotatedString {
                append(text)
                ClockWidgetText.emojiRanges(text).forEach { range ->
                    addStyle(SpanStyle(color = Color.Transparent), range.first, range.last + 1)
                }
            }
            listOf(-width to -width, width to -width, -width to width, width to width).forEach { (x, y) ->
                Text(
                    copy,
                    color = Color(look.visibleOutlineColor),
                    fontSize = fontSize,
                    fontFamily = fontFamily,
                    style = LocalTextStyle.current.copy(shadow = shadow),
                    maxLines = maxLines,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.offset(x, y),
                )
            }
        }
        Text(
            text,
            color = Color(look.visibleColor),
            fontSize = fontSize,
            fontFamily = fontFamily,
            style = LocalTextStyle.current.copy(shadow = shadow),
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun backgroundBrush(style: ClockWidgetStyle): Brush {
    val first = Color(style.backgroundColor).copy(alpha = 1f)
    if (!style.hasGradient) return SolidColor(first)
    val gradient = style.gradient
    // Infinity stands for the far edge of whatever size the preview has.
    fun corner(x: Float, y: Float) = Offset(if (x > 0f) Float.POSITIVE_INFINITY else 0f, if (y > 0f) Float.POSITIVE_INFINITY else 0f)
    return Brush.linearGradient(
        colors = listOf(first, Color(style.backgroundColor2).copy(alpha = 1f)),
        start = corner(gradient.startX, gradient.startY),
        end = corner(gradient.endX, gradient.endY),
    )
}

/** Four buttons, as a direction can be combined with one of the other axis. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GradientDirections(gradient: ClockWidgetGradient, onChange: (ClockWidgetGradient) -> Unit) {
    val directions = listOf(
        Triple(R.string.clock_widget_note_above_short, gradient.vertical < 0) { gradient.toggledVertical(-1) },
        Triple(R.string.clock_widget_note_below_short, gradient.vertical > 0) { gradient.toggledVertical(1) },
        Triple(R.string.clock_widget_position_start, gradient.horizontal < 0) { gradient.toggledHorizontal(-1) },
        Triple(R.string.clock_widget_position_end, gradient.horizontal > 0) { gradient.toggledHorizontal(1) },
    )
    MultiChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        directions.forEachIndexed { index, (label, isActive, toggled) ->
            SegmentedButton(
                checked = isActive,
                onCheckedChange = { onChange(toggled()) },
                shape = SegmentedButtonDefaults.itemShape(index, directions.size),
                icon = {},
                label = { Text(stringResource(label), maxLines = 1) },
            )
        }
    }
}

private fun horizontalOf(alignment: ClockWidgetAlignment): Alignment.Horizontal = when (alignment) {
    ClockWidgetAlignment.START -> Alignment.Start
    ClockWidgetAlignment.CENTER -> Alignment.CenterHorizontally
    ClockWidgetAlignment.END -> Alignment.End
}

private fun fontFamilyOf(text: ClockWidgetText): FontFamily {
    val weight = if (text.isBold) AndroidTypeface.BOLD else AndroidTypeface.NORMAL
    return FontFamily(Typeface(AndroidTypeface.create(text.font.family, weight)))
}

/**
 * The controls that each text of the widget has on its own, in the order of how often they get changed: its font and
 * color first, and the alignment and outline after that.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TextControls(text: ClockWidgetText, onChange: (ClockWidgetText) -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        ClockWidgetFont.entries.forEach { font ->
            FilterChip(
                selected = font == text.font,
                onClick = { onChange(text.copy(font = font)) },
                label = {
                    Text(
                        stringResource(font.label),
                        fontFamily = FontFamily(Typeface(AndroidTypeface.create(font.family, AndroidTypeface.NORMAL))),
                    )
                },
            )
        }
    }
    LabeledSwitch(
        label = stringResource(R.string.clock_widget_bold),
        checked = text.isBold,
        onCheckedChange = { onChange(text.copy(isBold = it)) },
    )
    HorizontalDivider()
    ColorRow(stringResource(R.string.clock_widget_color), text.color) { onChange(text.copy(color = it)) }
    LabeledSlider(
        label = stringResource(R.string.clock_widget_opacity),
        value = text.opacityPercent,
        range = 0..100,
        marks = SliderMarks.of(ClockWidgetStyle().time.opacityPercent, minor = SliderMarks.PERCENT_QUARTERS),
        valueText = stringResource(R.string.value_percent, text.opacityPercent),
        onValueChange = { onChange(text.copy(opacityPercent = it)) },
    )
    HorizontalDivider()
    ChoiceRow(
        options = ClockWidgetAlignment.entries,
        selected = text.alignment,
        label = { stringResource(it.label) },
        onSelect = { onChange(text.copy(alignment = it)) },
    )
    HorizontalDivider()
    LabeledSwitch(
        label = stringResource(R.string.clock_widget_outline),
        checked = text.hasOutline,
        onCheckedChange = { onChange(text.copy(hasOutline = it)) },
    )
    if (text.hasOutline) {
        ColorRow(stringResource(R.string.clock_widget_outline_color), text.outlineColor) {
            onChange(text.copy(outlineColor = it))
        }
        LabeledSlider(
            label = stringResource(R.string.clock_widget_outline_width),
            value = text.outlineWidthTenths,
            range = ClockWidgetText.OUTLINE_WIDTH_RANGE,
            marks = SliderMarks.of(ClockWidgetStyle().time.outlineWidthTenths),
            valueText = stringResource(R.string.clock_widget_outline_width_value, text.outlineWidthTenths / TENTHS_PER_UNIT),
            onValueChange = { onChange(text.copy(outlineWidthTenths = it)) },
        )
    }
}

private val ClockWidgetAlignment.label: Int
    get() = when (this) {
        ClockWidgetAlignment.START -> R.string.clock_widget_position_start
        ClockWidgetAlignment.CENTER -> R.string.clock_widget_position_center
        ClockWidgetAlignment.END -> R.string.clock_widget_position_end
    }

private val ClockWidgetTimeSize.label: Int
    get() = when (this) {
        ClockWidgetTimeSize.SMALL -> R.string.clock_widget_date_size_small
        ClockWidgetTimeSize.MEDIUM -> R.string.clock_widget_date_size_medium
        ClockWidgetTimeSize.LARGE -> R.string.clock_widget_date_size_large
    }

private val ClockWidgetDateSize.label: Int
    get() = when (this) {
        ClockWidgetDateSize.SMALL -> R.string.clock_widget_date_size_small
        ClockWidgetDateSize.MEDIUM -> R.string.clock_widget_date_size_medium
        ClockWidgetDateSize.LARGE -> R.string.clock_widget_date_size_large
    }

private val ClockWidgetNotePosition.label: Int
    get() = when (this) {
        ClockWidgetNotePosition.ABOVE -> R.string.clock_widget_note_above
        ClockWidgetNotePosition.BELOW -> R.string.clock_widget_note_below
        ClockWidgetNotePosition.LEFT -> R.string.clock_widget_note_left
        ClockWidgetNotePosition.RIGHT -> R.string.clock_widget_note_right
    }

private val ClockWidgetFont.label: Int
    get() = when (this) {
        ClockWidgetFont.LIGHT -> R.string.clock_widget_font_light
        ClockWidgetFont.NORMAL -> R.string.clock_widget_font_normal
        ClockWidgetFont.CONDENSED -> R.string.clock_widget_font_condensed
        ClockWidgetFont.SERIF -> R.string.clock_widget_font_serif
        ClockWidgetFont.MONOSPACE -> R.string.clock_widget_font_monospace
        ClockWidgetFont.CURSIVE -> R.string.clock_widget_font_cursive
        ClockWidgetFont.COMIC -> R.string.clock_widget_font_comic
    }

/** A sample of the color that opens the wheel, whose cancel button brings back the color from before. */
@Composable
private fun ColorRow(label: String, color: Int, onChange: (Int) -> Unit) {
    var colorBeforeWheel by remember { mutableStateOf<Int?>(null) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = { colorBeforeWheel = color })
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        ColorSwatch(color)
    }
    colorBeforeWheel?.let { before ->
        ColorPickerDialog(
            initial = before,
            onColorChange = onChange,
            onClose = { colorBeforeWheel = null },
            onCancel = { onChange(before) },
            isSeeThrough = false,
        )
    }
}
