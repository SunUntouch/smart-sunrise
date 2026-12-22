package de.sununtouch.smartsunrise.data

import de.sununtouch.smartsunrise.domain.FractalQuality
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.ShaderTuning
import de.sununtouch.smartsunrise.domain.SunDirection
import de.sununtouch.smartsunrise.domain.SunSizeMode
import de.sununtouch.smartsunrise.domain.SunStyle
import de.sununtouch.smartsunrise.domain.SunriseEffect
import de.sununtouch.smartsunrise.domain.SunriseVariation
import org.json.JSONException
import org.json.JSONObject
import java.time.DayOfWeek

/**
 * Stores the looks of the weekdays as JSON in one column, as a table of its own would need dozens of columns
 * for a few settings that are only ever read together. Only what can differ between days is stored.
 *
 * Reading is forgiving on purpose: a broken or older entry must never stop an alarm from ringing, so whatever
 * cannot be read falls back to the common look or the default of that setting.
 */
internal object DayLooksJson {

    /** Returns the text for the database column, which is empty without any look. */
    fun encode(looks: Map<DayOfWeek, ScreenLight>): String {
        if (looks.isEmpty()) return ""
        val json = JSONObject()
        looks.forEach { (day, look) -> json.put(day.name, encodeLook(look)) }
        return json.toString()
    }

    /** Reads the text of the database column. A broken text gives no looks at all, so all days use the common one. */
    fun decode(text: String): Map<DayOfWeek, ScreenLight> {
        if (text.isEmpty()) return emptyMap()
        return try {
            val json = JSONObject(text)
            DayOfWeek.entries.filter { json.has(it.name) }.associateWith { decodeLook(json.getJSONObject(it.name)) }
        } catch (_: JSONException) {
            emptyMap()
        } catch (_: IllegalArgumentException) {
            // A value out of range, which the look itself refuses.
            emptyMap()
        }
    }

    private fun encodeLook(look: ScreenLight) = JSONObject()
        .put("startColor", look.startColor)
        .put("endColor", look.endColor)
        .put("fadeBetweenColors", look.fadeBetweenColors)
        .put("effect", look.effect.name)
        .put("sunStyle", look.sunStyle.name)
        .put("sunDirection", look.sunDirection.name)
        .put("sunSizeMode", look.sunSizeMode.name)
        .put("sunSizePercent", look.sunSizePercent)
        .put("sunSmallSizePercent", look.sunSmallSizePercent)
        .put("glowPercent", look.glowPercent)
        .put("plasmaSizePercent", look.plasmaSizePercent)
        .put("plasmaSpeedPercent", look.plasmaSpeedPercent)
        .put("fractalSpeedPercent", look.fractalSpeedPercent)
        .put("fractalRingsPercent", look.fractalRingsPercent)
        .put("fractalQuality", look.fractalQuality.name)
        .put("fractalRotation", look.fractalRotation)
        .put("fractalStartLevel", look.fractalStartLevel)
        .put("fractalJumps", look.fractalJumps)
        .put("variation", look.variation.name)
        .put("randomColors", look.randomColors)
        .put("randomSeed", look.randomSeed)
        .put("lightPlayStyle", look.lightPlayStyle.name)
        .put("lightPlayPulse", look.lightPlayPulse.name)
        .put("lightPlayScale", look.lightPlayScale.name)
        .put("lightPlayFramesPerSecond", look.lightPlayFramesPerSecond)
        .put("extendedEffects", ExtendedEffectsJson.toJson(look.extendedEffects))

    private fun decodeLook(json: JSONObject): ScreenLight {
        val default = ScreenLight()
        return default.copy(
            startColor = json.optInt("startColor", default.startColor),
            endColor = json.optInt("endColor", default.endColor),
            fadeBetweenColors = json.optBoolean("fadeBetweenColors", default.fadeBetweenColors),
            effect = json.enumOf("effect", default.effect),
            sunStyle = json.enumOf("sunStyle", default.sunStyle),
            sunDirection = json.enumOf("sunDirection", default.sunDirection),
            sunSizeMode = json.enumOf("sunSizeMode", default.sunSizeMode),
            sunSizePercent = json.optInt("sunSizePercent", default.sunSizePercent),
            sunSmallSizePercent = json.optInt("sunSmallSizePercent", default.sunSmallSizePercent),
            glowPercent = json.optInt("glowPercent", default.glowPercent),
            plasmaSizePercent = json.optInt("plasmaSizePercent", default.plasmaSizePercent),
            plasmaSpeedPercent = json.optInt("plasmaSpeedPercent", default.plasmaSpeedPercent),
            fractalSpeedPercent = json.optInt("fractalSpeedPercent", default.fractalSpeedPercent),
            fractalRingsPercent = json.optInt("fractalRingsPercent", default.fractalRingsPercent),
            fractalQuality = json.enumOf("fractalQuality", FractalQuality.MEDIUM),
            fractalRotation = json.optBoolean("fractalRotation", default.fractalRotation),
            fractalStartLevel = json.optInt("fractalStartLevel", default.fractalStartLevel),
            fractalJumps = json.optInt("fractalJumps", default.fractalJumps),
            variation = json.enumOf("variation", SunriseVariation.NONE),
            randomColors = json.optBoolean("randomColors", default.randomColors),
            randomSeed = json.optInt("randomSeed", default.randomSeed),
            lightPlayStyle = json.enumOf("lightPlayStyle", default.lightPlayStyle),
            lightPlayPulse = json.enumOf("lightPlayPulse", default.lightPlayPulse),
            lightPlayScale = json.enumOf("lightPlayScale", default.lightPlayScale),
            lightPlayFramesPerSecond = ShaderTuning.frameRateOrDefault(
                json.optInt("lightPlayFramesPerSecond", default.lightPlayFramesPerSecond),
            ),
            extendedEffects = ExtendedEffectsJson.fromJson(json.optJSONObject("extendedEffects")),
        )
    }

    private inline fun <reified T : Enum<T>> JSONObject.enumOf(key: String, default: T): T =
        enumValues<T>().firstOrNull { it.name == optString(key) } ?: default
}
