package de.sununtouch.smartsunrise.domain

import kotlin.math.roundToInt
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * A configured alarm.
 *
 * @property id Stable identity, assigned by the database and never reused.
 * @property repeatDays Weekdays the alarm repeats on. Empty means it fires once.
 * @property snoozeMinutes Snooze duration. Zero disables snoozing.
 * @property snoozedUntil Pending snooze wake-up time, if any.
 * @property plannedWakeAt Wake-up time of the planned run, used to detect a run that was missed.
 * @property wakeAtAfterRun Wake-up time that somebody last set this alarm for, by a time, days, the switch or an undo. The end
 *   of a run at another time must leave it on, see [staysOnAfter]. Mostly no such run is in progress, and it is the planned
 *   run then. Null for a new alarm, which has had no run yet, and after the end of a run. Once the moment has come it means
 *   nothing any more, so nobody has to clear it.
 * @property unansweredRuns How many runs in a row ended without any reaction from the user.
 * @property deleteAfterRinging Whether the alarm removes itself once a run has finally ended.
 * @property lock What the alarm is protected from, see [AlarmLock].
 * @property autoLight Whether the light ends as soon as the room is bright anyway, see [AutoLight].
 * @property dismissTask The task that stopping this alarm needs, see [DismissTask].
 * @property snoozeKeepsLight Whether the light stays on during a snooze, and the screen stays open.
 * @property snoozeLimit How often a run may be snoozed. Zero means no limit.
 * @property snoozeCount How often the current run was snoozed so far.
 * @property skippedDate A single day on which a repeating alarm does not ring, chosen by the user.
 * @property lastRotationEffect The effect of the last run, for [SunriseVariation.ROTATE_EFFECTS].
 * @property lastRotationDay The day of the last run, for [SunriseVariation.ROTATE_EFFECTS].
 */
/**
 * Rings in place of the alarm [id] when the stored one cannot be read (smart-sunrise#147): with the system sound and
 * without light. As nobody knows its days, it counts as repeating daily, so that its end plans the next day: an alarm that
 * rings once too often is better than one that stays silent.
 *
 * @param wakeAt The wake-up time of its run in local time.
 */
fun standInAlarm(id: Long, wakeAt: ZonedDateTime): Alarm = Alarm(
    id = id,
    time = wakeAt.toLocalTime(),
    repeatDays = DayOfWeek.entries.toSet(),
    enabled = true,
    screenLight = ScreenLight(enabled = false),
)

/** Protects an alarm from going away by accident: from deleting only, or from any change apart from switching it. */
enum class AlarmLock { NONE, DELETE, FULL }

