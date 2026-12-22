package de.sununtouch.smartsunrise.ui.alarm

import androidx.compose.animation.Crossfade
import androidx.compose.animation.VectorConverter
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import de.sununtouch.smartsunrise.domain.SunTurn
import de.sununtouch.smartsunrise.domain.colorsBehind
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.alarm.ActiveRun
import de.sununtouch.smartsunrise.alarm.RunPhase
import de.sununtouch.smartsunrise.domain.AlarmScreenColors
import de.sununtouch.smartsunrise.domain.DismissTask
import de.sununtouch.smartsunrise.domain.ExtendedSunScene
import de.sununtouch.smartsunrise.domain.GradientScene
import de.sununtouch.smartsunrise.domain.LightPlayScene
import de.sununtouch.smartsunrise.domain.RunStatusKind
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.SunScene
import de.sununtouch.smartsunrise.domain.SunriseEffect
import de.sununtouch.smartsunrise.domain.SunriseFrame
import de.sununtouch.smartsunrise.domain.SunriseTimeline
import de.sununtouch.smartsunrise.domain.WavePalette
import de.sununtouch.smartsunrise.domain.isStopFilled
import de.sununtouch.smartsunrise.ui.common.MandelbrotCanvas
import de.sununtouch.smartsunrise.ui.common.PlasmaCanvas
import de.sununtouch.smartsunrise.ui.common.SunSceneCanvas
import de.sununtouch.smartsunrise.ui.lightplay.LightPlay
import de.sununtouch.smartsunrise.ui.lightplay.LightPlaySupport
import de.sununtouch.smartsunrise.ui.theme.AppTheme
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.min
import kotlin.random.Random

/**
 * The alarm screen of [run]: the real light as the background, the clock, date, name and status, and the buttons, or
 * the task that stopping needs (smart-sunrise#55, variant 1 "Feinschliff" with the Stop of variant 2).
 *
 * @param statusText What the run does, in the words of its notification (AL4), or null while that is not known.
 * @param statusKind The kind of that status, which tells whether the alarm has rung already.
 * @param task The task the screen asks for, already replaced for a screen reader where needed.
 * @param taskNotice A line above the task that explains a replaced task, or null.
 * @param onStatusIconsDark Called with whether the status bar needs dark icons for the light behind it (AL5).
 * @param isSounding Whether a sound of the alarm plays, before it or while it rings, which the light play may pulse with.
 * @param now The moment to show, or null to follow the clock; only for previews and tests.
 */
