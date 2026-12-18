package de.sununtouch.smartsunrise.ui.settings

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.domain.TypeGrowth
import de.sununtouch.smartsunrise.ui.theme.AppTheme

/** The measures of the settings in the draft (EI1, EI2). */
private val ROW_MIN_HEIGHT = 72.dp
private val ROW_GAP = 2.dp
private val ROW_PADDING_HORIZONTAL = 16.dp
private val ROW_PADDING_VERTICAL = 12.dp
private val ROW_ICON_GAP = 16.dp
private val BADGE_SIZE = 40.dp
private val CHEVRON_SIZE = 20.dp
private val CHOICE_MIN_HEIGHT = 40.dp
private const val CHOICE_LABEL_SP = 13f

/** How much of the texts of a row stays visible while it cannot be used. */
private const val DISABLED_ALPHA = 0.6f
private const val CHOICE_LABEL_LINE_HEIGHT = 1.15f

/** The inner margin of a page or the main list: little at the top, as the top bar has its own margin. */
internal val PAGE_PADDING = PaddingValues(
    start = 16.dp,
    top = 4.dp,
    end = 16.dp,
    bottom = 24.dp,
)

/** The margin of hints and other loose lines, which the draft sets in a little from the edge of the groups. */
internal val LOOSE_LINE_PADDING = 4.dp

/**
 * Rows that belong together, as one block with round outer corners and thin gaps between the rows (draft `.lg`).
 *
 * @param content The rows, such as [SettingsRow] or [SettingsSwitchRow].
 */
@Composable
internal fun SettingsGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(ROW_GAP),
        modifier = modifier
            .fillMaxWidth()
            .clip(AppTheme.shapes.card),
        content = content,
    )
}

/**
 * A row that opens something, with an optional symbol in a round badge, a title, a short additional line and an arrow
 * at the end (draft `.li`).
 *
 * @param isSelected Marks the page shown beside the main list in the two-pane view, where the rows are a choice; null for
 * a row that only opens something, which a screen reader then announces as a button without a selection state.
 * @param trailingIcon The symbol at the end, the arrow by default; null for none.
 * @param isEnabled False while the row cannot be used for a moment, which also greys it out.
 */
@Composable
internal fun SettingsRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    @DrawableRes icon: Int? = null,
    isSelected: Boolean? = null,
    @DrawableRes trailingIcon: Int? = R.drawable.ic_chevron_right,
    isEnabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val interaction = if (isSelected == null) {
        Modifier.clickable(enabled = isEnabled, role = Role.Button, onClick = onClick)
    } else {
        Modifier.selectable(selected = isSelected, enabled = isEnabled, role = Role.Tab, onClick = onClick)
    }
    RowSurface(
        color = if (isSelected == true) colors.secondaryContainer else colors.surfaceContainer,
        contentColor = if (isSelected == true) colors.onSecondaryContainer else colors.onSurface,
        modifier = modifier.then(interaction),
    ) {
        if (icon != null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(BADGE_SIZE)
                    .background(if (isSelected == true) colors.primaryContainer else colors.secondaryContainer, CircleShape),
            ) {
                Icon(
                    painterResource(icon),
                    contentDescription = null,
                    tint = if (isSelected == true) colors.onPrimaryContainer else colors.onSecondaryContainer,
                )
            }
        }
        RowTexts(title, summary, isSelected == true, Modifier.weight(1f).alpha(if (isEnabled) 1f else DISABLED_ALPHA))
        if (trailingIcon != null) {
            Icon(painterResource(trailingIcon), contentDescription = null, modifier = Modifier.size(CHEVRON_SIZE))
        }
    }
}

