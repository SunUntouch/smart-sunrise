package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class TypeGrowthTest {

    @Test
    fun `at 200 percent times grow by 30, titles by 70 and text by 100 percent`() {
        assertEquals(1.3f, TypeGrowth.TIME.factor(2f), 1e-6f)
        assertEquals(1.7f, TypeGrowth.TITLE.factor(2f), 1e-6f)
        assertEquals(2f, TypeGrowth.FULL.factor(2f), 1e-6f)
    }

    @Test
    fun `at 100 percent nothing changes`() {
        TypeGrowth.entries.forEach { assertEquals(1f, it.factor(1f), 1e-6f) }
    }

    @Test
    fun `smaller fonts shrink every role fully`() {
        TypeGrowth.entries.forEach { assertEquals(0.85f, it.factor(0.85f), 1e-6f) }
    }

    @Test
    fun `labels stop growing at 130 percent`() {
        assertEquals(1.15f, TypeGrowth.cappedFactor(1.15f), 1e-6f)
        assertEquals(1.3f, TypeGrowth.cappedFactor(2f), 1e-6f)
    }
}
