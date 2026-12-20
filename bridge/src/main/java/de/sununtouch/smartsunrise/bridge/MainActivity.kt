package de.sununtouch.smartsunrise.bridge

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.sununtouch.smartsunrise.bridge.ui.AndroidBridgeFacts
import de.sununtouch.smartsunrise.bridge.ui.BridgeActions
import de.sununtouch.smartsunrise.bridge.ui.BridgeScreen
import de.sununtouch.smartsunrise.bridge.ui.BridgeTheme
import de.sununtouch.smartsunrise.bridge.ui.BridgeViewModel
import de.sununtouch.smartsunrise.bridge.ui.ReadinessItem

/**
 * The screen of the bridge (smart-sunrise#88): pairing, readiness, last contact and last commands, see
 * [BridgeScreen]. It reads everything again whenever it comes to the front, so a setting changed in the system shows at
 * once, and, while in front, whenever a fetch or report ended.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BridgeTheme {
                val model: BridgeViewModel = viewModel(factory = BridgeViewModel.factory(applicationContext))
                val state by model.state.collectAsStateWithLifecycle()
                val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
                    model.refresh()
                }
                // Everything is read anew in front; the end of a fetch or report updates the screen only while it is
                // in front, so work of the bridge in the background never wakes the app through this screen.
                LifecycleResumeEffect(Unit) {
                    model.refresh()
                    model.startWatching()
                    onPauseOrDispose { model.stopWatching() }
                }
                BridgeScreen(
                    state = state,
                    actions = BridgeActions(
                        onUnpair = model::unpair,
                        onFetchNow = model::fetchNow,
                        onFix = { item ->
                            if (item == ReadinessItem.LOCAL_NETWORK && canAskForLocalNetwork()) {
                                LocalNetwork.markAsked(this)
                                permission.launch(LocalNetwork.PERMISSION)
                            } else {
                                fix(item)
                            }
                        },
                    ),
                )
            }
        }
    }

    /** Whether the system dialog can still come up: never asked, or Android still lets the app explain itself. */
    private fun canAskForLocalNetwork(): Boolean =
        !LocalNetwork.wasAsked(this) || shouldShowRequestPermissionRationale(LocalNetwork.PERMISSION)

    /** Opens what resolves [item] outside the bridge; the app info where a device lacks the screen. */
    private fun fix(item: ReadinessItem) {
        val intent = when (item) {
            ReadinessItem.REMOTE_CONTROL -> packageManager.getLaunchIntentForPackage(BridgeNames.targetAppId)
                ?.let(AndroidBridgeFacts::remoteSettingsIntent)
            ReadinessItem.AUTOSTART -> AndroidBridgeFacts.xiaomiAutostartIntent()
            // The app info leads to the battery setting on every phone and needs no permission, unlike the direct
            // request ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS. Also the way back after the permission was refused.
            ReadinessItem.BATTERY, ReadinessItem.LOCAL_NETWORK -> appDetails()
            ReadinessItem.APP_INSTALLED, ReadinessItem.APP_ACCEPTS_BRIDGE -> null
        } ?: return
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            BridgeLog.w(TAG, "No screen for $item", e)
            startActivity(appDetails())
        } catch (e: SecurityException) {
            BridgeLog.w(TAG, "No access to the screen for $item", e)
            startActivity(appDetails())
        }
    }

    private fun appDetails() = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))

    private companion object {
        const val TAG = "MainActivity"
    }
}
