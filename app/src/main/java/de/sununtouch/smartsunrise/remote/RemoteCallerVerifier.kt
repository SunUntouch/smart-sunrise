package de.sununtouch.smartsunrise.remote

import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import de.sununtouch.smartsunrise.data.AppLog
import java.security.MessageDigest
import java.util.Locale

/**
 * The second check of who calls the remote control, behind the `signature` permission that Android checks.
 *
 * The permission alone is not enough: should F-Droid ship this app with a signature of its own, the bridge no longer
 * shares the signature, and `signature` then either locks the bridge out or, if both came from the same builder, lets
 * every app signed by it in. This check therefore compares the SHA-256 fingerprint of the signing certificate of the
 * calling package with a fixed list, the string array resource `remote_allowed_cert_sha256`. The list of a release is
 * empty at first, so that every call is refused (fail-safe), until the real fingerprint of the bridge is entered. From
 * Android 12 on, `android:knownCerts` of the permission (protection level `knownSigner`) is to come next to it.
 *
 * @param packageManager Reads the certificates of the calling package.
 * @param allowedFingerprints The allowed fingerprints, as hex with or without colons, in any case.
 */
class RemoteCallerVerifier(private val packageManager: PackageManager, allowedFingerprints: Collection<String>) {
    private val allowed: Set<String> = allowedFingerprints.map(::normalize).filter { it.isNotEmpty() }.toSet()

    /**
     * Whether [callingPackage] may use the remote control: it is known, and one of the certificates it is signed with
     * now is on the list. A package with several signers needs each of them on the list. Every error refuses.
     */
    fun isAllowed(callingPackage: String?): Boolean {
        if (callingPackage.isNullOrEmpty() || allowed.isEmpty()) return false
        return try {
            val certificates = currentCertificates(callingPackage)
            certificates.isNotEmpty() && certificates.all { fingerprintOf(it) in allowed }
        } catch (e: PackageManager.NameNotFoundException) {
            AppLog.w(TAG, "The calling package $callingPackage is not installed", e)
            false
        } catch (e: RuntimeException) {
            AppLog.w(TAG, "Could not read the certificates of $callingPackage", e)
            false
        }
    }

    /** Only the certificates it is signed with now, never older ones of a rotated key. */
    private fun currentCertificates(packageName: String): List<Signature> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info: PackageInfo = packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            val signing = info.signingInfo ?: return emptyList()
            if (signing.hasMultipleSigners()) {
                signing.apkContentsSigners?.toList().orEmpty()
            } else {
                // The last entry of the history is the certificate in use.
                listOfNotNull(signing.signingCertificateHistory?.lastOrNull())
            }
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNATURES).signatures?.toList().orEmpty()
        }

    /** Constants and helpers. */
    companion object {
        private const val TAG = "RemoteCallerVerifier"

        /** The SHA-256 fingerprint of [signature], as upper case hex without colons. */
        fun fingerprintOf(signature: Signature): String =
            MessageDigest.getInstance("SHA-256").digest(signature.toByteArray())
                .joinToString("") { String.format(Locale.ROOT, "%02X", it) }

        /** [fingerprint] as upper case hex without colons or spaces, as [fingerprintOf] gives it. */
        fun normalize(fingerprint: String): String =
            fingerprint.filterNot { it == ':' || it.isWhitespace() }.uppercase(Locale.ROOT)
    }
}
