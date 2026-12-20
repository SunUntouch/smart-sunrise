package de.sununtouch.smartsunrise.bridge

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.widget.Toast

/**
 * Opens the pairing link `smartsunrise-bridge://pair?u=<https-url>&t=<token>`.
 *
 * Any web page or app can open such a link, and a stored pairing decides which server may send commands to the alarms.
 * So the link is never taken silently: the activity names the host and pairs only after a tap on "Pair". A new pairing
 * replaces the old server and token. The link itself is never logged.
 */
class PairActivity : Activity() {
    /** The store the pairing goes to; tests may replace it before the activity starts. */
    internal var tokenStore: () -> TokenStore = { KeystoreTokenStore(applicationContext) }

    private var dialog: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
        dialog = AlertDialog.Builder(this)
            .setTitle(R.string.pair_title)
            .setMessage(getString(R.string.pair_message, pairing.host))
            .setPositiveButton(R.string.pair_confirm) { _, _ -> pair(pairing) }
            .setNegativeButton(R.string.pair_cancel, null)
            .setOnDismissListener { finish() }
            .show()
    }

    private fun pair(pairing: Pairing) {
        tokenStore().save(pairing)
        BridgeLog.i(TAG, "Paired with ${pairing.host}")
        Toast.makeText(this, getString(R.string.pair_done, pairing.host), Toast.LENGTH_LONG).show()
    }

    override fun onDestroy() {
        dialog?.setOnDismissListener(null)
        dialog?.dismiss()
        super.onDestroy()
    }

    private companion object {
        const val TAG = "PairActivity"
    }
}
