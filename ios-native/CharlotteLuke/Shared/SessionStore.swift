import Foundation
import Security

// Holds the signed-in user and the gallery_session cookie token.
// The token lives in the Keychain (never plain text on disk), like the
// Android app's EncryptedSharedPreferences; the username is not secret
// and lives in UserDefaults. Login stays on-device, exactly like the
// website's localStorage 'charlotte-user'.
final class SessionStore {
    static let shared = SessionStore()

    private let userDefaults = UserDefaults.standard
    private let userKey = "charlotte-user"
    private let tokenService = "com.charlotte.luke.native.gallery-session"

    var user: String? {
        get { userDefaults.string(forKey: userKey) }
        set {
            if let value = newValue {
                userDefaults.set(value, forKey: userKey)
            } else {
                userDefaults.removeObject(forKey: userKey)
            }
        }
    }

    /// The gallery_session token (just the value, without the cookie name).
    var gallerySession: String? {
        get { keychainRead() }
        set {
            if let value = newValue {
                keychainWrite(value)
            } else {
                keychainDelete()
            }
        }
    }

    var isSignedIn: Bool {
        !(user ?? "").isEmpty && !(gallerySession ?? "").isEmpty
    }

    func clear() {
        user = nil
        gallerySession = nil
    }

    // MARK: - Keychain

    private func keychainQuery() -> [String: Any] {
        [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: tokenService,
            kSecAttrAccount as String: "gallery_session",
        ]
    }

    private func keychainRead() -> String? {
        var query = keychainQuery()
        query[kSecReturnData as String] = true
        query[kSecMatchLimit as String] = kSecMatchLimitOne
        var item: CFTypeRef?
        guard SecItemCopyMatching(query as CFDictionary, &item) == errSecSuccess,
              let data = item as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }

    private func keychainWrite(_ value: String) {
        guard let data = value.data(using: .utf8) else { return }
        var attributes = keychainQuery()
        attributes[kSecValueData as String] = data
        if SecItemAdd(attributes as CFDictionary, nil) == errSecDuplicateItem {
            SecItemUpdate(keychainQuery() as CFDictionary, [kSecValueData as String: data] as CFDictionary)
        }
    }

    private func keychainDelete() {
        SecItemDelete(keychainQuery() as CFDictionary)
    }
}
