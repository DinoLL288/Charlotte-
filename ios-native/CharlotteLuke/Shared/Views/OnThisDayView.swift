import SwiftUI

// On this day — on-this-day.html: a look back at real memories from
// past years — moods from the question room and photos from the
// gallery. It never invents a memory. Same month-day in a past year
// wins; otherwise the most recent past memory, labelled honestly.

@MainActor
final class OnThisDayViewModel: ObservableObject {
    @Published var result: OnThisDay? = nil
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
        var moods: [String: [String: [MoodEntry]]] = [:]
        var photos: [ResolvedPhoto] = []
        do {
            moods = try await api.moodEntries(user: user)
        } catch {
            self.error = "Could not load our past moods."
            return
        }
        do {
            let gallery = try await api.gallery()
            photos = resolveGalleryPhotos(gallery.photos, baseUrls: [:])
            let googleIds = gallery.photos
                .filter { $0.provider == "google-photos" && !$0.mediaItemId.isEmpty }
                .map { $0.mediaItemId }
            if !googleIds.isEmpty, let token = try? await api.googleToken() {
                var baseUrls: [String: String] = [:]
                for chunk in chunked(googleIds, into: 50) {
                    if let part = try? await api.googleBatchGet(accessToken: token.accessToken, ids: chunk) {
                        baseUrls.merge(part) { _, new in new }
                    }
                }
                photos = resolveGalleryPhotos(gallery.photos, baseUrls: baseUrls)
            }
        } catch {
            // Moods alone still tell a story.
        }
        result = pickOnThisDay(moods: moods, photos: photos)
        error = nil
    }
}

@MainActor
struct OnThisDayView: View {
    @EnvironmentObject private var appState: AppState
    @StateObject private var model: OnThisDayViewModel

    init(user: String) {
        _model = StateObject(wrappedValue: OnThisDayViewModel(user: user))
    }

    private var user: String { appState.user ?? "Luke" }

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                SiteHero(
                    eyebrow: "Looking back",
                    title: "On this day",
                    subtitle: "What we were feeling — and seeing — on this day in past years."
                )

                VStack(alignment: .leading, spacing: 16) {
                    if model.loading {
                        ProgressView().frame(maxWidth: .infinity)
                    } else if let error = model.error {
                        SiteCard {
                            VStack(alignment: .leading, spacing: 8) {
                                Text(error).foregroundColor(Color(red: 0xA1 / 255, green: 0x44 / 255, blue: 0x3A / 255))
                                SiteButton(title: "Try again") { Task { await model.load() } }
                            }
                        }
                    } else if let result = model.result {
                        if result.kind == "none" {
                            SiteCard {
                                Text("No memories from past years yet — every day you log a mood or save a photo becomes a memory for next year.")
                                    .foregroundColor(Site.muted)
                            }
                        } else {
                            SiteCard {
                                VStack(alignment: .leading, spacing: 6) {
                                    Text(result.kind == "same-day" ? "On this day" : "A look back")
                                        .font(.siteTitle2)
                                        .foregroundColor(Site.navyHeading)
                                    Text(result.heading.isEmpty ? "A little look back" : result.heading.capitalized)
                                        .font(.subheadline)
                                        .foregroundColor(Site.muted)
                                }
                            }
                            ForEach(result.moods, id: \.person) { mood in
                                SiteCard {
                                    HStack(spacing: 12) {
                                        Text(mood.emoji).font(.largeTitle)
                                        VStack(alignment: .leading, spacing: 2) {
                                            Text("\(mood.person) felt \(mood.label.isEmpty ? "something" : mood.label)")
                                                .font(.headline)
                                                .foregroundColor(Site.navyHeading)
                                            if !mood.note.isEmpty {
                                                Text("“\(mood.note)”")
                                                    .font(.subheadline)
                                                    .foregroundColor(Site.navyHeading)
                                            }
                                            Text(mood.whenText)
                                                .font(.caption)
                                                .foregroundColor(Site.muted)
                                        }
                                    }
                                }
                            }
                            if let photo = result.photo, let url = URL(string: photo.url) {
                                SiteCard {
                                    VStack(alignment: .leading, spacing: 8) {
                                        AsyncImage(url: url) { phase in
                                            switch phase {
                                            case .success(let image):
                                                image.resizable().scaledToFit()
                                            case .failure:
                                                Text("This photo could not be loaded.")
                                                    .foregroundColor(Site.muted)
                                                    .frame(maxWidth: .infinity)
                                                    .padding(.vertical, 40)
                                            case .empty:
                                                ProgressView().frame(maxWidth: .infinity).padding(.vertical, 40)
                                            @unknown default:
                                                EmptyView()
                                            }
                                        }
                                        .cornerRadius(16)
                                        .background(Site.wash)
                                        .cornerRadius(16)
                                        Text(photo.name.isEmpty ? "A photo from then" : photo.name)
                                            .font(.headline)
                                            .foregroundColor(Site.navyHeading)
                                        Text("\(photo.uploadedBy) · \(photo.whenText)")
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
}
