package de.sununtouch.smartsunrise.domain

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * The adjustable settings of the artificial bird. An alarm stores them as the URI of its sound, so that the
 * bird works everywhere a sound does, as the main sound and before the alarm.
 *
 * @property pitchPercent How high it sings, compared to the normal voice.
 * @property tempoPercent How fast it sings, compared to the normal voice.
 * @property trillPercent How much high twitter ends its phrases.
 * @property warblePercent How strongly its notes tremble.
 * @property answerPercent How present a second bird in the distance is. Zero leaves it out.
 */
data class BirdVoice(
    val pitchPercent: Int = 100,
    val tempoPercent: Int = 100,
    val trillPercent: Int = 50,
    val warblePercent: Int = 15,
    val answerPercent: Int = 50,
) : GeneratedVoice {
    override fun toUri(): String =
        "$URI_PREFIX?pitch=$pitchPercent&tempo=$tempoPercent&trill=$trillPercent" +
            "&warble=$warblePercent&answer=$answerPercent"

    override fun render(): ShortArray = BirdSong.render(this)

    companion object {
        val PITCH_RANGE = 70..140
        val TEMPO_RANGE = 50..150
        private const val URI_PREFIX = "smartsunrise://bird"

        /** Returns the voice stored in [uri], or null if it is another sound. Unknown values fall back to normal. */
        fun fromUri(uri: String?): BirdVoice? {
            if (uri == null || !uri.startsWith(URI_PREFIX)) return null
            val values = uriValues(uri)
            val normal = BirdVoice()
            return BirdVoice(
                pitchPercent = (values["pitch"] ?: normal.pitchPercent).coerceIn(PITCH_RANGE),
                tempoPercent = (values["tempo"] ?: normal.tempoPercent).coerceIn(TEMPO_RANGE),
                trillPercent = (values["trill"] ?: normal.trillPercent).coerceIn(0, 100),
                warblePercent = (values["warble"] ?: normal.warblePercent).coerceIn(0, 100),
                answerPercent = (values["answer"] ?: normal.answerPercent).coerceIn(0, 100),
            )
        }
    }
}

/**
 * Writes the song of a [BirdVoice] as samples. A bird keeps to a few pitches and repeats its motif with small
 * changes, which is what makes this sound like a song and not like random sliding. The fixed seed gives the same
 * song every time, and the silence at both ends lets it repeat without a jump.
 */
object BirdSong {
    const val SAMPLE_RATE = GeneratedVoice.SAMPLE_RATE
    const val LENGTH_SECONDS = 45

    private const val BASE_PITCH = 1_900.0
    private const val MOTIF_CHANGE_CHANCE = 0.3
    private const val PEAK = 0.7 * Short.MAX_VALUE
    private const val SEED = 20261101

    /** Steps of a major pentatonic scale, as the intervals of many songbirds sound close to those. */
    private val SCALE = listOf(1.0, 9.0 / 8, 5.0 / 4, 3.0 / 2, 5.0 / 3, 2.0)

    private val ECHOES = listOf(0.043 to 0.22, 0.071 to 0.16, 0.113 to 0.11, 0.173 to 0.07)

    /** The same voice always gives the same song, thanks to the fixed seed. */
    fun render(voice: BirdVoice): ShortArray {
        val mix = DoubleArray(SAMPLE_RATE * LENGTH_SECONDS)
        val random = Random(SEED)
        val pitch = voice.pitchPercent / 100.0
        val pace = 100.0 / voice.tempoPercent
        val lastStart = LENGTH_SECONDS - 6.0

        var motif = newMotif(random)
        var at = 1.0
        while (at < lastStart) {
            if (random.nextDouble() < MOTIF_CHANGE_CHANCE) motif = newMotif(random)
            at = mix.phrase(at, motif, pitch, pace, voice, random)
            at += random.between(3.0, 5.5) * pace
        }

        if (voice.answerPercent > 0) {
            val gain = 0.2 * voice.answerPercent / 100
            var answer = 4.0
            while (answer < lastStart) {
                val high = random.between(3_300.0, 3_800.0) * pitch
                val end = mix.note(answer, 0.32 * pace, high, high * 0.97, gain, 0.0)
                mix.note(end + 0.08 * pace, 0.36 * pace, high * 0.84, high * 0.81, gain, 0.0)
                answer += random.between(7.0, 13.0) * pace
            }
        }

        mix.addEchoes()
        GentleHighs.apply(mix)
        val peak = mix.maxOf(::abs).coerceAtLeast(1e-6)
        return ShortArray(mix.size) { (mix[it] / peak * PEAK).toInt().toShort() }
    }

    /** Pitches as steps of [SCALE], with the length of each note in seconds. */
    private fun newMotif(random: Random): List<Pair<Int, Double>> =
        List(random.nextInt(3, 6)) { random.nextInt(SCALE.size) to random.between(0.16, 0.34) }

    /** Returns when the phrase ends. */
    private fun DoubleArray.phrase(
        start: Double,
        motif: List<Pair<Int, Double>>,
        pitch: Double,
        pace: Double,
        voice: BirdVoice,
        random: Random,
    ): Double {
        val gain = random.between(0.45, 0.6)
        val warble = voice.warblePercent / 100.0 * 0.015
        var at = start
        for ((step, length) in motif) {
            val frequency = BASE_PITCH * SCALE[step] * pitch
            at = note(at, length * pace, frequency, frequency, gain, warble) + 0.05 * pace
        }
        val twitters = voice.trillPercent * random.nextInt(4, 9) / 100
        repeat(twitters) {
            val high = random.between(3_200.0, 4_400.0) * pitch
            at = note(at, 0.05 * pace, high, high * 0.85, gain * 0.45, 0.0) + 0.02 * pace
        }
        return at
    }

    /** Adds a note with a soft start and end, and returns when it ends. */
    private fun DoubleArray.note(
        start: Double,
        length: Double,
        from: Double,
        to: Double,
        gain: Double,
        warble: Double,
    ): Double {
        val count = (length * SAMPLE_RATE).toInt()
        val first = (start * SAMPLE_RATE).toInt()
        var phase = 0.0
        for (i in 0 until count) {
            val index = first + i
            if (index >= size) break
            val share = i.toDouble() / count
            val tremble = 1 + warble * sin(2 * PI * WARBLE_HERTZ * i / SAMPLE_RATE)
            phase += 2 * PI * (from + (to - from) * share) * tremble / SAMPLE_RATE
            val envelope = sin(PI * share).pow(0.6)
            this[index] += gain * envelope * (sin(phase) + 0.12 * sin(2 * phase))
        }
        return start + length
    }

    /** A few short echoes place the bird outdoors instead of right next to the ear. */
    private fun DoubleArray.addEchoes() {
        for ((delay, gain) in ECHOES) {
            val offset = (delay * SAMPLE_RATE).toInt()
            for (i in lastIndex downTo offset) this[i] += gain * this[i - offset]
        }
    }

    private fun Random.between(low: Double, high: Double) = low + nextDouble() * (high - low)

    private const val WARBLE_HERTZ = 26.0
}
