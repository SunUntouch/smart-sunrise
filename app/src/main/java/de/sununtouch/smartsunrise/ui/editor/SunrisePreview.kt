package de.sununtouch.smartsunrise.ui.editor

import android.content.res.Configuration
import android.view.WindowManager
import androidx.compose.foundation.ScrollState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.ui.common.rememberAnimationsEnabled
import de.sununtouch.smartsunrise.ui.theme.AppTheme
import de.sununtouch.smartsunrise.domain.MandelbrotCourse
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.SliderMarks
import de.sununtouch.smartsunrise.domain.SunriseEffect
import de.sununtouch.smartsunrise.domain.SunriseTimeline
import de.sununtouch.smartsunrise.domain.SunriseVariation
import de.sununtouch.smartsunrise.domain.SunriseVariator
import de.sununtouch.smartsunrise.ui.alarm.rememberDevicePose
import de.sununtouch.smartsunrise.ui.common.LabeledSlider
import de.sununtouch.smartsunrise.ui.common.LabeledSwitch
import de.sununtouch.smartsunrise.ui.common.MandelbrotCanvas
import de.sununtouch.smartsunrise.ui.common.PlasmaCanvas
import de.sununtouch.smartsunrise.ui.lightplay.LightPlay
import de.sununtouch.smartsunrise.ui.lightplay.LightPlaySupport
import de.sununtouch.smartsunrise.ui.common.SunSceneCanvas
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.format.TextStyle
import kotlin.math.roundToInt
import kotlin.random.Random

private const val DEFAULT_TIME_LAPSE_SECONDS = 20
private const val MIN_TIME_LAPSE_SECONDS = 5
private const val MAX_TIME_LAPSE_SECONDS = 30
private const val REPEAT_PAUSE_MILLIS = 1_000L

/** The preview shows all jumps at this many places of the fractal, before it starts over. */
private const val PREVIEW_FRACTAL_PLACES = 2

/**
 * The extended fractal goes deeper and so stays longer: one place takes about as long as [PREVIEW_FRACTAL_PLACES] of the
 * simple one.
 */
private const val PREVIEW_EXTENDED_FRACTAL_PLACES = 1

/** How often the preview looks whether the extended fractal has shown them; its settings may change meanwhile. */
private const val FRACTAL_CHECK_MILLIS = 250L
private const val NANOS_PER_MILLI = 1_000_000L
private const val SLIDER_CARD_ALPHA = 0.3f
private const val PANEL_ALPHA = 0.5f
/** Tall enough for all settings with both size sliders, which would otherwise hide below the edge. */
private val PANEL_MAX_HEIGHT = 520.dp
private val PANEL_LANDSCAPE_MAX_HEIGHT = 180.dp
private const val SCROLL_BAR_ALPHA = 0.7f
private val SCROLL_BAR_WIDTH = 4.dp
private val SCROLL_BAR_MARGIN = 6.dp
private val PANEL_LANDSCAPE_WIDTH = 420.dp
private val COLOR_BUTTON_SIZE = 48.dp
private val COLOR_SWATCH_SIZE = 32.dp

/** Above this font scale, the two buttons of the preview stand one below the other (F3). */
private const val STACKED_BUTTONS_FONT_SCALE = 1.3f
private val DAY_CHOICE_LANDSCAPE_WIDTH = 320.dp
private val PEEK_BUTTON_SIZE = 44.dp
private val PEEK_ICON_PADDING = 11.dp
private const val POSE_FADE_MILLIS = 800
private const val NANOS_PER_SECOND = 1_000_000_000f

/** Only the course of the gradient matters here, so any time span will do. */
private val PREVIEW_SPAN: Duration = Duration.ofSeconds(100)

private const val PREVIEW_BRIGHTNESS_STEPS = 100

/**
 * The place for the look of the effect, which plays in a few seconds to judge it right away. Lead time and
 * brightness are on the card in the editor, as they are the same for all days of an alarm. Every
 * change goes to the editor like any other, so it takes effect at once and Save still decides.
 *
 * It repeats for good: a new pattern, the sunrise from dark to light, and for the fractal the rest of two
 * places in full light, as its zoom takes far longer than a sunrise here. Colors have their own round
 * buttons outside of the floating panel, so that their dialog does not open on top of the panel.
 *
 * @param light The common settings of the sunrise, as the alarm stores them.
 * @param days The days with a look of their own to choose from, or empty if all days look the same.
 */
