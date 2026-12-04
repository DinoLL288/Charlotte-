import SwiftUI

// Would you rather — would-you-rather.html, would-you-rather.js.
// One shared question a day for Luke & Charlotte. The same question
// for both of them, picked from the date, so they can compare answers.
// Each picks A or B once a day; when both have picked, the page reveals
// whether they matched. A match earns each of them 2 tokens.
//
// Shared answers live in data/would-you-rather.json on GitHub, served
// by /api/would-you-rather. When the API cannot load (previews have no
// GitHub token), the site falls back to a per-device game and says so
// plainly — this screen does the same.

@MainActor
final class WouldYouRatherModel: ObservableObject {
    let user: String
    private let defaults = UserDefaults.standard

    @Published private(set) var state: WyrState = [:]
    @Published private(set) var demoMode = false
    @Published private(set) var loading = true
    @Published var status = ""
    @Published private(set) var tokens: Int? = nil

    let today: String

    init(user: String) {
        self.user = user
        today = perthDateKey(Date())
    }

    var question: (a: String, b: String) {
        pickWouldYouRatherForDate(today)
    }

    var todayEntry: [String: String]? { state[today] }
    var hasPicked: Bool { wyrHasPicked(todayEntry, person: user) }
    var bothPicked: Bool { wyrBothPicked(todayEntry) }
    var isMatch: Bool { wyrIsMatch(todayEntry) }
    var totalMatches: Int { wyrTotalMatches(state) }
    var streak: Int { wyrMatchStreak(state, todayKey: today) }
    var history: [(String, [String: String])] { wyrHistoryEntries(state, todayKey: today) }

    func load() async {
        loading = true
        defer { loading = false }
        do {
            let response = try await ApiClient.shared.wouldYouRather()
            state = normalizeWyrState(response.days, today: today)
            demoMode = false
            // A match completed on the other person's device still earns
            // this person's tokens when they next open the page.
            if isMatch { awardMatchTokens() }
        } catch {
            // Previews have no GitHub token, so the shared game cannot
            // load there: fall back to a per-device game and say so.
            demoMode = true
            state = loadLocal()
        }
        await loadTokens()
    }

    func pick(_ choice: String) async {
        guard !hasPicked else {
            status = "You already picked today — come back tomorrow for a new question."
            return
        }
        if demoMode {
            var entry = state[today] ?? [:]
            entry[user] = choice
            state[today] = entry
            saveLocal()
            afterPick()
            return
        }
        do {
            let response = try await ApiClient.shared.pickWouldYouRather(user: user, choice: choice)
            state = normalizeWyrState(response.days, today: today)
            afterPick()
        } catch {
            status = "Could not save your pick — check your connection and try again."
        }
    }

    private func afterPick() {
        status = wyrPickedLine(todayEntry, user: user)
        if isMatch { awardMatchTokens() }
    }

    private func awardMatchTokens() {
        guard !demoMode else { return }
        let flag = "would-you-rather-awarded-\(today)"
        guard !defaults.bool(forKey: flag) else { return }
        tokens = (tokens ?? 0) + wouldYouRatherMatchTokens
        Task {
            do {
                tokens = try await ApiClient.shared.awardTokens(user: user, amount: wouldYouRatherMatchTokens)
                defaults.set(true, forKey: flag)
            } catch {
                tokens = (tokens ?? 0) - wouldYouRatherMatchTokens
            }
        }
    }

    private func loadTokens() async {
        do {
            tokens = try await ApiClient.shared.playfulTokens(user: user)
        } catch {
            // The balance is a nice-to-have.
        }
    }

    // MARK: - Per-device fallback (demo mode)

    private var localKey: String { "would-you-rather-local" }

    private func loadLocal() -> WyrState {
        guard let raw = defaults.data(forKey: localKey),
              let saved = try? JSONDecoder().decode([String: [String: String]].self, from: raw) else { return [:] }
        return normalizeWyrState(saved, today: today)
    }

    private func saveLocal() {
        defaults.set(try? JSONEncoder().encode(state), forKey: localKey)
    }
}

struct WouldYouRatherView: View {
    let user: String
    @StateObject private var model: WouldYouRatherModel

    init(user: String) {
        self.user = user
        _model = StateObject(wrappedValue: WouldYouRatherModel(user: user))
    }

    private var other: String { user == "Luke" ? "Charlotte" : "Luke" }