@Composable
internal fun AlarmScreen(
    run: ActiveRun,
    statusText: String?,
    statusKind: RunStatusKind?,
    onBrightnessChange: (Float) -> Unit,
    isTaskShown: Boolean,
    task: DismissTask,
    taskNotice: String?,
    themeColor: Int?,
    onStatusIconsDark: (Boolean) -> Unit,
    onStop: () -> Unit,
    onSnooze: () -> Unit,
    onTaskSolved: () -> Unit,
    onTaskBack: () -> Unit,
    isSounding: Boolean = false,
    now: ZonedDateTime? = null,
) {
    // Starts with the current frame so that the first drawing is already dark, without any flash.
    val startTime = now ?: ZonedDateTime.now()
    // The light and the progress change on every frame of the sunrise. They are kept as states and only read where
    // they are needed, mostly while drawing, so that a frame does not compose the whole screen again; the gradient
    // reads no progress at all (smart-sunrise#15).
    val frameState = remember { mutableStateOf<SunriseFrame?>(run.timeline?.frameAt(startTime.toInstant())) }
    val progress = remember(run.timeline) { mutableFloatStateOf(progressAt(run.timeline, startTime)) }
    // The clock shows minutes only. Kept to the minute, the time stays the same value over all frames of a minute.
    val minute = remember { mutableStateOf(clockMinute(startTime)) }

    // The sunrise is computed from the time alone, so a reopened screen continues at the right point.
    if (now == null) {
        LaunchedEffect(run.timeline) {
            while (true) {
                val nextFrame = run.timeline?.frameAt(Instant.now())
                // Every change of the window brightness costs a new layout of the window, and the brightness moves in
                // far fewer steps than the color does, so it is only set when it really changes.
                if (nextFrame != null && nextFrame.brightness != frameState.value?.brightness) {
                    onBrightnessChange(nextFrame.brightness)
                }
                frameState.value = nextFrame
                val time = ZonedDateTime.now()
                minute.value = clockMinute(time)
                progress.floatValue = progressAt(run.timeline, time)
                // Once the sunrise is over only the clock changes, which needs far fewer updates.
                val movingTimeline = run.timeline?.takeIf { progress.floatValue < 1 }
                delay(movingTimeline?.frameIntervalMillis() ?: IDLE_FRAME_INTERVAL_MILLIS)
            }
        }
    }

    // Once rung, Stop stays filled, also through the moment of a snooze in which the status is not known yet.
    var hasRung by rememberSaveable(run.alarmId) { mutableStateOf(false) }
    if (run.phase == RunPhase.RINGING) hasRung = true
    val isStopFilled = isStopFilled(run.phase == RunPhase.RINGING, statusKind, hasRung)

    val timeline = run.timeline
    // A device that cannot draw an extended effect shows its simple variant instead, also after a failure of its driver.
    val context = LocalContext.current
    val isEffectAvailable = timeline?.light?.let { LightPlaySupport.isAvailable(context, it.effect) } ?: true
    val shownLight = remember(timeline?.light, isEffectAvailable) {
        timeline?.light?.let { LightPlaySupport.shownLight(it, isEffectAvailable) }
    }
    // The sun, simple or extended.
    val sunLight = shownLight?.takeIf { it.effect.simpleVariant == SunriseEffect.RISING_SUN }
    val plasmaLight = shownLight?.takeIf { it.effect == SunriseEffect.PLASMA }
    val fractalLight = shownLight?.takeIf { it.effect == SunriseEffect.MANDELBROT }
    val extendedLight = shownLight?.takeIf { it.effect.isExtended }
    val lightPlayLight = shownLight?.takeIf { it.effect == SunriseEffect.LIGHT_PLAY }
    val cloudyLight = shownLight?.takeIf { it.effect == SunriseEffect.GRADIENT_EXTENDED }
    // The effects in the colors of waves, simple or extended.
    val waveLight = shownLight?.takeIf {
        it.effect.simpleVariant == SunriseEffect.PLASMA || it.effect.simpleVariant == SunriseEffect.MANDELBROT
    }
    val effectSeed = remember { Random.nextInt() }

    // The system turns the screen itself now (AL7), so the sun only turns by what the system has not turned yet.
    val displayTurns = rememberDisplayQuarterTurns()
    val isRinging = run.phase == RunPhase.RINGING
    val reading = rememberPoseReading(enabled = sunLight != null)
    val sunTurn = remember { SunTurn() }
    val quarterTurnsOfSun = if (sunLight != null) sunTurn.update(reading.knownEdge, displayTurns, isRinging) else 0
    // Like the turn, the look of a flat phone stays as it is while ringing.
    var isFlat by remember { mutableStateOf(reading.pose.isFlat) }
    if (!isRinging) isFlat = reading.pose.isFlat

    val flatness = animateFloatAsState(
        targetValue = if (isFlat) 1f else 0f,
        animationSpec = tween(POSE_FADE_MILLIS),
        label = "flatness",
    )
    // An extended effect has a surface that no layer can turn, so the sun itself goes around to its new edge, the short way.
    // When the system turns the screen, the sun already stands where it belongs.
    val sunQuarterTurns = key(displayTurns) {
        val turned = remember { intArrayOf(quarterTurnsOfSun) }
        turned[0] = SunTurn.shortWay(turned[0], quarterTurnsOfSun)
        animateFloatAsState(turned[0].toFloat(), tween(POSE_FADE_MILLIS), label = "sunQuarterTurns")
    }
    // Without a sunrise the frame is null, and the screen is black at its normal brightness.
    val gradientColor = remember { derivedStateOf { frameState.value?.let { Color(it.color) } ?: Color.Black } }
    val clockText = remember { derivedStateOf { minute.value.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)) } }
    val dateText = remember { derivedStateOf { minute.value.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)) } }
    val currentOnStatusIconsDark by rememberUpdatedState(onStatusIconsDark)

    Box(
        modifier = Modifier
            .fillMaxSize()
            // Drawn with the color of the moment, which only draws the screen again when the color changes.
            .drawBehind { drawRect(gradientColor.value) },
    ) {
        if (extendedLight != null) {
            LightPlay(
                extendedLight,
                { progress.floatValue },
                effectSeed,
                Modifier.fillMaxSize(),
                run.pulseSoundUris,
                flatness = { flatness.value },
                quarterTurns = { sunQuarterTurns.value },
            )
        }
        Crossfade(
            targetState = quarterTurnsOfSun,
            animationSpec = tween(POSE_FADE_MILLIS),
            label = "edge",
        ) { quarterTurns ->
            // Where the texts and the buttons are, in the coordinates of the light, to look behind them.
            val area = remember { arrayOfNulls<LayoutCoordinates>(1) }
            var textBounds by remember { mutableStateOf<Rect?>(null) }
            var buttonBounds by remember { mutableStateOf<Rect?>(null) }
            fun boundsOf(element: LayoutCoordinates): Rect? =
                area[0]?.takeIf { it.isAttached && element.isAttached }?.localBoundingBoxOf(element)

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .rotateQuarterTurns(quarterTurns)
                    .onPlaced { area[0] = it },
            ) {
                val widthPx = constraints.maxWidth.toFloat()
                val heightPx = constraints.maxHeight.toFloat()
                val isLandscape = maxWidth > maxHeight
                // Everything behind the texts and the buttons, the sun disc included, decides their colors (AL1).
                // Worked out on every frame, but the screen only composes again when the colors really change.
                val colors = when {
                    sunLight != null -> {
                        val scene = remember(sunLight) { SunScene(sunLight) }
                        val extendedScene = remember(sunLight) {
                            if (sunLight.effect.isExtended) ExtendedSunScene(sunLight) else null
                        }
                        // Keyed on the progress state too: a new timeline brings a new one, and the old one stays still.
                        remember(scene, progress, widthPx, heightPx, isLandscape) {
                            derivedStateOf {
                                val texts = textBounds ?: fallbackBounds(isLandscape, isText = true, widthPx, heightPx)
                                val buttons = buttonBounds ?: fallbackBounds(isLandscape, isText = false, widthPx, heightPx)
                                val sunFrame = scene.frameAt(progress.floatValue, widthPx, heightPx, flatness.value)
                                fun colorsBehind(area: Rect) = extendedScene?.colorsBehind(
                                    sunFrame, progress.floatValue, min(widthPx, heightPx), area.left, area.top, area.right, area.bottom,
                                ) ?: scene.colorsBehind(sunFrame, area.left, area.top, area.right, area.bottom)
                                AlarmScreenColors.of(
                                    textBackgrounds = colorsBehind(texts),
                                    buttonBackgrounds = colorsBehind(buttons),
                                    textSky = scene.skyColorAt(sunFrame, texts.center.x, texts.center.y),
                                    buttonSky = scene.skyColorAt(sunFrame, buttons.center.x, buttons.center.y),
                                )
                            }
                        }
                    }
                    waveLight != null -> remember(waveLight, progress) {
                        val palette = WavePalette(waveLight)
                        derivedStateOf {
                            // The waves move, so valleys as well as crests come behind each text.
                            val behind = palette.colorsAt(progress.floatValue)
                            val typical = palette.typicalColorAt(progress.floatValue)
                            AlarmScreenColors.of(behind, behind, typical, typical)
                        }
                    }
                    lightPlayLight != null -> remember(lightPlayLight, progress, widthPx, heightPx, isLandscape, isSounding) {
                        val scene = LightPlayScene(lightPlayLight)
                        val pulse = if (isSounding) lightPlayLight.lightPlayPulse.amplitude else 0f
                        derivedStateOf {
                            val texts = textBounds ?: fallbackBounds(isLandscape, isText = true, widthPx, heightPx)
                            val buttons = buttonBounds ?: fallbackBounds(isLandscape, isText = false, widthPx, heightPx)
                            val now = progress.floatValue
                            fun colorsBehind(area: Rect) =
                                scene.colorsBehind(now, widthPx, heightPx, area.left, area.top, area.right, area.bottom, pulse)
                            val behindTexts = colorsBehind(texts)
                            val textSky = scene.skyColorAt(1f - texts.center.y / heightPx.coerceAtLeast(1f), now)
                            val buttonSky = scene.skyColorAt(1f - buttons.center.y / heightPx.coerceAtLeast(1f), now)
                            AlarmScreenColors.of(
                                textBackgrounds = behindTexts,
                                buttonBackgrounds = colorsBehind(buttons),
                                textSky = textSky,
                                buttonSky = buttonSky,
                                // The sun starts behind the buttons, and its small disc does not light up a dark room.
                                nightBackgrounds = behindTexts + textSky + buttonSky,
                            )
                        }
                    }
                    cloudyLight != null -> remember(cloudyLight, progress) {
                        val scene = GradientScene(cloudyLight)
                        derivedStateOf {
                            // The clouds drift, so any of their colors can come behind each text.
                            val behind = scene.colorsAt(progress.floatValue)
                            val typical = scene.typicalColorAt(progress.floatValue)
                            AlarmScreenColors.of(behind, behind, typical, typical)
                        }
                    }
                    else -> remember { derivedStateOf { gradientColor.value.toArgb().let { AlarmScreenColors.of(it, it) } } }
                }
                LaunchedEffect(colors) {
                    snapshotFlow { colors.value.darkStatusIcons }.collect { currentOnStatusIconsDark(it) }
                }

                if (sunLight != null && extendedLight == null) {
                    SunSceneCanvas(sunLight, progress = { progress.floatValue }, flatness = { flatness.value }, Modifier.fillMaxSize())
                }
                if (plasmaLight != null) {
                    PlasmaLayer(plasmaLight, { progress.floatValue }, effectSeed)
                }
                if (fractalLight != null) {
                    MandelbrotLayer(fractalLight, { progress.floatValue }, effectSeed)
                }
                if (!isTaskShown) {
                    AlarmContent(
                        run = run,
                        clockText = { clockText.value },
                        dateText = { dateText.value },
                        statusText = statusText,
                        targetColors = { colors.value },
                        isStopFilled = isStopFilled,
                        isLandscape = isLandscape,
                        // Display cutouts are only known for the screen as the system turns it, so leave room for them.
                        isTurnedBySun = quarterTurns != 0,
                        onTextsPlaced = { textBounds = boundsOf(it) },
                        onButtonsPlaced = { buttonBounds = boundsOf(it) },
                        onStop = onStop,
                        onSnooze = onSnooze,
                    )
                }
            }
        }
        // Outside of the fade, so that there is only ever one task, which keeps its progress; it turns with the sun all
        // the same, so that it faces the same way as the buttons did. A new run never sees the task of an earlier one.
        if (isTaskShown) {
            key(run.alarmId) {
                Box(modifier = Modifier.fillMaxSize().rotateQuarterTurns(quarterTurnsOfSun)) {
                    TaskOverlay(task, taskNotice, themeColor, isTurnedBySun = quarterTurnsOfSun != 0, onTaskSolved, onTaskBack)
                }
            }
        }
    }
}

