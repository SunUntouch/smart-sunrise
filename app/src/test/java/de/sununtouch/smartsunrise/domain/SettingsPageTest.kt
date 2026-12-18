package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsPageTest {

    @Test
    fun `the main list has nine entries in three groups in the order of the draft`() {
        assertEquals(
            listOf(
                listOf(
                    SettingsPage.APPEARANCE,
                    SettingsPage.ALARM,
                    SettingsPage.NOTIFICATIONS,
                    SettingsPage.EXTERNAL_REQUESTS,
                ),
                listOf(
                    SettingsPage.CLOCKS_AND_WIDGETS,
                    SettingsPage.BACKUP,
                    SettingsPage.REMOTE_CONTROL,
                    SettingsPage.SYSTEM,
                ),,
                listOf(SettingsPage.ABOUT),
            ),
            SettingsPage.GROUPS,
        )
        assertEquals(SettingsPage.entries, SettingsPage.GROUPS.flatten())
    }

    @Test
    fun `a page is found by its key in a route`() {
        SettingsPage.entries.forEach { assertEquals(it, SettingsPage.fromKey(it.key)) }
        assertEquals(SettingsPage.ALARM, SettingsPage.fromKey("alarm"))
    }

    @Test
    fun `no key or an unknown one opens the main list`() {
        assertNull(SettingsPage.fromKey(null))
        assertNull(SettingsPage.fromKey(""))
        assertNull(SettingsPage.fromKey("ALARM"))
    }

    @Test
    fun `the keys are unique`() {
        assertEquals(SettingsPage.entries.size, SettingsPage.entries.map { it.key }.toSet().size)
    }

    @Test
    fun `beside the main list the first page shows until one is chosen`() {
        assertEquals(SettingsPage.APPEARANCE, SettingsPage.shownBeside(null))
        assertEquals(SettingsPage.ABOUT, SettingsPage.shownBeside(SettingsPage.ABOUT))
    }

    @Test
    fun `the language follows the first tag Android reports`() {
        assertEquals(AppLanguage.GERMAN, AppLanguage.fromTags("de-DE"))
        assertEquals(AppLanguage.GERMAN, AppLanguage.fromTags("de"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromTags("en-GB,de-DE"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromTags("EN_us"))
    }

    @Test
    fun `no tag or a language the app does not have is the system language`() {
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTags(""))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTags("fr-FR"))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTags(" "))
    }

    @Test
    fun `the last step of the tour points at the system entry of the settings`() {
        val last = TutorialStep.entries.last()
        assertEquals(TutorialStep.RESTART, last)
        assertEquals(TutorialScreen.SETTINGS, last.screen)
        assertEquals(TutorialTarget.SYSTEM_SETTINGS_ENTRY, last.target)
        assertNull(TutorialFlow.next(last))
    }
}
