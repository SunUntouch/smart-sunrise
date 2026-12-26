package de.sununtouch.smartsunrise.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.core.net.toUri
import de.sununtouch.smartsunrise.ui.common.AppNavigationBar
import de.sununtouch.smartsunrise.ui.common.AppNavigationRail
import de.sununtouch.smartsunrise.ui.common.NavigationEntry
import de.sununtouch.smartsunrise.ui.common.isNavigationRail
import de.sununtouch.smartsunrise.ui.common.navigationRailInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import android.content.Context
import android.net.Uri
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import de.sununtouch.smartsunrise.AppContainer
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.domain.BuiltInTemplate
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.domain.AlarmRequest
import de.sununtouch.smartsunrise.domain.AppSettings
import de.sununtouch.smartsunrise.domain.MiniGame
import de.sununtouch.smartsunrise.domain.SettingsPage
import de.sununtouch.smartsunrise.domain.TutorialScreen
import de.sununtouch.smartsunrise.ui.tutorial.LocalTutorial
import de.sununtouch.smartsunrise.ui.tutorial.TutorialController
import de.sununtouch.smartsunrise.ui.tutorial.TutorialOverlay
import de.sununtouch.smartsunrise.ui.tutorial.TutorialPhase
import de.sununtouch.smartsunrise.ui.tutorial.WelcomeScreen
import kotlinx.coroutines.launch
import de.sununtouch.smartsunrise.ui.games.GameScreen
import de.sununtouch.smartsunrise.ui.games.GamesScreen
import de.sununtouch.smartsunrise.ui.clock.StopwatchScreen
import de.sununtouch.smartsunrise.ui.clock.StopwatchSettingsScreen
import de.sununtouch.smartsunrise.ui.clock.TimerScreen
import de.sununtouch.smartsunrise.ui.clock.TimerSettingsScreen
import de.sununtouch.smartsunrise.ui.clock.WorldClockScreen
import de.sununtouch.smartsunrise.ui.editor.AlarmEditorScreen
import de.sununtouch.smartsunrise.ui.editor.AlarmEditorViewModel
import de.sununtouch.smartsunrise.ui.list.AlarmListScreen
import de.sununtouch.smartsunrise.ui.list.AddAlarmButton
import de.sununtouch.smartsunrise.ui.list.AddMenuState
import de.sununtouch.smartsunrise.ui.list.AlarmListViewModel
import de.sununtouch.smartsunrise.ui.list.EditorRequest
import de.sununtouch.smartsunrise.ui.list.EditorPaneStatus
import de.sununtouch.smartsunrise.ui.list.rememberAddMenuState
import de.sununtouch.smartsunrise.ui.list.label
import de.sununtouch.smartsunrise.ui.readiness.AlarmLossCard
import de.sununtouch.smartsunrise.ui.readiness.RestoreInterruptedCard
import de.sununtouch.smartsunrise.ui.readiness.TemplateLossCard
import de.sununtouch.smartsunrise.ui.settings.SettingsScreen
import de.sununtouch.smartsunrise.ui.widget.ClockWidgetSettingsScreen

internal const val ROUTE_LIST = "list"
internal const val ROUTE_WORLD_CLOCK = "worldClock"
internal const val ROUTE_STOPWATCH = "stopwatch"
internal const val ROUTE_TIMER = "timer"
/**
 * The settings, on their main list. `settings?page=<key>` opens a page of them directly (see [SettingsPage.key]), also
 * through `open_route`.
 */
internal const val ROUTE_SETTINGS = "settings"
private const val ARG_SETTINGS_PAGE = "page"
private const val ROUTE_SETTINGS_PATTERN = "$ROUTE_SETTINGS?$ARG_SETTINGS_PAGE={$ARG_SETTINGS_PAGE}"
private const val ROUTE_TIMER_SETTINGS = "timerSettings"
private const val ROUTE_STOPWATCH_SETTINGS = "stopwatchSettings"
private const val ROUTE_GAMES = "games"
private const val ARG_GAME = "game"
private const val ROUTE_GAME = "games/{$ARG_GAME}"
private const val ROUTE_CLOCK_WIDGET_SETTINGS = "clockWidgetSettings"
private const val ARG_ALARM_ID = "alarmId"
private const val ARG_COPY = "copy"
private const val ARG_REQUEST = "request"
private const val ARG_TEMPLATE = "template"
private const val ARG_BUILT_IN = "builtIn"
private const val ROUTE_EDITOR = "editor/{$ARG_ALARM_ID}?$ARG_COPY={$ARG_COPY}&$ARG_REQUEST={$ARG_REQUEST}" +
    "&$ARG_TEMPLATE={$ARG_TEMPLATE}&$ARG_BUILT_IN={$ARG_BUILT_IN}"

