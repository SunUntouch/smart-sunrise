package de.sununtouch.smartsunrise.ui.settings

import android.content.ActivityNotFoundException
import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.ui.theme.AppTheme

private const val GITHUB_URL = "https://github.com/SunUntouch"
private const val RELEASES_URL = "https://github.com/SunUntouch/smart-sunrise/releases/latest"
private const val LIBERAPAY_URL = "https://liberapay.com/SunUntouch"
private const val WEBGL_NOISE_URL = "https://github.com/stegu/webgl-noise"
private const val GEONAMES_URL = "https://www.geonames.org"
private const val CC_BY_URL = "https://creativecommons.org/licenses/by/4.0/"
private const val NATURAL_EARTH_URL = "https://www.naturalearthdata.com"
private const val TIME_ZONES_URL = "https://www.iana.org/time-zones"
private const val MATERIAL_ICONS_URL = "https://github.com/google/material-design-icons"

/** A recording that comes with the app. None of them requires this credit, but their authors deserve it. */
private class Recording(@param:StringRes val title: Int, val author: String, val url: String)

private val RECORDINGS = listOf(
    Recording(
        R.string.alarm_sound_forest,
        "Evillan",
        "https://commons.wikimedia.org/wiki/File:Waidachswald_Oberschefflenz_Abend_20250616_2005.ogg",
    ),
    Recording(R.string.alarm_sound_sparrows, "Joseph Sardin", "https://commons.wikimedia.org/wiki/File:R%C3%A9veil_des_oiseaux.ogg"),
    Recording(
        R.string.alarm_sound_sea_waves,
        "Denis Chardonnet",
        "https://lasonotheque.org/detail-0267-mer-vagues-moyennes-et-mouettes.html",
    ),
)

private val ICON_SIZE = 56.dp
private val ICON_CORNER = 16.dp

/**
 * Who made the app, which version it is, and what it builds on, as a page of its own and aligned at the start (EI3,
 * ST7). The donation link stands at the end, so that it does not push itself forward.
 *
 * @param onOpenGames Five quick taps on the app icon open the small games, a secret that nothing points to.
 */
