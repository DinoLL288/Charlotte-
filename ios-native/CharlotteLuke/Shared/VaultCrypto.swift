import Foundation
import CryptoKit
import CommonCrypto

// Our little safe — port of assets/js/vault.js crypto and
// logic/VaultCrypto.kt in the Android app.
// The passphrase and the derived key only ever live in memory.
// Everything is encrypted here with AES-GCM before it is sent to the
// site, so the server stores an opaque box and nothing readable.
// Blob shape the server accepts (functions/api/vault.js cleanVault):
// {version: 1, kdf: "PBKDF2-SHA256", iterations, salt, iv, ciphertext}
// with base64url fields, iterations 100000–2000000, ciphertext ≤ 90000 chars.

let vaultIterations = 310000
let vaultSaltBytes = 16
let vaultIvBytes = 12
let vaultMaxCiphertext = 90000

/// Additional authenticated data, exactly as the website uses it.
private let vaultAAD = Data("charlotte-shared-vault-v1".utf8)

enum VaultCryptoError: LocalizedError, Equatable {
    case malformedBlob
    case wrongPassphrase
    case sealFailed

    var errorDescription: String? {
        switch self {
        case .malformedBlob: return "Our safe has an unexpected shape."
        case .wrongPassphrase: return "That passphrase didn’t open it."
        case .sealFailed: return "Could not seal our safe."
        }
    }
}

// MARK: - Base64url (no padding, -_ instead of +/)

func vaultBase64UrlEncode(_ data: Data) -> String {
    data.base64EncodedString()
        .replacingOccurrences(of: "+", with: "-")
        .replacingOccurrences(of: "/", with: "_")
        .replacingOccurrences(of: "=", with: "")
}

func vaultBase64UrlDecode(_ value: String) -> Data? {
    var base64 = value
        .replacingOccurrences(of: "-", with: "+")
        .replacingOccurrences(of: "_", with: "/")
    let padding = (4 - (base64.count % 4)) % 4
    base64 += String(repeating: "=", count: padding)
    return Data(base64Encoded: base64)
}

// MARK: - Key derivation (PBKDF2-HMAC-SHA256)

/// The website normalises the passphrase to NFC before deriving
/// (crypto.subtle + String.normalize('NFC')); Swift's precomposed
/// form is the same thing.
func vaultDeriveKey(passphrase: String, salt: Data, iterations: Int) -> Data? {
    let password = passphrase.precomposedStringWithCanonicalMapping
    guard let passwordData = password.data(using: .utf8), !passwordData.isEmpty else { return nil }
    var derived = Data(count: 32)
    let status = passwordData.withUnsafeBytes { passwordPtr in
        salt.withUnsafeBytes { saltPtr in
            derived.withUnsafeMutableBytes { derivedPtr in
                CCKeyDerivationPBKDF(
                    CCPBKDFAlgorithm(kCCPBKDF2),
                    passwordPtr.baseAddress!.assumingMemoryBound(to: CChar.self),
                    passwordData.count,
                    saltPtr.baseAddress!.assumingMemoryBound(to: UInt8.self),
                    salt.count,
                    CCPseudoRandomAlgorithm(kCCPRFHmacAlgSHA256),
                    UInt32(iterations),
                    derivedPtr.baseAddress!.assumingMemoryBound(to: UInt8.self),
                    derived.count
                )
            }
        }
    }
    return status == kCCSuccess ? derived : nil
}

private func vaultRandomBytes(count: Int) -> Data? {
    var data = Data(count: count)
    let status = data.withUnsafeMutableBytes { ptr in
        SecRandomCopyBytes(kSecRandomDefault, count, ptr.baseAddress!)
    }
    return status == errSecSuccess ? data : nil
}

// MARK: - Seal / unseal

