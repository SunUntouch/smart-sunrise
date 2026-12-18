package de.sununtouch.smartsunrise.ui.list

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.AlarmLock
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.SunriseVariator
import de.sununtouch.smartsunrise.domain.TutorialTarget
import de.sununtouch.smartsunrise.ui.common.formatDayAndDate
import de.sununtouch.smartsunrise.ui.common.formatTime
import de.sununtouch.smartsunrise.ui.common.WrapRow
import de.sununtouch.smartsunrise.ui.common.repeatSummary
import de.sununtouch.smartsunrise.ui.theme.AppTheme
import de.sununtouch.smartsunrise.ui.tutorial.tutorialTarget
import java.time.LocalDate
import java.time.ZoneId

/** Which menu of a card is open: none, the actions behind ⋮, or the choice of the lock. */
private enum class CardMenu { NONE, ACTIONS, LOCK }

/**
 * An alarm card of the overview (Ü2): time, name, repetition and "Sunrise 30 min before" on a calm surface, with a
 * strip in the colors of the next run along the lower edge. The effect itself is shown in the sky of the next alarm,
 * not here. A lock shows only on a locked alarm (Ü3); the lock is chosen in the menu behind ⋮, which also holds
 * duplicating, saving as a template and deleting. A long press opens the same menu.
 *
 * @param isTutorialExample Marks the card and its switch as targets of the tour.
 * @param onClick Opens the editor, or tells why a fully locked alarm does not open.
 */
