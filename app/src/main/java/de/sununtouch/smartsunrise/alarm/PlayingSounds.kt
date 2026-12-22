package de.sununtouch.smartsunrise.alarm

import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.LightPlayPulse
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.SunriseEffect

/**
 * The sounds the [AudioController]s play right now, with their playback position, so that the light play of the alarm
 * screen can pulse with them (smart-sunrise#104). Service and screen run in the same process; both read and write on
 * the main thread, the lock only guards against a stray caller.
 */
internal object PlayingSounds {

    /**
     * One playing sound.
     *
     * @property uri The address of the sound as the alarm stores it, also for a generated sound, which plays from a
     * file of its own.
     */
    class Playing(val uri: String, private val position: () -> Int?) {
        /** Milliseconds into the sound, or null if the player cannot tell (any more). */
        fun positionMillis(): Int? = try {
            position()
        } catch (_: IllegalStateException) {
            // A player that was released in the meantime.
            null
        }
    }

    private val playing = LinkedHashMap<Any, Playing>()

    /** [owner] plays [uri] now; [position] reads its playback position. Replaces what [owner] played before. */
    @Synchronized
    fun started(owner: Any, uri: String, position: () -> Int?) {
        playing.remove(owner)
        playing[owner] = Playing(uri, position)
    }

    /** [owner] plays nothing any more. */
    @Synchronized
    fun stopped(owner: Any) {
        playing.remove(owner)
    }

    /** The sound that started last and still plays: the alarm sound once it rings, before that the lead sound. */
    @Synchronized
    fun newest(): Playing? = playing.values.lastOrNull()
}

/**
 * The sounds whose loudness the alarm screen works out ahead of time for the pulse of the light play: the alarm sound
 * and, if it has one, the sound before the alarm. Empty unless [light] is a light play that pulses. A sound that is
 * not chosen plays the system sound at [defaultUri]. Sounds that only a fallback brings are worked out when they start.
 */
internal fun pulseSoundUris(alarm: Alarm, light: ScreenLight?, defaultUri: String): List<String> {
    if (light?.effect != SunriseEffect.LIGHT_PLAY || light.lightPlayPulse == LightPlayPulse.OFF) return emptyList()
    val leadUri = if (alarm.leadSound.enabled) alarm.leadSound.uri ?: defaultUri else null
    return listOfNotNull(alarm.sound.uri ?: defaultUri, leadUri).distinct()
}
