package de.sununtouch.smartsunrise.domain

/**
 * The settings that only the extended effects have (smart-sunrise#114), next to what they share with their simple
 * variants and with each other (pulse, resolution and frame rate, see [ScreenLight]).
 *
 * All of it is stored as one JSON text (`ExtendedEffectsJson`), so that a new setting needs no new version of the
 * database: add a property with its default and range here, and its key there.
 *
 * @property lastSimpleEffect The simple effect chosen before an extended one, to go back to from an effect that has no
 * simple variant.
 * @property plasmaSwirlPercent How strongly the clouds swirl into each other in the range [PERCENT_RANGE], for
 * [SunriseEffect.PLASMA_EXTENDED]. At 0 the picture is the one of the simple plasma.
 * @property sunRaysPercent How strong the rays of [SunriseEffect.RISING_SUN_EXTENDED] are, in the range [PERCENT_RANGE].
 * @property sunShimmerPercent How strongly the hot air shimmers at that sun.
 * @property sunGlowPercent How softly that sun glows into the sky. At 0 for all three it is the picture of the simple sun,
 * whose [ScreenLight.glowPercent] is the width of the sky around it.
 */
data class ExtendedEffects(
    val lastSimpleEffect: SunriseEffect = SunriseEffect.PLASMA,
    val plasmaSwirlPercent: Int = 40,
    val sunRaysPercent: Int = 40,
    val sunShimmerPercent: Int = 30,
    val sunGlowPercent: Int = 40,
) {
    init {
        require(!lastSimpleEffect.isExtended) { "lastSimpleEffect is an extended effect: $lastSimpleEffect" }
        require(plasmaSwirlPercent in PERCENT_RANGE) { "plasmaSwirlPercent out of range: $plasmaSwirlPercent" }
        require(sunRaysPercent in PERCENT_RANGE) { "sunRaysPercent out of range: $sunRaysPercent" }
        require(sunShimmerPercent in PERCENT_RANGE) { "sunShimmerPercent out of range: $sunShimmerPercent" }
        require(sunGlowPercent in PERCENT_RANGE) { "sunGlowPercent out of range: $sunGlowPercent" }
    }

    companion object {
        /** The range of a setting that goes from none to full. */
        val PERCENT_RANGE: IntRange = 0..100
    }
}
