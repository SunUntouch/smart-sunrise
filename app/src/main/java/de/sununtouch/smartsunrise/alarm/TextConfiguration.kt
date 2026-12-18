package de.sununtouch.smartsunrise.alarm

import android.content.res.Configuration

/**
 * The parts of the configuration that the texts and buttons of notifications and widgets are chosen for: the language,
 * and the font size, as large fonts get fewer and shorter buttons.
 */
internal class TextConfiguration(initial: Configuration) {
    private var locales = initial.locales
    private var fontScale = initial.fontScale

    /** Takes over [new] and tells whether language or font size are different from before. */
    fun changesTo(new: Configuration): Boolean {
        if (new.locales == locales && new.fontScale == fontScale) return false
        locales = new.locales
        fontScale = new.fontScale
        return true
    }
}
