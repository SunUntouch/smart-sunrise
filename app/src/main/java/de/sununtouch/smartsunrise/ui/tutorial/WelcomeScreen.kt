package de.sununtouch.smartsunrise.ui.tutorial

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.ui.common.SunSceneCanvas
import de.sununtouch.smartsunrise.ui.readiness.ReadinessIssue
import de.sununtouch.smartsunrise.ui.readiness.hasVendorPowerControls
import de.sununtouch.smartsunrise.ui.readiness.issues
import de.sununtouch.smartsunrise.ui.readiness.needsNotificationPermission
import de.sununtouch.smartsunrise.ui.readiness.openFixScreen
import de.sununtouch.smartsunrise.ui.readiness.readReadinessFacts
import kotlinx.coroutines.launch

private const val PAGE_WELCOME = 0
private const val PAGE_PERMISSIONS = 1
private const val PAGE_EDITOR_MODE = 2
private const val PAGE_COUNT = 3
private const val SUNRISE_LOOP_MILLIS = 7000
private val CONTENT_MAX_WIDTH = 560.dp

/**
 * The pages of the first start, before the app itself: what it does, the permissions an alarm needs, and how much of
 * the editor to show. Every page can be skipped, and the last one starts the guided tour.
 *
 * @param initialSimpleEditor The editor mode to show as chosen.
 * @param onFinish Called with whether to start the tour, and the editor mode if the user got to its page, else null.
 */
@Composable
fun WelcomeScreen(initialSimpleEditor: Boolean, onFinish: (startTour: Boolean, simpleEditor: Boolean?) -> Unit) {
    val pagerState = rememberPagerState { PAGE_COUNT }
    val scope = rememberCoroutineScope()
    var simpleEditor by rememberSaveable { mutableStateOf(initialSimpleEditor) }
    val isLastPage = pagerState.currentPage == PAGE_EDITOR_MODE
    // The choice counts once its page was seen, as it is shown as chosen there.
    val finish = { startTour: Boolean -> onFinish(startTour, simpleEditor.takeIf { isLastPage }) }

    BackHandler(enabled = pagerState.currentPage > 0) {
        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
    }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.safeDrawingPadding()) {
            HorizontalPager(
                state = pagerState,
                verticalAlignment = Alignment.Top,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) { page ->
                Box(contentAlignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = CONTENT_MAX_WIDTH)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 24.dp, vertical = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        when (page) {
                            PAGE_WELCOME -> WelcomePage()
                            PAGE_PERMISSIONS -> PermissionsPage()
                            else -> EditorModePage(simpleEditor) { simpleEditor = it }
                        }
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                TextButton(onClick = { finish(false) }) { Text(stringResource(R.string.welcome_skip)) }
                PageDots(
                    current = pagerState.currentPage,
                    count = PAGE_COUNT,
                    modifier = Modifier.weight(1f),
                )
                if (isLastPage) {
                    Button(onClick = { finish(true) }) { Text(stringResource(R.string.welcome_start_tour)) }
                } else {
                    Button(onClick = { scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) } }) {
                        Text(stringResource(R.string.tutorial_next))
                    }
                }
            }
        }
    }
}

@Composable
private fun PageTitle(@StringRes text: Int) {
    Text(
        text = stringResource(text),
        style = MaterialTheme.typography.headlineSmall,
        modifier = Modifier.semantics { heading() },
    )
}

/** What the app is for, with the sunrise of the alarm screen rising in a loop. */
@Composable
private fun WelcomePage() {
    val progress by rememberInfiniteTransition(label = "welcomeSunrise").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(SUNRISE_LOOP_MILLIS, easing = LinearEasing), RepeatMode.Restart),
        label = "welcomeSunriseProgress",
    )
    val light = remember { ScreenLight() }
    SunSceneCanvas(
        light = light,
        progress = progress,
        flatness = 0f,
        modifier = Modifier
            .fillMaxWidth()
            .height(200.dp)
            .clip(RoundedCornerShape(24.dp))
            .clearAndSetSemantics { },
    )
    PageTitle(R.string.welcome_title)
    Text(stringResource(R.string.welcome_text), style = MaterialTheme.typography.bodyLarge)
    Text(stringResource(R.string.about_privacy), style = MaterialTheme.typography.bodyMedium)
}

/** One permission an alarm depends on, with why it is needed. */
private class PermissionEntry(val issue: ReadinessIssue, @param:StringRes val title: Int, @param:StringRes val text: Int)

