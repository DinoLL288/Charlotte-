import SwiftUI

// Our Story — story.html: a timeline built live from real data —
// timeline moments, calendar events, one mood marker per month,
// gallery photos, and fixed milestones. Nothing is invented: a source
// with no data simply contributes no entries.

@MainActor
final class StoryViewModel: ObservableObject {
    @Published var months: [StoryMonth] = []
    @Published var momentCount = 0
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
        var input = StoryInput()
        if let timeline = try? await api.timeline() {
            input.moments = timeline.moments
            momentCount = timeline.moments.count
        }
        if let calendar = try? await api.calendar() {
            input.calendarEvents = calendar.events
        }
        if let moods = try? await api.moodEntries(user: user) {
            input.moodsByPerson = moods
        }
        if let gallery = try? await api.gallery() {
            input.photos = gallery.photos
        }
        months = groupStoryEntriesByMonth(buildStoryEntries(input))
        error = nil
    }
}

@MainActor
struct StoryView: View {
    @EnvironmentObject private var appState: AppState
    @StateObject private var model: StoryViewModel

    @State private var shareStatus: String? = nil

    init(user: String) {
        _model = StateObject(wrappedValue: StoryViewModel(user: user))
    }

    private var user: String { appState.user ?? "Luke" }

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                SiteHero(
                    eyebrow: "Us, so far",
                    title: "Our Story",
                    subtitle: "Every chapter, built from our real moments, plans and moods."
                )

                VStack(alignment: .leading, spacing: 16) {
                    SiteButton(title: "Share our story 💛") {
                        copyToClipboard(buildStoryShareText(momentCount: model.momentCount))
                        shareStatus = "Copied — paste it anywhere."
                    }
                    if let shareStatus {
                        StatusText(text: shareStatus)
                    }

                    if model.loading {
                        ProgressView().frame(maxWidth: .infinity)
                    } else if let error = model.error {
                        SiteCard {
                            VStack(alignment: .leading, spacing: 8) {
                                Text(error).foregroundColor(Color(red: 0xA1 / 255, green: 0x44 / 255, blue: 0x3A / 255))
                                SiteButton(title: "Try again") { Task { await model.load() } }
                            }
                        }
                    } else if model.months.isEmpty {
                        SiteCard {
                            Text("Our story starts here — add a timeline moment to write the first chapter.")
                                .foregroundColor(Site.muted)
                        }
                    } else {
                        ForEach(model.months, id: \.key) { month in
                            SiteSectionTitle(text: month.label)
                            ForEach(month.entries, id: \.id) { entry in
                                SiteCard {
                                    VStack(alignment: .leading, spacing: 6) {
                                        if let photo = entry.photo, let url = URL(string: photo) {
                                            AsyncImage(url: url) { phase in
                                                switch phase {
                                                case .success(let image):
                                                    image.resizable().scaledToFill()
                                                case .failure:
                                                    EmptyView()
                                                case .empty:
                                                    ProgressView().frame(maxWidth: .infinity).padding(.vertical, 24)
                                                @unknown default:
                                                    EmptyView()
                                                }
                                            }
                                            .frame(maxWidth: .infinity, maxHeight: 200)
                                            .clipped()
                                            .cornerRadius(12)
                                        }
                                        HStack(spacing: 8) {
                                            Text(entry.emoji).font(.title3)
                                            Text(entry.title)
                                                .font(.headline)
                                                .foregroundColor(Site.navyHeading)
                                            Spacer()
                                            if entry.comingUp {
                                                Text("Coming up")
                                                    .font(.caption)
                                                    .fontWeight(.bold)
                                                    .foregroundColor(Site.sectionGold)
                                            }
                                        }
                                        if !entry.body.isEmpty {
                                            Text(entry.body)
                                                .foregroundColor(Site.navyHeading)
                                        }
                                        Text(storyDateLine(entry))
                                            .font(.caption)
                                            .foregroundColor(Site.muted)
                                    }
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
        .refreshable { await model.load() }
    }

    private func storyDateLine(_ entry: StoryEntry) -> String {
        var line = formatIsoDay(entry.dateKey)
        if let time = entry.time {
            line += " · \(time)"
        }
        if !entry.author.isEmpty {
            line += " · \(entry.author)"
        }
        return line
    }
}
