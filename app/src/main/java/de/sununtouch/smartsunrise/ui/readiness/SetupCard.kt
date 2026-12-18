package de.sununtouch.smartsunrise.ui.readiness

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.data.SettingsRepository
import de.sununtouch.smartsunrise.domain.AppSettings
import de.sununtouch.smartsunrise.ui.common.WrapRow
import de.sununtouch.smartsunrise.ui.theme.AppTheme
import kotlinx.coroutines.launch

/**
 * The setup card of the overview (Ü4): what alarms depend on, as one card with its progress and one line per open step,
 * instead of a tall banner each. It checks again whenever the user returns to the app, asks for the notification
 * permission right away (the alarm screen depends on it), and is not shown at all once every step is done.
 */
@Composable
fun SetupCard(settingsRepository: SettingsRepository, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var facts by remember { mutableStateOf(readReadinessFacts(context)) }
    val applicable = remember { applicableIssues(context) }

    // Starts as dismissed, so the hint does not flash up while the settings are loading.
    val settings by settingsRepository.settings
        .collectAsStateWithLifecycle(initialValue = AppSettings(vendorHintDismissed = true))

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { facts = readReadinessFacts(context) }

    LifecycleResumeEffect(Unit) {
        facts = readReadinessFacts(context)
        onPauseOrDispose { }
    }

    LaunchedEffect(Unit) {
        if (needsNotificationPermission(context)) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val vendorHint = settings.vendorHintDismissed.takeIf { hasVendorPowerControls() }
    SetupCardContent(
        steps = facts.setupSteps(applicable, vendorHint),
        onFix = { kind ->
            val issue = kind.issue
            when {
                issue == null -> context.startActivity(appDetailsIntent(context))
                issue == ReadinessIssue.NOTIFICATIONS_BLOCKED && needsNotificationPermission(context) ->
                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                else -> openFixScreen(context, issue)
            }
        },
        onMarkVendorHintDone = { scope.launch { settingsRepository.dismissVendorHint() } },
        modifier = modifier,
    )
}

/**
 * The setup card without the system behind it, so that it can be shown in a test: nothing while every step is done.
 *
 * @param onFix Opens what resolves a step.
 * @param onMarkVendorHintDone Marks the hint about the settings of the vendor done, which the app cannot check itself.
 */
@Composable
fun SetupCardContent(
    steps: List<SetupStep>,
    onFix: (SetupStepKind) -> Unit,
    onMarkVendorHintDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val open = steps.count { !it.isDone }
    if (open == 0) return
    val done = steps.size - open
    var showsDone by rememberSaveable { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    val shape = AppTheme.shapes.card
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(scheme.surfaceContainer)
            .border(1.dp, scheme.outlineVariant, shape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(HEADER_ICON_SIZE)
                    .background(scheme.secondaryContainer, CircleShape),
            ) {
                Icon(painterResource(R.drawable.ic_warning), contentDescription = null, tint = scheme.onSecondaryContainer)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.setup_title),
                    style = AppTheme.type.titleMedium,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    pluralStringResource(R.plurals.setup_open, open, open, steps.size),
                    style = AppTheme.type.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
        Progress(done.toFloat() / steps.size)
        steps.filter { !it.isDone || showsDone }.forEach { step ->
            StepRow(step, onFix = { onFix(step.kind) }, onMarkDone = onMarkVendorHintDone)
        }
        if (done > 0) {
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = TOUCH_HEIGHT)
                    .clickable(role = Role.Button) { showsDone = !showsDone },
            ) {
                Text(
                    text = if (showsDone) {
                        stringResource(R.string.setup_hide_done)
                    } else {
                        pluralStringResource(R.plurals.setup_show_done, done, done)
                    },
                    style = AppTheme.type.label,
                    color = scheme.primary,
                )
            }
        }
    }
}

/** The thin bar of the done share, as in the draft. */
@Composable
private fun Progress(fraction: Float) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(scheme.outlineVariant)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f) },
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction)
                .fillMaxHeight()
                .background(scheme.primary),
        )
    }
}

/** One step: what to do and "Fix", or a check mark once it is done. The vendor hint explains itself in a second line. */
@Composable
private fun StepRow(step: SetupStep, onFix: () -> Unit, onMarkDone: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val isVendorHint = step.kind == SetupStepKind.VENDOR_SETTINGS
    WrapRow(
        modifier = Modifier.heightIn(min = TOUCH_HEIGHT),
        keepsLeadOnOneLine = true,
        lead = {
            Column {
                Text(stringResource(step.kind.label), style = AppTheme.type.body)
                // The only step the app cannot check, so it says what to look for.
                if (isVendorHint && !step.isDone) {
                    Text(stringResource(R.string.readiness_vendor), style = AppTheme.type.bodySmall, color = scheme.onSurfaceVariant)
                }
            }
        },
        trailing = {
            if (step.isDone) {
                Icon(painterResource(R.drawable.ic_check), contentDescription = stringResource(R.string.readiness_done), tint = scheme.primary)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isVendorHint) {
                        TextButton(onClick = onMarkDone) { Text(stringResource(R.string.readiness_done)) }
                    }
                    FilledTonalButton(onClick = onFix) { Text(stringResource(R.string.readiness_fix)) }
                }
            }
        },
    )
}

private val SetupStepKind.label: Int
    @StringRes get() = when (this) {
        SetupStepKind.NOTIFICATIONS -> R.string.setup_step_notifications
        SetupStepKind.EXACT_ALARMS -> R.string.setup_step_exact_alarms
        SetupStepKind.FULL_SCREEN -> R.string.setup_step_full_screen
        SetupStepKind.AUTOSTART -> R.string.setup_step_autostart
        SetupStepKind.BATTERY -> R.string.setup_step_battery
        SetupStepKind.VENDOR_SETTINGS -> R.string.setup_step_vendor
    }

private val HEADER_ICON_SIZE = 40.dp
private val TOUCH_HEIGHT = 48.dp
