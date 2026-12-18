package de.sununtouch.smartsunrise.ui.editor

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.ui.theme.AppTheme

/** The sections of the detailed editor, so that a screenshot test can show some of them open. */
internal enum class EditorSection { SUNRISE, SOUND, LEAD_SOUND, RINGING, DISMISS, SIGNALS }

/** The sections that start open. Empty in the app, where every section starts closed. */
internal val LocalOpenEditorSections = staticCompositionLocalOf<Set<EditorSection>> { emptySet() }

/** The card of the editor (draft: 24 dp corners, a surface container with a thin outline), without elevation. */
@Composable
internal fun EditorSurface(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = AppTheme.shapes.card,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(content = content)
    }
}

/** A symbol in a round tonal badge, as at the start of every section. Decorative, as a title always names it. */
@Composable
internal fun IconBadge(@DrawableRes icon: Int, modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(BADGE_SIZE)
            .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(BADGE_ICON_SIZE),
        )
    }
}

/** The thin line between the parts of a card. */
@Composable
internal fun EditorDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

/** A single switch that looks like the other sections, but has nothing to open. */
@Composable
internal fun EditorSwitchCard(
    @DrawableRes icon: Int,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    hint: String? = null,
) {
    EditorSurface {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
                .alpha(if (enabled) 1f else DISABLED_ALPHA)
                .padding(CARD_PADDING_HORIZONTAL, CARD_PADDING_VERTICAL),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IconBadge(icon)
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = AppTheme.type.titleMedium)
                // Tells why the setting cannot be changed, as a greyed out switch alone does not.
                hint?.let {
                    Text(it, style = AppTheme.type.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            // The whole card reacts to taps, so the switch itself only shows the state.
            Switch(checked = checked, onCheckedChange = null, enabled = enabled)
        }
    }
}

/**
 * A switch with its name as a title (draft: 16 sp, medium), for the main switches of a card such as "Sunrise before the
 * alarm" and "Vibration". The whole row reacts to taps.
 */
@Composable
internal fun TitleSwitch(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(label, style = AppTheme.type.titleMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}

private const val DISABLED_ALPHA = 0.5f

/**
 * A section of the editor that opens on a tap.
 *
 * While closed it shows [summary], so all settings of an alarm can be read at a glance without
 * opening anything. Its content leaves the composition while closed, which also ends a running
 * sound preview.
 *
 * @param section Which section of the alarm editor this is, so that [LocalOpenEditorSections] can open it at the start.
 */
@Composable
internal fun EditorCard(
    @DrawableRes icon: Int,
    title: String,
    summary: String,
    modifier: Modifier = Modifier,
    section: EditorSection? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val opensAtStart = section != null && section in LocalOpenEditorSections.current
    var expanded by rememberSaveable { mutableStateOf(opensAtStart) }
    val arrowRotation by animateFloatAsState(if (expanded) 180f else 0f, label = "arrowRotation")
    val stateText = stringResource(if (expanded) R.string.state_open else R.string.state_closed)

    EditorSurface(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    onClickLabel = stringResource(
                        if (expanded) R.string.action_collapse else R.string.action_expand,
                    ),
                    role = Role.Button,
                    onClick = { expanded = !expanded },
                )
                .semantics { stateDescription = stateText }
                .padding(CARD_PADDING_HORIZONTAL, CARD_PADDING_VERTICAL),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IconBadge(icon)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = AppTheme.type.titleMedium,
                    modifier = Modifier.semantics { heading() },
                )
                // Stays below the title also while open, so the card keeps its height and says what it holds.
                Text(
                    text = summary,
                    style = AppTheme.type.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // Decorative, as the row itself announces its state and action.
            Icon(
                painterResource(R.drawable.ic_expand),
                contentDescription = null,
                modifier = Modifier.rotate(arrowRotation),
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier.padding(
                    start = CARD_PADDING_HORIZONTAL,
                    end = CARD_PADDING_HORIZONTAL,
                    bottom = CARD_PADDING_VERTICAL,
                ),
                verticalArrangement = Arrangement.spacedBy(CARD_CONTENT_SPACING),
                content = content,
            )
        }
    }
}