data class Alarm(
    val id: Long = 0,
    val name: String = "",
    val time: LocalTime,
    val repeatDays: Set<DayOfWeek> = emptySet(),
    val enabled: Boolean = false,
    val snoozeMinutes: Int = 10,
    val sound: AlarmSound = AlarmSound(),
    val vibration: AlarmVibration = AlarmVibration(),
    val screenLight: ScreenLight = ScreenLight(),
    val ledLight: LedLight = LedLight(),
    val leadSound: LeadSound = LeadSound(),
    val snoozedUntil: Instant? = null,
    val plannedWakeAt: Instant? = null,
    val ringing: RingBehavior = RingBehavior(),
    val unansweredRuns: Int = 0,
    val deleteAfterRinging: Boolean = false,
    val lastRotationEffect: SunriseEffect? = null,
    val lastRotationDay: LocalDate? = null,
    val skippedDate: LocalDate? = null,
    val snoozeKeepsLight: Boolean = true,
    val snoozeLimit: Int = 3,
    val snoozeCount: Int = 0,
    val lock: AlarmLock = AlarmLock.NONE,
    val autoLight: AutoLight = AutoLight(),
    val dismissTask: DismissTask = DismissTask(),
    val wakeAtAfterRun: Instant? = null,
) {
    /** Whether the alarm may go away, by the user or by deleting itself after ringing. */
    val canBeDeleted: Boolean
        get() = lock == AlarmLock.NONE

    /** Whether the editor may open the alarm. Switching it on and off and copying it stay possible anyway. */
    val canBeEdited: Boolean
        get() = lock != AlarmLock.FULL

    /** Whether the Snooze button is on offer while this alarm rings. */
    val canSnooze: Boolean
        get() = snoozeMinutes > 0 && (snoozeLimit == 0 || snoozeCount < snoozeLimit)

    /** Whether the time that this alarm was last set for is still ahead at [now], see [wakeAtAfterRun]. */
    fun isSetBeyondRun(now: Instant): Boolean = enabled && wakeAtAfterRun?.isAfter(now) == true

    /**
     * Whether the end of the run at [wakeAt] leaves this alarm on, as it was set for another time that is still ahead, see
     * [wakeAtAfterRun]. New days during the light may leave the run in progress the next one, which then ends as usual.
     */
    fun staysOnAfter(wakeAt: Instant, now: Instant): Boolean = isSetBeyondRun(now) && wakeAtAfterRun != wakeAt

    /**
     * A new alarm with all settings of this one but nothing of its runs. It is switched off, so that the two do not ring
     * at the same time before the copy is changed.
     */
    fun duplicate(name: String): Alarm = copy(
        id = 0,
        name = name,
        enabled = false,
        snoozedUntil = null,
        plannedWakeAt = null,
        wakeAtAfterRun = null,
        unansweredRuns = 0,
        lastRotationEffect = null,
        lastRotationDay = null,
        skippedDate = null,
        snoozeCount = 0,
        lock = AlarmLock.NONE,
    )

    /**
     * This alarm with every field in which [edited] differs from [base], and all others as they are here. For saving an
     * editor that started from [base] onto the alarm as it is stored by then, so that the editor changes only what was
     * changed in it, and a skip or a switch from elsewhere in the meantime stays (smart-sunrise#110). A field changed in
     * both places takes the value of [edited], as the last one saved. Nested settings count as one field each. The ID
     * stays the one of this alarm.
     */
    fun withChangesOf(base: Alarm, edited: Alarm): Alarm {
        fun <T> pick(field: Alarm.() -> T): T = if (edited.field() != base.field()) edited.field() else field()
        return copy(
            name = pick { name },
            time = pick { time },
            repeatDays = pick { repeatDays },
            enabled = pick { enabled },
            snoozeMinutes = pick { snoozeMinutes },
            sound = pick { sound },
            vibration = pick { vibration },
            screenLight = pick { screenLight },
            ledLight = pick { ledLight },
            leadSound = pick { leadSound },
            snoozedUntil = pick { snoozedUntil },
            plannedWakeAt = pick { plannedWakeAt },
            wakeAtAfterRun = pick { wakeAtAfterRun },
            ringing = pick { ringing },
            unansweredRuns = pick { unansweredRuns },
            deleteAfterRinging = pick { deleteAfterRinging },
            lastRotationEffect = pick { lastRotationEffect },
            lastRotationDay = pick { lastRotationDay },
            skippedDate = pick { skippedDate },
            snoozeKeepsLight = pick { snoozeKeepsLight },
            snoozeLimit = pick { snoozeLimit },
            snoozeCount = pick { snoozeCount },
            lock = pick { lock },
            autoLight = pick { autoLight },
            dismissTask = pick { dismissTask },
        )
    }

    /** A new alarm from this template at [time], switched on like any new alarm. */
    fun fromTemplate(time: LocalTime): Alarm = duplicate(name).copy(time = time, enabled = true)

    init {
        require(snoozeMinutes >= 0) { "snoozeMinutes must not be negative: $snoozeMinutes" }
    }

    companion object {
        /**
         * The alarm a user starts from: switched on, with the extended sun. The defaults of the constructor stay those of the
         * simple one, as old backups and rows of the database are read with them. A phone that cannot draw the extended sun
         * shows the simple one.
         */
        fun startingAt(time: LocalTime): Alarm =
            Alarm(time = time, enabled = true, screenLight = ScreenLight().withEffect(SunriseEffect.RISING_SUN_EXTENDED))
    }
}

