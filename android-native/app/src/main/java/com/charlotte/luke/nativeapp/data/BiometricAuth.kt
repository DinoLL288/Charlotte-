package com.charlotte.luke.nativeapp.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Fingerprint / face unlock for the sign-in, so the password only has
 * to be typed once. Opt-in: nothing is stored until the user says yes
 * after a password sign-in.
 *
 * How it works: the site password is encrypted with a Keystore key
 * that only unlocks with a biometric ([KEY_ALIAS], created with
 * setUserAuthenticationRequired(true)), and the IV + ciphertext are
 * kept in the (already encrypted) session store. The password never
 * sits in plaintext anywhere. A new fingerprint or face enrolment
 * invalidates the key (setInvalidatedByBiometricEnrollment(true)),
 * so the saved password becomes unreadable and the app falls back
 * to the password form — it never locks the user out.
 *
 * Every Keystore or biometric failure is reported as a result, never
 * thrown: a broken Keystore must never crash the app or take the
 * password path down with it. BiometricPrompt needs a
 * FragmentActivity (MainActivity is one) — the prompt is shown from
 * the activity passed to each authenticate call, never from a stored
 * activity reference.
 *
 * One saved credential per phone: enabling it for the other person
 * replaces the first one.
 */
class BiometricAuth(context: Context, private val sessionStore: SessionStore) {
    private val appContext = context.applicationContext

    sealed interface BiometricResult<out T> {
        data class Success<T>(val value: T) : BiometricResult<T>
        data object Cancelled : BiometricResult<Nothing>
        data class Error(val message: String) : BiometricResult<Nothing>
    }

    /** The user the saved fingerprint unlock belongs to, if any. */
    val storedUser: String? get() = sessionStore.biometricUser

    /** True when a saved password is ready to unlock with a biometric. */
    val isEnabled: Boolean
        get() = sessionStore.biometricEnabled &&
            !storedUser.isNullOrBlank() &&
            !sessionStore.biometricPasswordIv.isNullOrBlank() &&
            !sessionStore.biometricPasswordData.isNullOrBlank()

    /** True when this phone can do a strong biometric right now. */
    fun isAvailable(): Boolean = try {
        BiometricManager.from(appContext)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS
    } catch (_: Exception) {
        false
    }

    /** Forget the saved password. The password form still works. */
    fun disable() {
        sessionStore.clearBiometric()
    }

    /**
     * Show the system prompt and, on success, decrypt the saved
     * password. Success carries the password; Cancelled means the
     * user backed out (stay on the password form, no error);
     * Error carries a plain message to show.
     */
    fun authenticateToUnlock(
        activity: FragmentActivity,
        onResult: (BiometricResult<String>) -> Unit,
    ) {
        val iv = decode(sessionStore.biometricPasswordIv)
        val data = decode(sessionStore.biometricPasswordData)
        if (iv == null || data == null) {
            onResult(BiometricResult.Error("Fingerprint unlock isn't set up. Sign in with your password."))
            return
        }
        val cipher = try {
            decryptCipher(iv)
        } catch (e: KeyPermanentlyInvalidatedException) {
            // A fingerprint or face changed: the key is dead, so the
            // saved password is unreadable. Drop it and fall back.
            disable()
            onResult(
                BiometricResult.Error(
                    "Your fingerprint or face changed, so fingerprint unlock was turned off. Sign in with your password.",
                ),
            )
            return
        } catch (_: Exception) {
            onResult(BiometricResult.Error("Fingerprint unlock isn't working right now. Sign in with your password."))
            return
        }
        showPrompt(
            activity = activity,
            title = "Unlock with fingerprint / face",
            subtitle = "Charlotte & Luke",
            cryptoObject = BiometricPrompt.CryptoObject(cipher),
        ) { result ->
            when (result) {
                is BiometricResult.Success -> {
                    val password = try {
                        val bytes = result.value.doFinal(data)
                        String(bytes, Charsets.UTF_8)
                    } catch (_: Exception) {
                        null
                    }
                    if (password.isNullOrBlank()) {
                        onResult(BiometricResult.Error("Could not read the saved password. Sign in with your password."))
                    } else {
                        onResult(BiometricResult.Success(password))
                    }
                }
                BiometricResult.Cancelled -> onResult(BiometricResult.Cancelled)
                is BiometricResult.Error -> onResult(result)
            }
        }
    }

