package de.sununtouch.smartsunrise.ui.settings

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.backup.AutoExporter
import de.sununtouch.smartsunrise.backup.BackupTransfer
import de.sununtouch.smartsunrise.remote.RemoteLogEntry
import de.sununtouch.smartsunrise.data.SettingsRepository
import de.sununtouch.smartsunrise.domain.AppSettings
import de.sununtouch.smartsunrise.domain.SettingsPage
import de.sununtouch.smartsunrise.domain.TutorialTarget
import de.sununtouch.smartsunrise.ui.common.TopBarTitle
import de.sununtouch.smartsunrise.ui.common.isNavigationRail
import de.sununtouch.smartsunrise.ui.theme.AppDimens
import de.sununtouch.smartsunrise.ui.theme.AppTheme
import de.sununtouch.smartsunrise.ui.tutorial.tutorialTarget
import kotlinx.coroutines.launch

/** The width of the main list beside a page: on a tablet, and on a phone held sideways (EI4). */
private val TWO_PANE_LIST_WIDTH = 360.dp
private val TWO_PANE_LIST_WIDTH_LOW = 280.dp

/** Below this window height, such as on a phone held sideways, the main list beside a page gets narrower. */
private val LOW_WINDOW_HEIGHT = 480.dp
private val PANE_MARGIN = 12.dp

/** Saves a change of the settings. The screen hands it to the repository; a screenshot test leaves it out. */
internal fun interface SettingsChange {
    fun save(change: suspend SettingsRepository.() -> Unit)
}

/**
 * Where the settings lead to outside of their own pages.
 *
 * @property onOpenGames The secret of the about page.
 * @property readRemoteLog Reads the log of the remote control for its page, oldest first. It reads a file, so it runs
 * off the main thread.
 */
internal class SettingsNavigation(
    val onOpenTimerSettings: () -> Unit = {},
    val onOpenStopwatchSettings: () -> Unit = {},
    val onOpenClockWidgetSettings: () -> Unit = {},
    val onOpenGames: () -> Unit = {},
    val onStartTutorial: () -> Unit = {},
    val readRemoteLog: () -> List<RemoteLogEntry> = { emptyList() },
)

/**
 * The settings of the whole app (EI1-EI4): a short main list with nine entries in three groups, each opening a page of
 * its own. From 600 dp of width on, the main list stays at the start and the page opens beside it. Each change is saved
 * right away.
 *
 * @param backup Runs on apart from this screen, which only shows its state.
 * @param autoExporter Runs on apart from this screen too. Its state is part of the settings.
 * @param initialPage The page to open right away, such as from a route `settings?page=alarm`; null for the main list.
 */
@Composable
fun SettingsScreen(
    repository: SettingsRepository,
    backup: BackupTransfer,
    autoExporter: AutoExporter,
    onOpenTimerSettings: () -> Unit,
    onOpenStopwatchSettings: () -> Unit,
    onOpenClockWidgetSettings: () -> Unit,
    onOpenGames: () -> Unit,
    onStartTutorial: () -> Unit,
    onClose: () -> Unit,
    readRemoteLog: () -> List<RemoteLogEntry> = { emptyList() },
    initialPage: SettingsPage? = null,
) {
    val settings by repository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val backupState by backup.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    // Kept while another screen such as the timer settings lies over this one, so that Back returns to the same page.
    var page by rememberSaveable { mutableStateOf(initialPage) }

    SettingsLayout(
        settings = settings,
        page = page,
        onPageChange = { page = it },
        save = { change -> scope.launch { repository.change() } },
        navigation = SettingsNavigation(
            onOpenTimerSettings = onOpenTimerSettings,
            onOpenStopwatchSettings = onOpenStopwatchSettings,
            onOpenClockWidgetSettings = onOpenClockWidgetSettings,
            onOpenGames = onOpenGames,
            onStartTutorial = onStartTutorial,
            readRemoteLog = readRemoteLog,
        ),
        onClose = onClose,
        backup = BackupActions(
            state = backupState,
            onExport = backup::export,
            onOpen = backup::open,
            onImport = backup::import,
            onClose = backup::close,
            onChooseAutoFolder = { autoExporter.choose(it.toString()) },
            onTurnAutoOff = autoExporter::turnOff,
        ),
    )
}

/**
 * The settings without their storage, so that a screenshot test can show any page.
 *
 * @param page The open page, or null for the main list alone. Beside the main list, the first page shows while none is
 * chosen.
 */
