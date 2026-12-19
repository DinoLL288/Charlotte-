package com.charlotte.luke.nativeapp.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Holds the signed-in user and the gallery_session cookie token.
 * EncryptedSharedPreferences so the token never sits in plain text on disk.
 *
 * Startup must never depend on the encrypted store being readable: a
 * corrupt keyset or an Android Keystore failure used to crash the app
 * before any UI appeared. On failure the broken session store is
 * recreated once with a fresh master-key alias; if that still fails,
 * the store behaves as signed-out instead of taking the app down.
 * It never falls back to plaintext token storage.
 */
class SessionStore(context: Context) {
    private val appContext = context.applicationContext
    private var prefs: SharedPreferences? = createPrefs()

    private fun encryptedPrefs(keyAlias: String? = null): SharedPreferences {
        val builder = if (keyAlias == null) {
            MasterKey.Builder(appContext)
        } else {
            MasterKey.Builder(appContext, keyAlias)
        }
        val masterKey = builder
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            appContext,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    private fun createPrefs(): SharedPreferences? {
        return try {
            encryptedPrefs()
        } catch (_: Exception) {
            // Retry once before wiping anything: a transient Keystore
            // hiccup should not cost the saved session.
            try {
                encryptedPrefs()
            } catch (_: Exception) {
                // The saved keyset may no longer match the Keystore key.
                // Drop only this session store and retry with a new alias;
                // worst case Luke signs in again instead of seeing a crash.
                runCatching { appContext.deleteSharedPreferences(PREFS_NAME) }
                try {
                    encryptedPrefs(RECOVERY_KEY_ALIAS)
                } catch (_: Exception) {
                    null
                }
            }
        }
    }

    private fun ensurePrefs(): SharedPreferences? {
        if (prefs == null) prefs = createPrefs()
        return prefs
    }

    private fun readString(key: String): String? {
        return try {
            prefs?.getString(key, null)
        } catch (_: Exception) {
            // A value that cannot be decrypted is not a usable session.
            // Drop only the session keys: the fingerprint credential
            // is a device-level "remember me" and must survive a
            // corrupt session value.
            runCatching {
                prefs?.edit()?.remove("user")?.remove("gallery_session")?.apply()
            }
            null
        }
    }

    private fun writeString(key: String, value: String?) {
        try {
            ensurePrefs()?.edit()?.putString(key, value)?.apply()
        } catch (_: Exception) {
            // Keep the current in-memory sign-in working; persistence
            // can be retried on the next write or app start.
        }
    }

    var user: String?
        get() = readString("user")
        set(value) = writeString("user", value)

    /** The gallery_session token (just the value, without the cookie name). */
    var gallerySession: String?
        get() = readString("gallery_session")
        set(value) = writeString("gallery_session", value)

    // --- Fingerprint / face unlock (BiometricAuth) ---
    // The site password, encrypted with a Keystore key that only
    // unlocks with a biometric — never plaintext. These live in the
    // same EncryptedSharedPreferences as the session, so they get the
    // same at-rest encryption on top.
    //
    // Unlike readString above, a value that cannot be read here just
    // means "fingerprint unlock is off" — it must never wipe the
    // signed-in session the way a corrupt session value does.
    private fun readBiometricString(key: String): String? {
        return try {
            prefs?.getString(key, null)
        } catch (_: Exception) {
            null
        }
    }

    private fun writeBiometricString(key: String, value: String?) {
        try {
            ensurePrefs()?.edit()?.putString(key, value)?.apply()
        } catch (_: Exception) {
            // Biometric unlock stays off; the password form still works.
        }
    }

    private fun readBiometricBoolean(key: String): Boolean {
        return try {
            prefs?.getBoolean(key, false) ?: false
        } catch (_: Exception) {
            false
        }
    }

    private fun writeBiometricBoolean(key: String, value: Boolean) {
        try {
            ensurePrefs()?.edit()?.putBoolean(key, value)?.apply()
        } catch (_: Exception) {
            // Biometric unlock stays off; the password form still works.
        }
    }

    /** True once the user has turned fingerprint unlock on. */
    var biometricEnabled: Boolean
        get() = readBiometricBoolean("biometric_enabled")
        set(value) = writeBiometricBoolean("biometric_enabled", value)

    /** The user the saved fingerprint unlock belongs to. */
    var biometricUser: String?
        get() = readBiometricString("biometric_user")
        set(value) = writeBiometricString("biometric_user", value)

    /** Base64 IV for the biometric-encrypted password. */
    var biometricPasswordIv: String?
        get() = readBiometricString("biometric_password_iv")
        set(value) = writeBiometricString("biometric_password_iv", value)

    /** Base64 ciphertext of the biometric-encrypted password. */
    var biometricPasswordData: String?
        get() = readBiometricString("biometric_password_data")
        set(value) = writeBiometricString("biometric_password_data", value)

    /** The user who tapped "Not now" on the fingerprint offer — the offer stays quiet for them until they sign out and sign back in. */
    var biometricOfferDeclinedFor: String?
        get() = readBiometricString("biometric_offer_declined_for")
        set(value) = writeBiometricString("biometric_offer_declined_for", value)

    /**
     * Save a whole fingerprint credential in one write. Returns
     * false when the save did not stick, so the caller can say so
     * instead of leaving a half-saved credential behind.
     */
    fun saveBiometric(user: String, iv: String, data: String): Boolean {
        return try {
            ensurePrefs()?.edit()
                ?.putString("biometric_user", user)
                ?.putString("biometric_password_iv", iv)
                ?.putString("biometric_password_data", data)
                ?.putBoolean("biometric_enabled", true)
                ?.commit() ?: false
        } catch (_: Exception) {
            false
        }
    }

    /** Forget the fingerprint unlock. The password form still works. */
    fun clearBiometric() {
        try {
            // commit(), not apply(): turning it off must be durable
            // before the screen reports it as off.
            prefs?.edit()
                ?.remove("biometric_enabled")
                ?.remove("biometric_user")
                ?.remove("biometric_password_iv")
                ?.remove("biometric_password_data")
                ?.commit()
        } catch (_: Exception) {
            // Nothing stored is fine — unlock is off either way.
        }
    }

    val isSignedIn: Boolean get() = !user.isNullOrBlank() && !gallerySession.isNullOrBlank()

    /**
     * Sign out of the session: drop the user and the session cookie.
     * The fingerprint credential is NOT wiped — it is a device-level
     * "remember me" gated by biometrics, and turning it off stays an
     * explicit disable(). The persisted "Not now" on the fingerprint
     * offer is reset, so the next sign-in offers it again.
     */
    fun clear() {
        runCatching {
            prefs?.edit()
                ?.remove("user")
                ?.remove("gallery_session")
                ?.remove("biometric_offer_declined_for")
                ?.apply()
        }
    }

    private companion object {
        const val PREFS_NAME = "charlotte_session"
        const val RECOVERY_KEY_ALIAS = "charlotte_session_master_key_v2"
    }
}
