package de.sununtouch.smartsunrise.ui.readiness

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.data.AlarmLoss
import de.sununtouch.smartsunrise.data.AppLog
import java.io.IOException

/**
 * Tells that all alarms were lost with a damaged database (smart-sunrise#151), until the user confirms it or restores
 * alarms.
 *
 * @param findBackup Gives the address of the newest daily backup with alarms, or null if there is none.
 * @param onOpenBackup Opens the backup page, with that file if there is one.
 */
@Composable
fun AlarmLossCard(
    alarmLoss: AlarmLoss,
    findBackup: suspend () -> String?,
    onOpenBackup: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isOpen by alarmLoss.isOpen.collectAsStateWithLifecycle()
    if (!isOpen) return
    val currentFindBackup by rememberUpdatedState(findBackup)
    val backup by produceState<String?>(null) {
        value = try {
            currentFindBackup()
        } catch (e: IOException) {
            // The backup page still offers to choose a file by hand.
            AppLog.w("AlarmLossCard", "Could not look for the last backup", e)
            null
        }
    }
    AlarmLossCardContent(
        hasBackup = backup != null,
        onOpenBackup = { onOpenBackup(backup) },
        onConfirm = alarmLoss::close,
        modifier = modifier,
    )
}

/**
 * The card without the storage behind it, so that it can be shown in a test.
 *
 * @param hasBackup Whether there is a daily backup to look at right away.
 */
@Composable
fun AlarmLossCardContent(hasBackup: Boolean, onOpenBackup: () -> Unit, onConfirm: () -> Unit, modifier: Modifier = Modifier) {
    DamageCard(
        title = stringResource(R.string.alarm_loss_title),
        text = stringResource(R.string.alarm_loss_text),
        openLabel = stringResource(if (hasBackup) R.string.alarm_loss_open_last_backup else R.string.settings_reset_open_backup),
        onOpen = onOpenBackup,
        onConfirm = onConfirm,
        modifier = modifier,
    )
}
