package de.sununtouch.smartsunrise.remote

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.SmartSunriseApplication
import de.sununtouch.smartsunrise.data.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking

/**
 * The entrance of the bridge app to the remote control (smart-sunrise#4), see `docs/remote-protocol.md`.
 *
 * Only [call] is served:
 * - [METHOD_EXECUTE] with the command JSON as `arg` runs it through the [RemoteCommandExecutor];
 * - [METHOD_SNAPSHOT] returns the state of all alarms, while group 1 (reading) is on, otherwise `refused` with
 *   `group_disabled`;
 * - any other method is answered `refused` with `invalid`.
 *
 * The answer is a result JSON with all five keys under [KEY_RESULT] of the bundle.
 *
 * Two checks guard it. Android lets only apps that hold the permission `REMOTE_CONTROL` (protection level `signature`)
 * in. Behind it, [RemoteCallerVerifier] compares the signing certificate of the calling package with the list
 * `remote_allowed_cert_sha256`, as `signature` no longer holds once F-Droid signs this app with a key of its own; from
 * Android 12 on, `knownSigner` is to come next to it. A caller that fails gets a [SecurityException], like one that
 * lacks the permission, and nothing changes. So does a call from the shell (`adb shell content call`).
 */
class RemoteControlProvider : ContentProvider() {

    /** The executor of the app; tests set their own. */
    internal var executorSource: () -> RemoteCommandExecutor = {
        (requireNotNull(context).applicationContext as SmartSunriseApplication).container.remoteCommandExecutor
    }

    /** The check of the caller; tests set their own. */
    internal var verifierSource: () -> RemoteCallerVerifier = {
        val context = requireNotNull(context)
        RemoteCallerVerifier(
            context.packageManager,
            context.resources.getStringArray(R.array.remote_allowed_cert_sha256).toList(),
        )
    }

    override fun onCreate(): Boolean = true

    /** Runs [method] for an allowed caller, see the class. Throws [SecurityException] for any other caller. */
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val caller = callingPackage
        if (!verifierSource().isAllowed(caller)) {
            AppLog.w(TAG, "Refused a call of $method from ${caller ?: "an unknown package"}")
            throw SecurityException("Not allowed to use the remote control")
        }
        val result = runBlocking {
            when (method) {
                METHOD_EXECUTE -> executorSource().execute(arg.orEmpty())
                METHOD_SNAPSHOT -> snapshot()
                else -> RemoteResult("", RemoteStatus.REFUSED, RefusalReason.INVALID)
            }
        }
        return Bundle().apply { putString(KEY_RESULT, RemoteJson.resultToJson(result).toString()) }
    }

    private suspend fun snapshot(): RemoteResult {
        val executor = executorSource()
        return try {
            if (!executor.isRemoteGroupEnabled(1)) RemoteResult("", RemoteStatus.REFUSED, RefusalReason.GROUP_DISABLED)
            else RemoteResult("", RemoteStatus.DONE, snapshot = executor.snapshot())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.e(TAG, "Could not read the state", e)
            RemoteResult("", RemoteStatus.FAILED)
        }
    }

    /** Not served: the remote control has [call] only. */
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor =
        throw UnsupportedOperationException()

    /** Not served: the remote control has [call] only. */
    override fun getType(uri: Uri): String? = null

    /** Not served: the remote control has [call] only. */
    override fun insert(uri: Uri, values: ContentValues?): Uri = throw UnsupportedOperationException()

    /** Not served: the remote control has [call] only. */
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()

    /** Not served: the remote control has [call] only. */
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()

    /** Names shared with the bridge app. */
    companion object {
        private const val TAG = "RemoteControlProvider"

        /** The authority of this provider in the app package [appPackage], `${'$'}{applicationId}.remote` in the manifest. */
        fun authority(appPackage: String): String = "$appPackage.remote"

        /** Runs the command JSON given as `arg`. */
        const val METHOD_EXECUTE = "execute"

        /** Reads the state of all alarms. */
        const val METHOD_SNAPSHOT = "snapshot"

        /** The key of the result JSON in the bundle of the answer. */
        const val KEY_RESULT = "result"
    }
}
