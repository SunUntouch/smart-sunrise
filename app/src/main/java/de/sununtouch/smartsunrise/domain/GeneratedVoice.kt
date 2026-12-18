package de.sununtouch.smartsunrise.domain

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * A sound the app writes itself from a few settings. An alarm stores the settings as the URI of its sound, so that
 * these sounds work everywhere another sound does, as the main sound and before the alarm.
 */
sealed interface GeneratedVoice {
    /** What an alarm stores as its sound, from which [fromUri] brings the voice back. */
    fun toUri(): String

    /** Writes the samples, at [SAMPLE_RATE]. The same settings always give the same sound. */
    fun render(): ShortArray

    companion object {
        const val SAMPLE_RATE = 24_000

        /** Returns the voice stored in [uri], or null if it is another sound. */
        fun fromUri(uri: String?): GeneratedVoice? =
            BirdVoice.fromUri(uri) ?: SeaVoice.fromUri(uri) ?: WindVoice.fromUri(uri) ?: ChimeVoice.fromUri(uri) ?: BeepVoice.fromUri(uri)
    }
}

/**
 * Takes away what lies above [CUTOFF_HERTZ]. A generated sound has nothing to say up there, while cats hear this range
 * far better than people do and react to it. A sixth order Butterworth filter falls off steeply without coloring
 * what remains, so that 10 kHz arrives at under 2 percent of its strength.
 */
internal object GentleHighs {
    const val CUTOFF_HERTZ = 5_000.0

    /** The damping of the three stages that together make up the filter. */
    private val QUALITIES = listOf(0.5176, 0.7071, 1.9319)

    /** Filters in place, in three stages one after the other. The first moments settle in, which the silence or noise there hides. */
    fun apply(samples: DoubleArray) {
        for (quality in QUALITIES) {
            val angle = 2 * PI * CUTOFF_HERTZ / GeneratedVoice.SAMPLE_RATE
            val alpha = sin(angle) / (2 * quality)
            val norm = 1 + alpha
            val edge = (1 - cos(angle)) / 2 / norm
            val middle = (1 - cos(angle)) / norm
            val back1 = -2 * cos(angle) / norm
            val back2 = (1 - alpha) / norm
            var in1 = 0.0
            var in2 = 0.0
            var out1 = 0.0
            var out2 = 0.0
            for (i in samples.indices) {
                val input = samples[i]
                val output = edge * input + middle * in1 + edge * in2 - back1 * out1 - back2 * out2
                in2 = in1
                in1 = input
                out2 = out1
                out1 = output
                samples[i] = output
            }
        }
    }
}

/** The values of a voice URI. A value it cannot read is missing here, so that it falls back to normal. */
internal fun uriValues(uri: String): Map<String, Int?> = uri.substringAfter('?', "").split('&').associate {
    it.substringBefore('=') to it.substringAfter('=', "").toIntOrNull()
}

/**
 * @property pacePercent How quickly the waves follow each other, compared to normal.
 * @property powerPercent How far the waves rise above the calm sea between them.
 * @property brightnessPercent How much of the hiss a breaking wave lets through.
 * @property foamPercent How present the foam after a wave is.
 */
data class SeaVoice(
    val pacePercent: Int = 100,
    val powerPercent: Int = 60,
    val brightnessPercent: Int = 50,
    val foamPercent: Int = 40,
) : GeneratedVoice {
    override fun toUri(): String =
        "$URI_PREFIX?pace=$pacePercent&power=$powerPercent&brightness=$brightnessPercent&foam=$foamPercent"

    override fun render(): ShortArray = NaturalSound.renderSea(this)

    companion object {
        val PACE_RANGE = 50..150
        private const val URI_PREFIX = "smartsunrise://sea"

        fun fromUri(uri: String?): SeaVoice? {
            if (uri == null || !uri.startsWith(URI_PREFIX)) return null
            val values = uriValues(uri)
            val normal = SeaVoice()
            return SeaVoice(
                pacePercent = (values["pace"] ?: normal.pacePercent).coerceIn(PACE_RANGE),
                powerPercent = (values["power"] ?: normal.powerPercent).coerceIn(0, 100),
                brightnessPercent = (values["brightness"] ?: normal.brightnessPercent).coerceIn(0, 100),
                foamPercent = (values["foam"] ?: normal.foamPercent).coerceIn(0, 100),
            )
        }
    }
}

