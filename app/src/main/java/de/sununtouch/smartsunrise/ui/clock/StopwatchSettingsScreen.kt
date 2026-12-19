package de.sununtouch.smartsunrise.ui.clock

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.data.SettingsRepository
import de.sununtouch.smartsunrise.domain.AppSettings
import de.sununtouch.smartsunrise.domain.EffectColorMode
import de.sununtouch.smartsunrise.domain.Stopwatch
import de.sununtouch.smartsunrise.domain.StopwatchEffect
import de.sununtouch.smartsunrise.domain.StopwatchEffectRule
import de.sununtouch.smartsunrise.ui.common.LabeledSwitch
import de.sununtouch.smartsunrise.ui.common.TopBarTitle
import de.sununtouch.smartsunrise.ui.editor.ColorPickerDialog
import kotlinx.coroutines.launch

private const val PREVIEW_MILLIS = 60_000L
private const val SECONDS_PER_MINUTE = 60
private const val SECONDS_PER_HOUR = 3600
private const val EFFECT_JOINER = " + "

/** The effects of the stopwatch, with a time on top that plays each of them. Each change is saved right away. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StopwatchSettingsScreen(repository: SettingsRepository, onClose: () -> Unit) {
    val settings by repository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val rules = settings.stopwatchEffects
    val scope = rememberCoroutineScope()
    var previewRun by remember { mutableStateOf<EffectRun?>(null) }
    var previewCount by remember { mutableLongStateOf(0L) }
    BackHandler(onBack = onClose)

    fun save(changed: List<StopwatchEffectRule>) {
        scope.launch { repository.setStopwatchEffects(changed) }
    }
    fun play(effects: Set<StopwatchEffect>, mode: EffectColorMode = settings.stopwatchEffectColorMode, custom: Int = settings.stopwatchEffectColor) {
        previewRun = EffectRun(StopwatchEffect.resolved(effects), ++previewCount, effectColorOf(mode, custom))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { TopBarTitle(stringResource(R.string.stopwatch_settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(painterResource(R.drawable.ic_back), stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_notification),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.semantics { heading() },
                        )
                        LabeledSwitch(
                            label = stringResource(R.string.settings_live_update),
                            checked = settings.stopwatchLiveUpdate,
                            onCheckedChange = { isLive -> scope.launch { repository.setStopwatchLiveUpdate(isLive) } },
                        )
                        Text(stringResource(R.string.settings_live_update_hint), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.stopwatch_effects),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(stringResource(R.string.stopwatch_effects_hint), style = MaterialTheme.typography.bodyMedium)
                    // Room around the time, so that rings and rays can be seen in full.
                    Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) {
                        EffectTime(
                            text = Stopwatch.format(PREVIEW_MILLIS),
                            run = previewRun,
                            style = MaterialTheme.typography.displayMedium.merge(EVEN_DIGITS),
                        )
                    }
                    if (rules.isEmpty()) {
                        Text(stringResource(R.string.stopwatch_effects_empty), style = MaterialTheme.typography.bodyMedium)
                    }
                    rules.forEachIndexed { index, rule ->
                        RuleRow(
                            rule = rule,
                            onChange = { changed -> save(rules.toMutableList().also { it[index] = changed }) },
                            onPlay = { play(rule.effects) },
                            onRemove = { save(rules.filterIndexed { other, _ -> other != index }) },
                        )
                    }
                    OutlinedButton(
                        onClick = { save(rules + StopwatchEffectRule(nextInterval(rules), setOf(StopwatchEffect.PULSE))) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(painterResource(R.drawable.ic_add), contentDescription = null)
                        Text(stringResource(R.string.stopwatch_effect_add), modifier = Modifier.padding(start = 8.dp))
                    }
                    LabeledSwitch(
                        label = stringResource(R.string.stopwatch_effects_together),
                        checked = settings.stopwatchEffectsTogether,
                        onCheckedChange = { together -> scope.launch { repository.setStopwatchEffectsTogether(together) } },
                    )
                    EffectColorChoice(
                        mode = settings.stopwatchEffectColorMode,
                        color = settings.stopwatchEffectColor,
                        onModeChange = { mode ->
                            scope.launch { repository.setStopwatchEffectColorMode(mode) }
                            play(COLOR_SAMPLE, mode = mode)
                        },
                        onColorChange = { color ->
                            scope.launch { repository.setStopwatchEffectColor(color) }
                            play(COLOR_SAMPLE, mode = EffectColorMode.CUSTOM, custom = color)
                        },
                    )
                }
            }
        }
    }
}

/** The effects that show a new color best, played when it is chosen. */
private val COLOR_SAMPLE = setOf(StopwatchEffect.COLOR, StopwatchEffect.RING)

