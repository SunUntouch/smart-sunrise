package de.sununtouch.smartsunrise.ui.screenshot

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import de.sununtouch.smartsunrise.backup.BackupFile
import de.sununtouch.smartsunrise.backup.BackupOutcome
import de.sununtouch.smartsunrise.backup.BackupReadError
import de.sununtouch.smartsunrise.backup.BackupState
import de.sununtouch.smartsunrise.backup.ImportMode
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.AlarmSound
import de.sununtouch.smartsunrise.domain.AppSettings
import de.sununtouch.smartsunrise.domain.AutoExport
import de.sununtouch.smartsunrise.domain.SettingsPage
import de.sununtouch.smartsunrise.ui.settings.BackupActions
import de.sununtouch.smartsunrise.ui.settings.SettingsLayout
import de.sununtouch.smartsunrise.ui.settings.SettingsNavigation
import org.junit.Assume
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant
import java.time.LocalTime

/**
 * The settings of the redesign (#56) in the screenshot matrix, in German like the draft: the main list, the page
 * "Wecker" and "Über & Lizenzen" on every size (two panes from 600 dp on), and the other pages on the phone.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsScreenshotTest(private val variant: ScreenshotVariant) {

    @get:Rule
    val rule = ScreenshotRule(variant, locale = "de")

    @Test
    fun main() = capture("settings-main", page = null)

    @Test
    fun alarm() = capture("settings-alarm", SettingsPage.ALARM)

    @Test
    fun about() = capture("settings-about", SettingsPage.ABOUT)

    @Test
    fun appearance() = capturePhone("settings-appearance", SettingsPage.APPEARANCE)

    @Test
    fun notifications() = capturePhone("settings-notifications", SettingsPage.NOTIFICATIONS)

    @Test
    fun external() = capturePhone("settings-external", SettingsPage.EXTERNAL_REQUESTS)

    @Test
    fun clocks() = capturePhone("settings-clocks", SettingsPage.CLOCKS_AND_WIDGETS)

    @Test
    fun system() = capturePhone("settings-system", SettingsPage.SYSTEM)

    @Test
    fun backup() = capture("settings-backup", SettingsPage.BACKUP)

    @Test
    fun backupDaily() = captureDaily("settings-backup-daily", hasFailed = false)

    @Test
    fun backupDailyFailed() = captureDaily("settings-backup-daily-failed", hasFailed = true)

    private fun captureDaily(name: String, hasFailed: Boolean) {
        val savedAt = Instant.parse("2026-12-17T09:50:00Z")
        val autoExport = AutoExport("content://tree", "Smart Sunrise", savedAt, failedSince = savedAt.takeIf { hasFailed })
        rule.capture(name) { Layout(SettingsPage.BACKUP, settings = AppSettings(autoExport = autoExport)) }
    }

    /** The choice for a file that was read. Every hint shows once replacing is chosen. */
    @Test
    fun backupImport() = captureDialog("settings-backup-import", BackupState.Choosing(backupFile(alarms = 3), ownAlarmCount = 4))

    @Test
    fun backupReplace() = captureDialog("settings-backup-replace", BackupState.Choosing(backupFile(alarms = 3), ownAlarmCount = 4)) {
        rule.compose.onNodeWithText("Alles ersetzen").performScrollTo().performClick()
    }

    /** After a loss of the templates, whose hints about alarms do not show. */
    @Test
    fun backupTemplates() = captureDialog(
        "settings-backup-templates",
        BackupState.Choosing(backupFile(alarms = 3).copy(passedAlarms = 1), ownAlarmCount = 4, suggestedMode = ImportMode.TEMPLATES),
    )

    /** The end of the longest choice, where every option must be in reach also with a large font. */
    @Test
    fun backupImportEnd() = captureDialog("settings-backup-import-end", BackupState.Choosing(backupFile(alarms = 3), ownAlarmCount = 4)) {
        rule.compose.onNodeWithText("Alles ersetzen").performScrollTo()
    }

    @Test
    fun backupTemplatesDone() =
        captureDialog("settings-backup-templates-done", BackupState.Finished(BackupOutcome.TemplatesImported(added = 2, known = 1)))

    /** The file without alarms, which would leave the phone without any. */
    @Test
    fun backupReplaceWithNothing() =
        captureDialog("settings-backup-replace-empty", BackupState.Choosing(backupFile(alarms = 0), ownAlarmCount = 4)) {
            rule.compose.onNodeWithText("Alles ersetzen").performScrollTo().performClick()
        }

    /** A damaged file of some days ago, with everything the dialog can tell about its alarms. */
    @Test
    fun backupDamaged() {
        val damaged = backupFile(alarms = 3).copy(unreadableAlarms = 1, lostEntries = 2, passedAlarms = 1)
        captureDialog("settings-backup-damaged", BackupState.Choosing(damaged, ownAlarmCount = 4))
    }

    @Test
    fun backupOutcome() =
        captureDialog("settings-backup-failed", BackupState.Finished(BackupOutcome.NotReadable(BackupReadError.NEWER_VERSION)))

    private fun backupFile(alarms: Int) = BackupFile(
        createdAt = Instant.parse("2026-12-17T09:50:00Z"),
        appVersion = "1.0.0",
        alarms = List(alarms) { Alarm(time = LocalTime.of(7, it), sound = AlarmSound(uri = "content://media/external/audio/media/31")) },
        templates = listOf(Alarm(time = LocalTime.of(7, 0))),
        settings = mapOf("timer_sound" to "content://media/external/audio/media/31"),
        games = emptyMap(),
    )

    private fun captureDialog(name: String, state: BackupState, beforeCapture: () -> Unit = {}) {
        rule.captureDialog(name, beforeCapture) { Layout(SettingsPage.BACKUP, state) }
    }

    /**
     * The settings at 600 dp, as on an unfolded foldable or in a split screen: two panes at 100 %, one pane at 200 %, where
     * two would leave the page too little room. Drawn on the tablet, in a window that claims to be 600 dp wide.
     */
    @Test
    fun narrowTwoPane() {
        Assume.assumeTrue(variant.device == ScreenshotDevice.TABLET)
        rule.capture("settings-alarm-600") {
            val density = LocalDensity.current
            val window = LocalWindowInfo.current
            val narrow = remember(window, density) {
                object : WindowInfo by window {
                    override val containerSize: IntSize
                        get() = with(density) { IntSize(NARROW_WIDTH.roundToPx(), window.containerSize.height) }
                }
            }
            CompositionLocalProvider(LocalWindowInfo provides narrow) {
                Box(Modifier.requiredWidth(NARROW_WIDTH).fillMaxHeight()) { Layout(SettingsPage.ALARM) }
            }
        }
    }

    /** The pages without a drawing of their own only on the phone, which is where they differ. */
    private fun capturePhone(name: String, page: SettingsPage) {
        Assume.assumeTrue(variant.device == ScreenshotDevice.PHONE_PORTRAIT)
        capture(name, page)
    }

    private fun capture(name: String, page: SettingsPage?) {
        rule.capture(name) { Layout(page) }
    }

    @Composable
    private fun Layout(page: SettingsPage?, backup: BackupState = BackupState.Idle, settings: AppSettings = AppSettings()) {
        SettingsLayout(
            settings = settings,
            page = page,
            onPageChange = {},
            save = {},
            navigation = SettingsNavigation(),
            onClose = {},
            backup = BackupActions(state = backup),
        )
    }

    companion object {
        private val NARROW_WIDTH = 600.dp

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants() = ScreenshotVariant.matrix()
    }
}