@Composable
internal fun AboutPage(onOpenGames: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val version = remember(context) {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }
    val installSource = remember(context) { context.installSource() }
    val open = { url: String ->
        // A phone without any browser must not take the app down.
        try {
            uriHandler.openUri(url)
        } catch (_: IllegalArgumentException) {
        } catch (_: ActivityNotFoundException) {
        }
    }
    var shownLicense by rememberSaveable { mutableStateOf<BundledLicense?>(null) }
    shownLicense?.let { license -> LicenseDialog(license, onDismiss = { shownLicense = null }) }

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(PAGE_PADDING),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(4.dp),
        ) {
            AppIcon(onSecret = onOpenGames)
            Column {
                Text(stringResource(R.string.app_name), style = AppTheme.type.titleLarge)
                Text(
                    text = stringResource(R.string.about_version, version),
                    style = AppTheme.type.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        AboutLine(stringResource(R.string.about_description))
        AboutLine(stringResource(R.string.about_privacy), color = MaterialTheme.colorScheme.onSurfaceVariant)

        SettingsSection(stringResource(R.string.about_updates))
        UpdateHint(installSource) { open(RELEASES_URL) }

        SettingsSection(stringResource(R.string.about_source_code))
        LinkLine(stringResource(R.string.about_github)) { open(GITHUB_URL) }
        AboutLine(stringResource(R.string.about_licenses))
        LinkLine(BundledLicense.GPL.title) { shownLicense = BundledLicense.GPL }

        SettingsSection(stringResource(R.string.about_components))
        AboutLine(stringResource(R.string.about_icons))
        AboutLine(stringResource(R.string.about_libraries))
        Column {
            LinkLine("Material Icons") { open(MATERIAL_ICONS_URL) }
            LinkLine(BundledLicense.APACHE.title) { shownLicense = BundledLicense.APACHE }
            LinkLine(BundledLicense.PROTOBUF.title) { shownLicense = BundledLicense.PROTOBUF }
        }
        AboutLine(stringResource(R.string.about_noise))
        Column {
            LinkLine("webgl-noise") { open(WEBGL_NOISE_URL) }
            LinkLine(BundledLicense.WEBGL_NOISE.title) { shownLicense = BundledLicense.WEBGL_NOISE }
        }

        SettingsSection(stringResource(R.string.about_recordings))
        // Without a gap between them, as each link already has its own touch height.
        Column {
            RECORDINGS.forEach { recording ->
                LinkLine("${stringResource(recording.title)} · ${recording.author}") { open(recording.url) }
            }
        }

        SettingsSection(stringResource(R.string.about_maps))
        AboutLine(stringResource(R.string.about_maps_text))
        // GeoNames asks for credit, a link to the license and a note of the changes, as CC BY 4.0 requires.
        AboutLine(stringResource(R.string.about_maps_changes), color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(
            itemVerticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = LOOSE_LINE_PADDING),
        ) {
            val separator = ", "
            Link("GeoNames") { open(GEONAMES_URL) }
            Text(separator, style = AppTheme.type.body)
            Link("CC BY 4.0") { open(CC_BY_URL) }
            Text(separator, style = AppTheme.type.body)
            Link("Natural Earth") { open(NATURAL_EARTH_URL) }
            Text(separator, style = AppTheme.type.body)
            Link("IANA") { open(TIME_ZONES_URL) }
        }

        SettingsSection(stringResource(R.string.about_support))
        AboutLine(stringResource(R.string.about_support_text))
        LinkLine(stringResource(R.string.about_liberapay)) { open(LIBERAPAY_URL) }
    }
}

/**
 * Where new versions come from. The app has no internet access and cannot look for them itself: an installation by hand
 * gets a link to the releases in the browser and a tip, a store only its name.
 */
@Composable
private fun UpdateHint(source: InstallSource, onOpenReleases: () -> Unit) {
    when (source) {
        InstallSource.F_DROID -> AboutLine(stringResource(R.string.about_updates_fdroid))
        InstallSource.PLAY -> AboutLine(stringResource(R.string.about_updates_play))
        InstallSource.OBTAINIUM -> AboutLine(stringResource(R.string.about_updates_obtainium))
        InstallSource.BY_HAND -> {
            LinkLine(stringResource(R.string.about_updates_look), onOpenReleases)
            AboutLine(stringResource(R.string.about_updates_tip), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A link on a line of its own, set in like the running text. */
@Composable
private fun LinkLine(text: String, onClick: () -> Unit) {
    Link(text, modifier = Modifier.padding(horizontal = LOOSE_LINE_PADDING), onClick = onClick)
}

/**
 * A link in the theme color, underlined as in the draft, with a touch area of at least 48 dp around the text. The
 * caller opens the address, which must not take the app down on a phone without a browser.
 */
@Composable
private fun Link(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .heightIn(min = LINK_MIN_SIZE)
            .widthIn(min = LINK_MIN_SIZE)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Text(
            text = text,
            style = AppTheme.type.body.copy(textDecoration = TextDecoration.Underline),
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

private val LINK_MIN_SIZE = 48.dp

/** A line of running text, set in a little from the edge as in the draft. */
@Composable
private fun AboutLine(text: String, color: Color = Color.Unspecified) {
    Text(
        text = text,
        style = AppTheme.type.body,
        color = color,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = LOOSE_LINE_PADDING),
    )
}

/**
 * The layers of the launcher icon, as an adaptive icon cannot be loaded as a whole. They are made larger
 * than the visible part, which leaves out the outer area that launchers cut off as well.
 */
@Composable
private fun AppIcon(onSecret: () -> Unit) {
    var taps by remember { mutableIntStateOf(0) }
    var lastTap by remember { mutableLongStateOf(0L) }
    val appIconLabel = stringResource(R.string.about_app_icon)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(ICON_SIZE)
            .clip(RoundedCornerShape(ICON_CORNER))
            // Without a ripple, so that the secret stays one. A screen reader names it as the app icon only, as
            // something that can be tapped needs a name, which gives nothing away.
            .semantics { contentDescription = appIconLabel }
            .clickable(interactionSource = null, indication = null) {
                val now = SystemClock.elapsedRealtime()
                taps = if (now - lastTap < SECRET_TAP_GAP_MILLIS) taps + 1 else 1
                lastTap = now
                if (taps >= SECRET_TAPS) {
                    taps = 0
                    onSecret()
                }
            },
    ) {
        val layerModifier = Modifier.requiredSize(ICON_SIZE * ICON_LAYER_SCALE)
        Image(painterResource(R.drawable.ic_launcher_background), contentDescription = null, modifier = layerModifier)
        Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = layerModifier)
    }
}

/** As before: the layers drawn half again as large as the icon, which cuts off what launchers cut off as well. */
private const val ICON_LAYER_SCALE = 1.5f
private const val SECRET_TAPS = 5
private const val SECRET_TAP_GAP_MILLIS = 600L
