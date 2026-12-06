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

    private fun ensurePrefs(): SharedPreferences? {
        if (prefs == null) prefs = createPrefs()
        return prefs
    }

    private fun readString(key: String): String? {
        return try {
            prefs?.getString(key, null)
        } catch (_: Exception) {
            // A value that cannot be decrypted is not a usable session.
            runCatching { prefs?.edit()?.clear()?.apply() }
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

    val isSignedIn: Boolean get() = !user.isNullOrBlank() && !gallerySession.isNullOrBlank()

    fun clear() {
        runCatching { prefs?.edit()?.clear()?.apply() }
    }

    private companion object {
        const val PREFS_NAME = "charlotte_session"
        const val RECOVERY_KEY_ALIAS = "charlotte_session_master_key_v2"
    }
}
