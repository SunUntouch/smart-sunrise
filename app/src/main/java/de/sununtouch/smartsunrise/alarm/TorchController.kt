package de.sununtouch.smartsunrise.alarm

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.SystemClock
import de.sununtouch.smartsunrise.data.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Duration

/**
 * Switches the camera LED. Failing to do so must never disturb the rest of the alarm, whatever the camera throws: one that
 * is gone for the moment throws an [IllegalArgumentException] instead of a camera error (smart-sunrise#152).
 *
 * Camera calls can block for many seconds, which must not delay the alarm sound, so they run in
 * order on their own background thread. That scope is never cancelled, so the LED also turns off
 * when the service is shutting down.
 */
class TorchController(context: Context) {

    private val cameraManager = context.getSystemService(CameraManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private var isOn = false
    private var rampJob: Job? = null

    /** Turns the LED on at once at full strength. A phone without an LED simply stays dark. */
    fun turnOn() {
        isOn = true
        scope.launch { setTorch(true) }
    }

    /**
     * Turns the LED on at its lowest level and raises it step by step until [duration] has passed. A phone
     * that cannot dim it just turns it on, as a light that comes on at once is better than none.
     */
    fun turnOnGradually(duration: Duration) {
        isOn = true
        rampJob = scope.launch {
            val isRaised = shielded(TAG, "Could not dim the camera LED") { raiseSlowly(duration) } ?: false
            if (!isRaised) setTorch(true)
        }
    }

    /** Returns false if this phone cannot dim its LED. */
    private suspend fun raiseSlowly(duration: Duration): Boolean {
        val maxLevel = maxStrengthLevel()
        val cameraId = flashCameraId()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || maxLevel <= 1 || cameraId == null) return false
        for (level in 1..maxLevel) {
            cameraManager.turnOnTorchWithStrengthLevel(cameraId, level)
            delay(duration.toMillis() / maxLevel)
        }
        return true
    }

    /** Ends the LED in any state, also while it grows brighter. */
    fun turnOff() {
        if (!isOn) return
        isOn = false
        rampJob?.cancel()
        scope.launch { setTorch(false) }
    }

    /** Whether this phone can dim its LED, which decides if the setting is on offer at all. */
    fun canDim(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && maxStrengthLevel() > 1

    private fun maxStrengthLevel(): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return 1
        return shielded(TAG, "Could not read the levels of the camera LED") {
            flashCameraId()?.let { id ->
                cameraManager.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL)
            }
        } ?: 1
    }

    private fun flashCameraId(): String? = cameraManager.cameraIdList.firstOrNull { id ->
        cameraManager.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
    }

    private fun setTorch(enabled: Boolean) {
        val startedAt = SystemClock.elapsedRealtime()
        shielded(TAG, "Could not switch the camera LED") {
            val cameraId = flashCameraId()
            if (cameraId == null) {
                AppLog.w(TAG, "This device has no camera LED")
                return
            }
            cameraManager.setTorchMode(cameraId, enabled)
            AppLog.i(TAG, "LED set to $enabled in ${SystemClock.elapsedRealtime() - startedAt} ms")
        }
    }

    private companion object {
        const val TAG = "TorchController"
    }
}