/** Only what exists on this device: older Android versions grant some of these without asking. */
private fun permissionEntries(): List<PermissionEntry> = buildList {
    add(PermissionEntry(ReadinessIssue.NOTIFICATIONS_BLOCKED, R.string.welcome_permission_notifications, R.string.welcome_permission_notifications_text))
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        add(PermissionEntry(ReadinessIssue.EXACT_ALARMS_BLOCKED, R.string.welcome_permission_exact, R.string.welcome_permission_exact_text))
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        add(PermissionEntry(ReadinessIssue.FULL_SCREEN_BLOCKED, R.string.welcome_permission_full_screen, R.string.welcome_permission_full_screen_text))
    }
    if (hasVendorPowerControls()) {
        add(PermissionEntry(ReadinessIssue.AUTOSTART_BLOCKED, R.string.welcome_permission_autostart, R.string.welcome_permission_autostart_text))
    }
    add(PermissionEntry(ReadinessIssue.BATTERY_RESTRICTED, R.string.welcome_permission_battery, R.string.welcome_permission_battery_text))
}

/** The permissions with their state, checked again whenever the user comes back from the system settings. */
@Composable
private fun PermissionsPage() {
    val context = LocalContext.current
    var openIssues by remember { mutableStateOf(readReadinessFacts(context).issues()) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        openIssues = readReadinessFacts(context).issues()
    }
    LifecycleResumeEffect(Unit) {
        openIssues = readReadinessFacts(context).issues()
        onPauseOrDispose { }
    }

    PageTitle(R.string.welcome_permissions_title)
    Text(stringResource(R.string.welcome_permissions_text), style = MaterialTheme.typography.bodyLarge)
    permissionEntries().forEach { entry ->
        PermissionCard(
            entry = entry,
            isGranted = entry.issue !in openIssues,
            onAllow = {
                if (entry.issue == ReadinessIssue.NOTIFICATIONS_BLOCKED && needsNotificationPermission(context)) {
                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    openFixScreen(context, entry.issue)
                }
            },
        )
    }
}

@Composable
private fun PermissionCard(entry: PermissionEntry, isGranted: Boolean, onAllow: () -> Unit) {
    val title = stringResource(entry.title)
    val optional = !entry.issue.isRequired
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = if (optional) stringResource(R.string.welcome_permission_optional, title) else title,
                style = MaterialTheme.typography.titleSmall,
            )
            Text(stringResource(entry.text), style = MaterialTheme.typography.bodyMedium)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.End)
                    .padding(top = 4.dp),
            ) {
                if (isGranted) {
                    val granted = stringResource(R.string.welcome_permission_granted)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .padding(vertical = 10.dp, horizontal = 8.dp)
                            .semantics(mergeDescendants = true) { contentDescription = "$title: $granted" },
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_check),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(granted, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                } else {
                    FilledTonalButton(onClick = onAllow) { Text(stringResource(R.string.welcome_permission_allow)) }
                }
            }
        }
    }
}

/** The question of the first start, which used to be a dialog over the list. */
@Composable
private fun EditorModePage(simpleEditor: Boolean, onChange: (Boolean) -> Unit) {
    PageTitle(R.string.editor_mode_question)
    Text(stringResource(R.string.welcome_editor_mode_label), style = MaterialTheme.typography.labelLarge)
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        // Detailed first, as it is what the app is made for, like in the settings.
        listOf(false, true).forEachIndexed { index, simple ->
            SegmentedButton(
                selected = simpleEditor == simple,
                onClick = { onChange(simple) },
                shape = SegmentedButtonDefaults.itemShape(index, 2),
            ) {
                Text(stringResource(if (simple) R.string.editor_mode_simple else R.string.editor_mode_full))
            }
        }
    }
    Text(
        text = stringResource(if (simpleEditor) R.string.editor_mode_simple_text else R.string.editor_mode_full_text),
        style = MaterialTheme.typography.bodyMedium,
    )
    Text(stringResource(R.string.editor_mode_hint), style = MaterialTheme.typography.bodySmall)
    Spacer(Modifier.height(8.dp))
    Text(stringResource(R.string.welcome_tour_text), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Start)
}

/** Shows which page is open. A screen reader gets it as one text instead of single dots. */
@Composable
private fun PageDots(current: Int, count: Int, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.welcome_page_of, current + 1, count)
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        modifier = modifier.clearAndSetSemantics { contentDescription = description },
    ) {
        repeat(count) { index ->
            val color = if (index == current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(color),
            )
        }
    }
}
