package de.sununtouch.smartsunrise.alarm

import android.content.ContentResolver
import android.content.Context
import androidx.annotation.RawRes
import androidx.annotation.StringRes
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.domain.BeepVoice
import de.sununtouch.smartsunrise.domain.BirdVoice
import de.sununtouch.smartsunrise.domain.ChimeVoice
import de.sununtouch.smartsunrise.domain.GeneratedVoice
import de.sununtouch.smartsunrise.domain.SeaVoice
import de.sununtouch.smartsunrise.domain.WindVoice

/** The menus that the sounds of the app are grouped in. */
internal enum class SoundFamily(@param:StringRes val title: Int) {
    BIRDS(R.string.alarm_sound_family_birds),
    SEA(R.string.alarm_sound_family_sea),
    SIGNALS(R.string.alarm_sound_family_signals),
    ;

    val sounds: List<BundledSound> get() = BundledSound.entries.filter { it.family == this }
}

/**
 * The sounds that come with the app. They play like any other sound, with the same fallbacks, and need no
 * permission. An alarm stores the resource by name, as the numeric ID can change with every build.
 *
 * @property voice The normal settings of a sound the app writes itself. Such a sound has no file.
 */
internal enum class BundledSound(
    val family: SoundFamily,
    @param:StringRes val title: Int,
    @param:RawRes val raw: Int? = null,
    val voice: GeneratedVoice? = null,
) {
    FOREST(SoundFamily.BIRDS, R.string.alarm_sound_forest, raw = R.raw.bird_forest),
    SPARROWS(SoundFamily.BIRDS, R.string.alarm_sound_sparrows, raw = R.raw.bird_sparrows),
    ARTIFICIAL_BIRD(SoundFamily.BIRDS, R.string.alarm_sound_artificial, voice = BirdVoice()),
    SEA_WAVES(SoundFamily.SEA, R.string.alarm_sound_sea_waves, raw = R.raw.sea_waves),
    ARTIFICIAL_SEA(SoundFamily.SEA, R.string.alarm_sound_artificial_sea, voice = SeaVoice()),
    ARTIFICIAL_WIND(SoundFamily.SEA, R.string.alarm_sound_artificial_wind, voice = WindVoice()),
    GONG(SoundFamily.SIGNALS, R.string.alarm_sound_gong, voice = ChimeVoice()),
    DIGITAL_BEEP(SoundFamily.SIGNALS, R.string.alarm_sound_beep, voice = BeepVoice()),
    ;

    /** What an alarm stores to play this sound, which is the normal settings for a generated one. */
    fun uri(context: Context): String = raw?.let {
        "${ContentResolver.SCHEME_ANDROID_RESOURCE}://${context.packageName}/raw/" +
            context.resources.getResourceEntryName(it)
    } ?: requireNotNull(voice).toUri()

    companion object {
        fun of(context: Context, uri: String?): BundledSound? {
            val voice = GeneratedVoice.fromUri(uri)
            return if (voice != null) {
                entries.first { it.voice?.let { normal -> normal::class == voice::class } == true }
            } else {
                entries.find { it.uri(context) == uri }
            }
        }
    }
}