@Composable
internal fun SunriseTimeLapseDialog(
    light: ScreenLight,
    onChange: (ScreenLight) -> Unit,
    days: List<DayOfWeek>,
    onDismiss: () -> Unit,
) {
    var chosenDay by rememberSaveable { mutableStateOf(days.firstOrNull()) }
    val day = chosenDay?.takeIf { it in days } ?: days.firstOrNull()
    var effectSeed by remember { mutableIntStateOf(0) }

    // What the controls edit: the look of the chosen day, or otherwise the common one.
    val editedLight = if (day != null) light.lookFor(day) else light
    val onEditedChange = { changed: ScreenLight ->
        onChange(if (day != null) light.withLook(listOf(day), changed) else changed)
    }
    // A random day has no one look, so the preview shows another example of it every time it starts over.
    val shownLight = if (editedLight.variation == SunriseVariation.RANDOM && day != null) {
        remember(editedLight, effectSeed) { SunriseVariator.randomSample(editedLight, effectSeed) }
    } else {
        editedLight
    }

    TimeLapseContent(
        light = shownLight,
        editedLight = editedLight,
        onChange = onEditedChange,
        days = days,
        day = day,
        onDayChange = { chosenDay = it },
        onApplyToAllDays = { onChange(light.withLook(days, editedLight)) },
        effectSeed = effectSeed,
        onEffectSeedChange = { effectSeed = it },
        onDismiss = onDismiss,
    )
}

