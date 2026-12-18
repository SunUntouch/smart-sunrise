package de.sununtouch.smartsunrise.domain

import java.time.Instant
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * The position of the sun, after the simple equations of the NOAA solar calculator, which are accurate to well under a
 * degree for the years this app will see. Everything works offline from the time alone.
 */
object SunPosition {
    private const val MILLIS_PER_DAY = 86_400_000.0
    private const val JULIAN_UNIX_EPOCH = 2_440_587.5
    private const val JULIAN_2000 = 2_451_545.0
    private const val DAYS_PER_CENTURY = 36_525.0
    private const val MINUTES_PER_DAY = 1440.0

    /** Where the sun stands right overhead at [instant], in degrees of latitude and longitude. */
    data class Point(val latitude: Double, val longitude: Double)

    /** The height of the sun above the horizon at [instant], seen from the given place, in degrees. */
    fun elevation(latitude: Double, longitude: Double, instant: Instant): Double {
        val sun = sunAt(instant)
        val trueSolarMinutes = minutesOfDay(instant) + sun.equationOfTimeMinutes + 4 * longitude
        val hourAngle = Math.toRadians(trueSolarMinutes / 4 - 180)
        val lat = Math.toRadians(latitude)
        val cosZenith = (sin(lat) * sin(sun.declination) + cos(lat) * cos(sun.declination) * cos(hourAngle)).coerceIn(-1.0, 1.0)
        return 90 - Math.toDegrees(acos(cosZenith))
    }

    /** The point on the earth where the sun stands right overhead at [instant]. */
    fun subsolarPoint(instant: Instant): Point {
        val sun = sunAt(instant)
        val longitude = (MINUTES_PER_DAY / 2 - minutesOfDay(instant) - sun.equationOfTimeMinutes) / 4
        return Point(Math.toDegrees(sun.declination), ((longitude + 540) % 360) - 180)
    }

    private class Sun(val declination: Double, val equationOfTimeMinutes: Double)

    private fun minutesOfDay(instant: Instant): Double =
        Math.floorMod(instant.toEpochMilli(), MILLIS_PER_DAY.toLong()) / 60_000.0

    private fun sunAt(instant: Instant): Sun {
        val julianDay = instant.toEpochMilli() / MILLIS_PER_DAY + JULIAN_UNIX_EPOCH
        val t = (julianDay - JULIAN_2000) / DAYS_PER_CENTURY
        val meanLongitude = Math.toRadians((280.46646 + t * (36000.76983 + t * 0.0003032)) % 360)
        val meanAnomaly = Math.toRadians(357.52911 + t * (35999.05029 - 0.0001537 * t))
        val eccentricity = 0.016708634 - t * (0.000042037 + 0.0000001267 * t)
        val center = sin(meanAnomaly) * (1.914602 - t * (0.004817 + 0.000014 * t)) +
            sin(2 * meanAnomaly) * (0.019993 - 0.000101 * t) + sin(3 * meanAnomaly) * 0.000289
        val omega = Math.toRadians(125.04 - 1934.136 * t)
        val apparentLongitude = Math.toRadians(Math.toDegrees(meanLongitude) + center - 0.00569 - 0.00478 * sin(omega))
        val meanObliquity = 23 + (26 + (21.448 - t * (46.815 + t * (0.00059 - t * 0.001813))) / 60) / 60
        val obliquity = Math.toRadians(meanObliquity + 0.00256 * cos(omega))
        val declination = asin(sin(obliquity) * sin(apparentLongitude))

        val y = tan(obliquity / 2).let { it * it }
        val equationOfTime = 4 * Math.toDegrees(
            y * sin(2 * meanLongitude) - 2 * eccentricity * sin(meanAnomaly) +
                4 * eccentricity * y * sin(meanAnomaly) * cos(2 * meanLongitude) -
                0.5 * y * y * sin(4 * meanLongitude) - 1.25 * eccentricity * eccentricity * sin(2 * meanAnomaly),
        )
        return Sun(declination, equationOfTime)
    }
}

/** The places of the time zones, as the time zone database names them, read from lines of "zone latitude longitude". */
object ZonePlaces {
    fun parse(text: String): Map<String, SunPosition.Point> = text.lineSequence().mapNotNull { line ->
        val parts = line.trim().split(' ')
        val latitude = parts.getOrNull(1)?.toDoubleOrNull()
        val longitude = parts.getOrNull(2)?.toDoubleOrNull()
        if (parts.size == 3 && latitude != null && longitude != null) parts[0] to SunPosition.Point(latitude, longitude) else null
    }.toMap()
}