/**
 * @property strengthPercent How strongly it blows, which also opens up its sound.
 * @property gustPercent How much it swells and calms down again.
 * @property pitchPercent How high it sounds, compared to normal.
 * @property howlPercent How present the tone is that whistles through it.
 */
data class WindVoice(
    val strengthPercent: Int = 50,
    val gustPercent: Int = 60,
    val pitchPercent: Int = 100,
    val howlPercent: Int = 25,
) : GeneratedVoice {
    override fun toUri(): String =
        "$URI_PREFIX?strength=$strengthPercent&gust=$gustPercent&pitch=$pitchPercent&howl=$howlPercent"

    override fun render(): ShortArray = NaturalSound.renderWind(this)

    companion object {
        val PITCH_RANGE = 50..150
        private const val URI_PREFIX = "smartsunrise://wind"

        fun fromUri(uri: String?): WindVoice? {
            if (uri == null || !uri.startsWith(URI_PREFIX)) return null
            val values = uriValues(uri)
            val normal = WindVoice()
            return WindVoice(
                strengthPercent = (values["strength"] ?: normal.strengthPercent).coerceIn(0, 100),
                gustPercent = (values["gust"] ?: normal.gustPercent).coerceIn(0, 100),
                pitchPercent = (values["pitch"] ?: normal.pitchPercent).coerceIn(PITCH_RANGE),
                howlPercent = (values["howl"] ?: normal.howlPercent).coerceIn(0, 100),
            )
        }
    }
}

/**
 * A soft gong, the sound that timers start with. It is meant to be noticed without the urgency of an alarm.
 *
 * @property pitchPercent How high it sounds, compared to normal.
 * @property tempoPercent How often it strikes, compared to normal.
 */
data class ChimeVoice(
    val pitchPercent: Int = 100,
    val tempoPercent: Int = 100,
) : GeneratedVoice {
    override fun toUri(): String = "$URI_PREFIX?pitch=$pitchPercent&tempo=$tempoPercent"

    override fun render(): ShortArray = ChimeSound.render(this)

    companion object {
        val PITCH_RANGE = 70..140
        val TEMPO_RANGE = 50..150
        private const val URI_PREFIX = "smartsunrise://chime"

        fun fromUri(uri: String?): ChimeVoice? {
            if (uri == null || !uri.startsWith(URI_PREFIX)) return null
            val values = uriValues(uri)
            val normal = ChimeVoice()
            return ChimeVoice(
                pitchPercent = (values["pitch"] ?: normal.pitchPercent).coerceIn(PITCH_RANGE),
                tempoPercent = (values["tempo"] ?: normal.tempoPercent).coerceIn(TEMPO_RANGE),
            )
        }
    }
}

/**
 * The double beep of an old digital alarm clock.
 *
 * @property pitchPercent How high it beeps, compared to normal.
 * @property gapMillis The silence between the two beeps of a pair.
 * @property pauseMillis The silence between one pair and the next.
 */
data class BeepVoice(
    val pitchPercent: Int = 100,
    val gapMillis: Int = 115,
    val pauseMillis: Int = 700,
) : GeneratedVoice {
    override fun toUri(): String = "$URI_PREFIX?pitch=$pitchPercent&gap=$gapMillis&pause=$pauseMillis"

    override fun render(): ShortArray = BeepSound.render(this)

    companion object {
        val PITCH_RANGE = 50..150
        val GAP_RANGE = 40..600
        val PAUSE_RANGE = 200..3_000
        private const val URI_PREFIX = "smartsunrise://beep"

        fun fromUri(uri: String?): BeepVoice? {
            if (uri == null || !uri.startsWith(URI_PREFIX)) return null
            val values = uriValues(uri)
            val normal = BeepVoice()
            return BeepVoice(
                pitchPercent = (values["pitch"] ?: normal.pitchPercent).coerceIn(PITCH_RANGE),
                gapMillis = (values["gap"] ?: normal.gapMillis).coerceIn(GAP_RANGE),
                pauseMillis = (values["pause"] ?: normal.pauseMillis).coerceIn(PAUSE_RANGE),
            )
        }
    }
}

