package de.sununtouch.smartsunrise.alarm

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.RingtoneManager
import androidx.core.net.toUri
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.domain.AudioEnvelope
import de.sununtouch.smartsunrise.domain.GeneratedVoice
import de.sununtouch.smartsunrise.domain.PowerSteps
import java.io.FileNotFoundException
import java.nio.ByteOrder
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Works out the [AudioEnvelope] of alarm sounds in the background and keeps the last few, for the pulse of the light
 * play (smart-sunrise#104). A sound that cannot be decoded (a format without a decoder, a file that is gone, a system
 * sound the app may not read) simply gives no pulse: it is remembered as failed and not tried again.
 *
 * Decoding needs no permission and plays nothing. A 57 s sound takes about 0.65 s on a phone; longer ones are worked
 * out for their first [MAX_SECONDS] only.
 */
internal object SoundEnvelopes {

    /** Enough for the alarm sound, the lead sound and a fallback of one run. */
    private const val KEPT = 4

    /** Ten minutes of a long sound, which is more than a run plays of it, at about 0.5 MB. */
    private const val MAX_SECONDS = 600
    private const val TIMEOUT_MICROS = 10_000L

    /** Wall-clock limit of one sound; a phone needs about 0.65 s for a minute of sound. */
    private const val DEADLINE_NANOS = 15_000_000_000L

    /** Empty waits of [TIMEOUT_MICROS] each after the last input before the decoder is given up: about a second. */
    private const val MAX_IDLE_AFTER_INPUT = 100
    private const val IDLE_SECONDS = 30L
    private const val TAG = "SoundEnvelopes"

