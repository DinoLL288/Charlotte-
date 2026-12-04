import SwiftUI

// Achievements — achievements.html: the badge collection. The
// eighteen badges and their conditions are the site's own list,
// verbatim. Stats come from the same live sources the site reads:
// notes, gallery photos, playful-state tokens and finds, bathroom
// events, the vault, journal entries, and this person's mood days.

@MainActor
final class AchievementsViewModel: ObservableObject {
    @Published var stats = AchievementStats(days: daysTogether())
    @Published var loading = true
    @Published var error: String? = nil

    private let api = ApiClient.shared
    private let user: String

    init(user: String) {
        self.user = user
    }

    func load() async {
        loading = true
        defer { loading = false }
        var next = AchievementStats(days: daysTogether())
        if let response = try? await api.notes() {
            next.notes = response.notes.count
        }
        if let gallery = try? await api.gallery() {
            next.photos = distinctGalleryPhotos(gallery.photos).count
        }
        if let state = try? await api.playfulState() {
            next.tokens = state.tokens[user] ?? 0
            next.games = state.finds.count
        }
        if let bathroom = try? await api.bathroom() {
            next.checkins = bathroom.events.filter { $0.user == user }.count
        }
        if let vault = try? await api.vault() {
            next.hasVault = vault.vault != nil
        }
        if let entries = try? await api.journal() {
            next.journal = entries.count
        }
        if let moods = try? await api.moodEntries(user: user) {
            next.moods = moods[user]?.keys.count ?? 0
        }
        stats = next
        error = nil
    }
}

@MainActor
struct AchievementsView: View {
    @EnvironmentObject private var appState: AppState
    @StateObject private var model: AchievementsViewModel

    init(user: String) {
        _model = StateObject(wrappedValue: AchievementsViewModel(user: user))
    }

    private var user: String { appState.user ?? "Luke" }

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                SiteHero(
                    eyebrow: "Our wins",
                    title: "Achievements",
                    subtitle: "Every milestone we reach together, remembered forever."
                )

                VStack(alignment: .leading, spacing: 16) {
                    if model.loading {
                        ProgressView().frame(maxWidth: .infinity)
                    } else {
                        let (earned, locked) = splitAchievements(model.stats)
                        countsRow
                        SiteSectionTitle(text: "Earned badges (\(earned.count))")
                        if earned.isEmpty {
                            SiteCard {
                                Text("No badges earned yet. Start exploring!")
                                    .foregroundColor(Site.muted)
                            }
                        } else {
                            ForEach(earned, id: \.id) { badge in
                                badgeRow(badge, unlocked: true)
                            }
                        }
                        SiteSectionTitle(text: "Still to earn (\(locked.count))")
                        ForEach(locked, id: \.id) { badge in
                            badgeRow(badge, unlocked: false)
                        }
                    }

                    if let error = model.error {
                        StatusText(text: error)
                    }
                }
                .padding(16)
            }
        }
        .background(Site.cream.ignoresSafeArea())
        .task { await model.load() }
        .refreshable { await model.load() }
    }

    private var countsRow: some View {
        HStack(spacing: 10) {
            ForEach([
                ("\(model.stats.notes)", "Notes"),
                ("\(model.stats.photos)", "Photos"),
                ("\(model.stats.games)", "Discoveries"),
                ("\(model.stats.tokens)", "Tokens"),
            ], id: \.1) { number, label in
                SiteCard {
                    VStack(spacing: 2) {
                        Text(number)
                            .font(.siteTitle2)
                            .foregroundColor(Site.navyHeading)
                        Text(label)
                            .font(.caption)
                            .foregroundColor(Site.muted)
                    }
                    .frame(maxWidth: .infinity)
                }
            }
        }
    }

    private func badgeRow(_ badge: AchievementBadge, unlocked: Bool) -> some View {
        let check = badge.check(model.stats)
        return SiteCard {
            HStack(spacing: 12) {
                Text(badge.icon)
                    .font(.largeTitle)
                    .opacity(unlocked ? 1 : 0.4)
                    .grayscale(unlocked ? 0 : 1)
                VStack(alignment: .leading, spacing: 2) {
                    Text(badge.name)
                        .font(.headline)
                        .foregroundColor(Site.navyHeading)
                    Text(badge.desc)
                        .font(.subheadline)
                        .foregroundColor(Site.muted)
                    if !unlocked {
                        ProgressView(value: Double(check.progress), total: Double(max(check.total, 1)))
                            .tint(Site.blue)
                        Text("\(check.progress) / \(check.total)")
                            .font(.caption)
                            .foregroundColor(Site.muted)
                    }
                }
                Spacer()
                if unlocked {
                    Text("✓")
                        .font(.title2)
                        .foregroundColor(Site.blue)
                }
            }
        }
    }
}