/** How far the sunrise of [timeline] has come at [time]; a run without a sunrise counts as over. */
internal fun progressAt(timeline: SunriseTimeline?, time: ZonedDateTime): Float =
    timeline?.progressAt(time.toInstant())?.toFloat() ?: 1f

/** [time] cut to its minute, all the clock and the date show, so that it stays the same value for a whole minute. */
internal fun clockMinute(time: ZonedDateTime): ZonedDateTime = time.truncatedTo(ChronoUnit.MINUTES)

/** Where the texts or the buttons roughly are, until they have been laid out once. */
private fun fallbackBounds(isLandscape: Boolean, isText: Boolean, width: Float, height: Float): Rect = when {
    isLandscape && isText -> Rect(Offset(width * SIDE_COLUMN_CENTER, height / 2), 0f)
    isLandscape -> Rect(Offset(width * (1 - SIDE_COLUMN_CENTER), height / 2), 0f)
    isText -> Rect(Offset(width / 2, height * TEXT_HEIGHT_FRACTION), 0f)
    else -> Rect(Offset(width / 2, height * BUTTON_HEIGHT_FRACTION), 0f)
}

/** The content colors on their way to their targets. */
private class ContentColors(
    val time: Color,
    val secondary: Color,
    val stopFill: Color,
    val stopEdge: Color,
    val stopText: Color,
    val outline: Color,
    val textVeil: Color,
    val buttonVeil: Color,
)