/**
 * Pairs of short beeps. The sound holds several pairs, so that the rhythm stays even, as a player needs a moment when it
 * starts over, which would be heard in a very short sound.
 */
internal object BeepSound {
    private const val BASE_HERTZ = 2_000.0
    private const val BEEP_MILLIS = 120
    private const val EDGE_MILLIS = 5
    private const val MIN_LENGTH_MILLIS = 8_000
    private const val THIRD_HARMONIC = 0.25
    private const val PEAK = 0.7 * Short.MAX_VALUE
    private const val MILLIS_PER_SECOND = 1_000

    fun render(voice: BeepVoice): ShortArray {
        val hertz = BASE_HERTZ * voice.pitchPercent / 100
        val cycleMillis = 2 * BEEP_MILLIS + voice.gapMillis + voice.pauseMillis
        val cycles = (MIN_LENGTH_MILLIS + cycleMillis - 1) / cycleMillis
        val mix = DoubleArray(cycles * cycleMillis * GeneratedVoice.SAMPLE_RATE / MILLIS_PER_SECOND)
        for (cycle in 0 until cycles) {
            val first = cycle * cycleMillis
            beep(mix, first, hertz)
            beep(mix, first + BEEP_MILLIS + voice.gapMillis, hertz)
        }
        GentleHighs.apply(mix)
        val peak = mix.maxOf(::abs).coerceAtLeast(1e-6)
        return ShortArray(mix.size) { (mix[it] / peak * PEAK).toInt().toShort() }
    }

    private fun beep(mix: DoubleArray, startMillis: Int, hertz: Double) {
        val first = startMillis * GeneratedVoice.SAMPLE_RATE / MILLIS_PER_SECOND
        val count = BEEP_MILLIS * GeneratedVoice.SAMPLE_RATE / MILLIS_PER_SECOND
        val edge = EDGE_MILLIS * GeneratedVoice.SAMPLE_RATE / MILLIS_PER_SECOND
        for (i in 0 until count) {
            val seconds = i.toDouble() / GeneratedVoice.SAMPLE_RATE
            // A soft edge on both sides, as a hard one would click.
            val level = minOf(1.0, i.toDouble() / edge, (count - i).toDouble() / edge)
            val wave = sin(2 * PI * hertz * seconds) + THIRD_HARMONIC * sin(2 * PI * 3 * hertz * seconds)
            mix[first + i] += level * wave
        }
    }
}

/**
 * Two bell notes, a falling third apart. A bell gets its character from overtones that are not exact multiples of its
 * note, and each dies away on its own. The sound ends in silence, so that it repeats without a jump.
 */
internal object ChimeSound {
    private const val BASE_HERTZ = 523.25
    private const val FALLING_THIRD = 5.0 / 6
    private const val STRIKE_SECONDS = 1.0
    private const val PAUSE_SECONDS = 2.5
    private const val RING_OUT_SECONDS = 3.0
    private const val FADE_OUT_SECONDS = 0.2
    private const val PEAK = 0.7 * Short.MAX_VALUE

    /** Overtones as multiples of the note, with their strength and how fast they die away. */
    private val PARTIALS = listOf(
        Triple(1.0, 1.0, 1.4),
        Triple(2.0, 0.5, 2.2),
        Triple(2.76, 0.25, 3.5),
        Triple(5.4, 0.08, 6.0),
    )

