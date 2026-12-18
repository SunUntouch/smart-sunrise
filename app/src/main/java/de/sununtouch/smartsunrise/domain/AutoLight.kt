package de.sununtouch.smartsunrise.domain

/**
 * When the room counts as bright: by the light sensor in lux, and, as a fallback, by the height of the sun in degrees,
 * where [DIM] means the civil dawn and [BRIGHT] the sunrise itself.
 */
enum class AutoLightLevel(val lux: Float, val sunElevationDegrees: Double) {
    DIM(lux = 50f, sunElevationDegrees = -6.0),
    BRIGHT(lux = 200f, sunElevationDegrees = -0.83),
    VERY_BRIGHT(lux = 600f, sunElevationDegrees = 6.0),
}

/** What decides when the sensor cannot see: nothing, so the light stays, or the sun by the time zone or the location. */
enum class AutoLightFallback { LIGHT, TIME_ZONE, LOCATION }

/**
 * Ends the light of an alarm as soon as the room is bright anyway. The sound always rings at the wake-up time, so this
 * can never make an alarm miss, only spare a light that nobody needs.
 *
 * It starts switched off. Switching it on starts from dusky and the sun by the time zone, see [switchedOn], also for
 * alarms that got other values with the database version that added it.
 */
data class AutoLight(
    val enabled: Boolean = false,
    val level: AutoLightLevel = AutoLightLevel.DIM,
    val fallback: AutoLightFallback = AutoLightFallback.TIME_ZONE,
) {
    /** On, with the values it starts from, as chosen by the user on 2026-11-03. */
    fun switchedOn(): AutoLight = AutoLight(enabled = true)
}

/**
 * Judges the readings of the light sensor. A room counts as bright only after it stayed bright for [holdMillis], so
 * that a passing car or the flash of a phone does not end the light. A dark reading with the proximity sensor reporting
 * something near, as with a phone lying on its face, or no sensor at all, is no answer, and the fallback decides.
 *
 * A bright reading counts even with something near, as a covered sensor cannot see light. A hand or a lamp close above
 * the phone often makes the proximity sensor report near, which was seen on the test phone with 1000 to 5000 lx.
 */
class BrightRoomJudge(private val level: AutoLightLevel, private val holdMillis: Long = DEFAULT_HOLD_MILLIS) {
    private var brightSince: Long? = null

    /** True once bright long enough, false while dark, and null while the sensor cannot see. */
    fun judge(lux: Float?, isCovered: Boolean, now: Long): Boolean? {
        if (lux == null) {
            brightSince = null
            return null
        }
        if (lux < level.lux) {
            brightSince = null
            return if (isCovered) null else false
        }
        val since = brightSince ?: now.also { brightSince = it }
        return now - since >= holdMillis
    }

    companion object {
        const val DEFAULT_HOLD_MILLIS = 20_000L
    }
}
