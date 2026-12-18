package de.sununtouch.smartsunrise.alarm

import android.app.Notification
import android.content.Context
import androidx.core.graphics.createBitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.Icon
import androidx.core.net.toUri
import android.os.Bundle
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.data.AppLog
import org.json.JSONArray
import org.json.JSONObject

/**
 * The extras of a focus notification of HyperOS, which shows a counting timer, stopwatch or alarm on its island and, pulled down, with
 * large buttons. Only HyperOS reads them, and other systems ignore them. The format is not documented by Xiaomi in
 * public. It is copied from the timer of the clock of the system, as read on a phone with HyperOS 3 in November 2026.
 *
 * HyperOS draws them only when the notification is no live update of Android, so the two exclude each other.
 */
internal object HyperOsFocus {
    private const val TAG = "HyperOsFocus"
    private const val PIC = "miui.focus.pic_timer"
    private const val COUNTDOWN = -1
    private const val COUNTDOWN_PAUSED = -2
    private const val COUNT_UP = 1
    private const val COUNT_UP_PAUSED = 2
    private const val IMAGE_BEFORE_TEXT = 1
    private const val PIC_OF_SYSTEM = 2
    private const val PROGRESS_BUTTON = 1
    private const val ISLAND_SECONDS = 12 * 60 * 60
    private const val RGB = 0xFFFFFF
    private const val PERCENT = 100
    private const val ICON_PIXELS = 96
    private const val PLAIN_COLOR = 0xFFFFFFFF.toInt()

    /** Grey and see-through, so that it shows on light and dark notifications, like the circle of the system clock. */
    private const val CIRCLE_COLOR = 0x4D808080

    /** How much of a button its symbol fills, smaller than the buttons of the system draw it by themselves. */
    private const val SYMBOL_SHARE = 0.55f

    /** One button. [isAccent] colors its symbol in the theme, [hasRing] puts the remaining time around it. */
    class Action(val button: ClockButton, val isAccent: Boolean = false, val hasRing: Boolean = false)

    /** Asks HyperOS whether it shows focus notifications of this app, which is false or an error on other systems. */
    fun isAvailable(context: Context): Boolean = try {
        context.contentResolver.call(
            "content://miui.statusbar.notification.public".toUri(),
            "canShowFocus",
            null,
            Bundle().apply { putString("package", context.packageName) },
        )?.getBoolean("canShowFocus") ?: false
    } catch (e: RuntimeException) {
        AppLog.i(TAG, "No focus notifications here: $e")
        false
    }


    /**
     * @param state What the timer does, shown below its time, such as running or paused.
     * @param remainingMillis The time left, which stands still while the timer is paused.
     * @param accent The color of the symbol, the ring and the colored buttons, from the theme of the app.
     */
    fun timerExtras(
        context: Context,
        title: String,
        state: String,
        remainingMillis: Long,
        isRunning: Boolean,
        totalMillis: Long,
        now: Long,
        accent: Int,
        actions: List<Action>,
    ): Bundle {
        val color = hex(accent)
        return extras(
            context = context,
            scene = countdownScene(R.drawable.ic_timer),
            title = title,
            state = state,
            timer = countdown(remainingMillis, isRunning, totalMillis, now),
            ring = ring(remainingMillis, isRunning, totalMillis, color),
            isRunning = isRunning,
            accent = accent,
            actions = actions,
        )
    }

    /**
     * A ringing timer, which counts up from the moment its time was up, so that the island stays while it rings.
     *
     * @param endedAt When the time was up.
     */
    fun ringingTimerExtras(
        context: Context,
        title: String,
        state: String,
        endedAt: Long,
        now: Long,
        accent: Int,
        actions: List<Action>,
    ): Bundle {
        return extras(
            context = context,
            scene = countdownScene(R.drawable.ic_timer),
            title = title,
            state = state,
            timer = countUp(endedAt, now),
            ring = null,
            isRunning = true,
            accent = accent,
            actions = actions,
        )
    }

