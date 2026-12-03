package com.charlotte.luke.nativeapp.logic

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

// Our little safe — port of assets/js/vault.js crypto.
// The passphrase and the derived key only ever live in memory.
// Everything is encrypted here with AES-GCM before it is sent to the
// site, so the server stores an opaque box and nothing readable.
// Blob shape the server accepts (functions/api/vault.js cleanVault):
// {version: 1, kdf: "PBKDF2-SHA256", iterations, salt, iv, ciphertext}
// with base64url fields, iterations 100000–2000000, ciphertext ≤ 90000 chars.

const val VAULT_ITERATIONS = 310000
const val VAULT_SALT_BYTES = 16
const val VAULT_IV_BYTES = 12
const val VAULT_MAX_CIPHERTEXT = 90000

private val VAULT_AAD = "charlotte-shared-vault-v1".toByteArray(Charsets.UTF_8)

data class VaultEntry(
    val id: String,
    val title: String,
    val username: String = "",
    val password: String = "",
    val notes: String = "",
    val createdAt: String = "",
    val updatedAt: String = "",
)

data class VaultBlob(
    val version: Int = 1,
    val kdf: String = "PBKDF2-SHA256",
    val iterations: Int,
    val salt: String,
    val iv: String,
    val ciphertext: String,
)

fun vaultBase64UrlEncode(bytes: ByteArray): String =
    Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

fun vaultBase64UrlDecode(value: String): ByteArray =
    Base64.getUrlDecoder().decode(value)

private fun deriveVaultKey(passphrase: String, salt: ByteArray, iterations: Int): ByteArray {
    val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
    val spec = PBEKeySpec(passphrase.toCharArray(), salt, iterations, 256)
    return factory.generateSecret(spec).encoded
}

private fun vaultKeyBytes(passphrase: String, salt: ByteArray, iterations: Int): SecretKeySpec {
    return SecretKeySpec(deriveVaultKey(passphrase, salt, iterations), "AES")
}

/**
 * Seal vault JSON ({version: 1, entries: [...], updatedAt}) into a blob.
 * A fresh random salt + IV each time, like the website.
 */
fun vaultSeal(plaintextJson: String, passphrase: String): VaultBlob {
    val salt = ByteArray(VAULT_SALT_BYTES).also { SecureRandom().nextBytes(it) }
    val iv = ByteArray(VAULT_IV_BYTES).also { SecureRandom().nextBytes(it) }
    val key = vaultKeyBytes(passphrase, salt, VAULT_ITERATIONS)
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
    cipher.updateAAD(VAULT_AAD)
    val ciphertext = cipher.doFinal(plaintextJson.toByteArray(Charsets.UTF_8))
    return VaultBlob(
        iterations = VAULT_ITERATIONS,
        salt = vaultBase64UrlEncode(salt),
        iv = vaultBase64UrlEncode(iv),
        ciphertext = vaultBase64UrlEncode(ciphertext),
    )
}

/**
 * Unseal a blob with the passphrase. Returns the plaintext JSON, or
 * throws when the passphrase is wrong or the blob is malformed.
 */
fun vaultUnseal(blob: VaultBlob, passphrase: String): String {
    if (blob.version != 1 || blob.kdf != "PBKDF2-SHA256" ||
        blob.iterations < 100000 || blob.iterations > 2000000
    ) throw IllegalArgumentException("Our safe has an unexpected shape.")
    val salt = vaultBase64UrlDecode(blob.salt)
    val iv = vaultBase64UrlDecode(blob.iv)
    val ciphertext = vaultBase64UrlDecode(blob.ciphertext)
    val key = vaultKeyBytes(passphrase, salt, blob.iterations)
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
    cipher.updateAAD(VAULT_AAD)
    return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
}

// Same cleaning as vault.js cleanEntries: trim + cap every field.
fun vaultCleanEntry(entry: VaultEntry, nowIso: String, newId: String): VaultEntry {
    return entry.copy(
        id = entry.id.ifBlank { newId },
        title = entry.title.take(80).trim().ifBlank { "Untitled login" },
        username = entry.username.take(160),
        password = entry.password.take(200),
        notes = entry.notes.take(200),
        createdAt = entry.createdAt.ifBlank { nowIso },
        updatedAt = entry.updatedAt.ifBlank { nowIso },
    )
}

// Password generator, same shape as vault.js generatePassword(20):
// at least one of each set, shuffled, 20 chars.
fun vaultGeneratePassword(length: Int = 20): String {
    val sets = listOf(
        "abcdefghijkmnopqrstuvwxyz",
        "ABCDEFGHJKLMNPQRSTUVWXYZ",
        "23456789",
        "!@#$%^&*-_+=?",
    )
    val alphabet = sets.joinToString("")
    val random = SecureRandom()
    val chars = mutableListOf<Char>()
    for (set in sets) chars.add(set[random.nextInt(set.length)])
    while (chars.size < length) chars.add(alphabet[random.nextInt(alphabet.length)])
    for (i in chars.size - 1 downTo 1) {
        val j = random.nextInt(i + 1)
        val tmp = chars[i]; chars[i] = chars[j]; chars[j] = tmp
    }
    return chars.take(length).joinToString("")
}

// Same strength wording as vault.js updateStrength.
fun vaultStrengthLabel(passphrase: String): String {
    if (passphrase.isEmpty()) return ""
    var score = 0
    if (passphrase.length >= 10) score++
    if (passphrase.length >= 16) score++
    if (passphrase.length >= 24) score++
    if (passphrase.any { !it.isLetter() }) score++
    val words = listOf("a little short", "getting cosy", "nice and sturdy", "lovely and long")
    return "Strength: ${words[(score - 1).coerceIn(0, words.size - 1)]}"
}