/**
 * Fades instead of jumping, in case a brighter light makes the content change from white to black. The light itself
 * moves in steps of one shade, and the colors that follow it take such a step at once: fading it would run the screen
 * at its full frame rate for the whole fade, several times a minute, for a change nobody can see.
 */
@Composable
private fun animated(target: AlarmScreenColors): ContentColors {
    @Composable
    fun fade(color: Color): Color {
        val animatable = remember { Animatable(color, Color.VectorConverter(color.colorSpace)) }
        LaunchedEffect(color) {
            if (isUnseenStep(animatable.value, color)) {
                animatable.snapTo(color)
            } else {
                animatable.animateTo(color, tween(CONTENT_FADE_MILLIS))
            }
        }
        return animatable.value
    }
    return ContentColors(
        time = fade(Color(target.time)),
        secondary = fade(Color(target.secondary)),
        stopFill = fade(Color(target.stopFill)),
        stopEdge = fade(Color(target.stopEdge)),
        stopText = fade(Color(target.stopText)),
        outline = fade(Color(target.outline)),
        textVeil = fade(Color(target.textScrim).copy(alpha = target.textScrimAlpha)),
        buttonVeil = fade(Color(target.buttonScrim).copy(alpha = target.buttonScrimAlpha)),
    )
}

/**
 * Whether going from [from] to [to] is too small a step to fade: invisible on both sides, or no channel, opacity
 * included, moving by more than [UNSEEN_STEP] shades of 255.
 */
