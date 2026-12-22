package de.sununtouch.smartsunrise.domain

/**
 * The settings that only the extended effects have (smart-sunrise#114), next to what they share with their simple
 * variants and with each other (pulse, frame rate and, but for the fractal, resolution, see [ScreenLight]).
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
 * @property fractalDepthPercent How much deeper than the simple fractal the zoom goes at each place in the range
 * [PERCENT_RANGE], for [SunriseEffect.MANDELBROT_EXTENDED]. At 0 it goes as deep as the simple one.
 * @property gradientCloudsPercent How thick the clouds are in the range [PERCENT_RANGE], for
 * [SunriseEffect.GRADIENT_EXTENDED]. At 0 the picture is the one of the simple gradient.
 * @property gradientCloudSpeedPercent How fast they drift in the range [GRADIENT_CLOUD_SPEED_RANGE].
 */
data class ExtendedEffects(
    val lastSimpleEffect: SunriseEffect = SunriseEffect.PLASMA,
    val plasmaSwirlPercent: Int = 40,
    val sunRaysPercent: Int = 40,
    val sunShimmerPercent: Int = 30,
    val sunGlowPercent: Int = 40,
    val fractalDepthPercent: Int = 40,
    val gradientCloudsPercent: Int = 40,
    val gradientCloudSpeedPercent: Int = 100,
) {
    init {
        require(!lastSimpleEffect.isExtended) { "lastSimpleEffect is an extended effect: $lastSimpleEffect" }
        require(plasmaSwirlPercent in PERCENT_RANGE) { "plasmaSwirlPercent out of range: $plasmaSwirlPercent" }
        require(sunRaysPercent in PERCENT_RANGE) { "sunRaysPercent out of range: $sunRaysPercent" }
        require(sunShimmerPercent in PERCENT_RANGE) { "sunShimmerPercent out of range: $sunShimmerPercent" }
        require(sunGlowPercent in PERCENT_RANGE) { "sunGlowPercent out of range: $sunGlowPercent" }
        require(fractalDepthPercent in PERCENT_RANGE) { "fractalDepthPercent out of range: $fractalDepthPercent" }
        require(gradientCloudsPercent in PERCENT_RANGE) { "gradientCloudsPercent out of range: $gradientCloudsPercent" }
        require(gradientCloudSpeedPercent in GRADIENT_CLOUD_SPEED_RANGE) {
            "gradientCloudSpeedPercent out of range: $gradientCloudSpeedPercent"
        }
    }

    companion object {
        /** The range of a setting that goes from none to full. */
        val PERCENT_RANGE: IntRange = 0..100

        /** The range of [gradientCloudSpeedPercent], the one of the simple plasma. */
        val GRADIENT_CLOUD_SPEED_RANGE: IntRange = 50..200
    }
}
