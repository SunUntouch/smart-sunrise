package de.sununtouch.smartsunrise.domain

import kotlin.math.floor

/** The helpers of the shaders (`LightPlayShaders.HEADER`) on the processor, so that a still shows the same picture. */
internal object ShaderMath {

    fun mix(from: Float, to: Float, share: Float) = from + (to - from) * share

    fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** GLSL's mod, which stays positive for a negative [x]. */
    private fun mod(x: Float, y: Float) = x - y * floor(x / y)

    /**
     * The permutation polynomial of Stefan Gustavson's webgl-noise (MIT licence): every value is a whole number
     * below 2^24, exact in any float, so the shader shows no seams along the lattice lines.
     */
    private fun permute(x: Float) = mod((x * 34f + 1f) * x, 289f)

    fun hash(x: Float, y: Float): Float = permute(permute(mod(x, 289f)) + mod(y, 289f)) / 289f

    /** Smooth value noise from 0 to 1, as in the shader. */
    fun noise(x: Float, y: Float): Float {
        val cellX = floor(x)
        val cellY = floor(y)
        val fx = x - cellX
        val fy = y - cellY
        val ux = fx * fx * (3f - 2f * fx)
        val uy = fy * fy * (3f - 2f * fy)
        val bottom = mix(hash(cellX, cellY), hash(cellX + 1f, cellY), ux)
        val top = mix(hash(cellX, cellY + 1f), hash(cellX + 1f, cellY + 1f), ux)
        return mix(bottom, top, uy)
    }
}
