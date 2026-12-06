import SwiftUI

// Milestones — milestones.html: every number is computed live from
// real stored data, never invented. Days together, the next
// round-number milestone, mood streaks, and totals from the mood,
// calendar, gallery and journal stores.

@MainActor
final class MilestonesViewModel: ObservableObject {
    @Published var days = 0
    @Published var next: NextMilestone? = nil
    @Published var streaks = MoodStreaks(current: 0, longest: 0)
    @Published var totalMoodCount = 0
    @Published var totalEventCount = 0
    @Published var photoCount = 0
    @Published var journalCount = 0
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
        days = daysTogether()
        next = nextMilestone(days: days)
        do {
            if let moods = try? await api.moodEntries(user: user) {
                let myDays = Set((moods[user] ?? [:]).keys)
                let theirDays = Set((moods[other] ?? [:]).keys)
                streaks = moodStreaks(dateKeys: myDays.union(theirDays))
                totalMoodCount = totalMoods(moods)
            }
            if let calendar = try? await api.calendar() {
                totalEventCount = totalEvents(calendar.events)
            }
            if let gallery = try? await api.gallery() {
                photoCount = distinctGalleryPhotos(gallery.photos).count
            }
            if let entries = try? await api.journal() {
                journalCount = entries.count
            }
            error = nil
        }
    }

    private var other: String { user == "Luke" ? "Charlotte" : "Luke" }
}

@MainActor
struct MilestonesView: View {
    @EnvironmentObject private var appState: AppState
    @StateObject private var model: MilestonesViewModel

    init(user: String) {
        _model = StateObject(wrappedValue: MilestonesViewModel(user: user))
    }

    private var user: String { appState.user ?? "Luke" }

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                SiteHero(
                    eyebrow: "Our big numbers",
                    title: "Milestones",
                    subtitle: "Together since 26 October 2026 — \(model.days) day\(model.days == 1 ? "" : "s") and counting 💛"
                )

                VStack(alignment: .leading, spacing: 16) {
                    if model.loading {
                        ProgressView().frame(maxWidth: .infinity)
                    } else {
                        SiteCard {
                            VStack(alignment: .leading, spacing: 6) {
                                Text("\(model.days)")
                                    .font(.siteDisplay)
                                    .foregroundColor(Site.navyHeading)
                                Text("days together")
                                    .font(.headline)
                                    .foregroundColor(Site.navyHeading)
                                if let next = model.next {
                                    Text("Next milestone: \(next.target) days — \(next.inDays) day\(next.inDays == 1 ? "" : "s") to go (\(formatMilestoneDate(next.date))).")
                                        .font(.subheadline)
                                        .foregroundColor(Site.muted)
                                }
                            }
                        }

                        SiteSectionTitle(text: "Mood streaks")
                        HStack(spacing: 10) {
                            streakCard(number: model.streaks.current, label: "Current streak (days)")
                            streakCard(number: model.streaks.longest, label: "Longest streak (days)")
                        }

                        SiteSectionTitle(text: "Our totals")
                        LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 10) {
                            totalCard(number: model.totalMoodCount, label: "Moods logged", emoji: "💛")
                            totalCard(number: model.totalEventCount, label: "Calendar events", emoji: "📅")
                            totalCard(number: model.photoCount, label: "Photos saved", emoji: "📷")
                            totalCard(number: model.journalCount, label: "Journal entries", emoji: "📖")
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

    private func streakCard(number: Int, label: String) -> some View {
        SiteCard {
            VStack(spacing: 2) {
                Text("\(number)")
                    .font(.siteTitle)
                    .foregroundColor(Site.navyHeading)
                Text(label)
                    .font(.caption)
                    .foregroundColor(Site.muted)
                    .multilineTextAlignment(.center)
            }
            .frame(maxWidth: .infinity)
        }
    }

    private func totalCard(number: Int, label: String, emoji: String) -> some View {
        SiteCard {
            HStack(spacing: 10) {
                Text(emoji).font(.title2)
                VStack(alignment: .leading, spacing: 2) {
                    Text("\(number)")
                        .font(.siteTitle3)
                        .foregroundColor(Site.navyHeading)
                    Text(label)
                        .font(.caption)
                        .foregroundColor(Site.muted)
                }
            }
        }
    }

    private func formatMilestoneDate(_ date: Date) -> String {
        let formatter = DateFormatter()
        formatter.calendar = perthCalendar()
        formatter.timeZone = perthTimeZone
        formatter.locale = Locale(identifier: "en_AU")
        formatter.dateFormat = "d MMM yyyy"
        return formatter.string(from: date)
    }
}
