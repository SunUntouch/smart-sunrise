package de.sununtouch.smartsunrise.ui.readiness

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.data.SettingsRepository
import de.sununtouch.smartsunrise.ui.theme.AppTheme
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * Tells that the settings file was damaged and replaced by the defaults (smart-sunrise#75), until the user confirms it.
 * Restoring a backup leaves the card in place, as the mark is not part of a backup.
 *
 * @param onOpenBackup Opens the backup page of the settings.
 */
@Composable
fun SettingsResetCard(settingsRepository: SettingsRepository, onOpenBackup: () -> Unit, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    // Unreadable settings only hide the card; the screens that need them deal with that themselves.
    val isResetFlow = remember(settingsRepository) {
        settingsRepository.settings
            .map { it.settingsReset }
            .catch { if (it is IOException) emit(false) else throw it }
    }
    val isReset by isResetFlow.collectAsStateWithLifecycle(initialValue = false)
    SettingsResetCardContent(
        isReset = isReset,
        onOpenBackup = onOpenBackup,
        onConfirm = {
            scope.launch { settingsRepository.clearSettingsReset() }
        },
        modifier = modifier,
    )
}

/**
 * The card without the repository behind it, so that it can be shown in a test: nothing unless [isReset].
 *
 * @param onConfirm Hides the card for good.
 */
@Composable
fun SettingsResetCardContent(
    isReset: Boolean,
    onOpenBackup: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!isReset) return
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
            Text(
                stringResource(R.string.settings_reset_title),
                style = AppTheme.type.titleMedium,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
        }
        Text(stringResource(R.string.settings_reset_text), style = AppTheme.type.body, color = scheme.onSurfaceVariant)
        // Wraps the buttons below each other with a large font instead of squeezing them.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            itemVerticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            TextButton(onClick = onConfirm) { Text(stringResource(R.string.settings_reset_confirm)) }
            FilledTonalButton(onClick = onOpenBackup) { Text(stringResource(R.string.settings_reset_open_backup)) }
        }
    }
}

private val HEADER_ICON_SIZE = 40.dp