@Composable
private fun EffectColorChoice(
    mode: EffectColorMode,
    color: Int,
    onModeChange: (EffectColorMode) -> Unit,
    onColorChange: (Int) -> Unit,
) {
    var showsWheel by remember { mutableStateOf(false) }
    Text(stringResource(R.string.stopwatch_effect_color_title), style = MaterialTheme.typography.bodyLarge)
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        EffectColorMode.entries.forEachIndexed { index, option ->
            SegmentedButton(
                selected = mode == option,
                onClick = { onModeChange(option) },
                shape = SegmentedButtonDefaults.itemShape(index, EffectColorMode.entries.size),
            ) {
                Text(
                    stringResource(
                        when (option) {
                            EffectColorMode.THEME -> R.string.stopwatch_effect_color_theme
                            EffectColorMode.CUSTOM -> R.string.stopwatch_effect_color_custom
                            EffectColorMode.RAINBOW -> R.string.stopwatch_effect_color_rainbow
                        },
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
    if (mode == EffectColorMode.CUSTOM) {
        OutlinedButton(onClick = { showsWheel = true }, modifier = Modifier.fillMaxWidth()) {
            Box(
                Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(Color(color))
                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
            )
            Text(stringResource(R.string.stopwatch_effect_color_pick), modifier = Modifier.padding(start = 8.dp))
        }
    }
    if (showsWheel) {
        ColorPickerDialog(
            initial = color,
            onColorChange = onColorChange,
            onClose = { showsWheel = false },
            isSeeThrough = false,
        )
    }
}

/** The shortest interval not used yet, so that a new rule does not repeat an old one. */
private fun nextInterval(rules: List<StopwatchEffectRule>): Int =
    StopwatchEffectRule.INTERVALS.firstOrNull { interval -> rules.none { it.intervalSeconds == interval } }
        ?: StopwatchEffectRule.INTERVALS.last()

@Composable
private fun RuleRow(
    rule: StopwatchEffectRule,
    onChange: (StopwatchEffectRule) -> Unit,
    onPlay: () -> Unit,
    onRemove: () -> Unit,
) {
    val effectNames = StopwatchEffect.entries.filter { it in rule.effects }.map { stringResource(it.labelRes()) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        IntervalChoice(rule.intervalSeconds, { onChange(rule.copy(intervalSeconds = it)) }, Modifier.weight(1f))
        EffectsChoice(rule.effects, effectNames, { onChange(rule.copy(effects = it)) }, Modifier.weight(1f))
        IconButton(onClick = onPlay) {
            Icon(
                painterResource(R.drawable.ic_play),
                stringResource(R.string.stopwatch_effect_play, effectNames.joinToString(EFFECT_JOINER)),
            )
        }
        IconButton(onClick = onRemove) {
            Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.action_delete))
        }
    }
}

@Composable
private fun IntervalChoice(seconds: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    var isOpen by remember { mutableStateOf(false) }
    Box(modifier) {
        ChoiceButton(stringResource(R.string.stopwatch_effect_interval), intervalText(seconds)) { isOpen = true }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            StopwatchEffectRule.INTERVALS.forEach { interval ->
                DropdownMenuItem(
                    text = { Text(intervalText(interval)) },
                    onClick = {
                        isOpen = false
                        onSelect(interval)
                    },
                )
            }
        }
    }
}

/** Several effects can be chosen, so the menu stays open, and the last one cannot be taken away. */
@Composable
private fun EffectsChoice(
    effects: Set<StopwatchEffect>,
    names: List<String>,
    onChange: (Set<StopwatchEffect>) -> Unit,
    modifier: Modifier = Modifier,
) {
    var isOpen by remember { mutableStateOf(false) }
    Box(modifier) {
        ChoiceButton(stringResource(R.string.stopwatch_effect_kind), names.joinToString(EFFECT_JOINER)) { isOpen = true }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            // With all effects chosen, there is nothing left for a random pick.
            val isRandomPointless = effects.containsAll(StopwatchEffect.PLAYABLE)
            StopwatchEffect.entries.forEach { effect ->
                val isChosen = effect in effects
                val isEnabled = !(effect == StopwatchEffect.RANDOM && isRandomPointless)
                DropdownMenuItem(
                    text = { Text(stringResource(effect.labelRes())) },
                    leadingIcon = { Checkbox(checked = isChosen && isEnabled, onCheckedChange = null, enabled = isEnabled) },
                    enabled = isEnabled,
                    onClick = {
                        var changed = if (isChosen) effects - effect else effects + effect
                        if (changed.containsAll(StopwatchEffect.PLAYABLE)) changed = changed - StopwatchEffect.RANDOM
                        if (changed.isNotEmpty()) onChange(changed)
                    },
                )
            }
        }
    }
}

/**
 * A button that shows what is chosen and opens the menu. It is narrow, so that long names such as those of the effects
 * fit on two lines rather than being cut off.
 */
@Composable
private fun ChoiceButton(label: String, selected: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = "$label: $selected" },
    ) {
        Text(selected, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

@Composable
private fun intervalText(seconds: Int): String = when {
    seconds == SECONDS_PER_HOUR -> stringResource(R.string.stopwatch_interval_hour)
    seconds == SECONDS_PER_MINUTE -> stringResource(R.string.stopwatch_interval_minute)
    seconds % SECONDS_PER_MINUTE == 0 -> stringResource(R.string.stopwatch_interval_minutes, seconds / SECONDS_PER_MINUTE)
    else -> stringResource(R.string.stopwatch_interval_seconds, seconds)
}