/** @param light What the preview shows, which on a random day is only an example of [editedLight]. */
@Composable
private fun TimeLapseContent(
    light: ScreenLight,
    editedLight: ScreenLight,
    onChange: (ScreenLight) -> Unit,
    days: List<DayOfWeek>,
    day: DayOfWeek?,
    onDayChange: (DayOfWeek) -> Unit,
    onApplyToAllDays: () -> Unit,
    effectSeed: Int,
    onEffectSeedChange: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var progress by remember { mutableFloatStateOf(0f) }
    var fractalPicture by remember { mutableIntStateOf(0) }
    // As the alarm would show it on this device.
    val drawnLight = LightPlaySupport.shownLight(light, LightPlaySupport.isAvailable(LocalContext.current, light.effect))
    val currentEffect by rememberUpdatedState(drawnLight.effect)
    val previewPictures by rememberUpdatedState(light.fractalJumps * PREVIEW_FRACTAL_PLACES)
    // Without animations the zoom stands still, so there is nothing to wait for.
    val animated = rememberAnimationsEnabled()
    val extendedFractalMillis by rememberUpdatedState(
        remember(light, effectSeed, animated) {
            if (animated) MandelbrotCourse(light, effectSeed).millisFor(PREVIEW_EXTENDED_FRACTAL_PLACES) else 0L
        },
    )
    // Follows the phone like the alarm screen does, so that the preview shows what the alarm would show.
    val isFlat = rememberDevicePose(enabled = drawnLight.effect.simpleVariant == SunriseEffect.RISING_SUN).isFlat
    val flatness by animateFloatAsState(if (isFlat) 1f else 0f, tween(POSE_FADE_MILLIS), label = "flatness")
    // Saved, as turning the phone must not reset what has just been chosen here.
    var showControls by rememberSaveable { mutableStateOf(false) }
    var isFullBrightness by rememberSaveable { mutableStateOf(false) }
    var durationSeconds by rememberSaveable { mutableIntStateOf(DEFAULT_TIME_LAPSE_SECONDS) }
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val currentDuration by rememberUpdatedState(durationSeconds)

    // Advances frame by frame, so that the speed can change while it plays without a jump. It repeats
    // with a short pause on the finished picture.
    LaunchedEffect(Unit) {
        suspend fun play(onPart: (Float) -> Unit) {
            var part = 0f
            var lastFrame = withFrameNanos { it }
            while (part < 1f) {
                val frame = withFrameNanos { it }
                val elapsedSeconds = (frame - lastFrame) / NANOS_PER_SECOND
                lastFrame = frame
                part = (part + elapsedSeconds / currentDuration).coerceAtMost(1f)
                onPart(part)
            }
        }
        while (true) {
            fractalPicture = 0
            val startNanos = System.nanoTime()
            onEffectSeedChange(Random.nextInt())
            progress = 0f
            play { progress = it }
            // The zoom needs longer than the sunrise to show anything, so it goes on in full light.
            if (currentEffect == SunriseEffect.MANDELBROT) {
                snapshotFlow { currentEffect != SunriseEffect.MANDELBROT || fractalPicture >= previewPictures }.first { it }
            }
            while (currentEffect == SunriseEffect.MANDELBROT_EXTENDED &&
                System.nanoTime() - startNanos < extendedFractalMillis * NANOS_PER_MILLI
            ) {
                delay(FRACTAL_CHECK_MILLIS)
            }
            delay(REPEAT_PAUSE_MILLIS)
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // The window of the dialog decides about the brightness, as it lies on top of the activity. Closing
        // the dialog also ends it, so this cannot stay on by accident.
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.let {
                it.attributes = it.attributes.apply {
                    screenBrightness = if (isFullBrightness) {
                        WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL
                    } else {
                        WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    }
                }
            }
        }
        Box(modifier = Modifier.fillMaxSize()) {
            if (drawnLight.effect.isExtended) {
                // The real renderer, as a still would not show what these effects are about.
                LightPlay(drawnLight, { progress }, effectSeed, Modifier.fillMaxSize(), flatness = { flatness })
            } else if (drawnLight.effect == SunriseEffect.RISING_SUN) {
                SunSceneCanvas(drawnLight, progress, flatness, Modifier.fillMaxSize())
            } else if (drawnLight.effect == SunriseEffect.PLASMA) {
                PlasmaCanvas(drawnLight, progress, effectSeed, Modifier.fillMaxSize())
            } else if (drawnLight.effect == SunriseEffect.MANDELBROT) {
                MandelbrotCanvas(
                    light = drawnLight,
                    progress = progress,
                    seed = effectSeed,
                    modifier = Modifier.fillMaxSize(),
                    onPictureChange = { fractalPicture = it },
                )
            } else {
                val start = Instant.EPOCH
                val timeline = SunriseTimeline(drawnLight, start, start.plus(PREVIEW_SPAN), PREVIEW_BRIGHTNESS_STEPS)
                val moment = start.plusMillis((PREVIEW_SPAN.toMillis() * progress).toLong())
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(timeline.frameAt(moment).color)),
                )
            }
            val panel = @Composable { modifier: Modifier, maxHeight: Dp ->
                FloatingSunControls(editedLight, onChange, day != null, onApplyToAllDays, isFlat, maxHeight, modifier)
            }
            val dayChoice = @Composable { modifier: Modifier ->
                if (day != null) DayChoice(days, day, onDayChange, modifier)
            }
            val slider = @Composable { modifier: Modifier ->
                TimeLapseDurationSlider(
                    seconds = durationSeconds,
                    onChange = { durationSeconds = it },
                    isFullBrightness = isFullBrightness,
                    onFullBrightnessChange = { isFullBrightness = it },
                    modifier = modifier,
                )
            }
            if (isLandscape) {
                // Two low rows, the slider over the whole width and the colors and buttons below, so that the label of
                // the slider has room of its own (V20).
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .safeDrawingPadding()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    slider(Modifier.fillMaxWidth())
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StartColorChoice(editedLight, onChange, onSky = true)
                        EndColorChoice(editedLight, onChange, onSky = true)
                        Spacer(Modifier.weight(1f))
                        TimeLapseButtons({ showControls = !showControls }, onDismiss, Modifier)
                    }
                }
                dayChoice(
                    Modifier
                        .align(Alignment.TopStart)
                        .safeDrawingPadding()
                        .padding(8.dp)
                        .widthIn(max = DAY_CHOICE_LANDSCAPE_WIDTH),
                )
                if (showControls) {
                    panel(
                        Modifier
                            .align(Alignment.TopEnd)
                            .safeDrawingPadding()
                            .padding(8.dp)
                            .widthIn(max = PANEL_LANDSCAPE_WIDTH),
                        PANEL_LANDSCAPE_MAX_HEIGHT,
                    )
                }
            } else {
                // The buttons come first in the measuring, and the panel takes at most the room left above
                // them, so that it never covers them, not even with a very large system font.
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .safeDrawingPadding()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier.weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        dayChoice(Modifier.fillMaxWidth())
                        slider(Modifier.fillMaxWidth())
                        if (showControls) panel(Modifier.weight(1f, fill = false), PANEL_MAX_HEIGHT)
                    }
                    // The named colors on one line, the buttons below them, side by side or, with a large font, one
                    // below the other, so that their words stay whole (F3).
                    Column(
                        modifier = Modifier.padding(top = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), modifier = Modifier.fillMaxWidth()) {
                            StartColorChoice(editedLight, onChange, onSky = true)
                            EndColorChoice(editedLight, onChange, onSky = true)
                        }
                        if (LocalDensity.current.fontScale > STACKED_BUTTONS_FONT_SCALE) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                TimeLapseButtons({ showControls = !showControls }, onDismiss, Modifier.fillMaxWidth())
                            }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TimeLapseButtons({ showControls = !showControls }, onDismiss, Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Chooses the weekday whose look the preview shows and the controls change. */
@Composable
private fun DayChoice(days: List<DayOfWeek>, day: DayOfWeek, onDayChange: (DayOfWeek) -> Unit, modifier: Modifier) {
    val locale = LocalConfiguration.current.locales[0]
    Card(colors = seeThroughCardColors(SLIDER_CARD_ALPHA), modifier = modifier) {
        Box(modifier = Modifier.padding(8.dp)) {
            ChoiceRow(
                options = days,
                selected = day,
                label = { it.getDisplayName(TextStyle.SHORT, locale) },
                onSelect = onDayChange,
            )
        }
    }
}

/**
 * What only concerns a day with its own look. A random day needs no further settings, so the other controls
 * of the panel disappear with it.
 */
@Composable
private fun DayControls(light: ScreenLight, onChange: (ScreenLight) -> Unit, onApplyToAllDays: () -> Unit) {
    val isRandom = light.variation == SunriseVariation.RANDOM
    LabeledSwitch(
        label = stringResource(R.string.sunrise_day_random),
        checked = isRandom,
        onCheckedChange = { random ->
            // Switching also rolls new dice, so that the same results do not come back.
            onChange(
                light.copy(
                    variation = if (random) SunriseVariation.RANDOM else SunriseVariation.NONE,
                    randomSeed = Random.nextInt(),
                ),
            )
        },
    )
    if (isRandom) {
        LabeledSwitch(
            label = stringResource(R.string.sunrise_random_colors),
            checked = light.randomColors,
            onCheckedChange = { onChange(light.copy(randomColors = it)) },
        )
    }
    TextButton(onClick = onApplyToAllDays, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.sunrise_day_apply_all))
    }
    HorizontalDivider()
}

