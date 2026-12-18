package de.sununtouch.smartsunrise.ui.settings

import android.content.Context
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.data.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.LocalDate

/**
 * The export of the log to a place of the user's choice, as a function that opens the file picker. It must be called
 * at a place of the composition that stays the same while the picker is open, also when a rotation switches between
 * one and two panes, as the result goes to the launcher registered at that place.
 */
@Composable
internal fun rememberLogExport(): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) {
            scope.launch {
                val isSaved = withContext(Dispatchers.IO) { writeLog(context, uri) }
                val message = if (isSaved) R.string.settings_log_saved else R.string.settings_log_failed
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
        }
    }
    return { export.launch("smart-sunrise-log-${LocalDate.now()}.txt") }
}

/**
 * Turns the log on or off and saves it, for finding out what went wrong.
 *
 * @param onExport Opens the file picker, see [rememberLogExport].
 */
@Composable
internal fun LogSettings(isEnabled: Boolean, onEnabledChange: (Boolean) -> Unit, onExport: () -> Unit) {
    SettingsGroup {
        SettingsSwitchRow(
            title = stringResource(R.string.settings_log_enabled),
            summary = stringResource(R.string.settings_log_hint),
            checked = isEnabled,
            onCheckedChange = onEnabledChange,
        )
        SettingsRow(title = stringResource(R.string.settings_log_export), onClick = onExport)
    }
}

/** Starts with what a log says nothing about by itself: which version ran on which phone. */
private fun writeLog(context: Context, uri: Uri): Boolean = try {
    val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName
    val header = "Smart Sunrise $version, ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}\n\n"
    val stream = context.contentResolver.openOutputStream(uri)
    stream?.bufferedWriter()?.use { it.write(header + AppLog.read()) }
    stream != null
} catch (e: IOException) {
    AppLog.w("LogSettings", "Could not save the log", e)
    false
} catch (e: SecurityException) {
    AppLog.w("LogSettings", "Could not save the log", e)
    false
}
