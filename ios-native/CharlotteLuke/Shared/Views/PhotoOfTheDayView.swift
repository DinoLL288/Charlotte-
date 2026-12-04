import SwiftUI

// Photo of the day — photo-of-the-day.html: one gallery photo per
// day, picked deterministically from the date so both devices see the
// SAME photo on the same day. The pick hashes the local date key —
// never random, so it cannot drift.

@MainActor
final class PhotoOfTheDayViewModel: ObservableObject {
    @Published var photo: ResolvedPhoto? = nil
    @Published var loading = true
    @Published var error: String? = nil

    private let api = ApiClient.shared

    func load() async {
        loading = true
        defer { loading = false }
        do {
            let gallery = try await api.gallery()
            var resolved = resolveGalleryPhotos(gallery.photos, baseUrls: [:])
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
                resolved += resolveGalleryPhotos(gallery.photos, baseUrls: baseUrls)
            }
            photo = pickPhotoOfTheDay(photos: resolved, dateKey: perthDateKey())
            error = nil
        } catch {
            self.error = "Could not load our photos."
        }
    }
}

@MainActor
struct PhotoOfTheDayView: View {
    @StateObject private var model = PhotoOfTheDayViewModel()

    private var todayKey: String { perthDateKey() }

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                SiteHero(
                    eyebrow: "One photo, every day",
                    title: "Photo of the day",
                    subtitle: "The same photo on both our phones, picked by the date."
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
                    } else if let photo = model.photo {
                        SiteCard {
                            VStack(alignment: .leading, spacing: 10) {
                                AsyncImage(url: URL(string: photo.fullUrl)) { phase in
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
                                Text(photoDayCaption(photo))
                                    .font(.siteTitle3)
                                    .foregroundColor(Site.navyHeading)
                                Text("\(photo.photo.uploadedByName) · \(formatPhotoDayDate(photoOfTheDayDate(photo))) · \(photo.photo.album.isEmpty ? "General" : photo.photo.album)")
                                    .font(.subheadline)
                                    .foregroundColor(Site.muted)
                            }
                        }
                    } else {
                        SiteCard {
                            Text("No photos in the gallery yet — add one and it can be the photo of the day.")
                                .foregroundColor(Site.muted)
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
