import Foundation

// In-app update check, mirroring the Android app (logic/UpdateCheck.kt
// + data/AppUpdateChecker). The app is sideloaded (built on Luke's Mac,
// not on the App Store), so there is no store in-app update and no
// hosted build to download — the check can only detect a newer build
// and prompt, never install. Every push is a new version, so the check
// compares commit SHAs, not version numbers (MARKETING_VERSION 1.0
// stays put).
//
// The check does NOT read release tags. It reads the
// feature/ios-native branch head, and every automatic cloud build
// (.github/workflows/apple-native-release.yml) is built from that
// branch head and published as apple-v<VERSION> on GitHub Releases,
// so a new cloud release always shows up here as "a newer build is
// ready" — and the banner points at that release download, not at
// rebuilding in Xcode. The tag is the human/download identifier;
// the SHA is what the app actually checks.
//
// The build's own SHA is stamped into the built app's Info.plist by
// the "Stamp build commit" script phase in generate-project.py (git
// rev-parse HEAD at build time). A build without it reports
// UnknownBuild, and the check says so plainly instead of guessing.

let updateCheckRepo = "DinoLL288/Charlotte-"
let updateCheckBranch = "feature/ios-native"
let updateCheckURL = "https://api.github.com/repos/\(updateCheckRepo)/branches/\(updateCheckBranch)"
/// Where the cloud-built apps live: the workflow publishes one
/// release per version with CharlotteLuke.ipa + CharlotteLukeMac.zip.
let updateReleasesURL = "https://github.com/\(updateCheckRepo)/releases"

// MARK: - Outcome

enum UpdateCheckOutcome: Equatable {
    /// The embedded build SHA matches the branch head.
    case upToDate
    /// The branch head moved on: its SHA and committer date.
    case available(headSha: String, headDate: String)
    /// GitHub could not be reached (offline, or the API said no).
    case unreachable
    /// This build does not know its own SHA (built without git).
    case unknownBuild
}

/// True when the branch head is a different commit than this build.
func isUpdateAvailable(currentSha: String, headSha: String) -> Bool {
    if currentSha.isEmpty || currentSha.lowercased() == "unknown" { return false }
    if headSha.isEmpty { return false }
    return currentSha.lowercased() != headSha.lowercased()
}

/// "979ecd5" from a full SHA.
func shortSha(_ sha: String) -> String {
    String(sha.prefix(7))
}

/// The branch head from a GitHub branch API response:
/// {commit: {sha, commit: {committer: {date}}}}.
/// Returns (sha, date) — the date may be blank when GitHub omits it —
/// or nil when the shape is not a branch response at all.
func parseBranchHead(_ json: [String: Any]) -> (sha: String, date: String)? {
    guard let commit = json["commit"] as? [String: Any],
          let sha = commit["sha"] as? String, !sha.isEmpty else { return nil }
    let date = ((commit["commit"] as? [String: Any])?["committer"] as? [String: Any])?["date"] as? String ?? ""
    return (sha, date)
}

/// "3 Dec 2026" from a GitHub committer date ("2026-12-04T05:12:00Z"),
/// or "" when it does not parse.
func formatUpdateHeadDate(_ iso: String) -> String {
    guard !iso.isEmpty else { return "" }
    let parser = ISO8601DateFormatter()
    guard let date = parser.date(from: iso) else { return "" }
    let formatter = DateFormatter()
    formatter.locale = Locale(identifier: "en_AU")
    formatter.dateFormat = "d MMM yyyy"
    return formatter.string(from: date)
}

/// This build's own commit SHA, stamped into the Info.plist at build
/// time ("unknown" when the stamp is missing).
func buildCommitSha() -> String {
    if let sha = Bundle.main.infoDictionary?["GitCommitSHA"] as? String, !sha.isEmpty {
        return sha
    }
    return "unknown"
}

// MARK: - Checker

/// The branch-head check over the public GitHub API (no auth; the
/// repo is public). A failed check (offline, API limit) is silent on
/// launch and plain on a manual check — never an error the user has
/// to dismiss.
final class AppUpdateChecker {
    func check(currentSha: String) async -> UpdateCheckOutcome {
        if currentSha.isEmpty || currentSha.lowercased() == "unknown" {
            return .unknownBuild
        }
        guard let url = URL(string: updateCheckURL) else { return .unreachable }
        var request = URLRequest(url: url)
        request.setValue("application/vnd.github+json", forHTTPHeaderField: "Accept")
        request.setValue("Charlotte-Luke-App", forHTTPHeaderField: "User-Agent")
        request.timeoutInterval = 10
        do {
            let (data, response) = try await URLSession.shared.data(for: request)
            guard let http = response as? HTTPURLResponse, (200..<300).contains(http.statusCode) else {
                return .unreachable
            }
            guard let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
                  let (headSha, headDate) = parseBranchHead(json) else {
                return .unreachable
            }
            if isUpdateAvailable(currentSha: currentSha, headSha: headSha) {
                return .available(headSha: headSha, headDate: headDate)
            }
            return .upToDate
        } catch {
            return .unreachable
        }
    }
}

/// The plain-English status line for a manual check, mirroring the
/// Android Profile "App updates" card.
func updateStatusText(for outcome: UpdateCheckOutcome) -> String {
    switch outcome {
    case .upToDate:
        return "You're on the latest build."
    case .available(let headSha, let headDate):
        let when = formatUpdateHeadDate(headDate)
        let built = when.isEmpty ? shortSha(headSha) : "\(when) (\(shortSha(headSha)))"
        return "A newer build is ready — built \(built). Download it from GitHub Releases (\(updateReleasesURL)): CharlotteLuke.ipa for iPhone, CharlotteLukeMac.zip for Mac. This app is sideloaded, so it can't update itself."
    case .unreachable:
        return "Could not reach GitHub. Try again when you're online."
    case .unknownBuild:
        return "This build doesn't know its own version — rebuild it to enable update checks."
    }
}