internal fun isUnseenStep(from: Color, to: Color): Boolean {
    if (from.alpha == 0f && to.alpha == 0f) return true
    val step = UNSEEN_STEP / 255f
    return abs(from.red - to.red) <= step &&
        abs(from.green - to.green) <= step &&
        abs(from.blue - to.blue) <= step &&
        abs(from.alpha - to.alpha) <= step
}

/** Turns the content clockwise, also swapping width and height for it on a quarter turn. */
private fun Modifier.rotateQuarterTurns(quarterTurns: Int): Modifier = layout { measurable, constraints ->
    val isSideways = quarterTurns % 2 != 0
    val placeable = measurable.measure(
        if (isSideways) {
            Constraints(
                minWidth = constraints.minHeight,
                maxWidth = constraints.maxHeight,
                minHeight = constraints.minWidth,
                maxHeight = constraints.maxWidth,
            )
        } else {
            constraints
        },
    )
    layout(constraints.maxWidth, constraints.maxHeight) {
        placeable.placeWithLayer(
            x = (constraints.maxWidth - placeable.width) / 2,
            y = (constraints.maxHeight - placeable.height) / 2,
        ) {
            rotationZ = quarterTurns * 90f
        }
    }
}

/** The task that stopping needs, on top of the light. It scrolls, so that a large font cannot cut it off. */
@Composable
private fun TaskOverlay(
    task: DismissTask,
    notice: String?,
    themeColor: Int?,
    isTurnedBySun: Boolean,
    onSolved: () -> Unit,
    onBack: () -> Unit,
) {
    // Display cutouts are only known for the screen as the system turns it, so leave room for them when turned.
    val edges = if (isTurnedBySun) Modifier.padding(TURNED_PADDING) else Modifier.windowInsetsPadding(WindowInsets.displayCutout)
    BoxWithConstraints(modifier = Modifier.fillMaxSize().then(edges)) {
        val availableHeight = maxHeight - TASK_PADDING * 2
        // Wide enough for two columns only where one column does not fit. A tablet in landscape has the height for one,
        // which a wide card would outgrow, as the playing field grows with its width (smart-sunrise#74).
        val isLow = maxWidth > maxHeight && availableHeight < TASK_LOW_HEIGHT
        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(TASK_PADDING),
            contentAlignment = Alignment.Center,
        ) {
            DismissTaskPanel(
                task = task,
                themeColor = themeColor,
                onSolved = onSolved,
                onBack = onBack,
                notice = notice,
                availableHeight = availableHeight,
                modifier = Modifier.widthIn(max = if (isLow) TASK_WIDE_MAX_WIDTH else TASK_MAX_WIDTH),
            )
        }
    }
}

