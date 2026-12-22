package de.sununtouch.smartsunrise.data

import de.sununtouch.smartsunrise.domain.ExtendedEffects
import de.sununtouch.smartsunrise.domain.Landscape
import de.sununtouch.smartsunrise.domain.LandscapeStyle
import de.sununtouch.smartsunrise.domain.SunriseEffect
import org.json.JSONException
import org.json.JSONObject

/**
 * Stores the settings of the extended effects as JSON in one column, so that a new setting needs no new version of the
 * database.
 *
 * Reading never fails, as the service that rings the alarm reads it too: a missing or unreadable value takes its default,
 * a value out of range the nearest one in it, unknown keys are ignored, and a broken text gives the defaults. Every
 * setting is always written, so that a default changed later leaves existing alarms as they are.
 */
internal object ExtendedEffectsJson {

    /** Returns the text for the database column. */
    fun encode(effects: ExtendedEffects): String = toJson(effects).toString()

    /** Reads the text of the database column, which is empty for an alarm from before the extended effects. */
    fun decode(text: String): ExtendedEffects {
        if (text.isEmpty()) return ExtendedEffects()
        return try {
            fromJson(JSONObject(text))
        } catch (_: JSONException) {
            ExtendedEffects()
        }
    }

    /** The settings as an object, for the column and for the look of a weekday in [DayLooksJson]. */
    fun toJson(effects: ExtendedEffects): JSONObject = JSONObject()
        .put("lastSimpleEffect", effects.lastSimpleEffect.name)
        .put("plasmaSwirlPercent", effects.plasmaSwirlPercent)
        .put("sunRaysPercent", effects.sunRaysPercent)
        .put("sunShimmerPercent", effects.sunShimmerPercent)
        .put("sunGlowPercent", effects.sunGlowPercent)
        .put("sunLandscape", effects.sunLandscape.name)
        .put("sunLandscapeStyle", effects.sunLandscapeStyle.name)
        .put("sunLandscapeHeightPercent", effects.sunLandscapeHeightPercent)
        .put("sunLandscapeHazePercent", effects.sunLandscapeHazePercent)
        .put("sunLandscapeMotionPercent", effects.sunLandscapeMotionPercent)
        .put("fractalDepthPercent", effects.fractalDepthPercent)
        .put("gradientCloudsPercent", effects.gradientCloudsPercent)
        .put("gradientCloudSpeedPercent", effects.gradientCloudSpeedPercent)

    /** Reads what [toJson] wrote; null, for a text from before the extended effects, gives the defaults. */
    fun fromJson(json: JSONObject?): ExtendedEffects {
        val default = ExtendedEffects()
        if (json == null) return default
        return ExtendedEffects(
            lastSimpleEffect = SunriseEffect.SIMPLE.firstOrNull { it.name == json.optString("lastSimpleEffect") }
                ?: default.lastSimpleEffect,
            plasmaSwirlPercent = json.intIn(ExtendedEffects.PERCENT_RANGE, "plasmaSwirlPercent", default.plasmaSwirlPercent),
            sunRaysPercent = json.intIn(ExtendedEffects.PERCENT_RANGE, "sunRaysPercent", default.sunRaysPercent),
            sunShimmerPercent = json.intIn(ExtendedEffects.PERCENT_RANGE, "sunShimmerPercent", default.sunShimmerPercent),
            sunGlowPercent = json.intIn(ExtendedEffects.PERCENT_RANGE, "sunGlowPercent", default.sunGlowPercent),
            // A landscape of a newer version, or one that nothing draws yet, shows the plain sun.
            sunLandscape = Landscape.AVAILABLE.firstOrNull { it.name == json.optString("sunLandscape") } ?: Landscape.NONE,
            sunLandscapeStyle = LandscapeStyle.entries.firstOrNull { it.name == json.optString("sunLandscapeStyle") }
                ?: default.sunLandscapeStyle,
            sunLandscapeHeightPercent = json.intIn(
                ExtendedEffects.LANDSCAPE_HEIGHT_RANGE, "sunLandscapeHeightPercent", default.sunLandscapeHeightPercent,
            ),
            sunLandscapeHazePercent =
                json.intIn(ExtendedEffects.PERCENT_RANGE, "sunLandscapeHazePercent", default.sunLandscapeHazePercent),
            sunLandscapeMotionPercent =
                json.intIn(ExtendedEffects.PERCENT_RANGE, "sunLandscapeMotionPercent", default.sunLandscapeMotionPercent),
            fractalDepthPercent = json.intIn(ExtendedEffects.PERCENT_RANGE, "fractalDepthPercent", default.fractalDepthPercent),
            gradientCloudsPercent =
                json.intIn(ExtendedEffects.PERCENT_RANGE, "gradientCloudsPercent", default.gradientCloudsPercent),
            gradientCloudSpeedPercent = json.intIn(
                ExtendedEffects.GRADIENT_CLOUD_SPEED_RANGE, "gradientCloudSpeedPercent", default.gradientCloudSpeedPercent,
            ),
        )
    }

    private fun JSONObject.intIn(range: IntRange, key: String, default: Int): Int = optInt(key, default).coerceIn(range)
}