/**
 * What happens when nobody reacts to a ringing alarm.
 *
 * @property ringMinutes How long one run rings before it ends by itself.
 * @property repeatCount How often the alarm rings again afterwards, or [UNTIL_STOPPED].
 * @property pauseMinutes The silence before each repeat.
 */
data class RingBehavior(
    val ringMinutes: Int = 10,
    val repeatCount: Int = 2,
    val pauseMinutes: Int = 10,
) {
    init {
        require(ringMinutes >= 1) { "ringMinutes must be positive: $ringMinutes" }
        require(repeatCount >= UNTIL_STOPPED) { "repeatCount out of range: $repeatCount" }
        require(pauseMinutes >= 1) { "pauseMinutes must be positive: $pauseMinutes" }
    }

    /** Returns whether the alarm rings again after [unansweredRuns] runs without a reaction. */
    fun repeatsAfter(unansweredRuns: Int): Boolean =
        repeatCount == UNTIL_STOPPED || unansweredRuns < repeatCount

    companion object {
        const val UNTIL_STOPPED = -1
    }
}

/**
 * @property uri Content URI of the sound. Null selects the system default alarm sound.
 * @property volumePercent Target volume in the range 0..100.
 * @property blendRepeats Whether a longer sound blends softly into its own start when it repeats.
 */
data class AlarmSound(
    val uri: String? = null,
    val startOffsetSeconds: Int = 0,
    val volumePercent: Int = 50,
    val fadeInEnabled: Boolean = true,
    val fadeInSeconds: Int = 60,
    val blendRepeats: Boolean = true,
) {
    init {
        require(startOffsetSeconds >= 0) { "startOffsetSeconds must not be negative: $startOffsetSeconds" }
        require(volumePercent in 0..100) { "volumePercent out of range: $volumePercent" }
        require(fadeInSeconds >= 0) { "fadeInSeconds must not be negative: $fadeInSeconds" }
    }
}

/**
 * A quiet sound before the alarm, separate from [AlarmSound], which still rings at the wake-up time.
 *
 * @property uri Content URI of the sound. Null selects the system default alarm sound.
 * @property fades Whether the volume moves from [startVolumePercent] to [endVolumePercent] until the wake-up
 * time. Otherwise it stays at [endVolumePercent].
 */
data class LeadSound(
    val enabled: Boolean = false,
    val uri: String? = null,
    val leadMinutes: Int = 10,
    val fades: Boolean = true,
    val startVolumePercent: Int = 5,
    val endVolumePercent: Int = 30,
    val blendRepeats: Boolean = true,
) {
    init {
        require(leadMinutes >= 0) { "leadMinutes must not be negative: $leadMinutes" }
        require(startVolumePercent in 0..100) { "startVolumePercent out of range: $startVolumePercent" }
        require(endVolumePercent in 0..100) { "endVolumePercent out of range: $endVolumePercent" }
    }

    /** The volume after the share [progress] of the lead has passed, from 0.0 to 1.0. */
    fun volumeAt(progress: Double): Int {
        if (!fades) return endVolumePercent
        val share = progress.coerceIn(0.0, 1.0)
        return (startVolumePercent + (endVolumePercent - startVolumePercent) * share).roundToInt()
    }
}

/** @property strengthPercent Vibration strength in the range 0..100. */
data class AlarmVibration(
    val enabled: Boolean = true,
    val strengthPercent: Int = 50,
) {
    init {
        require(strengthPercent in 0..100) { "strengthPercent out of range: $strengthPercent" }
    }
}

