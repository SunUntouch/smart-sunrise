package de.sununtouch.smartsunrise.alarm

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.ToneGenerator
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import de.sununtouch.smartsunrise.SmartSunriseApplication
import de.sununtouch.smartsunrise.data.AppLog
import androidx.core.net.toUri
import de.sununtouch.smartsunrise.domain.AlarmSound
import de.sununtouch.smartsunrise.domain.GeneratedVoice
import de.sununtouch.smartsunrise.domain.VolumeCurve
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import kotlin.coroutines.resume
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Plays the alarm sound on the alarm stream.
 *
 * An alarm must never stay silent because of a broken sound. It falls back from the chosen sound over
 * the system sounds to a generated tone, also if playback fails later on.
 *
 * A longer sound blends into its own start when it repeats, as field recordings would jump audibly otherwise.
 */
class AudioController(private val context: Context, private val scope: CoroutineScope) {

    private val volume by lazy { (context.applicationContext as SmartSunriseApplication).container.alarmVolume }
    private var player: MediaPlayer? = null
    private var tone: ToneGenerator? = null
    private var playJob: Job? = null
    private var fadeJob: Job? = null
    private var loopJob: Job? = null
    private var incomingPlayer: MediaPlayer? = null
    private var currentGain = 0f
    private var gainOverride: Float? = null

    /** Raises the alarm volume and plays [sound], or else the next best sound. Returns before it can be heard. */
    fun start(sound: AlarmSound) {
        // Volume is set relative to the alarm stream, so the stream itself has to be at its maximum.
        volume.raise(this)
        play(sound, candidates(sound))
    }

    /** Changes the volume right away, also if the sound is still being prepared. */
    fun setVolumePercent(percent: Int) {
        fadeJob?.cancel()
        val gain = VolumeCurve.gain(percent.toDouble())
        gainOverride = gain
        setGain(gain)
    }

    /** Ends all sound and restores the alarm volume. Safe to call at any time, also when nothing plays. */
    fun stop() {
        gainOverride = null
        playJob?.cancel()
        fadeJob?.cancel()
        loopJob?.cancel()
        releasePlayer()
        tone?.release()
        tone = null
        volume.restore(this)
    }

    /** The sounds to try, best first. The generated tone in [play] is the last resort after these. */
    private fun candidates(sound: AlarmSound): List<Uri> = listOfNotNull(
        sound.uri?.toUri(),
        // These settings URIs also work when the system sound is a media file the app cannot read.
        Settings.System.DEFAULT_ALARM_ALERT_URI,
        Settings.System.DEFAULT_RINGTONE_URI,
    ).distinct()

    /** Plays the first sound of [remaining] that works. The rest stays available if playback fails later. */
    private fun play(sound: AlarmSound, remaining: List<Uri>) {
        playJob = scope.launch {
            for ((index, uri) in remaining.withIndex()) {
                val prepared = prepare(uri)
                if (prepared == null) {
                    AppLog.w(TAG, "Could not play $uri, trying the next sound")
                    continue
                }
                val isChosenSound = uri == sound.uri?.toUri()
                if (startPlayback(prepared, uri, sound, isChosenSound, remaining.drop(index + 1))) return@launch
            }
            startFallbackTone()
        }
    }

    /**
     * Returns a player ready to start, or null if [uri] cannot be played. The timeout covers sources
     * that never answer, so that a broken sound cannot hold back the alarm.
     */
    private suspend fun prepare(uri: Uri): MediaPlayer? {
        val source = playableSource(uri) ?: return null
        val mediaPlayer = MediaPlayer()
        val prepared = withTimeoutOrNull(PREPARE_TIMEOUT_MILLIS) {
            suspendCancellableCoroutine { continuation ->
                try {
                    mediaPlayer.setAudioAttributes(ALARM_ATTRIBUTES)
                    mediaPlayer.setDataSource(context, source)
                    mediaPlayer.isLooping = true
                    mediaPlayer.setOnPreparedListener { continuation.resume(true) }
                    mediaPlayer.setOnErrorListener { _, _, _ ->
                        if (continuation.isActive) continuation.resume(false)
                        true
                    }
                    mediaPlayer.prepareAsync()
                } catch (e: Exception) {
                    AppLog.w(TAG, "Could not open $uri", e)
                    continuation.resume(false)
                }
            }
        } ?: false

        if (!prepared) mediaPlayer.release()
        return mediaPlayer.takeIf { prepared }
    }

    /** A generated sound is written to a file first. If that fails, the alarm goes on with the next sound. */
    private suspend fun playableSource(uri: Uri): Uri? {
        val voice = GeneratedVoice.fromUri(uri.toString()) ?: return uri
        return shielded(TAG, "Could not write the generated sound") {
            withContext(Dispatchers.Default) { Uri.fromFile(GeneratedSoundFile.fileFor(context, voice)) }
        }
    }

