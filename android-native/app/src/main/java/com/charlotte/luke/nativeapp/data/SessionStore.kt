package com.charlotte.luke.nativeapp.data

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Holds the signed-in user and the gallery_session cookie token.
 * EncryptedSharedPreferences so the token never sits in plain text on disk.
 *
 * Startup must never depend on the encrypted store being readable: a
 * corrupt keyset or an Android Keystore failure used to crash the app
 * before any UI appeared. On failure the store behaves as signed-out
 * instead of taking the app down. It never falls back to plaintext
 * token storage.
 *
 * The v28 "session forgotten" bug was a cold-start alias loop in the
 * old createPrefs(): on a startup failure it deleted the whole store
 * and recovered with a NEW master-key alias
 * (charlotte_session_master_key_v2) that was never remembered — so the
 * next cold start tried the default alias, could not unwrap the
 * v2-wrapped keyset (the Tink keysets live inside the same prefs file,
 * under __androidx_security_crypto_encrypted_prefs_*_keyset__), deleted
 * the file again and recovered to an empty v2 store. Every cold start
 * wiped the session and the fingerprint credential once the phone had
 * recovered once. The rules now:
 *
 * - Try the aliases in order (default, then v2) and NEVER delete the
 *   file on a first failure. Only after the same failure on three
 *   separate launches is the file treated as dead, quarantined, and
 *   retried from scratch.
 * - One lock guards every open, and prefs is @Volatile, so the main
 *   thread and the OkHttp interceptor thread can never run an open at
 *   the same time and one thread's recovery can never wipe a file the
 *   other just opened. A 30-second throttle keeps a failing open from
 *   being retried on every read.
 * - user/gallerySession also live in memory-only copies for this
 *   process (never on disk): if the encrypted store cannot be opened,
 *   a sign-in still works until the process dies, and saveSession()
 *   reports whether the disk save actually stuck.
 * - A plain, non-secret meta file (charlotte_session_meta) holds only
 *   a launch-failure counter and a short log of outcomes — exception
 *   class names only, never values — so a stuck phone can be diagnosed
 *   without reading the encrypted store.
 */
class SessionStore(context: Context) {
    private val appContext = context.applicationContext

    // One lock guards every open of the encrypted store, so two
    // threads can never run an open at the same time and one thread's
    // quarantine can never wipe a file another just opened.
    private val openLock = Any()

    @Volatile
    private var prefs: SharedPreferences? = null

    @Volatile
    private var lastTryAt: Long = 0L

    // In-memory-only session for this process. Never on disk: if the
    // encrypted store cannot be opened, a sign-in still works until
    // the process dies, and saveSession() can tell the caller whether
    // the disk save actually stuck.
    @Volatile
    private var memUser: String? = null
    @Volatile
    private var memSession: String? = null

    // True once this process has already counted a failed launch, so
    // the counter moves once per launch, not once per open attempt.
    // Only ever touched inside synchronized(openLock).
    private var countedFailedLaunchThisProcess = false

    private val metaPrefs: SharedPreferences by lazy {
        appContext.getSharedPreferences(META_PREFS_NAME, Context.MODE_PRIVATE)
    }