/** The editor for a new alarm, filled in with what another app asked for, or empty without a request. */
internal fun newAlarmRoute(request: AlarmRequest?): String =
    "editor/${AlarmEditorViewModel.NEW_ALARM}" + request?.let { "?$ARG_REQUEST=" + Uri.encode(it.toText()) }.orEmpty()
private val SWIPE_DISTANCE = 64.dp

/** An entry of the navigation bar or rail, with the outlined icon and the filled one for the selected entry. */
private class TopLevelEntry(
    val route: String,
    @param:DrawableRes val icon: Int,
    @param:DrawableRes val filledIcon: Int,
    @param:DrawableRes val filledDetail: Int?,
    @param:StringRes val label: Int,
)

private val TOP_LEVEL_ENTRIES = listOf(
    TopLevelEntry(
        ROUTE_LIST,
        R.drawable.ic_alarm,
        R.drawable.ic_alarm_filled,
        R.drawable.ic_alarm_filled_detail,
        R.string.nav_alarms,
    ),
    TopLevelEntry(
        ROUTE_WORLD_CLOCK,
        R.drawable.ic_world,
        R.drawable.ic_world_filled,
        R.drawable.ic_world_filled_detail,
        R.string.nav_world_clock,
    ),
    TopLevelEntry(
        ROUTE_STOPWATCH,
        R.drawable.ic_stopwatch,
        R.drawable.ic_stopwatch_filled,
        R.drawable.ic_stopwatch_filled_detail,
        R.string.nav_stopwatch,
    ),
    TopLevelEntry(ROUTE_TIMER, R.drawable.ic_timer, R.drawable.ic_timer_filled, null, R.string.nav_timer),
)

/**
 * The app with its tutorial: the welcome pages of the first start take the whole screen, and the guided tour lies over
 * the screens afterwards.
 *
 * @param openRoute A main screen to open right away, as asked for by a notification.
 */
@Composable
fun SmartSunriseApp(container: AppContainer, openRoute: String? = null) {
    val repository = container.settingsRepository
    // Null until read, so that neither the welcome nor the list flashes up for a moment at the wrong start.
    val settings by produceState<AppSettings?>(null) { repository.settings.collect { value = it } }
    val tutorial = rememberSaveable(saver = TutorialController.saver) { TutorialController() }
    // Only once, as the back stack is restored when the screen rotates and the user may have moved on. Kept out here, as
    // the frame below is left while the welcome pages are open again.
    var isRouteOpened by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val isFreshInstall = remember { isFreshInstall(context) }
    val endTutorial = {
        tutorial.finish()
        scope.launch { repository.setTutorialDone(true) }
        Unit
    }

    val loaded = settings ?: run {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        return
    }
    // An app that asks for a screen, such as a voice assistant setting a timer, gets it without the tutorial in the way.
    tutorial.startOnce(isNewUser = !loaded.tutorialDone && isFreshInstall && openRoute == null)

    if (tutorial.phase == TutorialPhase.WELCOME) {
        WelcomeScreen(initialSimpleEditor = loaded.simpleEditor) { startTour, simpleEditor ->
            if (simpleEditor != null) scope.launch { repository.setSimpleEditor(simpleEditor) }
            if (startTour) tutorial.startTour() else endTutorial()
        }
        return
    }

    CompositionLocalProvider(LocalTutorial provides tutorial) {
        Box(modifier = Modifier.fillMaxSize()) {
            AppFrame(
                container = container,
                openRoute = openRoute.takeUnless { isRouteOpened },
                onRouteOpened = { isRouteOpened = true },
                onStartTutorial = tutorial::startWelcome,
                onScreen = tutorial::onScreen,
            )
            TutorialOverlay(
                controller = tutorial,
                onNext = { if (!tutorial.next()) endTutorial() },
                onEnd = endTutorial,
            )
        }
    }
}

/**
 * Whether the app was installed and never updated since. An update from a version older than the question about the
 * editor has no sign of its use in the settings, and must not greet a user of long standing as new either.
 */