/**
 * The sunrise shown on the screen before the alarm sound starts.
 *
 * @property brightnessPercent Final screen brightness in the range 1..100.
 * @property leadMinutes How long before the wake-up time the light starts.
 * @property startColor First sunrise color as ARGB.
 * @property endColor Second sunrise color as ARGB, used when [fadeBetweenColors] is set.
 * @property effect How the sunrise is drawn.
 * @property sunStyle How the colors of the sun and the sky develop.
 * @property plasmaSizePercent Size of the clouds in the range 50..200, for [SunriseEffect.PLASMA].
 * @property plasmaSpeedPercent Speed of the clouds in the range 50..200, for [SunriseEffect.PLASMA].
 * @property fractalSpeedPercent Speed of the zoom in the range 50..500, for [SunriseEffect.MANDELBROT].
 * @property fractalRingsPercent How fine the rings of color are in the range 50..200, for
 * [SunriseEffect.MANDELBROT].
 * @property fractalQuality How sharp the pictures are, for both variants of the fractal.
 * @property fractalRotation Whether the picture slowly turns, for [SunriseEffect.MANDELBROT].
 * @property fractalStartLevel How deep the zoom starts at each place, in doublings of the zoom, for
 * [SunriseEffect.MANDELBROT].
 * @property fractalJumps How many pictures it shows at each place, for [SunriseEffect.MANDELBROT].
 * @property variation Whether a repeating alarm changes its look from day to day, see [SunriseVariator].
 * @property rotationEffects The effects to go through, for [SunriseVariation.ROTATE_EFFECTS].
 * @property randomColors Whether the colors change as well, for [SunriseVariation.RANDOM].
 * @property randomSeed Rolled anew by switching, so that random looks do not come back, see [SunriseVariator].
 * @property dayLooks The look of single weekdays, for [SunriseVariation.PER_DAY]. A day without an entry
 * uses this look, and an entry stays when its day is removed from the alarm, to be there if it comes back.
 * @property sunSizePercent Size of the sun in the range 10..100, for [SunriseEffect.RISING_SUN]. It is
 * the only size for [SunSizeMode.CONSTANT] and the larger one otherwise.
 * @property sunSmallSizePercent The smaller size of a sun that changes its size.
 * @property sunSizeMode How the size of the sun changes during the sunrise.
 * @property sunDirection The edge the sun comes from, in relation to how the phone lies.
 * @property glowPercent Width of the glow around the sun in the range 0..100, from a sharp disc to a
 * glow across the whole sky, for [SunriseEffect.RISING_SUN].
 * @property lightPlayStyle What the light adds to its picture, for [SunriseEffect.LIGHT_PLAY].
 * @property lightPlayPulse How strongly the light pulses with the playing sound of the alarm, shared by all extended
 * effects like the two below, which came with the light play. Off by default, as a new optional feature.
 * @property lightPlayScale How large the computed picture is, for all extended effects but the fractal, which
 * has its [fractalQuality].
 * @property lightPlayFramesPerSecond How often the light is drawn, one of [ShaderTuning.FRAME_RATES], for all extended
 * effects.
 * @property extendedEffects What only the extended effects have, and the landscape of the sun, see [ExtendedEffects].
 */