@Composable
internal fun SettingsLayout(
    settings: AppSettings,
    page: SettingsPage?,
    onPageChange: (SettingsPage?) -> Unit,
    save: SettingsChange,
    navigation: SettingsNavigation,
    onClose: () -> Unit,
    backup: BackupActions = BackupActions(),
) {
    // Above the switch between one and two panes, so that both survive a rotation that switches it: the place in the
    // main list, and the file pickers of the log export and the backup with their results.
    val listScroll = rememberScrollState()
    val exportLog = rememberLogExport()
    val backupPickers = rememberBackupPickers(backup)
    BackupDialogs(backup)
    if (isTwoPane()) {
        TwoPaneSettings(settings, page, onPageChange, save, navigation, exportLog, backup, backupPickers, listScroll, onClose)
        return
    }
    // Back on a page returns to the main list (EI navigation); on the main list it leaves the settings as usual.
    BackHandler(enabled = page != null) { onPageChange(null) }
    if (page == null) {
        SettingsScaffold(title = stringResource(R.string.settings_title), onBack = onClose) {
            MainList(listScroll, selected = null, onSelect = onPageChange, modifier = Modifier.fillMaxWidth())
        }
    } else {
        SettingsScaffold(title = stringResource(page.titleRes), onBack = { onPageChange(null) }) {
            SettingsPageContent(page, settings, save, navigation, exportLog, backup, backupPickers, Modifier.fillMaxWidth())
        }
    }
}

/** A full screen with a top bar and a back arrow, with the content in a readable width. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScaffold(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { TopBarTitle(title) },
                navigationIcon = { BackButton(onBack) },
            )
        },
    ) { padding ->
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            Box(modifier = Modifier.widthIn(max = AppDimens.maxContentWidth)) {
                content()
            }
        }
    }
}

@Composable
private fun BackButton(onBack: () -> Unit) {
    IconButton(onClick = onBack) {
        Icon(painterResource(R.drawable.ic_back), contentDescription = stringResource(R.string.action_back))
    }
}

/**
 * The main list at the start and the chosen page in a framed pane beside it (EI4). Back leaves the settings, as the
 * main list is always in sight.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TwoPaneSettings(
    settings: AppSettings,
    page: SettingsPage?,
    onPageChange: (SettingsPage?) -> Unit,
    save: SettingsChange,
    navigation: SettingsNavigation,
    onExportLog: () -> Unit,
    backup: BackupActions,
    backupPickers: BackupPickers,
    listScroll: ScrollState,
    onClose: () -> Unit,
) {
    val shown = SettingsPage.shownBeside(page)
    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            Column(modifier = Modifier.width(twoPaneListWidth()).fillMaxHeight()) {
                TopAppBar(
                    title = { TopBarTitle(stringResource(R.string.settings_title)) },
                    navigationIcon = { BackButton(onClose) },
                    windowInsets = WindowInsets(0),
                )
                MainList(listScroll, selected = shown, onSelect = onPageChange)
            }
            Surface(
                shape = AppTheme.shapes.card,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(top = PANE_MARGIN, end = PANE_MARGIN, bottom = PANE_MARGIN),
            ) {
                Column {
                    TopAppBar(title = { TopBarTitle(stringResource(shown.titleRes)) }, windowInsets = WindowInsets(0))
                    SettingsPageContent(
                        page = shown,
                        settings = settings,
                        save = save,
                        navigation = navigation,
                        onExportLog = onExportLog,
                        backup = backup,
                        backupPickers = backupPickers,
                        modifier = Modifier.widthIn(max = AppDimens.maxContentWidth),
                    )
                }
            }
        }
    }
}

/**
 * The width of the main list beside a page: narrower on a low window, such as a phone held sideways, a little wider with
 * a large font, and never so wide that the page keeps less than [MIN_PAGE_PANE_WIDTH], as in a narrow split screen.
 */
@Composable
private fun twoPaneListWidth(): Dp {
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    val (width, height) = with(density) { window.width.toDp() to window.height.toDp() }
    // A large font would break the summaries inside their words, so the list grows a little with it.
    val wanted = (if (height < LOW_WINDOW_HEIGHT) TWO_PANE_LIST_WIDTH_LOW else TWO_PANE_LIST_WIDTH) * listGrowth(density)
    return minOf(wanted, width - MIN_PAGE_PANE_WIDTH).coerceAtLeast(MIN_LIST_WIDTH)
}

/**
 * Whether the main list and a page fit beside each other (EI4): from 600 dp of width on, as long as both keep their
 * least width, which grows with a large font. A narrow window with a large font, such as an unfolded foldable at 200 %,
 * shows one pane at a time like a phone.
 */
