import SwiftUI

// Login — mirrors login.html and the Android LoginScreen: same endpoint
// (POST /api/auth/login, {user, password}), same two users, same
// session cookie saved on-device. "Sign in with the same password as
// the website."
struct LoginView: View {
    @EnvironmentObject private var appState: AppState

    @State private var user = "Luke"
    @State private var password = ""
    @State private var error: String? = nil
    @State private var busy = false

    var body: some View {
        ScrollView {
            VStack(spacing: 18) {
                VStack(spacing: 6) {
                    Text("Charlotte & Luke")
                        .font(.system(.title3, design: .serif))
                        .italic()
                        .foregroundColor(Site.sectionGold)
                    Text("Our little universe")
                        .font(.siteDisplay)
                        .foregroundColor(Site.navyHeading)
                    Text("Sign in with the same password as the website.")
                        .font(.subheadline)
                        .foregroundColor(Site.muted)
                }
                .padding(.top, 40)

                SiteCard {
                    VStack(alignment: .leading, spacing: 14) {
                        Text("Who are you?")
                            .font(.headline)
                            .foregroundColor(Site.navyHeading)
                        Picker("Who are you?", selection: $user) {
                            Text("Luke").tag("Luke")
                            Text("Charlotte").tag("Charlotte")
                        }
                        .pickerStyle(.segmented)

                        SecureField("Password", text: $password)
                            .textFieldStyle(.roundedBorder)
                            .textContentType(.password)
                            .autocorrectionDisabled()
                        #if os(iOS)
                            .textInputAutocapitalization(.never)
                        #endif

                        if let error {
                            Text(error)
                                .font(.footnote)
                                .foregroundColor(Color(red: 0xA1 / 255, green: 0x44 / 255, blue: 0x3A / 255))
                        }

                        SiteButton(title: busy ? "Signing in…" : "Sign in", isEnabled: !busy && !password.isEmpty) {
                            Task { await signIn() }
                        }
                    }
                }
            }
            .padding(.horizontal, 20)
            .padding(.bottom, 40)
        }
        .background(Site.cream.ignoresSafeArea())
    }

    private func signIn() async {
        let name = user.trimmingCharacters(in: .whitespaces)
        guard name == "Luke" || name == "Charlotte" else {
            error = "Pick Luke or Charlotte."
            return
        }
        busy = true
        error = nil
        defer { busy = false }
        do {
            let signedInAs = try await ApiClient.shared.login(user: name, password: password)
            appState.user = signedInAs
            appState.route = .hub
        } catch {
            self.error = error.localizedDescription
        }
    }
}
