package de.sununtouch.smartsunrise.ui.editor

import android.Manifest
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.domain.AutoLight
import de.sununtouch.smartsunrise.domain.AutoLightFallback
import de.sununtouch.smartsunrise.domain.AutoLightLevel
import de.sununtouch.smartsunrise.ui.common.LabeledSwitch
import kotlin.math.roundToInt

/**
 * The automatic light of an alarm: a switch, the level from which the room counts as bright with the reading of the
 * sensor right now, so that it can be tried out, and the fallback for a sensor that cannot see. The permission for the
 * location is only asked for when that fallback is chosen.
 */
@Composable
internal fun AutoLightControls(autoLight: AutoLight, onChange: (AutoLight) -> Unit) {
    val context = LocalContext.current
    var isLocationDenied by remember { mutableStateOf(false) }
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
        isLocationDenied = !isGranted
        // Without the permission it still works, with the time zone instead, which the hint below explains.
        onChange(autoLight.copy(fallback = AutoLightFallback.LOCATION))
    }

    LabeledSwitch(
        label = stringResource(R.string.auto_light),
        checked = autoLight.enabled,
        onCheckedChange = { enabled -> onChange(if (enabled) autoLight.switchedOn() else autoLight.copy(enabled = false)) },
    )
    Text(stringResource(R.string.auto_light_hint), style = MaterialTheme.typography.bodySmall)
    if (!autoLight.enabled) return

    Text(stringResource(R.string.auto_light_level), style = MaterialTheme.typography.bodyLarge)
    ChoiceRow(
        options = AutoLightLevel.entries,
        selected = autoLight.level,
        label = { stringResource(it.labelRes()) },
        onSelect = { level -> onChange(autoLight.copy(level = level)) },
    )
    val lux by rememberRoomLux()
    Text(
        text = lux?.let { stringResource(R.string.auto_light_reading, it.roundToInt(), autoLight.level.lux.roundToInt()) }
            ?: stringResource(R.string.auto_light_no_sensor),
        style = MaterialTheme.typography.bodySmall,
    )

    ChoiceDropdown(
        label = stringResource(R.string.auto_light_fallback),
        options = AutoLightFallback.entries,
        selected = autoLight.fallback,
        optionLabel = { stringResource(it.labelRes()) },
        onSelect = { fallback ->
            val isGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
            if (fallback == AutoLightFallback.LOCATION && !isGranted) {
                askLocation.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
            } else {
                onChange(autoLight.copy(fallback = fallback))
            }
        },
    )
    Text(stringResource(autoLight.fallback.explanationRes()), style = MaterialTheme.typography.bodySmall)
    if (autoLight.fallback == AutoLightFallback.LOCATION && isLocationDenied) {
        Text(
            stringResource(R.string.auto_light_location_denied),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

/** The brightness at the phone right now in lux, which follows the sensor while shown, or null without one. */
@Composable
private fun rememberRoomLux(): State<Float?> {
    val context = LocalContext.current
    val lux = remember { mutableStateOf<Float?>(null) }
    DisposableEffect(context) {
        val sensors = context.getSystemService(SensorManager::class.java)
        val light = sensors?.getDefaultSensor(Sensor.TYPE_LIGHT)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                lux.value = event.values[0]
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
        }
        light?.let { sensors.registerListener(listener, it, SensorManager.SENSOR_DELAY_NORMAL) }
        onDispose { sensors?.unregisterListener(listener) }
    }
    return lux
}

private fun AutoLightLevel.labelRes(): Int = when (this) {
    AutoLightLevel.DIM -> R.string.auto_light_dim
    AutoLightLevel.BRIGHT -> R.string.auto_light_bright
    AutoLightLevel.VERY_BRIGHT -> R.string.auto_light_very_bright
}

private fun AutoLightFallback.labelRes(): Int = when (this) {
    AutoLightFallback.LIGHT -> R.string.auto_light_fallback_light
    AutoLightFallback.TIME_ZONE -> R.string.auto_light_fallback_time_zone
    AutoLightFallback.LOCATION -> R.string.auto_light_fallback_location
}

private fun AutoLightFallback.explanationRes(): Int = when (this) {
    AutoLightFallback.LIGHT -> R.string.auto_light_fallback_light_text
    AutoLightFallback.TIME_ZONE -> R.string.auto_light_fallback_time_zone_text
    AutoLightFallback.LOCATION -> R.string.auto_light_fallback_location_text
}
