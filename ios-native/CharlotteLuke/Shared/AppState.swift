import Foundation
import SwiftUI

// Where the app can go. Every site area has a route now, including
// the final batch's pieces (native video upload, in-app update check,
// offline queue — the check itself lives on the Hub, not a route).
enum AppRoute: Hashable {
    case hub
    case mood
    case bathroom
    case calendar
    case plant
    case gallery
    case videoUpload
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

    /// The in-app update check (UpdateCheck.swift). `updateOutcome`
    /// is set by the silent launch check too, but only an available
    /// update is shown unprompted on the Hub; `updateStatus` is the
    /// plain-English line for a manual check.
    @Published var updateOutcome: UpdateCheckOutcome? = nil
    @Published var updateStatus: String? = nil
    @Published var updateChecking = false

    var isSignedIn: Bool { user != nil && SessionStore.shared.isSignedIn }

    /// This build's own commit, short, for the Hub's App updates card.
    var buildShortSha: String { shortSha(buildCommitSha()) }

    /// Check GitHub's branch head for a newer build. Silent on
    /// launch (only an available update surfaces); a manual check
    /// always writes a status line. A failed check is never an error
    /// the user has to dismiss.
    func checkForUpdates(manual: Bool = false) async {
        guard !updateChecking else { return }
        updateChecking = true
        defer { updateChecking = false }
        let outcome = await AppUpdateChecker().check(currentSha: buildCommitSha())
        updateOutcome = outcome
        if manual {
            updateStatus = updateStatusText(for: outcome)
        } else if case .available = outcome {
            updateStatus = updateStatusText(for: outcome)
        }
    }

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