private fun isFreshInstall(context: Context): Boolean =
    context.packageManager.getPackageInfo(context.packageName, 0).let { it.firstInstallTime == it.lastUpdateTime }

/** Which screen of the tour a route is. */
private fun tutorialScreenOf(route: String?): TutorialScreen = when (route) {
    ROUTE_LIST -> TutorialScreen.LIST
    ROUTE_EDITOR -> TutorialScreen.EDITOR
    ROUTE_SETTINGS_PATTERN -> TutorialScreen.SETTINGS
    else -> TutorialScreen.OTHER
}

/**
 * The frame of the app: a navigation bar for the main screens, and the way between all screens. It starts at the list
 * again after the welcome pages, which is where the tour begins.
 *
 * @param openRoute A main screen to open right away, as asked for by a notification, or null once it was opened.
 * @param onScreen Tells the tutorial which screen is open.
 */
@Composable
private fun AppFrame(
    container: AppContainer,
    openRoute: String?,
    onRouteOpened: () -> Unit,
    onStartTutorial: () -> Unit,
    onScreen: (TutorialScreen) -> Unit,
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    LaunchedEffect(currentRoute) { onScreen(tutorialScreenOf(currentRoute)) }
    val openEntry = { route: String ->
        navController.navigate(route) {
            popUpTo(ROUTE_LIST) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    LaunchedEffect(Unit) {
        if (openRoute != null) {
            onRouteOpened()
            // MainActivity is open to every app, so a route it does not know stays on the list instead of crashing.
            try {
                openEntry(openRoute)
            } catch (e: IllegalArgumentException) {
                AppLog.w("SmartSunriseApp", "Unknown route $openRoute", e)
            }
        }
    }

    // The editor of the list on a window too small to show it beside the list fills the screen like a screen of its own.
    val paneStatus = remember { EditorPaneStatus() }
    val isTopLevel = TOP_LEVEL_ENTRIES.any { it.route == currentRoute } &&
        !(currentRoute == ROUTE_LIST && paneStatus.isFullScreen)
    val entries = TOP_LEVEL_ENTRIES.map { entry ->
        NavigationEntry(
            label = stringResource(entry.label),
            icon = entry.icon,
            filledIcon = entry.filledIcon,
            filledDetail = entry.filledDetail,
            selected = entry.route == currentRoute,
            onClick = { openEntry(entry.route) },
        )
    }
    val isRail = isNavigationRail()
    // The button of the rail opens the menu for a new alarm, which the list shows over itself (Ü6).
    val addMenu = rememberAddMenuState()

    // From 600 dp on, the navigation is a rail at the start (B5). It takes the system bars at the start, so the
    // screens next to it must not keep room for them again.
    Row(Modifier.fillMaxSize()) {
        if (isTopLevel && isRail) {
            AppNavigationRail(
                entries,
                header = if (currentRoute == ROUTE_LIST) {
                    { AddAlarmButton(onClick = { addMenu.isOpen = true }) }
                } else {
                    null
                },
            )
        }
        val railInsets = if (isTopLevel && isRail) {
            navigationRailInsets().only(WindowInsetsSides.Start)
        } else {
            WindowInsets(0)
        }
        Scaffold(
            modifier = Modifier.weight(1f).consumeWindowInsets(railInsets),
            // The screens handle the system bars themselves, this only makes room for the navigation bar.
            contentWindowInsets = WindowInsets(0),
            bottomBar = { if (isTopLevel && !isRail) AppNavigationBar(entries) },
        ) { padding ->
            val barSpace = PaddingValues(bottom = padding.calculateBottomPadding())
            AppNavHost(
                container = container,
                navController = navController,
                addMenu = addMenu,
                paneStatus = paneStatus,
                onStartTutorial = onStartTutorial,
                modifier = Modifier
                    .padding(barSpace)
                    .consumeWindowInsets(barSpace)
                    // An open editor keeps the user on the list, as a swipe in it is easily meant for the editor.
                    .swipeBetweenEntries(currentRoute.takeUnless { paneStatus.isOpen && it == ROUTE_LIST }, openEntry),
            )
        }
    }
}

/**
 * Opens the neighboring entry of the navigation bar after a horizontal swipe. Whatever handles the swipe itself, such
 * as an alarm card that deletes, consumes it first, so this only reacts to the rest of the screen.
 */
private fun Modifier.swipeBetweenEntries(currentRoute: String?, onOpen: (String) -> Unit): Modifier {
    val index = TOP_LEVEL_ENTRIES.indexOfFirst { it.route == currentRoute }
    if (index < 0) return this

    return pointerInput(index) {
        var distance = 0f
        detectHorizontalDragGestures(
            onDragStart = { distance = 0f },
            onDragEnd = {
                val threshold = SWIPE_DISTANCE.toPx()
                val target = when {
                    distance < -threshold -> index + 1
                    distance > threshold -> index - 1
                    else -> index
                }
                if (target != index) TOP_LEVEL_ENTRIES.getOrNull(target)?.let { onOpen(it.route) }
            },
        ) { change, amount ->
            change.consume()
            distance += amount
        }
    }
}

@Composable
private fun AppNavHost(
    container: AppContainer,
    navController: NavHostController,
    addMenu: AddMenuState,
    paneStatus: EditorPaneStatus,
    onStartTutorial: () -> Unit,
    modifier: Modifier,
) {
    NavHost(navController = navController, startDestination = ROUTE_LIST, modifier = modifier) {
        composable(ROUTE_LIST) {
            AlarmListScreen(
                viewModel = viewModel {
                    AlarmListViewModel(
                        container.alarmRepository,
                        container.alarmController,
                        container.templateRepository,
                        container.alarmRunStore,
                    )
                },
                settingsRepository = container.settingsRepository,
                addMenu = addMenu,
                paneStatus = paneStatus,
                onOpenEditor = { request -> navController.navigate(request.route()) },
                editorPane = { request, onUnsavedCheck, onClose ->
                    Editor(container, request, appRequest = null, onClose = onClose) { editor ->
                        onUnsavedCheck { editor.hasUnsavedChanges }
                    }
                },
                onOpenSettings = { navController.navigate(ROUTE_SETTINGS) },
                onOpenBackup = { navController.openBackupPage() },
                dataCards = { cardModifier ->
                    val onOpenLastBackup = { file: String? ->
                        // The backup page shows the dialog with what the file holds.
                        if (file != null) container.backupTransfer.open(file.toUri())
                        navController.openBackupPage()
                    }
                    AlarmLossCard(container.alarmLoss, container.autoExporter::lastWithAlarms, onOpenLastBackup, cardModifier)
                    TemplateLossCard(container.templateLoss, container.autoExporter::last, onOpenLastBackup, cardModifier)
                    RestoreInterruptedCard(container.restoreMark, onOpenBackup = { navController.openBackupPage() }, cardModifier)
                },
            )
        }
        composable(
            ROUTE_EDITOR,
            arguments = listOf(
                navArgument(ARG_ALARM_ID) { type = NavType.LongType },
                navArgument(ARG_COPY) {
                    type = NavType.BoolType
                    defaultValue = false
                },
                navArgument(ARG_REQUEST) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
                navArgument(ARG_TEMPLATE) {
                    type = NavType.LongType
                    defaultValue = AlarmEditorViewModel.NO_TEMPLATE
                },
                navArgument(ARG_BUILT_IN) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) { entry ->
            val args = entry.arguments
            val request = EditorRequest(
                alarmId = args?.getLong(ARG_ALARM_ID) ?: AlarmEditorViewModel.NEW_ALARM,
                isCopy = args?.getBoolean(ARG_COPY) ?: false,
                templateId = args?.getLong(ARG_TEMPLATE) ?: AlarmEditorViewModel.NO_TEMPLATE,
                builtIn = BuiltInTemplate.of(args?.getString(ARG_BUILT_IN)),
            )
            Editor(
                container = container,
                request = request,
                appRequest = AlarmRequest.fromText(args?.getString(ARG_REQUEST)),
                onClose = { navController.popBackStack() },
            )
        }
        composable(ROUTE_WORLD_CLOCK) {
            WorldClockScreen(
                repository = container.settingsRepository,
                onOpenSettings = { navController.navigate(ROUTE_SETTINGS) },
            )
        }
        composable(ROUTE_STOPWATCH) {
            StopwatchScreen(
                repository = container.settingsRepository,
                onOpenSettings = { navController.navigate(ROUTE_STOPWATCH_SETTINGS) },
            )
        }
        composable(ROUTE_GAMES) {
            GamesScreen(
                repository = container.settingsRepository,
                onOpenGame = { game -> navController.navigate("games/${game.name}") },
                onClose = { navController.popBackStack() },
            )
        }
        composable(ROUTE_GAME, arguments = listOf(navArgument(ARG_GAME) { type = NavType.StringType })) { entry ->
            val game = MiniGame.entries.firstOrNull { it.name == entry.arguments?.getString(ARG_GAME) } ?: MiniGame.SUN_HOPPER
            GameScreen(game = game, repository = container.settingsRepository, onClose = { navController.popBackStack() })
        }
        composable(ROUTE_STOPWATCH_SETTINGS) {
            StopwatchSettingsScreen(
                repository = container.settingsRepository,
                onClose = { navController.popBackStack() },
            )
        }
        composable(ROUTE_TIMER) {
            LifecycleResumeEffect(Unit) {
                container.alarmRunStore.setTimerScreenVisible(true)
                onPauseOrDispose { container.alarmRunStore.setTimerScreenVisible(false) }
            }
            TimerScreen(
                repository = container.settingsRepository,
                onOpenSettings = { navController.navigate(ROUTE_TIMER_SETTINGS) },
            )
        }
        composable(ROUTE_CLOCK_WIDGET_SETTINGS) {
            ClockWidgetSettingsScreen(
                repository = container.settingsRepository,
                onClose = { navController.popBackStack() },
            )
        }
        composable(ROUTE_TIMER_SETTINGS) {
            TimerSettingsScreen(
                repository = container.settingsRepository,
                onClose = { navController.popBackStack() },
            )
        }
        composable(
            ROUTE_SETTINGS_PATTERN,
            arguments = listOf(
                navArgument(ARG_SETTINGS_PAGE) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) { entry ->
            SettingsScreen(
                repository = container.settingsRepository,
                backup = container.backupTransfer,
                autoExporter = container.autoExporter,
                onOpenTimerSettings = { navController.navigate(ROUTE_TIMER_SETTINGS) },
                onOpenStopwatchSettings = { navController.navigate(ROUTE_STOPWATCH_SETTINGS) },
                onOpenGames = { navController.navigate(ROUTE_GAMES) },
                onStartTutorial = onStartTutorial,
                onOpenClockWidgetSettings = { navController.navigate(ROUTE_CLOCK_WIDGET_SETTINGS) },
                onClose = { navController.popBackStack() },
                readRemoteLog = { container.remoteCommandExecutor.log() },
                initialPage = SettingsPage.fromKey(entry.arguments?.getString(ARG_SETTINGS_PAGE)),
            )
        }
    }
}

private fun NavHostController.openBackupPage() = navigate("$ROUTE_SETTINGS?$ARG_SETTINGS_PAGE=${SettingsPage.BACKUP.key}")

/** The route of the editor screen for [EditorRequest]. */
private fun EditorRequest.route(): String =
    "editor/$alarmId?$ARG_COPY=$isCopy&$ARG_TEMPLATE=$templateId" + builtIn?.let { "&$ARG_BUILT_IN=${it.name}" }.orEmpty()

/**
 * The editor for [request], as a screen of its own or in the pane beside the list.
 *
 * @param appRequest A new alarm as another app asked for it.
 * @param onViewModel Gets the view model of the editor, such as to ask it about unsaved changes.
 */
@Composable
private fun Editor(
    container: AppContainer,
    request: EditorRequest,
    appRequest: AlarmRequest?,
    onClose: () -> Unit,
    onViewModel: (AlarmEditorViewModel) -> Unit = {},
) {
    val resources = LocalResources.current
    val editor = viewModel {
        AlarmEditorViewModel(
            alarmId = request.alarmId,
            repository = container.alarmRepository,
            controller = container.alarmController,
            isCopy = request.isCopy,
            // A built-in template starts like a request, as a finished alarm at the current time, named after the
            // template like an own one.
            request = appRequest?.toAlarm()
                ?: request.builtIn?.let {
                    it.alarm(LocalTime.now().truncatedTo(ChronoUnit.MINUTES)).copy(name = resources.getString(it.label))
                },
            templateId = request.templateId,
            templates = container.templateRepository,
            // Another app always asks with a time, which the editor keeps.
            hasRequestedTime = appRequest != null,
            copyName = { name ->
                if (name.isEmpty()) {
                    resources.getString(R.string.alarm_copy_name_unnamed)
                } else {
                    resources.getString(R.string.alarm_copy_name, name)
                }
            },
        )
    }
    onViewModel(editor)
    AlarmEditorScreen(
        viewModel = editor,
        settingsRepository = container.settingsRepository,
        onClose = onClose,
    )
}