/// Seal vault JSON ({version: 1, entries: [...], updatedAt}) into a
/// blob. A fresh random salt + IV each time, like the website.
/// WebCrypto's encrypt output is ciphertext with the 16-byte GCM tag
/// appended, so the stored ciphertext is sealedBox.ciphertext + tag.
func vaultSeal(plaintextJson: String, passphrase: String) throws -> VaultBlob {
    guard let salt = vaultRandomBytes(count: vaultSaltBytes),
          let iv = vaultRandomBytes(count: vaultIvBytes),
          let keyData = vaultDeriveKey(passphrase: passphrase, salt: salt, iterations: vaultIterations),
          let plaintext = plaintextJson.data(using: .utf8) else {
        throw VaultCryptoError.sealFailed
    }
    let key = SymmetricKey(data: keyData)
    let nonce = try AES.GCM.Nonce(data: iv)
    let sealed = try AES.GCM.seal(plaintext, using: key, nonce: nonce, authenticating: vaultAAD)
    return VaultBlob(
        iterations: vaultIterations,
        salt: vaultBase64UrlEncode(salt),
        iv: vaultBase64UrlEncode(iv),
        ciphertext: vaultBase64UrlEncode(sealed.ciphertext + sealed.tag)
    )
}

/// Unseal a blob with the passphrase. Throws when the passphrase is
/// wrong or the blob is malformed.
func vaultUnseal(_ blob: VaultBlob, passphrase: String) throws -> String {
    guard blob.version == 1, blob.kdf == "PBKDF2-SHA256",
          blob.iterations >= 100000, blob.iterations <= 2000000,
          let salt = vaultBase64UrlDecode(blob.salt),
          let iv = vaultBase64UrlDecode(blob.iv),
          let ciphertext = vaultBase64UrlDecode(blob.ciphertext),
          let keyData = vaultDeriveKey(passphrase: passphrase, salt: salt, iterations: blob.iterations) else {
        throw VaultCryptoError.malformedBlob
    }
    let key = SymmetricKey(data: keyData)
    do {
        // SealedBox(combined:) is nonce + ciphertext + tag.
        let box = try AES.GCM.SealedBox(combined: iv + ciphertext)
        let plaintext = try AES.GCM.open(box, using: key, authenticating: vaultAAD)
        guard let json = String(data: plaintext, encoding: .utf8) else {
            throw VaultCryptoError.wrongPassphrase
        }
        return json
    } catch {
        throw VaultCryptoError.wrongPassphrase
    }
}

// MARK: - Entries

/// Same cleaning as vault.js cleanEntries: trim + cap every field.
func vaultCleanEntry(_ entry: VaultEntry, nowIso: String, newId: String) -> VaultEntry {
    VaultEntry(
        id: entry.id.isEmpty ? newId : entry.id,
        title: String(entry.title.prefix(80)).trimmingCharacters(in: .whitespaces).isEmpty
            ? "Untitled login"
            : String(entry.title.prefix(80)).trimmingCharacters(in: .whitespaces),
        username: String(entry.username.prefix(160)),
        password: String(entry.password.prefix(200)),
        notes: String(entry.notes.prefix(200)),
        createdAt: entry.createdAt.isEmpty ? nowIso : entry.createdAt,
        updatedAt: entry.updatedAt.isEmpty ? nowIso : entry.updatedAt
    )
}

/// Password generator, same shape as vault.js generatePassword(20):
/// at least one of each set, shuffled, 20 chars.
func vaultGeneratePassword(length: Int = 20) -> String {
    let sets = [
        "abcdefghijkmnopqrstuvwxyz",
        "ABCDEFGHJKLMNPQRSTUVWXYZ",
        "23456789",
        "!@#$%^&*-_+=?",
    ]
    let alphabet = sets.joined()
    var chars: [Character] = []
    for set in sets {
        chars.append(set.randomElement()!)
    }
    while chars.count < length {
        chars.append(alphabet.randomElement()!)
    }
    chars.shuffle()
    return String(chars.prefix(length))
}

/// Same strength wording as vault.js updateStrength.
func vaultStrengthLabel(_ passphrase: String) -> String {
    guard !passphrase.isEmpty else { return "" }
    var score = 0
    if passphrase.count >= 10 { score += 1 }
    if passphrase.count >= 16 { score += 1 }
    if passphrase.count >= 24 { score += 1 }
    if passphrase.contains(where: { !$0.isLetter }) { score += 1 }
    let words = ["a little short", "getting cosy", "nice and sturdy", "lovely and long"]
    return "Strength: \(words[max(0, min(score - 1, words.count - 1))])"
}
