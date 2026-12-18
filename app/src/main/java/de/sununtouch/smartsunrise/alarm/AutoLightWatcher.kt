package de.sununtouch.smartsunrise.alarm

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.LocationManager
import androidx.core.content.ContextCompat
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.domain.AutoLight
import de.sununtouch.smartsunrise.domain.AutoLightFallback
import de.sununtouch.smartsunrise.domain.BrightRoomJudge
import de.sununtouch.smartsunrise.domain.SunPosition
import de.sununtouch.smartsunrise.domain.ZonePlaces
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId

/**
 * Watches the room while the light of a run is on, and returns once the room is bright anyway. The light sensor
 * decides while it can see. With the sensor covered, as with a phone lying on its face, or without one, the fallback
 * of the alarm decides by the height of the sun, or keeps the light.
 *
 * It only reads the sensors of the phone and, if allowed, the last place the phone already knows, so it needs no
 * internet and never turns on the location by itself.
 */
internal class AutoLightWatcher(private val context: Context, private val settings: AutoLight) {
    private val sensors = context.getSystemService(SensorManager::class.java)

    @Volatile
    private var lux: Float? = null

    @Volatile
    private var isCovered = false

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            when (event.sensor.type) {
                Sensor.TYPE_LIGHT -> lux = event.values[0]
                // Most proximity sensors only report near or far, as 0 or their largest range.
                Sensor.TYPE_PROXIMITY -> isCovered = event.values[0] < event.sensor.maximumRange
            }
        }

        override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
    }

    /** Suspends until the room is bright, and returns what told so, for the log. Cancelling stops the watching. */
    suspend fun awaitBright(): String {
        val light = sensors?.getDefaultSensor(Sensor.TYPE_LIGHT)
        val proximity = sensors?.getDefaultSensor(Sensor.TYPE_PROXIMITY)
        light?.let { sensors?.registerListener(listener, it, SensorManager.SENSOR_DELAY_NORMAL) }
        proximity?.let { sensors?.registerListener(listener, it, SensorManager.SENSOR_DELAY_NORMAL) }
        try {
            val judge = BrightRoomJudge(settings.level)
            val startedAt = System.currentTimeMillis()
            while (true) {
                val now = System.currentTimeMillis()
                // A sensor that has not answered yet gets a moment, as only a missing one means that it cannot see.
                val reading = lux ?: if (light != null && now - startedAt < FIRST_READING_MILLIS) WAITING else null
                if (reading != WAITING) {
                    when (judge.judge(reading, isCovered, now)) {
                        true -> return "light sensor, $reading lx"
                        false -> Unit
                        null -> sunReason(Instant.ofEpochMilli(now))?.let { return it }
                    }
                }
                delay(CHECK_MILLIS)
            }
        } finally {
            sensors?.unregisterListener(listener)
        }
    }

    /** The fallback: whether the sun is high enough at the place of the phone, or null to keep the light. */
    private fun sunReason(now: Instant): String? {
        val place = when (settings.fallback) {
            AutoLightFallback.LIGHT -> return null
            AutoLightFallback.LOCATION -> lastKnownPlace() ?: zonePlace()
            AutoLightFallback.TIME_ZONE -> zonePlace()
        } ?: return null
        val elevation = SunPosition.elevation(place.latitude, place.longitude, now)
        return if (elevation >= settings.level.sunElevationDegrees) "sun at ${"%.1f".format(elevation)} degrees" else null
    }

    private fun zonePlace(): SunPosition.Point? = zonePlaces(context)[ZoneId.systemDefault().id]

    /** The newest place any provider already knows, without asking for a new one, as that would need the network. */
    private fun lastKnownPlace(): SunPosition.Point? {
        val isAllowed = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (!isAllowed) return null
        val manager = context.getSystemService(LocationManager::class.java) ?: return null
        return try {
            manager.getProviders(true)
                .mapNotNull { manager.getLastKnownLocation(it) }
                .maxByOrNull { it.time }
                ?.let { SunPosition.Point(it.latitude, it.longitude) }
        } catch (e: SecurityException) {
            AppLog.w(TAG, "The location could not be read", e)
            null
        }
    }

    companion object {
        private const val TAG = "AutoLight"
        private const val CHECK_MILLIS = 2_000L
        private const val FIRST_READING_MILLIS = 5_000L
        private const val WAITING = -1f

        @Volatile
        private var places: Map<String, SunPosition.Point>? = null

        /** The places of the time zones, from the time zone database, read once. */
        fun zonePlaces(context: Context): Map<String, SunPosition.Point> = places ?: ZonePlaces.parse(
            context.resources.openRawResource(R.raw.zone_places).bufferedReader().use { it.readText() },
        ).also { places = it }
    }
}