/** On a see-through card, which keeps it readable and the sunrise in view. */
@Composable
private fun TimeLapseDurationSlider(
    seconds: Int,
    onChange: (Int) -> Unit,
    isFullBrightness: Boolean,
    onFullBrightnessChange: (Boolean) -> Unit,
    modifier: Modifier,
) {
    Card(colors = seeThroughCardColors(SLIDER_CARD_ALPHA), modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        ) {
            LabeledSlider(
                label = stringResource(R.string.sunrise_time_lapse_duration),
                value = seconds,
                range = MIN_TIME_LAPSE_SECONDS..MAX_TIME_LAPSE_SECONDS,
                marks = SliderMarks.of(DEFAULT_TIME_LAPSE_SECONDS),
                valueText = stringResource(R.string.value_seconds, seconds),
                onValueChange = onChange,
                modifier = Modifier.weight(1f),
            )
            FilledIconToggleButton(
                checked = isFullBrightness,
                onCheckedChange = onFullBrightnessChange,
                modifier = Modifier.padding(start = 8.dp),
            ) {
                Icon(
                    painterResource(R.drawable.ic_brightness),
                    contentDescription = stringResource(R.string.sunrise_full_brightness),
                )
            }
        }
    }
}

/** Color buttons would have no effect on a day that chooses its colors itself. */
internal val ScreenLight.hasRandomColors: Boolean
    get() = variation == SunriseVariation.RANDOM && randomColors

