package de.sununtouch.smartsunrise.ui.lightplay

import de.sununtouch.smartsunrise.domain.SunriseEffect

/** The shaders of [effect] do not compile or link on this device. The other effects may still work. */
internal class EffectShaderException(val effect: SunriseEffect, cause: Throwable) :
    RuntimeException("The shaders of $effect failed", cause)

/**
 * The programs of one graphics context, each built when it is first needed. A program that cannot be built names its
 * effect in the exception, so that only this effect falls back.
 *
 * @param build Builds a program from the source of its fragment shader, and throws if the driver refuses it.
 */
internal class EffectPrograms<P : Any>(private val build: (fragmentSource: String) -> P) {
    private val programs = HashMap<Any, P>()

    /**
     * The program known by [key], built from [source] on first use.
     *
     * @throws EffectShaderException if it cannot be built.
     */
    fun of(effect: SunriseEffect, key: Any, source: () -> String): P = programs[key] ?: try {
        build(if (effect == brokenEffect) source() + "\n#error broken for a test\n" else source()).also { programs[key] = it }
    } catch (e: RuntimeException) {
        throw EffectShaderException(effect, e)
    }

    /** Forgets all programs, which are gone with their graphics context. */
    fun clear() = programs.clear()

    companion object {
        /**
         * An effect whose shaders shall not compile, to test its fallback on a device whose driver takes them all. Only
         * the test receiver of the debug build sets it.
         */
        @Volatile
        var brokenEffect: SunriseEffect? = null
    }
}

/**
 * What cannot be drawn on this device: single effects whose shaders failed, or everything once the driver itself did.
 *
 * @property all Whether the driver failed as such, which no extended effect survives.
 * @property effects The effects whose shaders failed.
 */
internal data class DrawingFailures(val all: Boolean = false, val effects: Set<SunriseEffect> = emptySet()) {

    /** These failures and [error]. */
    fun with(error: Throwable): DrawingFailures =
        if (error is EffectShaderException) copy(effects = effects + error.effect) else copy(all = true)

    /** Whether [effect] is known not to work. The simple effects always work. */
    fun affect(effect: SunriseEffect): Boolean = effect.isExtended && (all || effect in effects)
}
