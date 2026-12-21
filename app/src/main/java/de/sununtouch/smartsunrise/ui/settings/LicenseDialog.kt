package de.sununtouch.smartsunrise.ui.settings

import androidx.annotation.RawRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.ui.common.TopBarTitle
import de.sununtouch.smartsunrise.ui.theme.AppTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A license whose full text comes with the app. All of them ask for that, and a link would need a browser and the
 * internet.
 *
 * @property title The name of the license, which is the same in every language.
 */
internal enum class BundledLicense(val title: String, @param:RawRes val text: Int) {
    /** The license of the app itself, a copy of `LICENSE`. */
    GPL("GNU General Public License 3.0", R.raw.license_gpl_3),

    /** Material Icons, Android Jetpack, Kotlin and the other libraries. */
    APACHE("Apache License 2.0", R.raw.license_apache_2),

    /** Protocol Buffers, which DataStore contains. */
    PROTOBUF("BSD 3-Clause License (Protocol Buffers)", R.raw.license_protobuf),

    /** The noise hash of the light play, taken from webgl-noise by Stefan Gustavson and Ashima Arts. */
    WEBGL_NOISE("MIT License (webgl-noise)", R.raw.license_mit_webgl_noise),
}

/**
 * The paragraphs of a license text. The files break their lines at a fixed width, which would leave ragged lines on a
 * narrow screen, so the lines of a paragraph are joined. Each point of a list stays a paragraph of its own.
 */
internal fun licenseParagraphs(text: String): List<String> = text
    .split(Regex("""\r?\n\s*\n|\n(?=\s*\* )"""))
    .map { paragraph -> paragraph.lines().joinToString(" ") { it.trim() }.trim() }
    .filter { it.isNotEmpty() }

/** The full text of [license] on the whole screen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LicenseDialog(license: BundledLicense, onDismiss: () -> Unit) {
    val resources = LocalResources.current
    val paragraphs by produceState(emptyList<String>(), license) {
        value = withContext(Dispatchers.IO) {
            licenseParagraphs(resources.openRawResource(license.text).bufferedReader().use { it.readText() })
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { TopBarTitle(license.title, style = AppTheme.type.titleLarge) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.action_close))
                        }
                    },
                )
            },
            modifier = Modifier.fillMaxSize(),
        ) { padding ->
            SelectionContainer(Modifier.padding(padding)) {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(paragraphs) { Text(it, style = AppTheme.type.body) }
                }
            }
        }
    }
}
