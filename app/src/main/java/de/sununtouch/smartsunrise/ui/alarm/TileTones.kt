package de.sununtouch.smartsunrise.ui.alarm

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import de.sununtouch.smartsunrise.domain.TileSequence
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * Plays the note of each tile of the memory task. The notes are made right here, short and soft, and play on the alarm
 * stream like the alarm itself, so that they are heard on a phone that is set to silent. A note that cannot play is left
 * out, as the task works without sound as well.
 */
internal class TileTones(private val volumePercent: Int) {
    private val tracks = arrayOfNulls<AudioTrack>(TileSequence.TILE_COUNT)

    fun play(tile: Int) {
        runCatching {
            val track = tracks[tile] ?: create(TileSequence.noteHz(tile)).also {
                it.setVolume(volumePercent / PERCENT)
                tracks[tile] = it
            }
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.stop()
            track.reloadStaticData()
            track.play()
        }
    }

    fun release() {
        tracks.forEach { it?.release() }
        tracks.fill(null)
    }

    /** A sine with a short rise and a longer fall, like a soft bell. */
    private fun create(hz: Double): AudioTrack {
        val count = SAMPLE_RATE * NOTE_MILLIS / MILLIS_PER_SECOND
        val rise = SAMPLE_RATE * RISE_MILLIS / MILLIS_PER_SECOND
        val samples = ShortArray(count) { index ->
            val envelope = min(index.toDouble() / rise, 1.0) * (1 - index.toDouble() / count)
            (sin(2 * PI * hz * index / SAMPLE_RATE) * envelope * LOUDNESS * Short.MAX_VALUE).toInt().toShort()
        }
        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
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
            .setBufferSizeInBytes(count * Short.SIZE_BYTES)
            .build()
            .apply { write(samples, 0, samples.size) }
    }

    companion object {
        private const val SAMPLE_RATE = 44_100
        private const val NOTE_MILLIS = 450
        private const val RISE_MILLIS = 8
        private const val MILLIS_PER_SECOND = 1_000
        // Quiet on purpose: at the full volume of the alarm, louder notes were far too loud on the test phone.
        private const val LOUDNESS = 0.32
        private const val PERCENT = 100f

        /** How long a note sounds, for a task that waits for the last one before it closes. */
        const val NOTE_LENGTH_MILLIS = NOTE_MILLIS.toLong()
    }
}