data class ScreenLight(
    val enabled: Boolean = true,
    val brightnessPercent: Int = 99,
    val leadMinutes: Int = 30,
    // A deep red orange like the first light, ending in a bright cool white like daylight.
    val startColor: Int = 0xFFE03000.toInt(),
    val endColor: Int = 0xFFDDEEFF.toInt(),
    val fadeBetweenColors: Boolean = true,
    val effect: SunriseEffect = SunriseEffect.RISING_SUN,
    val sunSizePercent: Int = 50,
    val sunSmallSizePercent: Int = 20,
    val sunSizeMode: SunSizeMode = SunSizeMode.CONSTANT,
    val sunDirection: SunDirection = SunDirection.FROM_BOTTOM,
    val sunStyle: SunStyle = SunStyle.NATURAL,
    val plasmaSizePercent: Int = 100,
    val plasmaSpeedPercent: Int = 100,
    val fractalSpeedPercent: Int = 100,
    val fractalRingsPercent: Int = 100,
    val fractalQuality: FractalQuality = FractalQuality.MEDIUM,
    val fractalRotation: Boolean = false,
    val fractalStartLevel: Int = MandelbrotZoom.FIRST_LEVEL,
    val fractalJumps: Int = MandelbrotZoom.LEVELS_PER_TARGET,
    val variation: SunriseVariation = SunriseVariation.NONE,
    val rotationEffects: Set<SunriseEffect> = emptySet(),
    val randomColors: Boolean = false,
    val randomSeed: Int = 0,
    val glowPercent: Int = 50,
    val lightPlayStyle: LightPlayStyle = ShaderTuning.DEFAULT_STYLE,
    val lightPlayPulse: LightPlayPulse = ShaderTuning.DEFAULT_PULSE,
    val lightPlayScale: LightPlayScale = ShaderTuning.DEFAULT_SCALE,
    val lightPlayFramesPerSecond: Int = ShaderTuning.DEFAULT_FRAMES_PER_SECOND,
    val extendedEffects: ExtendedEffects = ExtendedEffects(),
    val dayLooks: Map<DayOfWeek, ScreenLight> = emptyMap(),
) {
    /** Whether the light shows a sun, simple or extended, with a landscape in front of it. */
    val hasLandscape: Boolean
        get() = effect.simpleVariant == SunriseEffect.RISING_SUN && extendedEffects.sunLandscape != Landscape.NONE

    /**
     * The look of one weekday, ready to be shown and edited. The switch, the brightness and the lead time
     * are the same for all days. On that day's look, [variation] only tells whether the day is random.
     */
    fun lookFor(day: DayOfWeek): ScreenLight {
        val look = dayLooks[day] ?: this
        return look.copy(
            enabled = enabled,
            brightnessPercent = brightnessPercent,
            leadMinutes = leadMinutes,
            variation = if (day in dayLooks && look.variation == SunriseVariation.RANDOM) {
                SunriseVariation.RANDOM
            } else {
                SunriseVariation.NONE
            },
            rotationEffects = emptySet(),
            dayLooks = emptyMap(),
        )
    }

    /**
     * This light with [effect]. Leaving a simple effect for an extended one remembers it, so that the way back from an
     * effect without a simple variant leads there. All settings of both stay.
     */
    fun withEffect(effect: SunriseEffect): ScreenLight = copy(
        effect = effect,
        extendedEffects = if (effect.isExtended && !this.effect.isExtended) {
            extendedEffects.copy(lastSimpleEffect = this.effect)
        } else {
            extendedEffects
        },
    )

    /**
     * This light with the extended variant of its effect, or with the simple one. The light play has no simple variant: the
     * way back from it leads to the last chosen simple effect.
     */
    fun withVariant(isExtended: Boolean): ScreenLight = when {
        effect.isExtended == isExtended -> this
        isExtended -> withEffect(effect.extendedVariant ?: SunriseEffect.PLASMA_EXTENDED)
        else -> withEffect(effect.simpleVariant ?: extendedEffects.lastSimpleEffect)
    }

    /** Gives all [days] the same look, for setting several weekdays at once. */
    fun withLook(days: Collection<DayOfWeek>, look: ScreenLight): ScreenLight =
        copy(dayLooks = dayLooks + days.associateWith { look })

    init {
        require(brightnessPercent in 1..100) { "brightnessPercent out of range: $brightnessPercent" }
        require(leadMinutes >= 0) { "leadMinutes must not be negative: $leadMinutes" }
        require(sunSizePercent in 10..100) { "sunSizePercent out of range: $sunSizePercent" }
        require(sunSmallSizePercent in 10..100) { "sunSmallSizePercent out of range: $sunSmallSizePercent" }
        require(glowPercent in 0..100) { "glowPercent out of range: $glowPercent" }
    }
}

/** How the sun looks. [CLASSIC] is called "Gradient" in the app and is the style that came first. */
enum class SunStyle { NATURAL, CLASSIC }

/** How a repeating alarm changes its look from run to run, see [SunriseVariator]. */
enum class SunriseVariation { NONE, ROTATE_EFFECTS, RANDOM, PER_DAY }

/** @property shortSide The number of computed pixels along the short side of the screen. */
enum class FractalQuality(val shortSide: Int) {
    LOW(320),
    MEDIUM(640),
    HIGH(960),
}

/** Whether the sun keeps its size while it rises. */
enum class SunSizeMode { CONSTANT, GROWING, SHRINKING }

