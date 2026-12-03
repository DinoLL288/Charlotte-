package com.charlotte.luke.nativeapp.data

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Holds the signed-in user and the gallery_session cookie token.
 * EncryptedSharedPreferences so the token never sits in plain text on disk.
 */
class SessionStore(context: Context) {
    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val prefs = EncryptedSharedPreferences.create(
        context,
        "charlotte_session",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    var user: String?
        get() = prefs.getString("user", null)
        set(value) { prefs.edit().putString("user", value).apply() }

    /** The gallery_session token (just the value, without the cookie name). */
    var gallerySession: String?
        get() = prefs.getString("gallery_session", null)
        set(value) { prefs.edit().putString("gallery_session", value).apply() }

    val isSignedIn: Boolean get() = !user.isNullOrBlank() && !gallerySession.isNullOrBlank()

    fun clear() {
        prefs.edit().clear().apply()
    }
}
