package de.sununtouch.smartsunrise.data

import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** The name of the key behind [de.sununtouch.smartsunrise.domain.AppSettings.settingsReset]. */
internal const val SETTINGS_RESET_KEY = "settings_reset"

/** The name of the key behind [de.sununtouch.smartsunrise.domain.AppSettings.editorModeChosen]. */
internal const val EDITOR_MODE_CHOSEN_KEY = "editor_mode_chosen"

/** The name of the key behind [de.sununtouch.smartsunrise.domain.AppSettings.tutorialDone]. */
internal const val TUTORIAL_DONE_KEY = "tutorial_done"

/** Where [keepDamagedCopy] keeps the damaged file: next to it, one copy only, a newer one replaces it. */
fun corruptSettingsCopy(settingsFile: File): File = File(settingsFile.parentFile, settingsFile.name + ".corrupt")

/**
 * Replaces a damaged settings file with the defaults, so that the app and its alarms go on instead of failing at every
 * read. The damaged file is copied aside first, for a look at it later; a failed copy is logged and changes nothing
 * else. The defaults carry the mark for the card that tells the user about it.
 *
 * The defaults also count the editor mode as chosen and the guided tour as done (smart-sunrise#78): whoever lost the
 * file has used the app before and usually has alarms, so asking for the editor mode again or starting the tour over
 * would only get in the way; the card already explains what happened. The editor mode itself stays at its default.
 *
 * Alarms and templates live in their own databases and are not touched.
 */
fun settingsCorruptionHandler(settingsFile: File): ReplaceFileCorruptionHandler<Preferences> =
    ReplaceFileCorruptionHandler { error ->
        AppLog.e(TAG, "The settings file is damaged and is replaced by the defaults", error)
        keepDamagedCopy(settingsFile)
        mutablePreferencesOf(
            booleanPreferencesKey(SETTINGS_RESET_KEY) to true,
            booleanPreferencesKey(EDITOR_MODE_CHOSEN_KEY) to true,
            booleanPreferencesKey(TUTORIAL_DONE_KEY) to true,
        )
    }

/** Copies the damaged [file] aside for a look at it later. A failed copy is only logged. */
internal fun keepDamagedCopy(file: File) {
    try {
        Files.copy(file.toPath(), corruptSettingsCopy(file).toPath(), StandardCopyOption.REPLACE_EXISTING)
    } catch (e: IOException) {
        AppLog.w(TAG, "Could not keep a copy of the damaged file ${file.name}", e)
    } catch (e: SecurityException) {
        AppLog.w(TAG, "Could not keep a copy of the damaged file ${file.name}", e)
    }
}

private const val TAG = "SettingsCorruption"
