package de.sununtouch.smartsunrise.ui.games

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/** What happened in a game, each with its own short tune and vibration. */
internal enum class GameCue(val notes: List<Double>, val noteMillis: Int, val vibrateMillis: Long) {
    POINT(listOf(880.0), 60, 0),
    BEAT(listOf(330.0), 40, 0),
    HIT(listOf(196.0, 147.0), 90, 60),
    OVER(listOf(440.0, 349.2, 261.6), 140, 220),
    RECORD(listOf(523.3, 659.3, 784.0, 1046.5), 110, 120),
}

/**
 * The sounds and vibrations of the small games, both off unless switched on in the games screen. The sounds are made
 * right here and play on the media volume, as games are no alarm, and each cue is made only once.
 */
internal class GameFeedback(context: Context, private val sounds: Boolean, private val vibrates: Boolean) {
    private val vibrator = context.getSystemService(Vibrator::class.java)
    private val tracks = mutableMapOf<GameCue, AudioTrack>()

    fun play(cue: GameCue) {
        if (sounds) {
            runCatching {
                val track = tracks.getOrPut(cue) { create(cue) }
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.stop()
                track.reloadStaticData()
                track.play()
            }
        }
        if (vibrates && cue.vibrateMillis > 0) {
            runCatching { vibrator?.vibrate(VibrationEffect.createOneShot(cue.vibrateMillis, VibrationEffect.DEFAULT_AMPLITUDE)) }
        }
    }

    fun release() {
        tracks.values.forEach { it.release() }
        tracks.clear()
    }

    /** The notes of [cue] one after the other, each with a short rise and a fall, like a small bell. */
    private fun create(cue: GameCue): AudioTrack {
        val perNote = SAMPLE_RATE * cue.noteMillis / MILLIS_PER_SECOND
        val rise = SAMPLE_RATE * RISE_MILLIS / MILLIS_PER_SECOND
        val samples = ShortArray(perNote * cue.notes.size) { index ->
            val hz = cue.notes[index / perNote]
            val inNote = index % perNote
            val envelope = min(inNote.toDouble() / rise, 1.0) * (1 - inNote.toDouble() / perNote)
            (sin(2 * PI * hz * inNote / SAMPLE_RATE) * envelope * LOUDNESS * Short.MAX_VALUE).toInt().toShort()
        }
        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(samples.size * Short.SIZE_BYTES)
            .build()
            .apply { write(samples, 0, samples.size) }
    }

    private companion object {
        const val SAMPLE_RATE = 44_100
        const val RISE_MILLIS = 5
        const val MILLIS_PER_SECOND = 1_000
        const val LOUDNESS = 0.35
    }
}

/** Made again when a switch changes, and released when the game is left. */
@Composable
internal fun rememberGameFeedback(sounds: Boolean, vibrates: Boolean): GameFeedback {
    val context = LocalContext.current
    val feedback = remember(sounds, vibrates) { GameFeedback(context, sounds, vibrates) }
    DisposableEffect(feedback) { onDispose { feedback.release() } }
    return feedback
}
