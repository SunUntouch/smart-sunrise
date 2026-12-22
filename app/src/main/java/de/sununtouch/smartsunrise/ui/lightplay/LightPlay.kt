package de.sununtouch.smartsunrise.ui.lightplay

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import de.sununtouch.smartsunrise.alarm.SoundEnvelopes
import de.sununtouch.smartsunrise.domain.LightPlayPulse
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.ui.common.rememberAnimationsEnabled

/**
 * Draws the extended effect of [light] on the graphics chip: the light play (smart-sunrise#104) or one of the others
 * (smart-sunrise#114). It reads the progress of the sunrise
 * itself before each frame, so that the screen around it is not composed again. It draws only while the screen is
 * resumed, and gives its graphics memory back when paused or left.
 *
 * Callers check [LightPlaySupport.isAvailable] first and show [LightPlaySupport.shownLight] instead where it is not.
 *
 * @param seed Chooses the pattern, as for the simple effects; the light play has none.
 * @param progress How far the sunrise has come, from 0 to 1.
 * @param pulseSoundUris Sounds to work out ahead of time for the pulse; others are worked out once they play.
 * @param animated False for a still picture that only follows the sunrise, while the system removes animations. The
 * pulse is motion as well and stays off then.
 * @param flatness From 0 for a phone standing upright to 1 for one lying flat, for the extended sun; read before each frame.
 * @param quarterTurns How far the sun is turned clockwise to the edge pointing down. The surface itself cannot be turned, as
 * the system draws it outside of the layers of the screen; read before each frame.
 */
@Composable
fun LightPlay(
    light: ScreenLight,
    progress: () -> Float,
    seed: Int,
    modifier: Modifier = Modifier,
    pulseSoundUris: List<String> = emptyList(),
    animated: Boolean = rememberAnimationsEnabled(),
    flatness: () -> Float = { 0f },
    quarterTurns: () -> Float = { 0f },
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentProgress by rememberUpdatedState(progress)
    val currentFlatness by rememberUpdatedState(flatness)
    val currentQuarterTurns by rememberUpdatedState(quarterTurns)
    val pulses = light.lightPlayPulse != LightPlayPulse.OFF && animated

    // The light phase starts minutes before the sound, time enough to work out its loudness in the background.
    LaunchedEffect(pulses, pulseSoundUris) {
        if (pulses) pulseSoundUris.forEach { SoundEnvelopes.prepare(context, it) }
    }

    val surface = remember {
        LightPlaySurface(context).apply {
            onFailure = LightPlaySupport::reportFailure
            this.progress = { currentProgress() }
            this.flatness = { currentFlatness() }
            this.quarterTurns = { currentQuarterTurns() }
        }
    }
    DisposableEffect(lifecycle, surface) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> surface.resume()
                Lifecycle.Event.ON_PAUSE -> surface.pause()
                else -> Unit
            }
        }
        // Calls ON_RESUME at once if the screen is resumed already.
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            surface.pause()
        }
    }
    AndroidView(
        factory = { surface },
        modifier = modifier,
        update = { view ->
            view.setLook(light, seed, moves = animated)
            view.pulses = pulses
        },
    )
}
