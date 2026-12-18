package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TutorialFlowTest {

    @Test
    fun `the tour starts at the add button of the list`() {
        assertEquals(TutorialStep.ADD_ALARM, TutorialFlow.first)
        assertEquals(TutorialScreen.LIST, TutorialFlow.first.screen)
    }

    @Test
    fun `next stays on the screen of the step`() {
        assertEquals(TutorialStep.REPEAT_DAYS, TutorialFlow.next(TutorialStep.ALARM_TIME))
        assertEquals(TutorialStep.ALARM_CARD, TutorialFlow.next(TutorialStep.ALARM_SWITCH))
    }

    @Test
    fun `next on the add button skips the editor`() {
        assertEquals(TutorialStep.ALARM_SWITCH, TutorialFlow.next(TutorialStep.ADD_ALARM))
    }

    @Test
    fun `steps that can only go on by a tap offer no next`() {
        assertFalse(TutorialFlow.canGoNext(TutorialStep.SAVE))
        assertFalse(TutorialFlow.canGoNext(TutorialStep.SETTINGS))
        assertNull(TutorialFlow.next(TutorialStep.RESTART))
        assertTrue(TutorialFlow.canGoNext(TutorialStep.ADD_ALARM))
    }

    @Test
    fun `opening the editor from the add button goes on there`() {
        assertEquals(TutorialStep.ALARM_TIME, TutorialFlow.onScreen(TutorialStep.ADD_ALARM, TutorialScreen.EDITOR))
    }

    @Test
    fun `leaving the editor in the middle goes on at the list`() {
        assertEquals(TutorialStep.ALARM_SWITCH, TutorialFlow.onScreen(TutorialStep.REPEAT_DAYS, TutorialScreen.LIST))
        assertEquals(TutorialStep.ALARM_SWITCH, TutorialFlow.onScreen(TutorialStep.SAVE, TutorialScreen.LIST))
    }

    @Test
    fun `the step stays on its own screen and on unknown screens`() {
        assertEquals(TutorialStep.LIGHT, TutorialFlow.onScreen(TutorialStep.LIGHT, TutorialScreen.EDITOR))
        assertEquals(TutorialStep.ALARM_CARD, TutorialFlow.onScreen(TutorialStep.ALARM_CARD, TutorialScreen.OTHER))
    }

    @Test
    fun `steps behind are never shown again`() {
        // Opening an alarm from the list late in the tour has no editor step left, so the tour waits for the list.
        assertEquals(TutorialStep.RINGING, TutorialFlow.onScreen(TutorialStep.RINGING, TutorialScreen.EDITOR))
    }

    @Test
    fun `the settings step goes on in the settings`() {
        assertEquals(TutorialStep.RESTART, TutorialFlow.onScreen(TutorialStep.SETTINGS, TutorialScreen.SETTINGS))
    }

    @Test
    fun `positions count from one to the number of steps`() {
        assertEquals(1, TutorialFlow.position(TutorialStep.ADD_ALARM))
        assertEquals(TutorialFlow.count, TutorialFlow.position(TutorialStep.RESTART))
    }
}