/**
 * A value with a minus and a plus button, for small whole numbers that a slider makes hard to hit (E5). The name stands
 * at the start and the buttons at the end; when both do not fit into one line, as with a large font, the buttons move
 * below the name, to the end.
 *
 * @param onDecrease Null when the value cannot get smaller, which disables the minus button.
 * @param onIncrease Null when the value cannot get larger.
 */
@Composable
internal fun StepperRow(
    label: String,
    valueText: String,
    onDecrease: (() -> Unit)?,
    onIncrease: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val gap = STEPPER_GAP
    Layout(
        modifier = modifier
            .fillMaxWidth()
            // Name and value are read as one, and a new value is read out; the buttons stay on their own.
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        content = {
            Text(label, style = AppTheme.type.body)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
                FilledTonalIconButton(onClick = { onDecrease?.invoke() }, enabled = onDecrease != null) {
                    Icon(painterResource(R.drawable.ic_remove), contentDescription = stringResource(R.string.action_decrease_named, label))
                }
                Text(
                    text = valueText,
                    style = AppTheme.type.label,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(min = STEPPER_VALUE_MIN_WIDTH),
                )
                FilledTonalIconButton(onClick = { onIncrease?.invoke() }, enabled = onIncrease != null) {
                    Icon(painterResource(R.drawable.ic_add), contentDescription = stringResource(R.string.action_increase_named, label))
                }
            }
        },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val gapPx = gap.roundToPx()
        val stepper = measurables[1].measure(Constraints(maxWidth = width))
        val fitsBeside = measurables[0].maxIntrinsicWidth(Constraints.Infinity) + gapPx + stepper.width <= width
        if (fitsBeside) {
            val label = measurables[0].measure(Constraints(maxWidth = (width - gapPx - stepper.width).coerceAtLeast(0)))
            val height = maxOf(label.height, stepper.height)
            layout(width, height) {
                label.place(0, (height - label.height) / 2)
                stepper.place(width - stepper.width, (height - stepper.height) / 2)
            }
        } else {
            val label = measurables[0].measure(Constraints(maxWidth = width))
            layout(width, label.height + stepper.height) {
                label.place(0, 0)
                stepper.place(width - stepper.width, label.height)
            }
        }
    }
}

/**
 * Lets the user choose one of [options] from a list that opens below the field. The field holds its name small above
 * the value (draft: outline, 12 dp corners, at least 56 dp high), and both wrap instead of running over the edge with a
 * large font (F12).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> ChoiceDropdown(
    label: String,
    options: List<T>,
    selected: T,
    optionLabel: @Composable (T) -> String,
    onSelect: (T) -> Unit,
) {
    var isExpanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = isExpanded, onExpandedChange = { isExpanded = it }) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .heightIn(min = FIELD_MIN_HEIGHT)
                .clip(AppTheme.shapes.field)
                .border(1.dp, MaterialTheme.colorScheme.outline, AppTheme.shapes.field)
                .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(label, style = AppTheme.type.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(optionLabel(selected), style = AppTheme.type.body)
            }
            ExposedDropdownMenuDefaults.TrailingIcon(expanded = isExpanded)
        }
        ExposedDropdownMenu(expanded = isExpanded, onDismissRequest = { isExpanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    onClick = {
                        isExpanded = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}

/**
 * The colors of a sunrise as a bar, from the dark night through [startColor] to [endColor] (or only [startColor] when
 * the light does not fade between two colors).
 */
@Composable
internal fun SunriseColorBar(startColor: Int, endColor: Int?, modifier: Modifier = Modifier) {
    val colors = listOfNotNull(Color.Black, Color(startColor), endColor?.let { Color(it) })
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(COLOR_BAR_HEIGHT)
            .clip(RoundedCornerShape(COLOR_BAR_HEIGHT / 2))
            .background(Brush.horizontalGradient(colors)),
    )
}

/** The inner margins of an editor card, as in the draft. */
internal val CARD_PADDING_HORIZONTAL = 16.dp
internal val CARD_PADDING_VERTICAL = 14.dp

/** The space between the rows inside a card. */
internal val CARD_CONTENT_SPACING = 12.dp
private val BADGE_SIZE = 40.dp
private val BADGE_ICON_SIZE = 22.dp
private val STEPPER_GAP = 8.dp
private val STEPPER_VALUE_MIN_WIDTH = 40.dp
private val FIELD_MIN_HEIGHT = 56.dp
private val COLOR_BAR_HEIGHT = 10.dp
