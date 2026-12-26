package de.sununtouch.smartsunrise.ui.screenshot

import de.sununtouch.smartsunrise.domain.HeroAlarm
import de.sununtouch.smartsunrise.domain.heroAlarm
import android.app.Application
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.AlarmLock
import de.sununtouch.smartsunrise.domain.AlarmSort
import de.sununtouch.smartsunrise.domain.RunStatus
import de.sununtouch.smartsunrise.domain.RunStatusKind
import de.sununtouch.smartsunrise.domain.RunningAlarm
import de.sununtouch.smartsunrise.domain.ExtendedEffects
import de.sununtouch.smartsunrise.domain.Landscape
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.SunriseEffect
import de.sununtouch.smartsunrise.ui.common.AppNavigationBar
import de.sununtouch.smartsunrise.ui.common.AppNavigationRail
import de.sununtouch.smartsunrise.ui.common.NavigationEntry
import de.sununtouch.smartsunrise.ui.common.isNavigationRail
import de.sununtouch.smartsunrise.ui.list.AddAlarmButton
import de.sununtouch.smartsunrise.ui.list.AddMenuState
import de.sununtouch.smartsunrise.ui.list.AlarmOverview
import de.sununtouch.smartsunrise.ui.list.ChooseAlarmHint
import de.sununtouch.smartsunrise.ui.list.OverviewActions
import de.sununtouch.smartsunrise.ui.list.RunningAlarmBanner
import de.sununtouch.smartsunrise.ui.list.rememberOverviewLayout
import de.sununtouch.smartsunrise.ui.readiness.SetupCardContent
import de.sununtouch.smartsunrise.ui.readiness.SetupStep
import de.sununtouch.smartsunrise.ui.readiness.SetupStepKind
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import de.sununtouch.smartsunrise.ui.readiness.AlarmLossCardContent
import de.sununtouch.smartsunrise.ui.readiness.RestoreInterruptedCardContent
import de.sununtouch.smartsunrise.ui.readiness.TemplateLossCardContent
import de.sununtouch.smartsunrise.ui.theme.AppDimens
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The overview of the redesign (#53) in the screenshot matrix, in German like the draft: the normal state, the empty
 * one, the first start with the setup card, and a ringing alarm. The menus open in popups, which the capture does not
 * include; they are checked on the emulator.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OverviewScreenshotTest(variant: ScreenshotVariant) {

    @get:Rule
    val rule = ScreenshotRule(variant, locale = "de")

    private val now = Instant.now()
    private val weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)

    /** The [time] in [days] days, so that the hero shows the time of the card. */
    private fun at(time: LocalTime, days: Long): Instant =
        LocalDate.now().plusDays(days).atTime(time).atZone(ZoneId.systemDefault()).toInstant()

    private val alarms = listOf(
        Alarm(
            id = 1, name = "Arbeit", time = LocalTime.of(6, 30), repeatDays = weekdays, enabled = true,
            screenLight = ScreenLight(leadMinutes = 30),
            plannedWakeAt = at(LocalTime.of(6, 30), days = 1),
        ),
        Alarm(
            id = 2, name = "Wochenende", time = LocalTime.of(8, 30), repeatDays = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY),
            enabled = true,
            screenLight = ScreenLight(
                leadMinutes = 20, startColor = 0xFFFF9A3C.toInt(), endColor = 0xFFFFE7A8.toInt(), effect = SunriseEffect.PLASMA,
            ),
            plannedWakeAt = at(LocalTime.of(8, 30), days = 2),
        ),
        Alarm(
            id = 3, name = "Zug nach Hamburg", time = LocalTime.of(5, 10), enabled = true, lock = AlarmLock.FULL,
            screenLight = ScreenLight(
                leadMinutes = 45, startColor = 0xFFB8368F.toInt(), endColor = 0xFF5FA0FF.toInt(), effect = SunriseEffect.MANDELBROT,
            ),
            plannedWakeAt = at(LocalTime.of(5, 10), days = 3),
        ),
        Alarm(id = 4, name = "Mittagsschlaf", time = LocalTime.of(13, 15), repeatDays = weekdays, screenLight = ScreenLight(enabled = false)),
    )

    @Test
    fun normal() {
        rule.capture("overview-normal", settleMillis = SETTLE) { Overview(alarms, next = alarms[0]) }
    }

    @Test
    fun plasma() {
        rule.capture("overview-plasma", settleMillis = SETTLE) { Overview(alarms, next = alarms[1]) }
    }

    @Test
    fun cloudyGradient() {
        val alarm = alarms[0].copy(screenLight = ScreenLight(effect = SunriseEffect.GRADIENT_EXTENDED))
        rule.capture("overview-cloudy-gradient", settleMillis = SETTLE) { Overview(listOf(alarm) + alarms.drop(1), next = alarm) }
    }

    @Test
    fun landscape() {
        val light = ScreenLight(extendedEffects = ExtendedEffects(sunLandscape = Landscape.SEA))
        val alarm = alarms[0].copy(screenLight = light)
        rule.capture("overview-landscape", settleMillis = SETTLE) { Overview(listOf(alarm) + alarms.drop(1), next = alarm) }
    }

    @Test
    fun fractal() {
        rule.capture("overview-fractal", settleMillis = SETTLE) { Overview(alarms, next = alarms[2]) }
    }

    @Test
    fun empty() {
        rule.capture("overview-empty", settleMillis = SETTLE) { Overview(emptyList(), next = null) }
    }

    @Test
    fun firstStart() {
        val steps = listOf(
            SetupStep(SetupStepKind.NOTIFICATIONS, isDone = false),
            SetupStep(SetupStepKind.EXACT_ALARMS, isDone = false),
            SetupStep(SetupStepKind.FULL_SCREEN, isDone = true),
            SetupStep(SetupStepKind.AUTOSTART, isDone = true),
            SetupStep(SetupStepKind.BATTERY, isDone = false),
        )
        rule.capture("overview-firststart", settleMillis = SETTLE) {
            Overview(alarms.take(1), next = alarms[0]) {
                SetupCardContent(steps, onFix = {}, onMarkVendorHintDone = {}, modifier = Modifier.padding(bottom = AppDimens.cardSpacing))
            }
        }
    }

    @Test
    fun ringing() {
        val running = RunningAlarm(1, "Arbeit", RunStatus.of(RunStatusKind.RINGING, now, canSnooze = true), needsTask = false)
        rule.capture("overview-ringing", settleMillis = SETTLE) {
            Overview(alarms, next = null, hero = heroAlarm(alarms, running)) {
                RunningAlarmBanner(running, onStop = {}, onSnooze = {}, onEndLight = {}, modifier = Modifier.padding(bottom = AppDimens.cardSpacing))
            }
        }
    }

    @Test
    fun alarmsLost() {
        rule.capture("overview-alarmslost", settleMillis = SETTLE) {
            Overview(emptyList(), next = null) {
                AlarmLossCardContent(hasBackup = true, onOpenBackup = {}, onConfirm = {}, modifier = Modifier.padding(bottom = AppDimens.cardSpacing))
            }
        }
    }

    @Test
    fun templatesLost() {
        rule.capture("overview-templateslost", settleMillis = SETTLE) {
            Overview(alarms, next = alarms[0]) {
                TemplateLossCardContent(hasBackup = true, onOpenBackup = {}, onConfirm = {}, modifier = Modifier.padding(bottom = AppDimens.cardSpacing))
            }
        }
    }

    @Test
    fun restoreInterrupted() {
        rule.capture("overview-restoreinterrupted", settleMillis = SETTLE) {
            Overview(alarms, next = alarms[0]) {
                RestoreInterruptedCardContent(onOpenBackup = {}, onConfirm = {}, modifier = Modifier.padding(bottom = AppDimens.cardSpacing))
            }
        }
    }

    /** The overview in the frame of the app: the navigation bar below on a phone, the rail with the add button else. */
    @Composable
    private fun Overview(
        alarms: List<Alarm>,
        next: Alarm?,
        hero: HeroAlarm? = next?.let { HeroAlarm(it, it.plannedWakeAt!!, isRinging = false) },
        banners: @Composable () -> Unit = {},
    ) {
        val entries = listOf(
            NavigationEntry(stringResource(R.string.nav_alarms), R.drawable.ic_alarm, R.drawable.ic_alarm_filled, R.drawable.ic_alarm_filled_detail, true) {},
            NavigationEntry(stringResource(R.string.nav_world_clock), R.drawable.ic_world, R.drawable.ic_world_filled, R.drawable.ic_world_filled_detail, false) {},
            NavigationEntry(stringResource(R.string.nav_stopwatch), R.drawable.ic_stopwatch, R.drawable.ic_stopwatch_filled, R.drawable.ic_stopwatch_filled_detail, false) {},
            NavigationEntry(stringResource(R.string.nav_timer), R.drawable.ic_timer, R.drawable.ic_timer_filled, null, false) {},
        )
        val rail = isNavigationRail()
        val actions = remember {
            OverviewActions(
                onOpenAlarm = {}, onEnabledChange = { _, _ -> }, onLockChange = { _, _ -> }, onDuplicate = {},
                onSaveTemplate = {}, onDelete = {}, onAddEmpty = {}, onAddFromTemplate = {}, onAddFromBuiltIn = {},
                onDeleteTemplate = {}, onSortChange = {}, onOpenSettings = {},
            )
        }
        Row(Modifier.fillMaxSize()) {
            if (rail) AppNavigationRail(entries, header = { AddAlarmButton(onClick = {}) })
            Scaffold(Modifier.weight(1f), bottomBar = { if (!rail) AppNavigationBar(entries) }) { padding ->
                Row(Modifier.padding(bottom = padding.calculateBottomPadding())) {
                    AlarmOverview(
                        alarms = alarms,
                        hero = hero,
                        templates = emptyList(),
                        sort = AlarmSort(),
                        layout = rememberOverviewLayout(),
                        isRail = rail,
                        newestAlarmId = null,
                        addMenu = remember { AddMenuState() },
                        snackbarHostState = remember { SnackbarHostState() },
                        actions = actions,
                        banners = banners,
                        editorPane = { ChooseAlarmHint() },
                        animated = false,
                    )
                }
            }
        }
    }

    companion object {
        private const val SETTLE = 1500L

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants() = ScreenshotVariant.matrix()
    }
}
