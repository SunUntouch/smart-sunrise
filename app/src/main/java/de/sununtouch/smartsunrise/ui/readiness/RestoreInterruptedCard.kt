package de.sununtouch.smartsunrise.ui.readiness

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.backup.RestoreMark

/**
 * Tells that restoring a backup was cut off by the end of the app (smart-sunrise#173), until the user confirms it or
 * restores one completely.
 *
 * @param onOpenBackup Opens the backup page of the settings.
 */
@Composable
fun RestoreInterruptedCard(restoreMark: RestoreMark, onOpenBackup: () -> Unit, modifier: Modifier = Modifier) {
    val isInterrupted by restoreMark.isInterrupted.collectAsStateWithLifecycle()
    if (!isInterrupted) return
    RestoreInterruptedCardContent(onOpenBackup, onConfirm = restoreMark::close, modifier)
}

/** The card without the storage behind it, so that it can be shown in a test. */
@Composable
fun RestoreInterruptedCardContent(onOpenBackup: () -> Unit, onConfirm: () -> Unit, modifier: Modifier = Modifier) {
    DamageCard(
        title = stringResource(R.string.restore_interrupted_title),
        text = stringResource(R.string.restore_interrupted_text),
        openLabel = stringResource(R.string.settings_reset_open_backup),
        onOpen = onOpenBackup,
        onConfirm = onConfirm,
        modifier = modifier,
    )
}