    /** One strike of both notes and a pause that follows from the tempo. */
    fun render(voice: ChimeVoice): ShortArray {
        val pitch = voice.pitchPercent / 100.0
        val pause = PAUSE_SECONDS * 100 / voice.tempoPercent
        val seconds = STRIKE_SECONDS + RING_OUT_SECONDS + pause
        val mix = DoubleArray((seconds * GeneratedVoice.SAMPLE_RATE).toInt())
        strike(mix, 0.0, BASE_HERTZ * pitch)
        strike(mix, STRIKE_SECONDS, BASE_HERTZ * FALLING_THIRD * pitch)
        GentleHighs.apply(mix)

        val fade = (FADE_OUT_SECONDS * GeneratedVoice.SAMPLE_RATE).toInt()
        for (i in 0 until fade) mix[mix.lastIndex - i] *= i.toDouble() / fade
        val peak = mix.maxOf(::abs).coerceAtLeast(1e-6)
        return ShortArray(mix.size) { (mix[it] / peak * PEAK).toInt().toShort() }
    }

    private fun strike(mix: DoubleArray, start: Double, hertz: Double) {
        val first = (start * GeneratedVoice.SAMPLE_RATE).toInt()
        for (i in first until mix.size) {
            val seconds = (i - first).toDouble() / GeneratedVoice.SAMPLE_RATE
            // A few milliseconds of rising, as a sudden start would click.
            val attack = (seconds / ATTACK_SECONDS).coerceAtMost(1.0)
            for ((ratio, gain, decay) in PARTIALS) {
                mix[i] += attack * gain * exp(-decay * seconds) * sin(2 * PI * hertz * ratio * seconds)
            }
        }
    }

    private const val ATTACK_SECONDS = 0.004
}

/**
 * Sea and wind, both shaped from noise. Unlike a bird they never fall silent, so the end of each sound blends into
 * its start, which lets it repeat without a jump even when the player does not blend at all.
 */
internal object NaturalSound {
    const val LENGTH_SECONDS = 60

    private const val BLEND_SECONDS = 6
    private const val PEAK = 0.6 * Short.MAX_VALUE
    private const val SEA_SEED = 20261102
    private const val WIND_SEED = 20261103
    private const val WAVE_SECONDS = 10.0
    private const val RUMBLE_HERTZ = 110.0
    private const val FOAM_HERTZ = 2_500.0

    /** Noise that a slowly rising and falling height of the water opens and closes. */
    fun renderSea(voice: SeaVoice): ShortArray {
        val random = Random(SEA_SEED)
        val samples = totalSamples()
        val waves = waveHeights(samples, WAVE_SECONDS * 100 / voice.pacePercent, random)
        val power = voice.powerPercent / 100.0
        val brightness = voice.brightnessPercent / 100.0
        val foam = voice.foamPercent / 100.0
        val rumbleShare = shareFor(RUMBLE_HERTZ)
        val foamShare = shareFor(FOAM_HERTZ)
        var water = 0.0
        var rumble = 0.0
        var belowFoam = 0.0

        return finish(
            DoubleArray(samples) { i ->
                val noise = random.nextDouble(-1.0, 1.0)
                val wave = waves[i]
                // A rising wave opens up from a rumble to a hiss, which is most of what makes it sound like water.
                water += shareFor(250 + (500 + 3_000 * brightness) * wave) * (noise - water)
                rumble += rumbleShare * (noise - rumble)
                belowFoam += foamShare * (noise - belowFoam)
                val level = 0.25 + 0.9 * power * wave
                water * level * 1.6 + rumble * 1.2 + (noise - belowFoam) * foam * wave * wave * 0.35
            },
        )
    }