/**
 * The first color of the sunrise with its name, "Start color" (E7), or "Color" when it does not fade to a second one.
 *
 * @param onSky Puts the choice on a see-through surface, so that its name stays readable over the sunrise.
 */
@Composable
internal fun StartColorChoice(light: ScreenLight, onChange: (ScreenLight) -> Unit, onSky: Boolean = false) {
    if (light.hasRandomColors) return
    ColorChoice(
        label = stringResource(if (light.fadeBetweenColors) R.string.alarm_color_first else R.string.alarm_color),
        color = light.startColor,
        onSky = onSky,
        onColorChange = { onChange(light.copy(startColor = it)) },
    )
}

/** The color the sunrise fades to, "End color" (E7); only there with a second color. */
@Composable
internal fun EndColorChoice(light: ScreenLight, onChange: (ScreenLight) -> Unit, onSky: Boolean = false) {
    if (light.fadeBetweenColors && !light.hasRandomColors) {
        ColorChoice(
            label = stringResource(R.string.alarm_color_second),
            color = light.endColor,
            onSky = onSky,
            onColorChange = { onChange(light.copy(endColor = it)) },
        )
    }
}

/** A round sample of a color with its name beside it. A tap on either opens the color picker. */
@Composable
private fun ColorChoice(label: String, color: Int, onSky: Boolean, onColorChange: (Int) -> Unit) {
    // Saveable, so that turning the phone keeps the wheel open and its Cancel able to bring the old color back.
    var pickerStartColor by rememberSaveable { mutableStateOf<Int?>(null) }
    val colorName = colorDescription(color)
    val shape = RoundedCornerShape(COLOR_BUTTON_SIZE / 2)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .heightIn(min = COLOR_BUTTON_SIZE)
            .clip(shape)
            .then(if (onSky) Modifier.background(seeThroughSurface(SLIDER_CARD_ALPHA), shape) else Modifier)
            .clickable(role = Role.Button, onClick = { pickerStartColor = color })
            .clearAndSetSemantics {
                contentDescription = label
                stateDescription = colorName
            }
            .padding(start = if (onSky) 8.dp else 0.dp, end = if (onSky) 14.dp else 4.dp),
    ) {
        ColorSwatch(color = color, modifier = Modifier.size(COLOR_SWATCH_SIZE))
        Text(
            text = label,
            style = AppTheme.type.bodySmall,
            color = if (onSky) MaterialTheme.colorScheme.onSurface else Color.Unspecified,
        )
    }
    pickerStartColor?.let { startColor ->
        ColorPickerDialog(
            initial = startColor,
            onColorChange = onColorChange,
            onClose = { pickerStartColor = null },
            // See-through only over the sunrise, where the colors show behind it; over the editor it would cover text.
            isSeeThrough = onSky,
        )
    }
}

@Composable
private fun TimeLapseButtons(onAdjust: () -> Unit, onClose: () -> Unit, modifier: Modifier) {
    FilledTonalButton(onClick = onAdjust, modifier = modifier) {
        Text(stringResource(R.string.sunrise_adjust), maxLines = 1)
    }
    Button(onClick = onClose, modifier = modifier) {
        Text(stringResource(R.string.action_close), maxLines = 1)
    }
}

/**
 * A small panel that can be dragged by its top bar, as a rising sun passes every part of the screen.
 * Closing it also brings it back to its place, so it cannot get lost beyond the edge.
 */
