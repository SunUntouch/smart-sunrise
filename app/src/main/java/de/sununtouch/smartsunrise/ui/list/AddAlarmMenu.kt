package de.sununtouch.smartsunrise.ui.list

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.BuiltInTemplate
import de.sununtouch.smartsunrise.domain.ReadableColor
import de.sununtouch.smartsunrise.domain.SkyColors
import de.sununtouch.smartsunrise.domain.TutorialTarget
import de.sununtouch.smartsunrise.ui.common.formatTime
import de.sununtouch.smartsunrise.ui.theme.AppTheme
import de.sununtouch.smartsunrise.ui.tutorial.tutorialTarget

/**
 * Whether the menu for a new alarm is open. Shared between the overview, which shows the menu, and the navigation rail,
 * whose button opens it in landscape and on a tablet (Ü6).
 */
@Stable
class AddMenuState {
    /** True while the menu is shown. */
    var isOpen: Boolean by mutableStateOf(false)
}

/** An [AddMenuState] that lives as long as the frame of the app. */
@Composable
fun rememberAddMenuState(): AddMenuState = remember { AddMenuState() }

/** The button for a new alarm: floating at the bottom on a phone, at the top of the navigation rail otherwise. */
@Composable
fun AddAlarmButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    FloatingActionButton(
        onClick = onClick,
        shape = AppTheme.shapes.fab,
        modifier = modifier.tutorialTarget(TutorialTarget.ADD_BUTTON),
    ) {
        Icon(painterResource(R.drawable.ic_add), contentDescription = stringResource(R.string.alarm_add))
    }
}

/**
 * The menu for a new alarm as a stack of buttons above a scrim (Ü6, E6), instead of a drop-down: the templates of the
 * app, then the own ones with their time, and the empty alarm at the bottom, where the button that opened it was.
 *
 * It lies in a popup of its own over the area it is placed in, so that the tour of the first start, which covers the
 * app, still lets the user choose here.
 *
 * @param bottomPadding The distance of the lowest button from the lower edge, the place of the floating button.
 * @param onDeleteTemplate Deletes an own template, offered by a small button beside it.
 * @param snackbar The snackbar of the list, shown above the stack while it is open, so that deleting a template can be
 *   undone right there; it gets the room to keep free below it.
 */
@Composable
internal fun AddAlarmStack(
    state: AddMenuState,
    templates: List<Alarm>,
    bottomPadding: Dp,
    areaSize: IntSize,
    onAddEmpty: () -> Unit,
    onAddFromTemplate: (Long) -> Unit,
    onAddFromBuiltIn: (BuiltInTemplate) -> Unit,
    onDeleteTemplate: (Alarm) -> Unit,
    snackbar: @Composable (bottomClearance: Dp) -> Unit,
) {
    if (!state.isOpen || areaSize == IntSize.Zero) return
    val close = { state.isOpen = false }
    val density = LocalDensity.current
    val closeLabel = stringResource(R.string.add_menu_close)
    var stackHeight by remember { mutableIntStateOf(0) }
    Popup(
        popupPositionProvider = OverArea,
        onDismissRequest = close,
        properties = PopupProperties(focusable = true, clippingEnabled = false),
    ) {
        Box(
            modifier = with(density) { Modifier.size(areaSize.width.toDp(), areaSize.height.toDp()) }
                .background(Color.Black.copy(alpha = SCRIM_ALPHA))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = closeLabel,
                    onClick = close,
                )
                .semantics { contentDescription = closeLabel },
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .onSizeChanged { stackHeight = it.height }
                    .verticalScroll(rememberScrollState(), reverseScrolling = true)
                    .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = bottomPadding),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BuiltInTemplate.entries.forEach { template ->
                    StackButton(stringResource(template.label)) {
                        close()
                        onAddFromBuiltIn(template)
                    }
                }
                templates.forEach { template ->
                    val name = template.name.ifEmpty { stringResource(R.string.template_unnamed) }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledIconButton(
                            onClick = { onDeleteTemplate(template) },
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        ) {
                            Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.template_delete, name))
                        }
                        StackButton(stringResource(R.string.template_with_time, name, formatTime(template.time))) {
                            close()
                            onAddFromTemplate(template.id)
                        }
                    }
                }
                Button(
                    onClick = {
                        close()
                        onAddEmpty()
                    },
                    shape = CircleShape,
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = STACK_ELEVATION),
                    contentPadding = PaddingValues(start = 16.dp, end = 20.dp),
                    modifier = Modifier.heightIn(min = STACK_BUTTON_HEIGHT),
                ) {
                    Icon(painterResource(R.drawable.ic_add), contentDescription = null)
                    Text(stringResource(R.string.alarm_add_empty), modifier = Modifier.padding(start = 8.dp))
                }
            }
            // Above the stack, but never pushed out of the area by a long one.
            val clearance = with(density) { minOf(stackHeight, areaSize.height - SNACKBAR_ROOM.roundToPx()).coerceAtLeast(0).toDp() }
            snackbar(clearance)
        }
    }
}

