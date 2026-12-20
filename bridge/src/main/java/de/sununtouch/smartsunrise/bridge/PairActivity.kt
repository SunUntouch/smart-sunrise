package de.sununtouch.smartsunrise.bridge

import android.app.Activity
import android.app.AlertDialog
import android.os.Build
import android.os.Bundle
import android.widget.Toast

/**
 * Opens the pairing link `smartsunrise-bridge://pair?u=<https-url>&t=<token>`.
 *
 * Any web page or app can open such a link, and a stored pairing decides which server may send commands to the alarms.
 * So the link is never taken silently: the activity names the host and pairs only after a tap on "Pair". A new pairing
 * replaces the old server and token and forgets the state, command log and pending approvals of the old one. The link itself is never logged.
 *
 * On Android 17 and later the bridge then asks for `ACCESS_LOCAL_NETWORK` (smart-sunrise#83), which the dialog
 * explains beforehand; without it no request into the home network gets through.
 */
class PairActivity : Activity() {
    /** The store the pairing goes to; tests may replace it before the activity starts. */
    internal var tokenStore: () -> TokenStore = { KeystoreTokenStore(applicationContext) }

    /** Forgets the state, log and approvals of the old pairing ([BridgeRuntime.forgetPairingState]); tests may replace it. */
    internal var forgetOldPairing: () -> Unit = { BridgeRuntime.forgetPairingState(applicationContext) }

    /** The API level that decides on the network permission; tests may raise it. */
    internal var sdkInt: Int = Build.VERSION.SDK_INT

    private var dialog: AlertDialog? = null

    /** Paired, now waiting for the answer to the network permission; kept over a rotation so the question stays done. */
    private var awaitsPermission = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState?.getBoolean(STATE_AWAITS_PERMISSION) == true) {
            // Recreated while the system asks for the permission: the answer arrives in onRequestPermissionsResult.
            awaitsPermission = true
            return
        }
        when (val parsed = PairingLink.parse(intent?.dataString)) {
            is PairingLink.Result.Invalid -> {
                BridgeLog.w(TAG, "Pairing link refused: ${parsed.problem}")
                Toast.makeText(this, R.string.pair_invalid, Toast.LENGTH_LONG).show()
                finish()
            }
            is PairingLink.Result.Valid -> ask(parsed.pairing)
        }
    }

    private fun ask(pairing: Pairing) {
        val asksNetwork = needsNetworkPermission()
        val message = getString(R.string.pair_message, pairing.host) +
            if (asksNetwork) "\n\n" + getString(R.string.pair_message_local_network) else ""
        var paired = false
        dialog = AlertDialog.Builder(this)
            .setTitle(R.string.pair_title)
            .setMessage(message)
            .setPositiveButton(R.string.pair_confirm) { _, _ ->
                pair(pairing)
                paired = true
            }
            .setNegativeButton(R.string.pair_cancel, null)
            .setOnDismissListener {
                if (paired && asksNetwork) {
                    // The activity closes once Android has the answer, see onRequestPermissionsResult.
                    awaitsPermission = true
                    LocalNetwork.markAsked(this)
                    requestPermissions(arrayOf(LocalNetwork.PERMISSION), REQUEST_LOCAL_NETWORK)
                } else {
                    finish()
                }
            }
            .show()
    }

    private fun needsNetworkPermission(): Boolean = !LocalNetwork.isAllowed(this, sdkInt)

    private fun pair(pairing: Pairing) {
        tokenStore().save(pairing)
        forgetOldPairing()
        BridgeLog.i(TAG, "Paired with ${pairing.host}")
        Toast.makeText(this, getString(R.string.pair_done, pairing.host), Toast.LENGTH_LONG).show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_AWAITS_PERMISSION, awaitsPermission)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_LOCAL_NETWORK) finish()
    }

    override fun onDestroy() {
        dialog?.setOnDismissListener(null)
        dialog?.dismiss()
        super.onDestroy()
    }

    private companion object {
        const val TAG = "PairActivity"
        const val REQUEST_LOCAL_NETWORK = 1
        const val STATE_AWAITS_PERMISSION = "awaits_permission"
    }
}
