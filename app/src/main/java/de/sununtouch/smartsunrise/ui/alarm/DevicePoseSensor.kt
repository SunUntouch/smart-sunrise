package de.sununtouch.smartsunrise.ui.alarm

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import de.sununtouch.smartsunrise.domain.DevicePose
import de.sununtouch.smartsunrise.domain.HorizonTracker
import de.sununtouch.smartsunrise.domain.ScreenEdge

/**
 * How the phone lies, as far as the sensor has told it.
 *
 * @property knownEdge The edge pointing down, or null as long as the sensor has not seen the phone upright once.
 */
internal data class PoseReading(val pose: DevicePose = DevicePose(), val knownEdge: ScreenEdge? = null)

/**
 * Returns how the phone lies, from the accelerometer. It needs no permission and little power at this
 * rate. On a device without the sensor it stays at the default pose, the normal portrait view.
 *
 * @param enabled Whether to read the sensor at all.
 */
@Composable
internal fun rememberDevicePose(enabled: Boolean): DevicePose = rememberPoseReading(enabled).pose

/** Like [rememberDevicePose], and tells whether the edge pointing down is known yet. */
@Composable
internal fun rememberPoseReading(enabled: Boolean): PoseReading {
    val context = LocalContext.current
    var reading by remember { mutableStateOf(PoseReading()) }

    DisposableEffect(enabled) {
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (!enabled || manager == null || sensor == null) {
            onDispose { }
        } else {
            val tracker = HorizonTracker()
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    val values = event.values
                    val pose = tracker.update(values[0], values[1], values[2], SystemClock.elapsedRealtime())
                    // A phone that has only lain flat so far has no edge pointing down yet.
                    val knownEdge = if (pose.isFlat) reading.knownEdge else pose.edge
                    reading = PoseReading(pose, knownEdge)
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }
            manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
            onDispose { manager.unregisterListener(listener) }
        }
    }
    return reading
}
