package de.sununtouch.smartsunrise.ui.readiness

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.data.DatabaseLoss

/**
 * Tells that the templates were lost with a damaged database (smart-sunrise#187), until the user confirms it or restores
 * templates.
 *
 * @param findBackup Gives the address of the newest daily backup, or null if there is none.
 * @param onOpenBackup Opens the backup page, with that file if there is one.
 */
@Composable
fun TemplateLossCard(
    templateLoss: DatabaseLoss,
    findBackup: suspend () -> String?,
    onOpenBackup: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    WhileLossOpen(templateLoss, findBackup) { backup ->
        TemplateLossCardContent(
            hasBackup = backup != null,
            onOpenBackup = { onOpenBackup(backup) },
            onConfirm = templateLoss::close,
            modifier = modifier,
        )
    }
}

/** The card without the storage behind it, so that it can be shown in a test. See [AlarmLossCardContent]. */
@Composable
fun TemplateLossCardContent(hasBackup: Boolean, onOpenBackup: () -> Unit, onConfirm: () -> Unit, modifier: Modifier = Modifier) {
    DamageCard(
        title = stringResource(R.string.template_loss_title),
        // Holds beside the card about lost alarms as well, as one event can damage both files.
        text = stringResource(R.string.template_loss_text),
        openLabel = stringResource(if (hasBackup) R.string.alarm_loss_open_last_backup else R.string.settings_reset_open_backup),
        onOpen = onOpenBackup,
        onConfirm = onConfirm,
        modifier = modifier,
    )
}