@Composable
internal fun AlarmCard(
    alarm: Alarm,
    isTutorialExample: Boolean,
    onClick: () -> Unit,
    onEnabledChange: (Boolean) -> Unit,
    onLockChange: (AlarmLock) -> Unit,
    onDuplicate: () -> Unit,
    onSaveTemplate: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val time = formatTime(alarm.time)
    val deleteLabel = stringResource(R.string.action_delete)
    val duplicateLabel = stringResource(R.string.alarm_duplicate)
    var menu by remember { mutableStateOf(CardMenu.NONE) }
    // Tells which alarm it switches, as a screen reader focuses it separately from the card; the same for the menu.
    val alarmLabel = listOf(time, alarm.name).filter { it.isNotEmpty() }.joinToString(" ")
    val switchLabel = stringResource(R.string.alarm_switch_description, alarmLabel)
    val light = alarm.nextRunLight()
    val shape = AppTheme.shapes.card

    Column(
        modifier = modifier
            .fillMaxWidth()
            // A switched off alarm steps back a little, which also tells at a glance that it will not ring.
            .alpha(if (alarm.enabled) 1f else OFF_ALPHA)
            .clip(shape)
            .background(scheme.surfaceContainer)
            .border(1.dp, scheme.outlineVariant, shape)
            .then(if (isTutorialExample) Modifier.tutorialTarget(TutorialTarget.ALARM_CARD) else Modifier)
            .combinedClickable(
                onClickLabel = stringResource(R.string.alarm_edit),
                onLongClickLabel = stringResource(R.string.alarm_more_actions),
                onLongClick = { menu = CardMenu.ACTIONS },
                onClick = onClick,
            )
            // Swiping and menus are hard with a screen reader, so the main actions are also offered directly.
            .semantics {
                customActions = listOfNotNull(
                    CustomAccessibilityAction(duplicateLabel) {
                        onDuplicate()
                        true
                    },
                    CustomAccessibilityAction(deleteLabel) {
                        onDelete()
                        true
                    }.takeIf { alarm.canBeDeleted },
                )
            },
    ) {
        Column(
            // Inside the border of 1 dp, as in the draft, where it also decides when the buttons move to a line below.
            modifier = Modifier.padding(start = 17.dp, end = 17.dp, top = 15.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            WrapRow(
                leadBasis = LEAD_BASIS,
                lead = {
                    Column {
                        Text(
                            text = time,
                            style = AppTheme.type.timeCard,
                            color = if (alarm.enabled) Color.Unspecified else scheme.onSurfaceVariant,
                        )
                        if (alarm.name.isNotEmpty()) Text(alarm.name, style = AppTheme.type.titleMedium)
                    }
                },
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (alarm.lock != AlarmLock.NONE) {
                                    IconButton(onClick = { menu = CardMenu.LOCK }) {
                                        Icon(
                                            painterResource(lockIcon(alarm.lock)),
                                            contentDescription = stringResource(
                                                R.string.alarm_lock_description,
                                                stringResource(lockLabel(alarm.lock)),
                                            ),
                                            tint = scheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                IconButton(onClick = { menu = CardMenu.ACTIONS }) {
                                    Icon(
                                        painterResource(R.drawable.ic_more_vert),
                                        contentDescription = stringResource(R.string.alarm_more_actions_for, alarmLabel),
                                    )
                                }
                            }
                            ActionsMenu(
                                isOpen = menu == CardMenu.ACTIONS,
                                canBeDeleted = alarm.canBeDeleted,
                                duplicateLabel = duplicateLabel,
                                deleteLabel = deleteLabel,
                                onDismiss = { menu = CardMenu.NONE },
                                onDuplicate = onDuplicate,
                                onSaveTemplate = onSaveTemplate,
                                onChooseLock = { menu = CardMenu.LOCK },
                                onDelete = onDelete,
                            )
                            LockMenu(
                                isOpen = menu == CardMenu.LOCK,
                                lock = alarm.lock,
                                onDismiss = { menu = CardMenu.NONE },
                                onLockChange = onLockChange,
                            )
                        }
                        Switch(
                            checked = alarm.enabled,
                            onCheckedChange = onEnabledChange,
                            modifier = Modifier
                                .then(if (isTutorialExample) Modifier.tutorialTarget(TutorialTarget.ALARM_SWITCH) else Modifier)
                                .semantics { contentDescription = switchLabel },
                        )
                    }
                },
            )
            Text(repeatText(alarm), style = AppTheme.type.body, color = scheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(
                    painterResource(R.drawable.ic_sun),
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(SUN_ICON_SIZE),
                )
                Text(
                    text = when {
                        !light.enabled -> stringResource(R.string.overview_no_sunrise)
                        // Without a lead the light only comes on as the alarm rings.
                        light.leadMinutes == 0 -> stringResource(R.string.overview_light_at_alarm)
                        else -> stringResource(R.string.overview_sunrise_before, light.leadMinutes)
                    },
                    style = AppTheme.type.body,
                    color = scheme.onSurfaceVariant,
                )
            }
            alarm.upcomingSkip()?.takeIf { alarm.enabled }?.let { date ->
                Text(
                    text = stringResource(R.string.alarm_skips_on, formatDayAndDate(date)),
                    style = AppTheme.type.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        ColorStrip(light.takeIf { it.enabled && alarm.enabled })
    }
}

/**
 * The strip along the lower edge: from black over the start color to the end color of the next run, as the sunrise goes,
 * or a neutral line for an alarm that is off or has no sunrise.
 */
@Composable
private fun ColorStrip(light: ScreenLight?) {
    val modifier = Modifier
        .fillMaxWidth()
        .height(STRIP_HEIGHT)
    if (light == null) {
        Box(modifier.background(MaterialTheme.colorScheme.outlineVariant))
    } else {
        Box(
            modifier.background(
                Brush.horizontalGradient(
                    0f to Color.Black,
                    STRIP_START_STOP to Color(light.startColor),
                    1f to Color(light.endColor),
                ),
            ),
        )
    }
}

/** The actions behind ⋮ (Ü3), in the order of the draft. */
@Composable
private fun ActionsMenu(
    isOpen: Boolean,
    canBeDeleted: Boolean,
    duplicateLabel: String,
    deleteLabel: String,
    onDismiss: () -> Unit,
    onDuplicate: () -> Unit,
    onSaveTemplate: () -> Unit,
    onChooseLock: () -> Unit,
    onDelete: () -> Unit,
) {
    DropdownMenu(expanded = isOpen, onDismissRequest = onDismiss) {
        MenuItem(duplicateLabel, R.drawable.ic_copy) {
            onDismiss()
            onDuplicate()
        }
        MenuItem(stringResource(R.string.template_save), R.drawable.ic_template) {
            onDismiss()
            onSaveTemplate()
        }
        // Opens the choice of the lock in place of this menu.
        MenuItem(stringResource(R.string.alarm_lock_choose), R.drawable.ic_lock, onClick = onChooseLock)
        MenuItem(deleteLabel, R.drawable.ic_delete, enabled = canBeDeleted) {
            onDismiss()
            onDelete()
        }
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

/** The three locks, each with what it allows (L3), and a check mark at the current one. */
@Composable
private fun LockMenu(isOpen: Boolean, lock: AlarmLock, onDismiss: () -> Unit, onLockChange: (AlarmLock) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    DropdownMenu(expanded = isOpen, onDismissRequest = onDismiss) {
        Text(
            text = stringResource(R.string.alarm_lock_choose),
            style = AppTheme.type.bodySmall,
            fontWeight = FontWeight.Medium,
            color = scheme.onSurfaceVariant,
            modifier = Modifier
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 2.dp)
                .semantics { heading() },
        )
        AlarmLock.entries.forEach { option ->
            val isChosen = option == lock
            DropdownMenuItem(
                text = {
                    Column {
                        Text(stringResource(lockLabel(option)))
                        Text(stringResource(lockText(option)), style = AppTheme.type.bodySmall, color = scheme.onSurfaceVariant)
                    }
                },
                leadingIcon = { Icon(painterResource(lockIcon(option)), contentDescription = null) },
                trailingIcon = if (isChosen) {
                    { Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = scheme.primary) }
                } else {
                    null
                },
                onClick = {
                    onDismiss()
                    onLockChange(option)
                },
                modifier = Modifier.semantics { selected = isChosen },
            )
        }
    }
}

// A shield for what only protects, and a closed lock for what holds the alarm as it is.
@DrawableRes
private fun lockIcon(lock: AlarmLock): Int = when (lock) {
    AlarmLock.NONE -> R.drawable.ic_lock_open
    AlarmLock.DELETE -> R.drawable.ic_shield
    AlarmLock.FULL -> R.drawable.ic_lock
}

@StringRes
private fun lockLabel(lock: AlarmLock): Int = when (lock) {
    AlarmLock.NONE -> R.string.alarm_lock_none
    AlarmLock.DELETE -> R.string.alarm_lock_delete
    AlarmLock.FULL -> R.string.alarm_lock_full
}

@StringRes
private fun lockText(lock: AlarmLock): Int = when (lock) {
    AlarmLock.NONE -> R.string.alarm_lock_none_text
    AlarmLock.DELETE -> R.string.alarm_lock_delete_text
    AlarmLock.FULL -> R.string.alarm_lock_full_text
}

/** The light of the next run, which can differ from day to day, or the set light while the alarm is not planned. */
internal fun Alarm.nextRunLight(): ScreenLight = plannedWakeAt
    ?.let { SunriseVariator.lightFor(this, it.atZone(ZoneId.systemDefault()).toLocalDate()) }
    ?: screenLight

/** "Mo, Tu, We", or for an alarm that rings once, the day it rings: "Once, Thu 12/18". */
@Composable
internal fun repeatText(alarm: Alarm): String {
    if (alarm.repeatDays.isNotEmpty()) return repeatSummary(alarm.repeatDays)
    val date = alarm.plannedWakeAt?.takeIf { alarm.enabled }?.atZone(ZoneId.systemDefault())?.toLocalDate()
        ?: return stringResource(R.string.alarm_repeat_once)
    return stringResource(R.string.alarm_repeat_once_on, formatDayAndDate(date))
}

/** A skipped day that has not passed yet, as an old one no longer means anything. */
internal fun Alarm.upcomingSkip(): LocalDate? = skippedDate?.takeIf { !it.isBefore(LocalDate.now()) }

private const val OFF_ALPHA = 0.92f
private const val STRIP_START_STOP = 0.45f
private val STRIP_HEIGHT = 6.dp
private val SUN_ICON_SIZE = 18.dp
private val LEAD_BASIS = 140.dp