/** The edge of the screen that the sun rises from. */
enum class SunDirection { FROM_BOTTOM, FROM_TOP }

/**
 * What the screen shows during the light phase. The simple effects are computed by the processor, the extended ones on the
 * graphics chip (smart-sunrise#114).
 *
 * The database stores the names, and the rotation goes through the values in this order: new values go at the end, and
 * none is renamed.
 */
enum class SunriseEffect {
    /** The whole screen fades through the sunrise colors. */
    GRADIENT,

    /** A sun rises from the edge pointing down, or grows in the middle of a phone lying flat. */
    RISING_SUN,

    /** Soft clouds of the sunrise colors drift slowly across the screen. */
    PLASMA,

    /** An endless, slow zoom into the Mandelbrot set in the sunrise colors. */
    MANDELBROT,

    /**
     * Light that flows out of the rising sun and leaves trails, drawn on the graphics chip: each picture is the one
     * before, moved and dimmed a little, with new light on top (smart-sunrise#104). See [LightPlayStyle].
     */
    LIGHT_PLAY,

    /** The clouds of [PLASMA], swirled into each other, drawn on the graphics chip. */
    PLASMA_EXTENDED,

    /** The sun of [RISING_SUN] with rays, shimmering air and a softer glow, drawn on the graphics chip. */
    RISING_SUN_EXTENDED,

    /** The zoom of [MANDELBROT], computed anew for every picture on the graphics chip, and deeper. */
    MANDELBROT_EXTENDED,

    /** The colors of [GRADIENT] with soft clouds that drift across them, drawn on the graphics chip. */
    GRADIENT_EXTENDED,
    ;

    /** Whether the effect is drawn on the graphics chip. */
    val isExtended: Boolean
        get() = this in EXTENDED

    /** The simple variant of the same effect, a simple effect itself, or null for the light play, which has none. */
    val simpleVariant: SunriseEffect?
        get() = when (this) {
            GRADIENT, RISING_SUN, PLASMA, MANDELBROT -> this
            PLASMA_EXTENDED -> PLASMA
            RISING_SUN_EXTENDED -> RISING_SUN
            MANDELBROT_EXTENDED -> MANDELBROT
            GRADIENT_EXTENDED -> GRADIENT
            LIGHT_PLAY -> null
        }

    /** The extended variant of the same effect, an extended effect itself, or null while there is none. */
    val extendedVariant: SunriseEffect?
        get() = if (isExtended) this else EXTENDED.firstOrNull { it.simpleVariant == this }

    /** What a device shows that cannot draw this effect: always a simple one, which needs no graphics chip. */
    val fallback: SunriseEffect
        get() = simpleVariant ?: PLASMA

    companion object {
        /**
         * The effects the app may pick by itself: the random look and the first choice of a rotation. A newer effect
         * comes in only where the user chooses it, as new features start switched off. The list is fixed and in its
         * old order, so the random looks of existing alarms stay what they were before the light play came.
         */
        val AUTOMATIC: List<SunriseEffect> = listOf(GRADIENT, RISING_SUN, PLASMA, MANDELBROT)

        /** The simple effects in the order the settings list them. */
        val SIMPLE: List<SunriseEffect> = listOf(GRADIENT, RISING_SUN, PLASMA, MANDELBROT)

        /** The extended effects in the order the settings list them: like [SIMPLE], then those without a simple variant. */
        val EXTENDED: List<SunriseEffect> =
            listOf(GRADIENT_EXTENDED, RISING_SUN_EXTENDED, PLASMA_EXTENDED, MANDELBROT_EXTENDED, LIGHT_PLAY)
    }
}

/**
 * @property leadMinutes How long before the wake-up time the camera LED turns on.
 * @property gradual Whether it grows brighter up to the wake-up time, on phones that can dim it.
 */
data class LedLight(
    val enabled: Boolean = false,
    val leadMinutes: Int = 0,
    val gradual: Boolean = false,
) {
    init {
        require(leadMinutes >= 0) { "leadMinutes must not be negative: $leadMinutes" }
    }
}
