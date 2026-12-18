package de.sununtouch.smartsunrise.ui.alarm

import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView

/**
 * How far the system has turned the screen, in clockwise quarter turns of the content (`Surface.ROTATION_*`). It follows
 * the display itself, as a half turn from one landscape side to the other changes no configuration.
 */
@Composable
internal fun rememberDisplayQuarterTurns(): Int {
    val view = LocalView.current
    val manager = LocalContext.current.getSystemService(DisplayManager::class.java)
    var turns by remember { mutableIntStateOf(view.display?.rotation ?: 0) }
    DisposableEffect(view, manager) {
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayChanged(displayId: Int) {
                val display = view.display ?: return
                if (display.displayId == displayId) turns = display.rotation
            }

            override fun onDisplayAdded(displayId: Int) = Unit

            override fun onDisplayRemoved(displayId: Int) = Unit
        }
        manager?.registerDisplayListener(listener, Handler(Looper.getMainLooper()))
        turns = view.display?.rotation ?: 0
        onDispose { manager?.unregisterDisplayListener(listener) }
    }
    return turns
}