    /** Noise through a moving resonance for its body, and a sharper one for the howling. */
    fun renderWind(voice: WindVoice): ShortArray {
        val random = Random(WIND_SEED)
        val samples = totalSamples()
        val strength = voice.strengthPercent / 100.0
        val gusts = voice.gustPercent / 100.0
        val pitch = voice.pitchPercent / 100.0
        val howl = voice.howlPercent / 100.0
        val swell = slowCurve(random)
        val drift = slowCurve(random)
        val body = Resonance(damping = 0.9)
        val whistle = Resonance(damping = 0.05)

        return finish(
            DoubleArray(samples) { i ->
                val seconds = i.toDouble() / GeneratedVoice.SAMPLE_RATE
                val gust = swell(seconds)
                val noise = random.nextDouble(-1.0, 1.0)
                val level = (1 - gusts + gusts * gust) * (0.35 + 0.65 * strength)
                val center = (300 + 600 * gust * gusts + 500 * strength) * pitch
                val tone = (650 + 700 * drift(seconds)) * pitch
                level * (body.next(noise, center) + howl * 0.12 * whistle.next(noise, tone))
            },
        )
    }

    private fun totalSamples() = (LENGTH_SECONDS + BLEND_SECONDS) * GeneratedVoice.SAMPLE_RATE

    private fun shareFor(hertz: Double) = 1 - exp(-2 * PI * hertz / GeneratedVoice.SAMPLE_RATE)

    /** The height of the water over time, from 0 to about 1. Waves overlap a little, as they do on a shore. */
    private fun waveHeights(samples: Int, seconds: Double, random: Random): DoubleArray {
        val heights = DoubleArray(samples)
        var start = random.nextDouble(0.0, 3.0)
        val total = samples.toDouble() / GeneratedVoice.SAMPLE_RATE
        while (start < total) {
            val first = (start * GeneratedVoice.SAMPLE_RATE).toInt()
            val count = (seconds * 1.4 * GeneratedVoice.SAMPLE_RATE).toInt()
            val gain = random.nextDouble(0.6, 1.0)
            for (i in 0 until count) {
                val index = first + i
                if (index >= samples) break
                val share = i.toDouble() / count
                val shape = if (share < RISE_SHARE) {
                    sin(PI / 2 * share / RISE_SHARE).let { it * it }
                } else {
                    exp(-4 * (share - RISE_SHARE) / (1 - RISE_SHARE))
                }
                heights[index] = (heights[index] + gain * shape).coerceAtMost(1.2)
            }
            start += seconds * random.nextDouble(0.8, 1.2)
        }
        return heights
    }

    /** Three slow waves with whole periods in the sound, as a curve from 0 to 1 over the seconds. */
    private fun slowCurve(random: Random): (Double) -> Double {
        val parts = listOf(2, 5, 9).map { cycles -> cycles to random.nextDouble(0.0, 2 * PI) }
        return { seconds ->
            val sum = parts.sumOf { (cycles, phase) ->
                sin(2 * PI * cycles * seconds / LENGTH_SECONDS + phase) / cycles
            }
            ((sum / CURVE_REACH + 1) / 2).coerceIn(0.0, 1.0)
        }
    }

    /** Lets the end of [mix] blend into its start, and scales the result to a fixed loudness. */
    private fun finish(mix: DoubleArray): ShortArray {
        GentleHighs.apply(mix)
        val length = LENGTH_SECONDS * GeneratedVoice.SAMPLE_RATE
        val blend = BLEND_SECONDS * GeneratedVoice.SAMPLE_RATE
        for (i in 0 until blend) {
            val angle = PI / 2 * i / blend
            mix[i] = mix[i] * sin(angle) + mix[length + i] * cos(angle)
        }
        var peak = 1e-6
        for (i in 0 until length) peak = maxOf(peak, abs(mix[i]))
        return ShortArray(length) { (mix[it] / peak * PEAK).toInt().toShort() }
    }

    /** A band of noise around a moving frequency. The less it is damped, the more it sounds like one tone. */
    private class Resonance(private val damping: Double) {
        private var low = 0.0
        private var band = 0.0

        fun next(input: Double, hertz: Double): Double {
            val tuning = 2 * sin(PI * hertz / GeneratedVoice.SAMPLE_RATE)
            low += tuning * band
            val high = input - low - damping * band
            band += tuning * high
            return band
        }
    }

    private const val RISE_SHARE = 0.3
    private const val CURVE_REACH = 1.5
}
