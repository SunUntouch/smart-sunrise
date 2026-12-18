package de.sununtouch.smartsunrise.domain

/**
 * The pages of the settings (EI1), in the order of the main list. The main list shows them in three groups, see
 * [GROUPS].
 *
 * @property key The name of the page in a route such as `settings?page=alarm`, which other screens, notifications and
 * `open_route` use to open a page directly. It must stay the same once released.
 */
enum class SettingsPage(val key: String) {
    APPEARANCE("appearance"),
    ALARM("alarm"),
    NOTIFICATIONS("notifications"),
    EXTERNAL_REQUESTS("external"),
    CLOCKS_AND_WIDGETS("clocks"),
    BACKUP("backup"),
    REMOTE_CONTROL("remote"),
    SYSTEM("system"),
    ABOUT("about"),
    ;

    companion object {
        /** The groups of the main list, as in the draft: settings, then clocks, the backup and the system, then the app itself. */
        val GROUPS: List<List<SettingsPage>> = listOf(
            listOf(APPEARANCE, ALARM, NOTIFICATIONS, EXTERNAL_REQUESTS),
            listOf(CLOCKS_AND_WIDGETS, BACKUP, REMOTE_CONTROL, SYSTEM),
            listOf(ABOUT),
        )

        /** The page with [key], or null for none or an unknown one, which then shows the main list. */
        fun fromKey(key: String?): SettingsPage? = entries.firstOrNull { it.key == key }

        /**
         * The page shown beside the main list in the two-pane view, which always shows one: the chosen [page], or the
         * first one while none is chosen.
         */
        fun shownBeside(page: SettingsPage?): SettingsPage = page ?: entries.first()
    }
}

/**
 * The language of the app, chosen in the app from Android 13 on (S2). Everything else follows the system.
 *
 * @property tag The language tag given to Android, empty for the language of the system.
 */
enum class AppLanguage(val tag: String) {
    SYSTEM(""),
    ENGLISH("en"),
    GERMAN("de"),
    ;

    companion object {
        /**
         * The language for the language tags Android reports for the app, such as `de-DE` or `en,de`. Only the first
         * one counts, and a language the app does not have counts as the system language, as Android then falls back
         * to that as well.
         */
        fun fromTags(tags: String): AppLanguage {
            val language = tags.split(',').first().trim().substringBefore('-').substringBefore('_').lowercase()
            if (language.isEmpty()) return SYSTEM
            return entries.firstOrNull { it != SYSTEM && it.tag == language } ?: SYSTEM
        }
    }
}