/** A tonal button of the stack. */
@Composable
private fun StackButton(text: String, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        shape = CircleShape,
        elevation = ButtonDefaults.filledTonalButtonElevation(defaultElevation = STACK_ELEVATION),
        modifier = Modifier.heightIn(min = STACK_BUTTON_HEIGHT),
    ) {
        Text(text, textAlign = TextAlign.Center)
    }
}

/** Puts the popup right over the area it is placed in. */
private object OverArea : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset = anchorBounds.topLeft
}

/**
 * The empty overview (Ü5, E5): a small sky as an illustration, what to do, a large button for the first alarm, and the
 * templates of the app and the own ones as a quick start. The heading of the overview is not repeated above it.
 */
@Composable
internal fun EmptyOverview(
    templates: List<Alarm>,
    onAddEmpty: () -> Unit,
    onAddFromTemplate: (Long) -> Unit,
    onAddFromBuiltIn: (BuiltInTemplate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        EmptyIllustration()
        Text(
            stringResource(R.string.empty_title),
            style = AppTheme.type.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            stringResource(R.string.empty_text),
            style = AppTheme.type.body,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = EMPTY_TEXT_WIDTH),
        )
        Button(
            onClick = onAddEmpty,
            shape = CircleShape,
            contentPadding = PaddingValues(horizontal = 28.dp),
            modifier = Modifier.heightIn(min = 56.dp),
        ) {
            Icon(painterResource(R.drawable.ic_add), contentDescription = null)
            Text(stringResource(R.string.empty_add), modifier = Modifier.padding(start = 8.dp))
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BuiltInTemplate.entries.forEach { template ->
                FilledTonalButton(onClick = { onAddFromBuiltIn(template) }) {
                    Text(stringResource(template.label), textAlign = TextAlign.Center)
                }
            }
            templates.forEach { template ->
                FilledTonalButton(onClick = { onAddFromTemplate(template.id) }) {
                    Text(template.name.ifEmpty { stringResource(R.string.template_unnamed) }, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/** The picture of the empty overview: a sky in the colors of the app with a sun on the horizon, as in the draft. */
@Composable
private fun EmptyIllustration() {
    val scheme = MaterialTheme.colorScheme
    val surface = scheme.surface.toArgb()
    val dark = ReadableColor.luminance(surface) < 0.5
    val primary = scheme.primary.toArgb()
    val sky = remember(primary, surface, dark) { SkyColors.of(primary, primary, surface, dark) }
    // Clipped like the box of the drawing, which cuts off the lower edge of the sun.
    Canvas(Modifier.size(ILLUSTRATION_WIDTH, ILLUSTRATION_HEIGHT).clipToBounds()) {
        // Drawn in the 240 x 120 box of the draft and scaled to the size.
        val sx = size.width / ILLUSTRATION_VIEW_WIDTH
        val sy = size.height / ILLUSTRATION_VIEW_HEIGHT
        drawRoundRect(
            brush = Brush.verticalGradient(
                0f to Color(sky.twilight),
                0.7f to Color(sky.middle),
                1f to Color(sky.horizon),
            ),
            cornerRadius = CornerRadius(24 * sx, 24 * sy),
            size = size,
        )
        drawCircle(Color(sky.disc), radius = 30 * sx, center = Offset(120 * sx, 92 * sy))
        // M0 98 C50 88 80 100 120 94 S200 86 240 98 V120 H0 z, the smooth curve with its mirrored control point.
        val hills = Path().apply {
            moveTo(0f, 98 * sy)
            cubicTo(50 * sx, 88 * sy, 80 * sx, 100 * sy, 120 * sx, 94 * sy)
            cubicTo(160 * sx, 88 * sy, 200 * sx, 86 * sy, 240 * sx, 98 * sy)
            lineTo(240 * sx, 120 * sy)
            lineTo(0f, 120 * sy)
            close()
        }
        // The surface below hides the square corners of the hills, as in the draft.
        drawPath(hills, scheme.surface)
    }
}

private const val SCRIM_ALPHA = 0.42f
private val STACK_ELEVATION = 3.dp
private val STACK_BUTTON_HEIGHT = 48.dp

/** The room a snackbar keeps above a stack that fills the area. */
private val SNACKBAR_ROOM = 80.dp
private val EMPTY_TEXT_WIDTH = 260.dp
private val ILLUSTRATION_WIDTH = 220.dp
private val ILLUSTRATION_HEIGHT = 110.dp
private const val ILLUSTRATION_VIEW_WIDTH = 240f
private const val ILLUSTRATION_VIEW_HEIGHT = 120f