    private val envelopes = object : LinkedHashMap<String, AudioEnvelope>(KEPT, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, AudioEnvelope>?) = size > KEPT
    }
    private val failed = HashSet<String>()
    private val pending = HashSet<String>()

    /** One thread that ends when there is nothing to do, at a low priority, as the alarm itself comes first. */
    private val worker = ThreadPoolExecutor(0, 1, IDLE_SECONDS, TimeUnit.SECONDS, LinkedBlockingQueue()) { task ->
        Thread(task, TAG).apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
        }
    }

    /** The envelope of [uri] if it is worked out by now, else null. */
    @Synchronized
    fun get(uri: String): AudioEnvelope? = envelopes[uri]

    /** Starts working out [uri] unless it is known, in the works or failed before. Returns at once. */
    fun prepare(context: Context, uri: String) {
        synchronized(this) {
            if (uri in envelopes || uri in pending || uri in failed) return
            pending += uri
        }
        val appContext = context.applicationContext
        worker.execute {
            val envelope = try {
                val begin = System.nanoTime()
                decode(appContext, uri).also {
                    AppLog.i(TAG, "Worked out ${it.durationSeconds} s of $uri in ${(System.nanoTime() - begin) / 1_000_000} ms")
                }
            } catch (e: Throwable) {
                // Any failure of a decoder, even an error of the runtime, only means no pulse; the sound itself is
                // played by the AudioController.
                AppLog.w(TAG, "No pulse for $uri", e)
                null
            }
            synchronized(this) {
                pending -= uri
                if (envelope != null) envelopes[uri] = envelope else failed += uri
            }
        }
    }

    /** Decodes the sound in [uri]. Takes a while for a long sound: never on the main thread. */
    private fun decode(context: Context, uri: String): AudioEnvelope {
        // A generated sound is computed directly, as its file may be written by the player at the same moment.
        GeneratedVoice.fromUri(uri)?.let { voice ->
            val steps = PowerSteps(GeneratedVoice.SAMPLE_RATE, channels = 1, MAX_SECONDS)
            for (sample in voice.render()) steps.add(sample / SHORT_SCALE)
            return steps.toEnvelope()
        }

        open(context, uri).use { file ->
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(file)
                return decodeTrack(extractor)
            } finally {
                extractor.release()
            }
        }
    }

    /**
     * Opens the first readable of [readableSources] for [uri]. MediaExtractor cannot open a default sound of the
     * settings such as `content://settings/system/alarm_alert` by itself (MediaPlayer resolves it on its own), so the
     * app goes the same way: the copy the system keeps of that sound, then the sound the setting points to, which may
     * carry a user in its address (`content://0@media/...`).
     */
    private fun open(context: Context, uri: String): AssetFileDescriptor {
        val sources = readableSources(uri) {
            val type = RingtoneManager.getDefaultType(uri.toUri())
            if (type == -1) null else RingtoneManager.getActualDefaultRingtoneUri(context, type)?.toString()
        }
        var failure: Exception? = null
        for (source in sources) {
            try {
                context.contentResolver.openAssetFileDescriptor(source.toUri(), "r")?.let { return it }
            } catch (e: Exception) {
                // Missing, not allowed or refused by its provider in any other way: the next source may still work.
                failure = e
            }
        }
        throw failure ?: FileNotFoundException("Nothing to read for $uri")
    }

    private fun decodeTrack(extractor: MediaExtractor): AudioEnvelope {
        val track = (0 until extractor.trackCount).first {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")
        }
        extractor.selectTrack(track)
        val format = extractor.getTrackFormat(track)
        val codec = MediaCodec.createDecoderByType(requireNotNull(format.getString(MediaFormat.KEY_MIME)))
        try {
            codec.configure(format, null, null, 0)
            codec.start()
            return decodeWith(codec, extractor, format)
        } finally {
            codec.release()
        }
    }

    private fun decodeWith(codec: MediaCodec, extractor: MediaExtractor, format: MediaFormat): AudioEnvelope {
        var steps = PowerSteps(format.getInteger(MediaFormat.KEY_SAMPLE_RATE), format.getInteger(MediaFormat.KEY_CHANNEL_COUNT), MAX_SECONDS)
        var isFloat = false
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false
        var cutShort = false
        var idleAfterInput = 0
        val deadline = System.nanoTime() + DEADLINE_NANOS
        while (!outputDone && !steps.isFull) {
            // A decoder that hangs or crawls must not keep the worker forever: what is there by then is the start.
            if (System.nanoTime() > deadline) {
                cutShort = true
                break
            }
            if (!inputDone) {
                val inIndex = codec.dequeueInputBuffer(TIMEOUT_MICROS)
                if (inIndex >= 0) {
                    val size = extractor.readSampleData(requireNotNull(codec.getInputBuffer(inIndex)), 0)
                    if (size < 0) {
                        codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }
            val outIndex = codec.dequeueOutputBuffer(info, TIMEOUT_MICROS)
            if (outIndex == MediaCodec.INFO_TRY_AGAIN_LATER && inputDone) {
                // All input is in, but no end of the stream comes out.
                if (++idleAfterInput >= MAX_IDLE_AFTER_INPUT) {
                    cutShort = true
                    break
                }
            } else {
                idleAfterInput = 0
            }
            when {
                outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    // Comes before the first samples, so the steps start anew with the real rate and channels.
                    val output = codec.outputFormat
                    steps = PowerSteps(output.getInteger(MediaFormat.KEY_SAMPLE_RATE), output.getInteger(MediaFormat.KEY_CHANNEL_COUNT), MAX_SECONDS)
                    isFloat = output.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                        output.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                }
                outIndex >= 0 -> {
                    val buffer = requireNotNull(codec.getOutputBuffer(outIndex)).order(ByteOrder.LITTLE_ENDIAN)
                    if (isFloat) {
                        val floats = buffer.asFloatBuffer()
                        while (floats.hasRemaining()) steps.add(floats.get())
                    } else {
                        val shorts = buffer.asShortBuffer()
                        while (shorts.hasRemaining()) steps.add(shorts.get() / SHORT_SCALE)
                    }
                    codec.releaseOutputBuffer(outIndex, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                }
            }
        }
        codec.stop()
        check(!steps.isEmpty) { "No samples decoded" }
        if (cutShort) AppLog.w(TAG, "Decoding stopped early, the pulse covers only the start of the sound")
        return steps.toEnvelope(cutShort)
    }

    private const val SHORT_SCALE = 32768f
}

/** The suffix of the setting under which the system keeps its own copy of a default sound, e.g. `alarm_alert_cache`. */
private const val CACHE_SUFFIX = "_cache"

/**
 * Where the sound in [uri] can be read, in the order to try. A default sound of the settings
 * (`content://settings/system/alarm_alert`, also with a user as in `content://0@settings/...`) is first read from the
 * copy the system keeps of it, then from the sound it points to ([actualDefault], null if none), then itself; any other
 * address is read directly.
 *
 * [actualDefault] is asked only when its turn comes, and a failure of it only skips that source.
 */
internal fun readableSources(uri: String, actualDefault: () -> String?): Sequence<String> {
    val authority = uri.removePrefix("content://").substringBefore('/').substringAfter('@')
    if (!uri.startsWith("content://") || authority != "settings") return sequenceOf(uri)
    return sequence {
        yield(uri + CACHE_SUFFIX)
        val chosen = try {
            actualDefault()
        } catch (e: Exception) {
            AppLog.w("SoundEnvelopes", "Default sound behind $uri unknown", e)
            null
        }
        if (chosen != null) yield(chosen)
        yield(uri)
    }.distinct()
}