@Composable
private fun FloatingSunControls(
    light: ScreenLight,
    onChange: (ScreenLight) -> Unit,
    isDayLook: Boolean,
    onApplyToAllDays: () -> Unit,
    isFlat: Boolean,
    maxHeight: Dp,
    modifier: Modifier,
) {
    var offset by remember { mutableStateOf(Offset.Zero) }
    val scrollState = rememberScrollState()
    var isPeeking by remember { mutableStateOf(false) }
    val contentAlpha = if (isPeeking) 0f else 1f

    Card(
        colors = seeThroughCardColors(if (isPeeking) 0f else PANEL_ALPHA),
        modifier = modifier.offset { IntOffset(offset.x.roundToInt(), offset.y.roundToInt()) },
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(R.string.sunrise_adjust),
                style = MaterialTheme.typography.titleSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(contentAlpha)
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            offset += dragAmount
                        }
                    }
                    .padding(12.dp),
            )
            PeekButton(onPeekChange = { isPeeking = it }, modifier = Modifier.align(Alignment.TopEnd))
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .weight(1f, fill = false)
                .alpha(contentAlpha)
                .heightIn(max = maxHeight)
                .scrollIndicator(scrollState, MaterialTheme.colorScheme.onSurface.copy(alpha = SCROLL_BAR_ALPHA))
                .verticalScroll(scrollState)
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        ) {
            if (light.effect.simpleVariant == SunriseEffect.RISING_SUN) {
                Text(
                    text = stringResource(if (isFlat) R.string.sunrise_preview_flat else R.string.sunrise_preview_upright),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (isDayLook) DayControls(light, onChange, onApplyToAllDays)
            if (light.variation != SunriseVariation.RANDOM) SunriseControls(light, onChange)
        }
    }
}

/** A small eye that hides the panel for as long as it is held, to see the sunrise behind it. */
@Composable
private fun PeekButton(onPeekChange: (Boolean) -> Unit, modifier: Modifier) {
    val color = MaterialTheme.colorScheme.onSurface

    Canvas(
        modifier = modifier
            .size(PEEK_BUTTON_SIZE)
            // Only helps to see what lies behind the panel, so a screen reader can skip it.
            .clearAndSetSemantics { }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown().consume()
                    onPeekChange(true)
                    waitForUpOrCancellation()
                    onPeekChange(false)
                }
            }
            .padding(PEEK_ICON_PADDING),
    ) {
        val eye = Path().apply {
            moveTo(0f, center.y)
            quadraticTo(center.x, -size.height * 0.2f, size.width, center.y)
            quadraticTo(center.x, size.height * 1.2f, 0f, center.y)
            close()
        }
        drawPath(eye, color, style = Stroke(1.5.dp.toPx()))
        drawCircle(color, size.minDimension * 0.17f)
    }
}

/** A permanent bar at the end of the area, as Compose has none and scrolling is easy to miss without. */
private fun Modifier.scrollIndicator(state: ScrollState, color: Color): Modifier = drawWithContent {
    drawContent()
    val hidden = state.maxValue
    if (hidden in 1 until Int.MAX_VALUE) {
        val barWidth = SCROLL_BAR_WIDTH.toPx()
        val barHeight = size.height * size.height / (size.height + hidden)
        drawRoundRect(
            color = color,
            topLeft = Offset(
                x = size.width - barWidth - SCROLL_BAR_MARGIN.toPx(),
                y = (size.height - barHeight) * state.value / hidden,
            ),
            size = Size(barWidth, barHeight),
            cornerRadius = CornerRadius(barWidth / 2),
        )
    }
}

/** Sets the text color as well, as Material only derives it from a fully opaque background. */
@Composable
private fun seeThroughCardColors(alpha: Float) = CardDefaults.cardColors(
    containerColor = seeThroughSurface(alpha),
    contentColor = MaterialTheme.colorScheme.onSurface,
)

/**
 * The surface color for use over the sunrise. Dark text on a light surface is harder to read over the
 * bright colors of a sunrise than light text on a dark one, so a light surface is half as see-through.
 * An alpha of 0 stays fully transparent, for the panel hidden by its eye.
 */
@Composable
internal fun seeThroughSurface(alpha: Float): Color {
    val surface = MaterialTheme.colorScheme.surface
    val isLight = surface.luminance() > 0.5f
    return surface.copy(alpha = if (isLight && alpha > 0f) (1f + alpha) / 2f else alpha)
}