/** A row with a switch at the end; the whole row switches, and a screen reader reads title and line as one control. */
@Composable
internal fun SettingsSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
) {
    RowSurface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
    ) {
        RowTexts(title, summary, isSelected = false, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun RowSurface(
    color: Color,
    contentColor: Color,
    modifier: Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ROW_ICON_GAP),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ROW_MIN_HEIGHT)
            .background(color)
            .then(modifier)
            .padding(horizontal = ROW_PADDING_HORIZONTAL, vertical = ROW_PADDING_VERTICAL),
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            content()
        }
    }
}

@Composable
private fun RowTexts(title: String, summary: String?, isSelected: Boolean, modifier: Modifier) {
    Column(modifier = modifier) {
        // Long German words break with a hyphen instead of anywhere, in a narrow list or with a large font.
        Text(title, style = AppTheme.type.titleMedium.copy(hyphens = Hyphens.Auto))
        if (summary != null) {
            Text(
                text = summary,
                style = AppTheme.type.bodySmall.copy(hyphens = Hyphens.Auto),
                // The selected row keeps its own text color, as in the draft.
                color = if (isSelected) LocalContentColor.current else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The title of a part of a page, in the theme color (draft `.sect`). */
@Composable
internal fun SettingsSection(title: String, modifier: Modifier = Modifier) {
    Text(
        text = title,
        style = AppTheme.type.label,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = LOOSE_LINE_PADDING, end = LOOSE_LINE_PADDING, top = 8.dp)
            .semantics { heading() },
    )
}

/** A short explaining line below a control, in the quieter text color. */
@Composable
internal fun SettingsHint(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = AppTheme.type.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = LOOSE_LINE_PADDING),
    )
}

/**
 * A connected choice of a few options, such as the volume keys (EI2, draft `.segm`): segments of equal width with
 * small inner and round outer corners, the chosen one filled in the theme color. The labels grow with the font only up
 * to 130 % and break into a second line instead of being cut off.
 */
@Composable
internal fun <T> ConnectedChoice(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val labelSize = with(density) {
        minOf((CHOICE_LABEL_SP * TypeGrowth.cappedFactor(density.fontScale)).dp, CHOICE_LABEL_SP.sp.toDp()).toSp()
    }
    val labelStyle = AppTheme.type.label.copy(fontSize = labelSize, lineHeight = labelSize * CHOICE_LABEL_LINE_HEIGHT)
    val colors = MaterialTheme.colorScheme
    Row(
        horizontalArrangement = Arrangement.spacedBy(ROW_GAP),
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup(),
    ) {
        options.forEachIndexed { index, option ->
            val isSelected = option == selected
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = CHOICE_MIN_HEIGHT)
                    .clip(AppTheme.shapes.groupSegment(index, options.size))
                    .background(if (isSelected) colors.primary else colors.surfaceContainerHigh)
                    .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onSelect(option) })
                    .padding(4.dp),
            ) {
                Text(
                    text = label(option),
                    style = labelStyle,
                    color = if (isSelected) colors.onPrimary else colors.onSurface,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/**
 * A part of a page that starts closed, for what few people need (draft `.card2`), such as the brightness steps (ST4).
 *
 * @param summary The current value, shown while it is closed and open.
 */
@Composable
internal fun AdvancedCard(
    title: String,
    summary: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    val stateText = stringResource(if (isOpen) R.string.state_open else R.string.state_closed)
    Surface(
        shape = AppTheme.shapes.card,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        onClickLabel = stringResource(if (isOpen) R.string.action_collapse else R.string.action_expand),
                        role = Role.Button,
                        onClick = { isOpen = !isOpen },
                    )
                    .semantics { stateDescription = stateText },
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = AppTheme.type.titleMedium, modifier = Modifier.semantics { heading() })
                    Text(summary, style = AppTheme.type.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                // Decorative, as the row itself announces its state and action.
                Icon(
                    painterResource(R.drawable.ic_expand),
                    contentDescription = null,
                    modifier = Modifier.rotate(if (isOpen) 180f else 0f),
                )
            }
            if (isOpen) content()
        }
    }
}