/** The plasma, reading the progress itself, so that a frame of the sunrise only composes the plasma again. */
@Composable
private fun PlasmaLayer(light: ScreenLight, progress: () -> Float, seed: Int) {
    PlasmaCanvas(light, progress(), seed, Modifier.fillMaxSize())
}

/** The fractal, reading the progress itself, so that a frame of the sunrise only composes the fractal again. */
@Composable
private fun MandelbrotLayer(light: ScreenLight, progress: () -> Float, seed: Int) {
    MandelbrotCanvas(light, progress(), seed, Modifier.fillMaxSize())
}

/**
 * The texts and the buttons. The clock, the date and the colors are read inside, so that only a change of them
 * composes the content again, not every frame of the sunrise.
 */
@Composable
private fun AlarmContent(
    run: ActiveRun,
    clockText: () -> String,
    dateText: () -> String,
    statusText: String?,
    targetColors: () -> AlarmScreenColors,
    isStopFilled: Boolean,
    isLandscape: Boolean,
    isTurnedBySun: Boolean,
    onTextsPlaced: (LayoutCoordinates) -> Unit,
    onButtonsPlaced: (LayoutCoordinates) -> Unit,
    onStop: () -> Unit,
    onSnooze: () -> Unit,
) {
    val colors = animated(targetColors())
    val edges = if (isTurnedBySun) Modifier.padding(TURNED_PADDING) else Modifier.windowInsetsPadding(WindowInsets.displayCutout)
    val density = LocalDensity.current
    val shadow = with(density) { Shadow(SHADOW_COLOR, Offset(0f, 1.dp.toPx()), blurRadius = 4.dp.toPx()) }
    val type = AppTheme.type
    val timeStyle = type.timeLarge.resized(TIME_LARGE_SP, 72f, 1.05f).copy(shadow = shadow)
    val dateStyle = type.body.copy(fontSize = 18.sp, lineHeight = 18.sp * 1.3f, shadow = shadow)
    val nameStyle = type.body.copy(fontSize = 24.sp, lineHeight = 24.sp * 1.3f, shadow = shadow)
    val statusStyle = type.body.copy(fontSize = 16.sp, lineHeight = 16.sp * 1.3f, shadow = shadow)

    // The veil stays transparent unless what passes behind the texts is too different, see AlarmScreenColors.
    val textVeil = rememberUpdatedState(colors.textVeil)
    val veil = remember { Modifier.softVeil(VEIL_FADE) { textVeil.value } }
    val texts = @Composable { timeTop: Dp ->
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .padding(top = timeTop)
                .onGloballyPositioned(onTextsPlaced)
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .then(veil),
        ) {
            Text(
                text = clockText(),
                color = colors.time,
                style = timeStyle,
                textAlign = TextAlign.Center,
            )
            Text(
                text = dateText(),
                color = colors.secondary,
                style = dateStyle,
                textAlign = TextAlign.Center,
            )
            Text(
                text = run.name,
                color = colors.secondary,
                style = nameStyle,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 20.dp),
            )
            if (statusText != null) {
                Text(
                    text = statusText,
                    color = colors.secondary,
                    style = statusStyle,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
    // Large and full width, as these get hit half asleep. Stop sits at the bottom edge, where the
    // thumb reaches it most easily, and snooze above it. They never scroll, so they can never be out of view.
    val buttons = @Composable { modifier: Modifier ->
        Column(
            modifier = modifier.onGloballyPositioned(onButtonsPlaced),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (run.canSnooze && run.phase == RunPhase.RINGING) {
                AlarmButton(
                    text = stringResource(R.string.alarm_snooze),
                    textStyle = type.titleLarge.resized(TITLE_LARGE_SP, 24f, BUTTON_LINE_HEIGHT),
                    minHeight = 80.dp,
                    fill = colors.buttonVeil,
                    border = colors.outline,
                    content = colors.outline,
                    onClick = onSnooze,
                )
            }
            // Only an outline in the light phase, so that it does not glare in a dark room; filled once it rings, so
            // that it never looks disabled.
            AlarmButton(
                text = stringResource(R.string.alarm_stop),
                textStyle = type.titleLarge.resized(TITLE_LARGE_SP, 28f, BUTTON_LINE_HEIGHT),
                minHeight = 96.dp,
                fill = if (isStopFilled) colors.stopFill else colors.buttonVeil,
                border = if (isStopFilled) colors.stopEdge else colors.outline,
                content = if (isStopFilled) colors.stopText else colors.outline,
                onClick = onStop,
            )
        }
    }

    if (isLandscape) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .then(edges)
                .padding(horizontal = 40.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            // Only the texts scroll, should a large font make them taller than the screen.
            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxHeight()) {
                Box(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .heightIn(min = maxHeight)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) { texts(0.dp) }
            }
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                buttons(Modifier.widthIn(max = 420.dp).fillMaxWidth())
            }
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(edges)
                .padding(PORTRAIT_PADDING),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                contentAlignment = Alignment.TopCenter,
            ) { texts(40.dp) }
            Spacer(Modifier.height(16.dp))
            buttons(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun AlarmButton(
    text: String,
    textStyle: TextStyle,
    minHeight: Dp,
    fill: Color,
    border: Color,
    content: Color,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(48.dp),
        border = BorderStroke(2.dp, border),
        colors = ButtonDefaults.buttonColors(containerColor = fill, contentColor = content),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = minHeight),
    ) {
        Text(text = text, style = textStyle.copy(fontWeight = FontWeight.Medium), textAlign = TextAlign.Center)
    }
}

