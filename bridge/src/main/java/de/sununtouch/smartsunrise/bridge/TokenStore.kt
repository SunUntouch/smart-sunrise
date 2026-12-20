package de.sununtouch.smartsunrise.bridge

import android.annotation.SuppressLint
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Keeps the [Pairing] with the server. A new pairing replaces the old one, token included. */
interface TokenStore {
    /** The stored pairing, or null when there is none or it cannot be read any more. */
    fun load(): Pairing?

    /** Stores [pairing] in place of the old one. */
    fun save(pairing: Pairing)

    /** Forgets the pairing. */
    fun clear()
}

/** A [TokenStore] in memory, for tests (Robolectric has no AndroidKeyStore). */
class InMemoryTokenStore(private var pairing: Pairing? = null) : TokenStore {
    override fun load(): Pairing? = pairing
    override fun save(pairing: Pairing) {
        this.pairing = pairing
    }
    override fun clear() {
        pairing = null
    }
}

/**
 * The real [TokenStore]: the token is encrypted with AES-GCM under a key in the Android Keystore, which never leaves it,
 * and the cipher text lies in private shared preferences next to the server URL. Without the key (app data restored on
 * another phone, key deleted) the pairing reads as missing, so the user pairs again.
 */
class KeystoreTokenStore(context: Context) : TokenStore {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override fun load(): Pairing? {
        val url = prefs.getString(KEY_URL, null) ?: return null
        val sealed = prefs.getString(KEY_TOKEN, null) ?: return null
        return try {
            val bytes = Base64.decode(sealed, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, existingKey() ?: return null, GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES))
            Pairing(url, String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES), Charsets.UTF_8))
        } catch (e: GeneralSecurityException) {
            BridgeLog.w(LOG_TAG, "Stored token cannot be decrypted, pairing needed", e)
            null
        } catch (e: IllegalArgumentException) {
            BridgeLog.w(LOG_TAG, "Stored token is damaged, pairing needed", e)
            null
        }
    }

    // commit, not apply: the pairing must be on disk before the screen says "paired".
    @SuppressLint("ApplySharedPref")
    override fun save(pairing: Pairing) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, existingKey() ?: newKey())
        val sealed = cipher.iv + cipher.doFinal(pairing.token.toByteArray(Charsets.UTF_8))
        prefs.edit()
            .putString(KEY_URL, pairing.serverUrl)
            .putString(KEY_TOKEN, Base64.encodeToString(sealed, Base64.NO_WRAP))
            .commit()
    }

    @SuppressLint("ApplySharedPref")
    override fun clear() {
        prefs.edit().clear().commit()
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private fun existingKey(): SecretKey? = keyStore().getKey(KEY_ALIAS, null) as? SecretKey

    private fun newKey(): SecretKey = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
        init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        generateKey()
    }

    private companion object {
        const val LOG_TAG = "KeystoreTokenStore"
        const val PREFS = "pairing"
        const val KEY_URL = "server_url"
        const val KEY_TOKEN = "token_sealed"
        const val KEY_ALIAS = "bridge_device_token"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}
