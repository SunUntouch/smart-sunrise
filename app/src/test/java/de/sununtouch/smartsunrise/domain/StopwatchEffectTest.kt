package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class StopwatchEffectTest {

    private val rules = listOf(
        StopwatchEffectRule(10, setOf(StopwatchEffect.PULSE)),
        StopwatchEffectRule(60, setOf(StopwatchEffect.RAYS, StopwatchEffect.RING)),
    )

    @Test
    fun `an effect plays when the stopwatch passes its interval`() {
        assertEquals(setOf(StopwatchEffect.PULSE), StopwatchEffectRule.effectsFor(rules, 9_950, 10_000))
        assertEquals(setOf(StopwatchEffect.PULSE), StopwatchEffectRule.effectsFor(rules, 19_990, 20_040))
        assertTrue(StopwatchEffectRule.effectsFor(rules, 10_000, 10_050).isEmpty())
    }

    @Test
    fun `the start plays nothing`() {
        assertTrue(StopwatchEffectRule.effectsFor(rules, 0, 50).isEmpty())
    }

    @Test
    fun `the longest interval wins when several meet, unless they play together`() {
        assertEquals(setOf(StopwatchEffect.RAYS, StopwatchEffect.RING), StopwatchEffectRule.effectsFor(rules, 59_960, 60_010))
        assertEquals(
            setOf(StopwatchEffect.PULSE, StopwatchEffect.RAYS, StopwatchEffect.RING),
            StopwatchEffectRule.effectsFor(rules, 59_960, 60_010, together = true),
        )
    }

    @Test
    fun `a stopwatch going back plays nothing`() {
        assertTrue(StopwatchEffectRule.effectsFor(rules, 70_000, 0).isEmpty())
    }

    @Test
    fun `random adds an effect that is not played anyway`() {
        val picked = StopwatchEffect.resolved(setOf(StopwatchEffect.RANDOM, StopwatchEffect.PULSE), Random(1))

        assertEquals(2, picked.size)
        assertTrue(StopwatchEffect.PULSE in picked)
        assertFalse(StopwatchEffect.RANDOM in picked)
        assertEquals(setOf(StopwatchEffect.WAVE), StopwatchEffect.resolved(setOf(StopwatchEffect.WAVE), Random(1)))
    }

    @Test
    fun `rules survive the text they are stored as, and broken entries are left out`() {
        assertEquals(rules, StopwatchEffectRule.listFromText(StopwatchEffectRule.listToText(rules)))
        assertEquals(
            listOf(StopwatchEffectRule(30, setOf(StopwatchEffect.RANDOM)), StopwatchEffectRule(5, setOf(StopwatchEffect.ECHO))),
            StopwatchEffectRule.listFromText("x=PULSE;30=RANDOM;0=PULSE;15=GONE;5;5=ECHO+GONE"),
        )
        assertEquals(emptyList<StopwatchEffectRule>(), StopwatchEffectRule.listFromText(null))
    }
}