    /**
     * A running alarm, which counts down to its wake-up time and up from it while it rings. The island has no picture of
     * an alarm, so it shows the hourglass of a timer.
     *
     * @param state What the run does, shown below its time.
     * @param countsTo The wake-up time, as milliseconds since 1970.
     * @param countsFrom When the wait for it began, which sets how full the ring around an action is.
     */
    fun alarmExtras(
        context: Context,
        title: String,
        state: String,
        countsTo: Long,
        countsFrom: Long,
        countsDown: Boolean,
        now: Long,
        accent: Int,
        actions: List<Action>,
    ): Bundle {
        val remaining = (countsTo - now).coerceAtLeast(0)
        val total = countsTo - countsFrom
        return extras(
            context = context,
            scene = countdownScene(R.drawable.ic_alarm),
            title = title,
            state = state,
            timer = if (countsDown) countdown(remaining, true, total, now) else countUp(countsTo, now),
            ring = if (countsDown) ring(remaining, true, total, hex(accent)) else null,
            isRunning = true,
            accent = accent,
            actions = actions,
        )
    }

    /**
     * @param state What the stopwatch does, shown below its time, such as running or the lap.
     * @param elapsedMillis The time measured so far, which stands still while the stopwatch is paused.
     */
    fun stopwatchExtras(
        context: Context,
        title: String,
        state: String,
        elapsedMillis: Long,
        isRunning: Boolean,
        now: Long,
        accent: Int,
        actions: List<Action>,
    ): Bundle {
        // HyperOS counts up from the moment the stopwatch would have started, had it never paused.
        val timer = JSONObject()
            .put("timerType", if (isRunning) COUNT_UP else COUNT_UP_PAUSED)
            .put("timerWhen", now - elapsedMillis)
            .put("timerSystemCurrent", now)
        return extras(
            context = context,
            scene = Scene("stopWatch", "stopwatch", "stopwatch_big", "stopwatch", "stopwatch_big", R.drawable.ic_stopwatch),
            title = title,
            state = state,
            timer = timer,
            ring = null,
            isRunning = isRunning,
            accent = accent,
            actions = actions,
        )
    }

    /**
     * The names that HyperOS uses for a kind of clock, and the pictures of the system it brings along for it, which
     * move while the clock runs.
     */
    private class Scene(
        val name: String,
        val business: String,
        val bigIslandPicture: String,
        val smallIslandPicture: String,
        val shadePicture: String,
        @param:DrawableRes val symbol: Int,
    )

    private fun countdownScene(@DrawableRes symbol: Int) =
        Scene("timer", "countdown", "hourglass", "hourglass", "hourglass_big", symbol)

    /** A time that runs down. A paused one has a type of its own, and its end is where it would be if it went on now. */
    private fun countdown(remainingMillis: Long, isRunning: Boolean, totalMillis: Long, now: Long) = JSONObject()
        .put("timerType", if (isRunning) COUNTDOWN else COUNTDOWN_PAUSED)
        .put("timerWhen", now + remainingMillis)
        .put("timerSystemCurrent", now)
        .put("timerTotal", totalMillis)

    private fun countUp(since: Long, now: Long) = JSONObject()
        .put("timerType", COUNT_UP)
        .put("timerWhen", since)
        .put("timerSystemCurrent", now)

    /** The ring of the time left around an action. */
    private fun ring(remainingMillis: Long, isRunning: Boolean, totalMillis: Long, color: String) = JSONObject()
        .put("progress", (remainingMillis * PERCENT / totalMillis.coerceAtLeast(1)).toInt().coerceIn(0, PERCENT))
        .put("colorProgress", color)
        .put("colorProgressDark", color)
        .put("colorProgressEnd", "#1A000000")
        .put("colorProgressEndDark", "#29FFFFFF")
        .put("isAutoProgress", isRunning)
        // Empties clockwise like the ring on the timer screen.
        .put("isCCW", false)