/**
 * A role resized from its base size [fromSp] to the size [toSp] of the draft, keeping the growth of the role with the
 * font scale, with a line height of [lineHeight] times the size.
 */
private fun TextStyle.resized(fromSp: Float, toSp: Float, lineHeight: Float): TextStyle {
    val size = fontSize * (toSp / fromSp)
    return copy(fontSize = size, lineHeight = size * lineHeight, letterSpacing = letterSpacing * (toSp / fromSp))
}

private const val IDLE_FRAME_INTERVAL_MILLIS = 1_000L
private const val CONTENT_FADE_MILLIS = 1500

/** The largest step of a content color, in shades of 255 per channel, that is taken at once instead of faded. */
private const val UNSEEN_STEP = 2.5f
private const val POSE_FADE_MILLIS = 2000
private const val TEXT_HEIGHT_FRACTION = 0.2f
private const val BUTTON_HEIGHT_FRACTION = 0.85f
private const val SIDE_COLUMN_CENTER = 0.25f
private const val TIME_LARGE_SP = 64f
private const val TITLE_LARGE_SP = 22f
private const val BUTTON_LINE_HEIGHT = 1.15f

/** How far the veil behind the texts takes to fade out. */
private val VEIL_FADE = 48.dp

private val SHADOW_COLOR = Color.Black.copy(alpha = 0.5f)
private val TURNED_PADDING = 16.dp
private val TASK_PADDING = 24.dp
private val TASK_MAX_WIDTH = 480.dp
private val TASK_WIDE_MAX_WIDTH = 720.dp

/** The height that the tallest task, dragging the sun, needs in one column of [TASK_MAX_WIDTH], with a little room. */
private val TASK_LOW_HEIGHT = 680.dp

/** 24 dp at the sides and the bottom; at the top the 8 dp of the draft plus the 28 dp of its status bar. */
private val PORTRAIT_PADDING = PaddingValues(start = 24.dp, top = 36.dp, end = 24.dp, bottom = 24.dp)