@Composable
private fun isTwoPane(): Boolean {
    if (!isNavigationRail()) return false
    val density = LocalDensity.current
    val width = with(density) { LocalWindowInfo.current.containerSize.width.toDp() }
    return width >= (MIN_LIST_WIDTH + MIN_PAGE_PANE_WIDTH) * listGrowth(density)
}

private fun listGrowth(density: Density): Float = density.fontScale.coerceIn(1f, MAX_LIST_GROWTH)

/** The least room the page beside the list keeps, and the least the list itself gets. */
private val MIN_PAGE_PANE_WIDTH = 300.dp
private val MIN_LIST_WIDTH = 280.dp

private const val MAX_LIST_GROWTH = 1.3f

/**
 * The nine entries in their three groups, each with its symbol and a summary of what it holds (EI1).
 *
 * @param selected The page shown beside the list, marked in the list; null on a phone, where nothing is chosen.
 */
@Composable
private fun MainList(
    scroll: ScrollState,
    selected: SettingsPage?,
    onSelect: (SettingsPage) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(AppDimens.cardSpacing),
        modifier = modifier
            .verticalScroll(scroll)
            .padding(PAGE_PADDING),
    ) {
        SettingsPage.GROUPS.forEach { group ->
            SettingsGroup {
                group.forEach { page ->
                    SettingsRow(
                        title = stringResource(page.titleRes),
                        summary = stringResource(page.summaryRes),
                        icon = page.iconRes,
                        // A choice only beside a page; on a phone each entry simply opens its page.
                        isSelected = selected?.let { page == it },
                        onClick = { onSelect(page) },
                        // The last step of the tour shows where the introduction can be started again.
                        modifier = if (page == SettingsPage.SYSTEM) {
                            Modifier.tutorialTarget(TutorialTarget.SYSTEM_SETTINGS_ENTRY)
                        } else {
                            Modifier
                        },
                    )
                }
            }
        }
    }
}

/** The name of a page, in the main list and as the title of the page. */
@get:StringRes
internal val SettingsPage.titleRes: Int
    get() = when (this) {
        SettingsPage.APPEARANCE -> R.string.settings_appearance
        SettingsPage.ALARM -> R.string.settings_alarms
        SettingsPage.NOTIFICATIONS -> R.string.settings_notifications
        SettingsPage.EXTERNAL_REQUESTS -> R.string.settings_external_title
        SettingsPage.CLOCKS_AND_WIDGETS -> R.string.settings_clocks_widgets
        SettingsPage.BACKUP -> R.string.backup_title
        SettingsPage.REMOTE_CONTROL -> R.string.remote_title
        SettingsPage.SYSTEM -> R.string.settings_system
        SettingsPage.ABOUT -> R.string.about_title
    }

@get:StringRes
private val SettingsPage.summaryRes: Int
    get() = when (this) {
        // The language can only be chosen in the app from Android 13 on.
        SettingsPage.APPEARANCE -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            R.string.settings_appearance_summary
        } else {
            R.string.settings_appearance_summary_no_language
        }
        SettingsPage.ALARM -> R.string.settings_alarms_summary
        SettingsPage.NOTIFICATIONS -> R.string.settings_notifications_summary
        SettingsPage.EXTERNAL_REQUESTS -> R.string.settings_external_summary
        SettingsPage.CLOCKS_AND_WIDGETS -> R.string.settings_clocks_widgets_summary
        SettingsPage.BACKUP -> R.string.backup_summary
        SettingsPage.REMOTE_CONTROL -> R.string.remote_summary
        SettingsPage.SYSTEM -> R.string.settings_system_summary
        SettingsPage.ABOUT -> R.string.about_summary
    }

@get:DrawableRes
private val SettingsPage.iconRes: Int
    get() = when (this) {
        SettingsPage.APPEARANCE -> R.drawable.ic_palette
        SettingsPage.ALARM -> R.drawable.ic_alarm
        SettingsPage.NOTIFICATIONS -> R.drawable.ic_bell
        SettingsPage.EXTERNAL_REQUESTS -> R.drawable.ic_apps
        SettingsPage.CLOCKS_AND_WIDGETS -> R.drawable.ic_widgets
        SettingsPage.BACKUP -> R.drawable.ic_backup
        SettingsPage.REMOTE_CONTROL -> R.drawable.ic_shield
        SettingsPage.SYSTEM -> R.drawable.ic_log
        SettingsPage.ABOUT -> R.drawable.ic_info
    }
