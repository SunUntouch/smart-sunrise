package de.sununtouch.smartsunrise.ui.common

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailDefaults
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import de.sununtouch.smartsunrise.ui.theme.AppDimens
import de.sununtouch.smartsunrise.ui.theme.AppTheme

/**
 * A label shrinks down to this size before it would break inside a word (F1). In dp, so that it stays below the
 * 130 % of the label also at a large font scale.
 */
private val LABEL_MIN_SIZE = 8.dp

/**
 * An entry of the navigation (B5).
 *
 * @property icon The outlined icon, shown while the entry is not selected.
 * @property filledIcon The filled body of the icon, shown while the entry is selected.
 * @property filledDetail Details cut out of [filledIcon], such as the hands of a clock, drawn in the color of the pill;
 * null if the filled icon has none.
 */
@Immutable
data class NavigationEntry(
    val label: String,
    @param:DrawableRes val icon: Int,
    @param:DrawableRes val filledIcon: Int,
    @param:DrawableRes val filledDetail: Int?,
    val selected: Boolean,
    val onClick: () -> Unit,
)

/** Whether the window is wide enough for a navigation rail instead of a bar (from 600 dp on, B5). */
@Composable
fun isNavigationRail(): Boolean {
    val width = LocalWindowInfo.current.containerSize.width
    return with(LocalDensity.current) { width.toDp() } >= AppDimens.railMinWidth
}

/**
 * The navigation bar at the bottom (B5): the selected entry has a filled icon on a pill and a label in the full text
 * color; labels grow at most to 130 % and shrink instead of breaking inside a word.
 */
@Composable
fun AppNavigationBar(entries: List<NavigationEntry>, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    NavigationBar(modifier) {
        entries.forEach { entry ->
            NavigationBarItem(
                selected = entry.selected,
                onClick = entry.onClick,
                icon = { EntryIcon(entry) },
                label = { EntryLabel(entry.label) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = scheme.onSecondaryContainer,
                    selectedTextColor = scheme.onSurface,
                    indicatorColor = scheme.secondaryContainer,
                    unselectedIconColor = scheme.onSurfaceVariant,
                    unselectedTextColor = scheme.onSurfaceVariant,
                ),
            )
        }
    }
}

/**
 * The insets the navigation rail keeps free: the system bars and, edge to edge in landscape, the display cutout at the
 * start. The content next to the rail consumes their start side, see `SmartSunriseApp`.
 */
@Composable
fun navigationRailInsets(): WindowInsets = NavigationRailDefaults.windowInsets
    .union(WindowInsets.displayCutout.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical))

/**
 * The navigation rail at the start (B5), for windows from 600 dp on. The entries look like those of
 * [AppNavigationBar]. It scrolls when header and entries do not fit, as in landscape at 200 %.
 *
 * @param header Shown above the entries, such as the button for a new alarm.
 */
@Composable
fun AppNavigationRail(
    entries: List<NavigationEntry>,
    modifier: Modifier = Modifier,
    header: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    NavigationRail(modifier, containerColor = scheme.surface, windowInsets = navigationRailInsets()) {
        Column(
            Modifier.verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(RAIL_ENTRY_SPACING),
        ) {
            header?.let { Column(Modifier.padding(bottom = RAIL_HEADER_SPACING), content = it) }
            RailEntries(entries)
        }
    }
}

/** The entries of the rail. */
@Composable
private fun RailEntries(entries: List<NavigationEntry>) {
    val scheme = MaterialTheme.colorScheme
    entries.forEach { entry ->
        NavigationRailItem(
            selected = entry.selected,
            onClick = entry.onClick,
            icon = { EntryIcon(entry) },
            label = { EntryLabel(entry.label) },
            colors = NavigationRailItemDefaults.colors(
                selectedIconColor = scheme.onSecondaryContainer,
                selectedTextColor = scheme.onSurface,
                indicatorColor = scheme.secondaryContainer,
                unselectedIconColor = scheme.onSurfaceVariant,
                unselectedTextColor = scheme.onSurfaceVariant,
            ),
        )
    }
}

/** The space between the entries of the rail, as in the draft. */
private val RAIL_ENTRY_SPACING = 12.dp

/** The extra space below the header of the rail, as in the draft. */
private val RAIL_HEADER_SPACING = 8.dp

/** The icon of an entry: filled while selected, with its details in the color of the pill. */
@Composable
private fun EntryIcon(entry: NavigationEntry) {
    // Decorative, as the label already names the entry.
    if (!entry.selected) {
        Icon(painterResource(entry.icon), contentDescription = null)
        return
    }
    Box {
        Icon(painterResource(entry.filledIcon), contentDescription = null)
        entry.filledDetail?.let {
            Icon(painterResource(it), contentDescription = null, tint = MaterialTheme.colorScheme.secondaryContainer)
        }
    }
}

/** One line at most 130 % of its size; a word that does not fit makes the label smaller instead of breaking (F1). */
@Composable
private fun EntryLabel(label: String) {
    val style = AppTheme.type.navigationLabel
    val minSize = with(LocalDensity.current) { LABEL_MIN_SIZE.toSp() }
    Text(
        text = label,
        style = style,
        maxLines = 1,
        softWrap = false,
        autoSize = TextAutoSize.StepBased(minFontSize = minSize, maxFontSize = style.fontSize),
    )
}
