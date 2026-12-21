package de.sununtouch.smartsunrise.domain

import kotlin.math.max
import kotlin.math.sqrt

/**
 * The loudness of a sound over time, worked out once before it plays, so that [SunriseEffect.LIGHT_PLAY] can pulse with
 * the alarm sound without the microphone permission a live `Visualizer` would need. It is read at the playback
 * position of the sound, see [SoundPulse].
 *
 * @property level Loudness per step from 0 to 1, in relation to the loud parts of this sound.
 * @property beat A pulse from 0 to 1 where the sound gets louder suddenly, fading out after each onset.
 * @property rate Steps per second.
 * @property isComplete False if only the start of a long sound was worked out: past its end there is then no pulse,
 * as looping would put the pulse at the wrong place.
 */
class AudioEnvelope(
    val level: FloatArray,
    val beat: FloatArray,
    val rate: Int = RATE,
    val isComplete: Boolean = true,
) {

    /** Length of the worked out part in seconds. */
    val durationSeconds: Float get() = level.size.toFloat() / rate

    /** [level] at [seconds] into the sound, which repeats. */
    fun levelAt(seconds: Float): Float = sample(level, seconds)

    /** [beat] at [seconds] into the sound, which repeats. */
    fun beatAt(seconds: Float): Float = sample(beat, seconds)

    private fun sample(values: FloatArray, seconds: Float): Float {
        if (values.isEmpty() || seconds < 0f) return 0f
        if (!isComplete && seconds >= durationSeconds) return 0f
        val position = (seconds * rate) % values.size
        val index = position.toInt().coerceIn(0, values.lastIndex)
        // The sound repeats, so the last step leads into the first one.
        val next = if (index == values.lastIndex) 0 else index + 1
        val fraction = position - index
        return values[index] + (values[next] - values[index]) * fraction
    }

    companion object {
        /** 50 steps per second: fine enough for a beat, small enough to keep for any alarm sound. */
        const val RATE = 50

        /** Steps over which the recent average is taken to find onsets (0.2 s). */
        private const val ONSET_WINDOW = 10

        /** How much of the pulse is kept from one step to the next (half-life of about 0.08 s). */
        private const val BEAT_FALLOFF = 0.85f

        /** The share of steps that count as the loud parts, which reach a level of 1. */
        private const val LOUD_PERCENTILE = 0.95f

        /** The share of rises that count as strong onsets, which reach a beat of 1. */
        private const val STRONG_PERCENTILE = 0.99f

        /** Builds the envelope from the mean power (mean of squared samples from -1 to 1) of each step. */
        fun fromPower(power: FloatArray, rate: Int = RATE, isComplete: Boolean = true): AudioEnvelope {
            val rms = FloatArray(power.size) { sqrt(max(0f, power[it])) }
            val loud = percentile(rms, LOUD_PERCENTILE)
            val level = FloatArray(rms.size) { if (loud > 0f) (rms[it] / loud).coerceIn(0f, 1f) else 0f }

            // An onset is a rise above the average of the steps just before.
            val rise = FloatArray(level.size)
            var sum = 0f
            for (i in level.indices) {
                val average = if (i == 0) level[0] else sum / minOf(i, ONSET_WINDOW)
                rise[i] = max(0f, level[i] - average)
                sum += level[i]
                if (i >= ONSET_WINDOW) sum -= level[i - ONSET_WINDOW]
            }
            val strong = percentile(rise, STRONG_PERCENTILE)
            val beat = FloatArray(rise.size)
            var held = 0f
            for (i in rise.indices) {
                val pulse = if (strong > 0f) (rise[i] / strong).coerceIn(0f, 1f) else 0f
                held = max(pulse, held * BEAT_FALLOFF)
                beat[i] = held
            }
            return AudioEnvelope(level, beat, rate, isComplete)
        }

        /** The value below which [fraction] of [values] lie; 0 for an empty array. */
        internal fun percentile(values: FloatArray, fraction: Float): Float {
            if (values.isEmpty()) return 0f
            val sorted = values.sortedArray()
            return sorted[((sorted.size - 1) * fraction).toInt()]
        }
    }
}

/**
 * Collects samples into the mean power of each step of an [AudioEnvelope], for a decoder that hands them over in
 * pieces of any size.
 *
 * @param sampleRate Samples per second and channel.
 * @param channels Interleaved channels, which count together.
 * @param maxSeconds Where to stop; [isFull] tells when it is reached.
 */
class PowerSteps(sampleRate: Int, channels: Int, maxSeconds: Int = Int.MAX_VALUE) {
    private val samplesPerStep = max(1, sampleRate / AudioEnvelope.RATE) * max(1, channels)
    private val maxSteps = if (maxSeconds == Int.MAX_VALUE) Int.MAX_VALUE else maxSeconds * AudioEnvelope.RATE
    private val power = ArrayList<Float>()
    private var squares = 0.0
    private var count = 0

    /** Whether the limit of seconds is reached, after which further samples are ignored. */
    val isFull: Boolean get() = power.size >= maxSteps

    /** Adds one sample from -1 to 1. */
    fun add(sample: Float) {
        if (isFull) return
        squares += sample * sample
        count++
        if (count == samplesPerStep) {
            power.add((squares / count).toFloat())
            squares = 0.0
            count = 0
        }
    }

    /** The envelope of all full steps so far. */
    fun toEnvelope(): AudioEnvelope = AudioEnvelope.fromPower(power.toFloatArray(), isComplete = !isFull)
}

/**
 * The pulse of a playing sound: its [envelope] read at the playback position, which is the time since
 * [startNanos], the `System.nanoTime` at which the sound was at its beginning.
 */
class SoundPulse(val envelope: AudioEnvelope, val startNanos: Long) {

    /** Seconds into the sound at [nowNanos]. */
    fun seconds(nowNanos: Long): Float = ((nowNanos - startNanos) / NANOS_PER_SECOND).toFloat()

    /** The sudden rises at [nowNanos], from 0 to 1. */
    fun beatAt(nowNanos: Long): Float = envelope.beatAt(seconds(nowNanos))

    /** The loudness at [nowNanos], from 0 to 1. */
    fun levelAt(nowNanos: Long): Float = envelope.levelAt(seconds(nowNanos))

    companion object {
        private const val NANOS_PER_SECOND = 1e9

        /** The pulse of a sound that was at [positionMillis] at [measuredAtNanos]. */
        fun at(envelope: AudioEnvelope, positionMillis: Int, measuredAtNanos: Long): SoundPulse =
            SoundPulse(envelope, measuredAtNanos - positionMillis * NANOS_PER_MILLI)

        private const val NANOS_PER_MILLI = 1_000_000L
    }
}