    /**
     * Starts [mediaPlayer]. A player can also break right here or while it plays, and then throws instead of telling its
     * error listener. Either way the next sound of [fallbacks] has its turn (smart-sunrise#152).
     *
     * @return Whether it plays. If not, the caller goes on with the next sound.
     */
    private fun startPlayback(
        mediaPlayer: MediaPlayer,
        uri: Uri,
        sound: AlarmSound,
        isChosenSound: Boolean,
        fallbacks: List<Uri>,
    ): Boolean = shielded(TAG, "Could not start $uri, trying the next sound") {
        player = mediaPlayer
        val playNext = {
            dropPlayer()
            play(sound, fallbacks)
        }
        val onFailure = MediaPlayer.OnErrorListener { _, what, extra ->
            AppLog.w(TAG, "Playback failed ($what, $extra), trying the next sound")
            playNext()
            true
        }
        mediaPlayer.setOnErrorListener(onFailure)

        // The offset belongs to the chosen sound and means nothing for a fallback.
        val offsetMillis = sound.startOffsetSeconds * 1000
        val startMillis = if (isChosenSound && offsetMillis < mediaPlayer.duration) offsetMillis else 0
        if (startMillis > 0) mediaPlayer.seekTo(startMillis)
        AppLog.i(TAG, "Playing $uri from $startMillis of ${mediaPlayer.duration} ms")

        setGain(gainOverride ?: VolumeCurve.gainAt(sound, 0))
        mediaPlayer.start()
        // Reads whichever player is current, so it follows the blended repeats on its own.
        PlayingSounds.started(this, uri.toString()) { player?.currentPosition }

        if (gainOverride == null && sound.fadeInEnabled && sound.fadeInSeconds > 0) fadeJob = launchOnPlayer(playNext) { fadeIn(sound) }
        if (sound.blendRepeats && mediaPlayer.duration >= MIN_BLEND_LENGTH_MILLIS) {
            loopJob = launchOnPlayer(playNext) { blendRepeats(uri, startMillis, onFailure) }
        }
        true
    } ?: run {
        dropPlayer()
        false
    }

    /** Launches work on the current player, which goes on with the next sound by [playNext] if the player breaks meanwhile. */
    private fun launchOnPlayer(playNext: () -> Unit, block: suspend () -> Unit): Job = scope.launch {
        // Lets [startPlayback] finish first, as this would run right within it otherwise.
        yield()
        shielded(TAG, "The player broke, trying the next sound") { block() } ?: playNext()
    }

    /** Ends the current player with everything that works on it, before another sound has its turn. */
    private fun dropPlayer() {
        fadeJob?.cancel()
        loopJob?.cancel()
        releasePlayer()
    }

    private fun setGain(gain: Float) {
        currentGain = gain
        // While sounds blend, the loop below applies this gain to both of them.
        if (incomingPlayer == null) player?.setVolume(gain, gain)
    }

    /**
     * Starts each repeat a little before the sound ends and blends over to it. Every player also loops by itself,
     * so if a new one cannot be prepared, this just stops blending and the sound keeps playing.
     */
    private suspend fun blendRepeats(uri: Uri, startMillis: Int, onFailure: MediaPlayer.OnErrorListener) {
        // Right after a seek, the player can still report its old position.
        var earliestPosition = startMillis
        while (true) {
            val outgoing = player ?: return
            val position = maxOf(outgoing.currentPosition, earliestPosition)
            earliestPosition = 0
            delay((outgoing.duration - position - BLEND_MILLIS).coerceAtLeast(0).toLong())
            val incoming = prepare(uri)
            if (incoming == null) {
                AppLog.w(TAG, "Could not prepare the repeat of $uri, it repeats without blending")
                return
            }
            incomingPlayer = incoming
            incoming.setOnErrorListener(onFailure)
            incoming.setVolume(0f, 0f)
            incoming.start()
            // Otherwise a short remainder would jump back to the start in the middle of the blend.
            outgoing.isLooping = false
            AppLog.i(TAG, "Blending the repeat of $uri")

            val startedAt = SystemClock.elapsedRealtime()
            while (true) {
                val share = (SystemClock.elapsedRealtime() - startedAt).toFloat() / BLEND_MILLIS
                if (share >= 1f) break
                // Equal power keeps the sum at the same loudness, where a linear blend would dip halfway.
                val out = cos(share * PI / 2).toFloat()
                val into = sin(share * PI / 2).toFloat()
                outgoing.setVolume(currentGain * out, currentGain * out)
                incoming.setVolume(currentGain * into, currentGain * into)
                delay(BLEND_INTERVAL_MILLIS)
            }

            outgoing.setOnErrorListener(null)
            outgoing.release()
            player = incoming
            incomingPlayer = null
            setGain(currentGain)
        }
    }

    private suspend fun fadeIn(sound: AlarmSound) {
        val startedAt = SystemClock.elapsedRealtime()
        val fadeMillis = sound.fadeInSeconds * 1000L
        while (true) {
            val elapsed = SystemClock.elapsedRealtime() - startedAt
            setGain(VolumeCurve.gainAt(sound, elapsed))
            if (elapsed >= fadeMillis) break
            delay(FADE_INTERVAL_MILLIS)
        }
    }

    private fun startFallbackTone() {
        AppLog.e(TAG, "No sound could be played, using the generated tone")
        try {
            tone = ToneGenerator(AudioManager.STREAM_ALARM, ToneGenerator.MAX_VOLUME).apply {
                startTone(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK)
            }
        } catch (e: RuntimeException) {
            AppLog.e(TAG, "Could not start the generated tone", e)
        }
    }

    private fun releasePlayer() {
        PlayingSounds.stopped(this)
        player?.setOnErrorListener(null)
        player?.release()
        player = null
        incomingPlayer?.setOnErrorListener(null)
        incomingPlayer?.release()
        incomingPlayer = null
    }

    private companion object {
        const val TAG = "AudioController"
        const val PREPARE_TIMEOUT_MILLIS = 5_000L
        const val FADE_INTERVAL_MILLIS = 250L
        const val BLEND_MILLIS = 5_000L
        const val BLEND_INTERVAL_MILLIS = 100L

        /** Below this, it is a ringtone made to repeat, and blending would swallow much of it. */
        const val MIN_BLEND_LENGTH_MILLIS = 20_000

        val ALARM_ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
    }
}
