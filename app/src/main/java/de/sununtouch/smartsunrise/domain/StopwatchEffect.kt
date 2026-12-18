package de.sununtouch.smartsunrise.domain

import kotlin.random.Random

/** A short playful effect on the time of the stopwatch. [RANDOM] picks one of the others each time. */
enum class StopwatchEffect {
    PULSE, FADE, ECHO, COLOR, SHAKE, RING, RAYS, WAVE, RANDOM;

    companion object {
        val PLAYABLE = entries - RANDOM

        /** The effects to play, where each [RANDOM] becomes one of the others that is not played anyway. */
        fun resolved(effects: Set<StopwatchEffect>, random: Random = Random.Default): Set<StopwatchEffect> {
            val chosen = (effects - RANDOM).toMutableSet()
            if (RANDOM in effects) (PLAYABLE - chosen).randomOrNull(random)?.let(chosen::add)
            return chosen
        }
    }
}

/** Plays [effects] together whenever the stopwatch passes a whole multiple of [intervalSeconds]. */
data class StopwatchEffectRule(val intervalSeconds: Int, val effects: Set<StopwatchEffect>) {

    init {
        require(effects.isNotEmpty()) { "A rule needs at least one effect" }
    }

    companion object {
        /** The intervals on offer, from five seconds to an hour. */
        val INTERVALS = listOf(5, 10, 15, 30, 60, 120, 300, 600, 900, 1800, 3600)

        private const val RULE_SEPARATOR = ";"
        private const val PART_SEPARATOR = "="
        private const val EFFECT_SEPARATOR = "+"
        private const val MILLIS_PER_SECOND = 1000L

        /**
         * The effects for the step of the stopwatch from [fromMillis] to [toMillis], or none if it passed no interval.
         * If it passed several, the longest one wins, as it is the rarer moment, or with [together] all of them play at
         * once. A stopwatch going back plays nothing.
         */
        fun effectsFor(
            rules: List<StopwatchEffectRule>,
            fromMillis: Long,
            toMillis: Long,
            together: Boolean = false,
        ): Set<StopwatchEffect> {
            if (toMillis <= fromMillis) return emptySet()
            val met = rules.filter {
                val interval = it.intervalSeconds * MILLIS_PER_SECOND
                fromMillis / interval < toMillis / interval
            }
            return if (together) {
                met.flatMap { it.effects }.toSet()
            } else {
                met.maxByOrNull { it.intervalSeconds }?.effects.orEmpty()
            }
        }

        fun listToText(rules: List<StopwatchEffectRule>): String = rules.joinToString(RULE_SEPARATOR) { rule ->
            rule.intervalSeconds.toString() + PART_SEPARATOR + rule.effects.joinToString(EFFECT_SEPARATOR) { it.name }
        }

        /** Leaves out what it cannot read, so that a broken entry does not cost the others. */
        fun listFromText(text: String?): List<StopwatchEffectRule> =
            text.orEmpty().split(RULE_SEPARATOR).mapNotNull { part ->
                val pieces = part.split(PART_SEPARATOR)
                val seconds = pieces.getOrNull(0)?.toIntOrNull()?.takeIf { it > 0 }
                val effects = pieces.getOrNull(1).orEmpty().split(EFFECT_SEPARATOR)
                    .mapNotNull { name -> StopwatchEffect.entries.firstOrNull { it.name == name } }
                    .toSet()
                if (pieces.size == 2 && seconds != null && effects.isNotEmpty()) StopwatchEffectRule(seconds, effects) else null
            }
    }
}