    var body: some View {
        ScrollView {
            VStack(spacing: 16) {
                SiteHero(
                    eyebrow: "Games",
                    title: "Would you rather",
                    subtitle: "One shared question a day — pick, then see if we matched. A match earns each of us 2 tokens."
                )
                VStack(spacing: 16) {
                    if model.demoMode {
                        Text("The shared game couldn't load, so this is a per-device game for now — your picks won't reach \(other).")
                            .font(.subheadline)
                            .foregroundColor(Site.sectionGold)
                            .padding(12)
                            .background(Color(red: 0xFF / 255, green: 0xF7 / 255, blue: 0xDF / 255))
                            .cornerRadius(12)
                    }

                    HStack(spacing: 16) {
                        stat(value: "\(model.streak)", label: "Match streak")
                        stat(value: "\(model.totalMatches)", label: "Matches")
                        stat(value: model.tokens.map(String.init) ?? "…", label: "🪙 Tokens")
                    }

                    SiteCard {
                        VStack(spacing: 14) {
                            Text(formatOurWordDateKey(model.today))
                                .font(.subheadline)
                                .foregroundColor(Site.muted)
                            Text("Would you rather…")
                                .font(.siteTitle3)
                                .foregroundColor(Site.navyHeading)
                            choiceButton(label: model.question.a, choice: "a")
                            Text("— or —")
                                .font(.subheadline)
                                .foregroundColor(Site.muted)
                            choiceButton(label: model.question.b, choice: "b")
                            if !model.status.isEmpty {
                                Text(model.status)
                                    .font(.subheadline)
                                    .fontWeight(.semibold)
                                    .foregroundColor(Site.sectionGold)
                                    .multilineTextAlignment(.center)
                            }
                            if model.bothPicked {
                                Text(model.isMatch
                                     ? "You matched! Great minds think alike 💛"
                                     : "Opposites today — you picked differently!")
                                    .font(.headline)
                                    .foregroundColor(Site.navyHeading)
                                    .multilineTextAlignment(.center)
                            }
                        }
                        .frame(maxWidth: .infinity)
                    }

                    if !model.history.isEmpty {
                        SiteSectionTitle(text: "Past questions")
                        SiteCard {
                            VStack(alignment: .leading, spacing: 10) {
                                ForEach(model.history, id: \.0) { dateKey, entry in
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(formatOurWordDateKey(dateKey))
                                            .font(.caption)
                                            .fontWeight(.bold)
                                            .foregroundColor(Site.sectionGold)
                                        Text(pickWouldYouRatherForDate(dateKey).a + " — or — " + pickWouldYouRatherForDate(dateKey).b)
                                            .font(.subheadline)
                                            .foregroundColor(Site.navyHeading)
                                        Text("\(user): \(choiceLabel(entry[user])) · \(other): \(choiceLabel(entry[other])) — \(wyrIsMatch(entry) ? "matched 💛" : "different")")
                                            .font(.caption)
                                            .foregroundColor(Site.muted)
                                    }
                                    Divider()
                                }
                            }
                        }
                    }
                }
                .padding(16)
            }
        }
        .background(Site.cream.ignoresSafeArea())
        .task { await model.load() }
    }

    private func choiceLabel(_ choice: String?) -> String {
        switch choice {
        case "a": return "A"
        case "b": return "B"
        default: return "—"
        }
    }

    private func choiceButton(label: String, choice: String) -> some View {
        let picked = model.todayEntry?[user] == choice
        let otherPicked = model.todayEntry?[other] == choice
        return Button {
            Task { await model.pick(choice) }
        } label: {
            HStack {
                Text(label)
                    .font(.headline)
                    .foregroundColor(picked ? .white : Site.navyHeading)
                    .multilineTextAlignment(.leading)
                Spacer()
                if picked { Text("You ✓").font(.caption).fontWeight(.bold).foregroundColor(.white) }
                else if model.bothPicked && otherPicked { Text("\(other) ✓").font(.caption).foregroundColor(Site.muted) }
            }
            .padding(14)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(picked ? Site.navyHeading : Site.wash)
            .cornerRadius(14)
        }
        .disabled(model.hasPicked || model.loading)
        .opacity(model.hasPicked && !picked ? 0.55 : 1)
    }

    private func stat(value: String, label: String) -> some View {
        VStack(spacing: 2) {
            Text(value).font(.title2).fontWeight(.bold).foregroundColor(Site.navyHeading)
            Text(label).font(.caption).foregroundColor(Site.muted)
        }
        .frame(maxWidth: .infinity)
    }
}