    /**
     * Show the system prompt and, on success, encrypt [password]
     * under the biometric key and save it for [user]. The caller
     * keeps the password only for this call — it is never written
     * anywhere except encrypted.
     */
    fun authenticateToEnable(
        activity: FragmentActivity,
        user: String,
        password: String,
        onResult: (BiometricResult<Unit>) -> Unit,
    ) {
        val cipher = try {
            encryptCipher()
        } catch (e: KeyPermanentlyInvalidatedException) {
            disable()
            onResult(
                BiometricResult.Error(
                    "Your fingerprint or face changed, so fingerprint unlock was turned off. Sign in with your password.",
                ),
            )
            return
        } catch (_: Exception) {
            onResult(BiometricResult.Error("Fingerprint unlock isn't working right now. Try again later."))
            return
        }
        showPrompt(
            activity = activity,
            title = "Use fingerprint / face next time?",
            subtitle = "Charlotte & Luke",
            cryptoObject = BiometricPrompt.CryptoObject(cipher),
        ) { result ->
            when (result) {
                is BiometricResult.Success -> {
                    try {
                        val encrypted = result.value.doFinal(password.toByteArray(Charsets.UTF_8))
                        sessionStore.biometricPasswordIv = encode(result.value.iv)
                        sessionStore.biometricPasswordData = encode(encrypted)
                        sessionStore.biometricUser = user
                        sessionStore.biometricEnabled = true
                        onResult(BiometricResult.Success(Unit))
                    } catch (_: Exception) {
                        onResult(BiometricResult.Error("Could not save fingerprint unlock. Try again later."))
                    }
                }
                BiometricResult.Cancelled -> onResult(BiometricResult.Cancelled)
                is BiometricResult.Error -> onResult(result)
            }
        }
    }

    private fun showPrompt(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        cryptoObject: BiometricPrompt.CryptoObject,
        onResult: (BiometricResult<Cipher>) -> Unit,
    ) {
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    // Use the cipher from the result: it is the one
                    // the biometric just unlocked. (CryptoObject's
                    // cipher is nullable in the Java API, so guard it
                    // rather than passing a nullable cipher on.)
                    val cipher = result.cryptoObject?.cipher ?: cryptoObject.cipher
                    if (cipher == null) {
                        onResult(BiometricResult.Error("Fingerprint unlock didn't work. Try again."))
                        return
                    }
                    onResult(BiometricResult.Success(cipher))
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    // The user backing out (or the negative button)
                    // is not an error — just stay on the password form.
                    if (errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                        errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON
                    ) {
                        onResult(BiometricResult.Cancelled)
                    } else {
                        onResult(BiometricResult.Error(errString.toString().ifBlank { "Fingerprint unlock didn't work. Try again." }))
                    }
                }

                override fun onAuthenticationFailed() {
                    // A fingerprint or face that didn't match: the
                    // prompt stays open for another try, so report
                    // nothing — the system shows "try again" itself.
                }
            },
        )
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButtonText("Use password instead")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .build()
        prompt.authenticate(promptInfo, cryptoObject)
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun getOrCreateKey(): SecretKey {
        val store = keyStore()
        if (store.containsAlias(KEY_ALIAS)) {
            return store.getKey(KEY_ALIAS, null) as SecretKey
        }
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(spec)
        }.generateKey()
    }

    private fun encryptCipher(): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        }

    private fun decryptCipher(iv: ByteArray): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        }

    private fun encode(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

    private fun decode(value: String?): ByteArray? = try {
        if (value.isNullOrBlank()) null else Base64.decode(value, Base64.DEFAULT)
    } catch (_: Exception) {
        null
    }

    private companion object {
        const val KEY_ALIAS = "charlotte_biometric_key"
    }
}