    /** What all of them share. [ring] goes around the action that asks for it, and needs [timer] to count down. */
    private fun extras(
        context: Context,
        scene: Scene,
        title: String,
        state: String,
        timer: JSONObject,
        ring: JSONObject?,
        isRunning: Boolean,
        accent: Int,
        actions: List<Action>,
    ): Bundle {
        val color = hex(accent)
        val keys = actions.indices.map { "miui.focus.action_${it + 1}" }
        val actionList = actions.zip(keys).map { (action, key) ->
            JSONObject().put("action", key).apply {
                if (action.hasRing && ring != null) put("type", PROGRESS_BUTTON).put("progressInfo", ring)
            }
        }
        fun picture(name: String) = JSONObject().put("type", PIC_OF_SYSTEM).put("pic", name).put("autoplay", isRunning)
        val island = JSONObject()
            .put("islandProperty", 1)
            .put("islandOrder", true)
            .put(
                "bigIslandArea",
                JSONObject()
                    .put("imageTextInfoLeft", JSONObject().put("type", IMAGE_BEFORE_TEXT).put("picInfo", picture(scene.bigIslandPicture)))
                    .put("sameWidthDigitInfo", JSONObject().put("timerInfo", timer)),
            )
            .put("smallIslandArea", JSONObject().put("picInfo", picture(scene.smallIslandPicture)))
            // Stays as long as the island of the clock of the system, which keeps it for half a day.
            .put("islandTimeout", ISLAND_SECONDS)
        val second = JSONObject()
            .put("protocol", 1)
            .put("updatable", true)
            .put("enableFloat", false)
            .put("aodTitle", state)
            .put(
                "highlightInfo",
                JSONObject()
                    .put("timerInfo", timer)
                    .put("subContent", state)
                    .put("colorSubContent", color)
                    .put("colorSubContentDark", color)
                    .put("picFunction", PIC),
            )
            .put("actions", JSONArray(actionList))
            .put("param_island", island)
            // The time with the state below it, beside a large picture, as the clock of the system shows it.
            .put(
                "animTextInfo",
                JSONObject()
                    .put("timerInfo", timer)
                    .put("content", state)
                    .put("colorContent", "#99000000")
                    .put("colorContentDark", "#80FFFFFF")
                    .put(
                        "animIconInfo",
                        JSONObject().put("type", PIC_OF_SYSTEM).put("src", scene.shadePicture).put("autoplay", isRunning),
                    ),
            )
            .put("islandFirstFloat", true)
            .put("business", scene.business)
        val param = JSONObject()
            .put("protocol", 1)
            .put("scene", scene.name)
            .put("ticker", title)
            .put("content", state)
            .put("updatable", true)
            .put("param_v2", second)
        timer.keys().forEach { param.put(it, timer.get(it)) }

        val actionBundle = Bundle()
        actions.zip(keys).forEach { (action, key) ->
            val symbolColor = if (action.isAccent) accent else PLAIN_COLOR
            val symbol = symbol(context, action.button.icon, symbolColor, SYMBOL_SHARE, hasCircle = !action.hasRing)
            actionBundle.putParcelable(
                key,
                Notification.Action.Builder(symbol, context.getString(action.button.label), action.button.onClick).build(),
            )
        }
        return Bundle().apply {
            putString("miui.focus.param", param.toString())
            putBundle("miui.focus.pics", Bundle().apply { putParcelable(PIC, symbol(context, scene.symbol, accent, 1f)) })
            putBundle("miui.focus.actions", actionBundle)
            putBoolean("miui.showAction", true)
        }
    }

    private fun hex(color: Int) = String.format("#%06X", color and RGB)

    /**
     * Draws a symbol in [color], taking [share] of the picture, as HyperOS shows pictures as they are. With [hasCircle]
     * it stands on a faint circle, as HyperOS draws no background for a button of its own, only the ring.
     */
    private fun symbol(context: Context, @DrawableRes icon: Int, color: Int, share: Float, hasCircle: Boolean = false): Icon {
        val bitmap = createBitmap(ICON_PIXELS, ICON_PIXELS)
        val canvas = Canvas(bitmap)
        if (hasCircle) {
            val half = ICON_PIXELS / 2f
            canvas.drawCircle(half, half, half, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = CIRCLE_COLOR })
        }
        val inset = (ICON_PIXELS * (1 - share) / 2).toInt()
        ContextCompat.getDrawable(context, icon)?.mutate()?.apply {
            setTint(color)
            setBounds(inset, inset, ICON_PIXELS - inset, ICON_PIXELS - inset)
            draw(canvas)
        }
        return Icon.createWithBitmap(bitmap)
    }
}
