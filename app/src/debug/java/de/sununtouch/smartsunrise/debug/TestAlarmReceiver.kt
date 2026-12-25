package de.sununtouch.smartsunrise.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import de.sununtouch.smartsunrise.SmartSunriseApplication
import de.sununtouch.smartsunrise.alarm.DarkStart
import de.sununtouch.smartsunrise.alarm.SunriseService
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.AlarmSound
import de.sununtouch.smartsunrise.domain.AlarmVibration
import de.sununtouch.smartsunrise.domain.AutoLight
import de.sununtouch.smartsunrise.domain.AutoLightFallback
import de.sununtouch.smartsunrise.domain.AutoLightLevel
import de.sununtouch.smartsunrise.domain.DismissTask
import de.sununtouch.smartsunrise.domain.DismissTaskKind
import de.sununtouch.smartsunrise.domain.DismissTaskLevel
import de.sununtouch.smartsunrise.domain.FractalQuality
import de.sununtouch.smartsunrise.domain.Landscape
import de.sununtouch.smartsunrise.domain.LandscapeStyle
import de.sununtouch.smartsunrise.domain.LeadSound
import de.sununtouch.smartsunrise.domain.LedLight
import de.sununtouch.smartsunrise.domain.LightPlayPulse
import de.sununtouch.smartsunrise.domain.LightPlayScale
import de.sununtouch.smartsunrise.domain.LightPlayStyle
import de.sununtouch.smartsunrise.domain.RingBehavior
import de.sununtouch.smartsunrise.domain.ScheduledRun
import de.sununtouch.smartsunrise.domain.ScheduledWake
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.SunriseEffect
import de.sununtouch.smartsunrise.ui.lightplay.EffectPrograms
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/**
 * Plans a real alarm run within seconds, for device tests before the alarm UI exists:
 *
 * ```
 * adb shell am broadcast -n de.sununtouch.smartsunrise.debug/de.sununtouch.smartsunrise.debug.TestAlarmReceiver \
 *     --ei wakeIn 60 --ei screenIn 10 --ei ledIn 20 --es uri content://broken --ez vibrate true
 * ```
 *
 * All times are seconds from now. The wake-up time is rounded up to the next whole minute, and the other times move
 * along by the same seconds, so that the run starts up to 59 seconds later than asked, with the leads as asked. The
 * alarm then rings at its `time` exactly, and planning it again (app start, update) keeps the run instead of moving it
 * to the next day. Without `screenIn` or `ledIn` that light stays off. A sound before the alarm needs `leadSoundIn`
 * and `leadSoundMinutes`, and fades only with `leadSoundFrom`. The run stays in the alarm list switched off, so it has
 * to be deleted by hand.
 *
 * `--ez stop true` stops the alarm that runs instead, like Stop on the alarm screen. Ending the app by force does not: the
 * run then rings again as a missed one at the next start.
 */
class TestAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.getBooleanExtra("stop", false)) {
            // Without a run the app may be in the background, where Android forbids to start the service.
            runCatching { context.startService(SunriseService.stopIntent(context, null)) }
                .onFailure { Log.w(TAG, "Nothing to stop", it) }
            return
        }
        val container = (context.applicationContext as SmartSunriseApplication).container
        val received = ZonedDateTime.now()
        val asked = received.plusSeconds(intent.getIntExtra("wakeIn", 30).toLong())
        val wakeTime = asked.truncatedTo(ChronoUnit.MINUTES).let { if (it == asked) it else it.plusMinutes(1) }
        val wakeAt = wakeTime.toInstant()
        // The moment all "...In" extras count from, moved along with the wake-up time.
        val now = received.toInstant().plus(Duration.between(asked, wakeTime))
        val screenAt = intent.instantAfter(now, "screenIn")
        val ledAt = intent.instantAfter(now, "ledIn")
        val soundAt = intent.instantAfter(now, "leadSoundIn")

        // For example --es breakShader PLASMA_EXTENDED: its shaders do not compile, to see the fallback. An effect that
        // failed stays on its fallback until the process of the app ends.
        EffectPrograms.brokenEffect = intent.getStringExtra("breakShader")?.let(SunriseEffect::valueOf)

        // For example --es breakDarkStart TURN_ON: the dark start fails there, to see the alert open the screen.
        DarkStart.brokenStep = intent.getStringExtra("breakDarkStart")?.let(DarkStart.Step::valueOf)

        val alarm = Alarm(
            name = intent.getStringExtra("name") ?: "Test",
            time = wakeTime.toLocalTime(),
            enabled = true,
            // For what comes after the run, such as the next day while it rings.
            repeatDays = if (intent.getBooleanExtra("daily", false)) DayOfWeek.entries.toSet() else emptySet(),
            snoozeMinutes = intent.getIntExtra("snooze", 1),
            sound = AlarmSound(
                uri = intent.getStringExtra("uri"),
                volumePercent = intent.getIntExtra("volume", 100),
                fadeInEnabled = intent.hasExtra("fadeIn"),
                fadeInSeconds = intent.getIntExtra("fadeIn", 0),
            ),
            vibration = AlarmVibration(enabled = intent.getBooleanExtra("vibrate", false)),
            screenLight = ScreenLight(enabled = screenAt != null).let { light ->
                light.copy(
                    startColor = intent.getIntExtra("startColor", light.startColor),
                    endColor = intent.getIntExtra("endColor", light.endColor),
                    effect = intent.getStringExtra("effect")?.let(SunriseEffect::valueOf) ?: light.effect,
                    fractalQuality = intent.getStringExtra("quality")?.let(FractalQuality::valueOf)
                        ?: light.fractalQuality,
                    fractalRotation = intent.getBooleanExtra("rotation", false),
                    // For example --es effect LIGHT_PLAY --es lightPlayStyle JOURNEY --es lightPlayPulse GENTLE
                    // --es lightPlayScale QUARTER --ei lightPlayFps 30.
                    lightPlayStyle = intent.getStringExtra("lightPlayStyle")?.let(LightPlayStyle::valueOf)
                        ?: light.lightPlayStyle,
                    lightPlayPulse = intent.getStringExtra("lightPlayPulse")?.let(LightPlayPulse::valueOf)
                        ?: light.lightPlayPulse,
                    lightPlayScale = intent.getStringExtra("lightPlayScale")?.let(LightPlayScale::valueOf)
                        ?: light.lightPlayScale,
                    lightPlayFramesPerSecond = intent.getIntExtra("lightPlayFps", light.lightPlayFramesPerSecond),
                    // For example --es effect PLASMA_EXTENDED --ei plasmaSize 150 --ei plasmaSpeed 200 --ei plasmaSwirl 80;
                    // pulse, scale and frame rate are those of the light play above.
                    plasmaSizePercent = intent.getIntExtra("plasmaSize", light.plasmaSizePercent),
                    plasmaSpeedPercent = intent.getIntExtra("plasmaSpeed", light.plasmaSpeedPercent),
                    // For example --es effect MANDELBROT_EXTENDED --ei fractalDepth 100 --ei fractalSpeed 500 --ei fractalStart 10.
                    fractalSpeedPercent = intent.getIntExtra("fractalSpeed", light.fractalSpeedPercent),
                    fractalStartLevel = intent.getIntExtra("fractalStart", light.fractalStartLevel),
                    fractalJumps = intent.getIntExtra("fractalJumps", light.fractalJumps),
                    extendedEffects = light.extendedEffects.copy(
                        // For example --es effect RISING_SUN_EXTENDED --ei sunRays 80 --ei sunShimmer 50 --ei sunGlow 60.
                        sunRaysPercent = intent.getIntExtra("sunRays", light.extendedEffects.sunRaysPercent),
                        sunShimmerPercent = intent.getIntExtra("sunShimmer", light.extendedEffects.sunShimmerPercent),
                        sunGlowPercent = intent.getIntExtra("sunGlow", light.extendedEffects.sunGlowPercent),
                        // For both suns, for example --es landscape SEA --es landscapeStyle SILHOUETTE --ei landscapeHeight 35
                        // --ei landscapeHaze 20 --ei landscapeMotion 100.
                        sunLandscape = intent.getStringExtra("landscape")?.let(Landscape::valueOf)
                            ?: light.extendedEffects.sunLandscape,
                        sunLandscapeStyle = intent.getStringExtra("landscapeStyle")?.let(LandscapeStyle::valueOf)
                            ?: light.extendedEffects.sunLandscapeStyle,
                        sunLandscapeHeightPercent =
                            intent.getIntExtra("landscapeHeight", light.extendedEffects.sunLandscapeHeightPercent),
                        sunLandscapeHazePercent = intent.getIntExtra("landscapeHaze", light.extendedEffects.sunLandscapeHazePercent),
                        sunLandscapeMotionPercent =
                            intent.getIntExtra("landscapeMotion", light.extendedEffects.sunLandscapeMotionPercent),
                        plasmaSwirlPercent = intent.getIntExtra("plasmaSwirl", light.extendedEffects.plasmaSwirlPercent),
                        fractalDepthPercent = intent.getIntExtra("fractalDepth", light.extendedEffects.fractalDepthPercent),
                        // For example --es effect GRADIENT_EXTENDED --ei gradientClouds 80 --ei gradientCloudSpeed 200.
                        gradientCloudsPercent =
                            intent.getIntExtra("gradientClouds", light.extendedEffects.gradientCloudsPercent),
                        gradientCloudSpeedPercent =
                            intent.getIntExtra("gradientCloudSpeed", light.extendedEffects.gradientCloudSpeedPercent),
                    ),
                )
            },
            ledLight = LedLight(enabled = ledAt != null, gradual = intent.getBooleanExtra("ledGradual", false)),
            leadSound = LeadSound(
                enabled = intent.hasExtra("leadSoundMinutes"),
                uri = intent.getStringExtra("leadSoundUri"),
                leadMinutes = intent.getIntExtra("leadSoundMinutes", 0),
                fades = intent.hasExtra("leadSoundFrom"),
                startVolumePercent = intent.getIntExtra("leadSoundFrom", 0),
                endVolumePercent = intent.getIntExtra("leadSoundTo", 30),
            ),
            snoozeKeepsLight = intent.getBooleanExtra("snoozeKeepsLight", false),
            // For example --es autoLight BRIGHT --es autoLightFallback TIME_ZONE.
            autoLight = AutoLight(
                enabled = intent.hasExtra("autoLight"),
                level = intent.getStringExtra("autoLight")?.let(AutoLightLevel::valueOf) ?: AutoLightLevel.BRIGHT,
                fallback = intent.getStringExtra("autoLightFallback")?.let(AutoLightFallback::valueOf) ?: AutoLightFallback.LIGHT,
            ),
            snoozeLimit = intent.getIntExtra("snoozeLimit", 0),
            // For example --es task MATH --es taskLevel HARD --ei taskCount 2.
            dismissTask = DismissTask(
                kind = intent.getStringExtra("task")?.let(DismissTaskKind::valueOf) ?: DismissTaskKind.NONE,
                level = intent.getStringExtra("taskLevel")?.let(DismissTaskLevel::valueOf) ?: DismissTaskLevel.EASY,
                count = intent.getIntExtra("taskCount", 1),
                sounds = intent.getBooleanExtra("taskSounds", false),
            ),
            plannedWakeAt = wakeAt,
            ringing = RingBehavior(
                ringMinutes = intent.getIntExtra("ring", 10),
                repeatCount = intent.getIntExtra("repeats", 0),
                pauseMinutes = intent.getIntExtra("pause", 1),
            ),
        )

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val id = container.alarmRepository.add(alarm)
                container.alarmScheduler.schedule(ScheduledRun(id, ScheduledWake(wakeAt, screenAt, ledAt, soundAt)))
                Log.i(TAG, "Planned test alarm $id waking at $wakeAt")
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun Intent.instantAfter(now: Instant, name: String): Instant? =
        if (hasExtra(name)) now.plusSeconds(getIntExtra(name, 0).toLong()) else null

    private companion object {
        const val TAG = "TestAlarmReceiver"
    }
}