    private fun encryptedPrefs(keyAlias: String?): SharedPreferences {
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

    // The aliases to try, in order, with the label each outcome is
    // logged under. The default alias first: a store that was never
    // recovered opens straight away. The v2 alias second: a phone
    // already stuck in the old loop has a v2-wrapped store, and this
    // opens it without a reinstall and without deleting anything.
    private val aliases: List<Pair<String?, String>> = listOf(
        null to "default",
        RECOVERY_KEY_ALIAS to RECOVERY_KEY_ALIAS,
    )

    private fun metaLog(entry: String) {
        runCatching {
            val old = metaPrefs.getString(KEY_LAUNCH_LOG, "") ?: ""
            val entries = (old.split(LOG_SEPARATOR).filter { it.isNotBlank() } + entry)
                .takeLast(MAX_LOG_ENTRIES)
            metaPrefs.edit().putString(KEY_LAUNCH_LOG, entries.joinToString(LOG_SEPARATOR)).apply()
        }
    }

    private fun metaResetFailures() {
        countedFailedLaunchThisProcess = false
        runCatching {
            metaPrefs.edit().putInt(KEY_FAILED_LAUNCHES, 0).apply()
        }
    }

    // Count one failed launch (once per process) and return the new
    // consecutive-failure count.
    private fun metaNoteFailedLaunch(): Int {
        if (countedFailedLaunchThisProcess) {
            return metaPrefs.getInt(KEY_FAILED_LAUNCHES, 0)
        }
        countedFailedLaunchThisProcess = true
        val next = metaPrefs.getInt(KEY_FAILED_LAUNCHES, 0) + 1
        runCatching {
            metaPrefs.edit().putInt(KEY_FAILED_LAUNCHES, next).apply()
        }
        return next
    }

    /**
     * Open the encrypted store, trying the aliases in order. Never
     * deletes anything on a first failure: on failure it returns null
     * (run signed-out this launch) while keeping the file, and only
     * after the same failure on three separate launches is the file
     * quarantined and retried from scratch as a last resort.
     */
    private fun openStore(): SharedPreferences? {
        synchronized(openLock) {
            prefs?.let { return it }
            val now = SystemClock.elapsedRealtime()
            if (now - lastTryAt < RETRY_THROTTLE_MS) return null
            lastTryAt = now
            for ((alias, label) in aliases) {
                try {
                    val opened = encryptedPrefs(alias)
                    prefs = opened
                    metaResetFailures()
                    metaLog("opened:$label")
                    return opened
                } catch (e: Exception) {
                    // Exception class name only, never the message or
                    // any value: the log must never hold a secret.
                    metaLog("open_failed:$label:${e.javaClass.simpleName}")
                }
            }
            // Every alias failed. Only after the same failure on three
            // separate launches is the file treated as dead: quarantine
            // it and try once more from scratch. A transient Keystore
            // hiccup, or a store wrapped under the other alias, must
            // never cost the saved session.
            if (metaNoteFailedLaunch() >= MAX_FAILED_LAUNCHES_BEFORE_QUARANTINE) {
                metaLog("quarantined")
                runCatching { appContext.deleteSharedPreferences(PREFS_NAME) }
                for ((alias, label) in aliases) {
                    try {
                        val opened = encryptedPrefs(alias)
                        prefs = opened
                        metaResetFailures()
                        metaLog("opened:$label")
                        return opened
                    } catch (e: Exception) {
                        metaLog("open_failed:$label:${e.javaClass.simpleName}")
                    }
                }
            }
            return null
        }
    }

    private fun ensurePrefs(): SharedPreferences? {
        prefs?.let { return it }
        return openStore()
    }

    private fun readString(key: String): String? {
        return try {
            ensurePrefs()?.getString(key, null)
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
        get() = memUser ?: readString("user")
        set(value) {
            memUser = value
            writeString("user", value)
        }

    /** The gallery_session token (just the value, without the cookie name). */
    var gallerySession: String?
        get() = memSession ?: readString("gallery_session")
        set(value) {
            memSession = value
            writeString("gallery_session", value)
        }

    /**
     * Save the signed-in user and session token in one write. Sets
     * the in-memory copies first, so the sign-in works for this
     * process even if the encrypted store cannot be opened, then
     * commits to disk. Returns false when the disk save did not stick.
     * Call from Dispatchers.IO: commit() writes to disk.
     */
    fun saveSession(user: String, token: String): Boolean {
        memUser = user
        memSession = token
        return try {
            ensurePrefs()?.edit()
                ?.putString("user", user)
                ?.putString("gallery_session", token)
                ?.commit() ?: false
        } catch (_: Exception) {
            false
        }
    }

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
            ensurePrefs()?.getString(key, null)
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
            ensurePrefs()?.getBoolean(key, false) ?: false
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
            ensurePrefs()?.edit()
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
        memUser = null
        memSession = null
        runCatching {
            // commit(), not apply(): a sign-out followed by a process
            // kill must not leave the person signed in.
            ensurePrefs()?.edit()
                ?.remove("user")
                ?.remove("gallery_session")
                ?.remove("biometric_offer_declined_for")
                ?.commit()
        }
    }

    private companion object {
        const val PREFS_NAME = "charlotte_session"
        // Plain, non-secret meta file: a launch-failure counter and a
        // short log of open outcomes (exception class names only).
        // Kept separate so a backup restore never brings back a stale
        // failure count that would quarantine a good store.
        const val META_PREFS_NAME = "charlotte_session_meta"
        const val RECOVERY_KEY_ALIAS = "charlotte_session_master_key_v2"
        const val KEY_FAILED_LAUNCHES = "failed_launches"
        const val KEY_LAUNCH_LOG = "launch_log"
        const val LOG_SEPARATOR = "|"
        const val MAX_LOG_ENTRIES = 10
        const val MAX_FAILED_LAUNCHES_BEFORE_QUARANTINE = 3
        const val RETRY_THROTTLE_MS = 30_000L
    }
}
