import Foundation
import SwiftUI

// Where the app can go. Every site area has a route now; nothing is
// left as "coming soon" on the hub except the final batch's pieces
// (native video upload, in-app update check, offline queue).
enum AppRoute: Hashable {
    case hub
    case mood
    case bathroom
    case calendar
    case plant
    case gallery
    case whiteboard
    case vault
    case games
    case saveTheHeart
    case ourWord
    case fourInARow
    case bubblePop
    case colorTap
    case ballCourse
    case dateSpinner
    case wouldYouRather
    case journal
    case wishlist
    case timeline
    case messages
    case loveStore
    case achievements
    case advent
    case photoOfTheDay
    case milestones
    case story
    case bucketList
    case onThisDay
    case secrets
    case watch
    case comingSoon(String)
}

/// Shared app state: who is signed in, and where we are. Both targets
/// (iOS and macOS) drive the same state; only the shell around it differs.
@MainActor
final class AppState: ObservableObject {
    @Published var user: String? = SessionStore.shared.user
    @Published var route: AppRoute = .hub
    @Published var isCheckingSession = false

    var isSignedIn: Bool { user != nil && SessionStore.shared.isSignedIn }

    /// On launch, a stored session is checked against the server before
    /// we trust it — a token the site has forgotten must not look signed in.
    func restoreSession() async {
        guard SessionStore.shared.isSignedIn else {
            user = nil
            return
        }
        isCheckingSession = true
        defer { isCheckingSession = false }
        if await ApiClient.shared.refreshSession() {
            user = SessionStore.shared.user
        } else {
            SessionStore.shared.clear()
            user = nil
        }
    }

    func signOut() async {
        await ApiClient.shared.logout()
        user = nil
        route = .hub
    }
}
