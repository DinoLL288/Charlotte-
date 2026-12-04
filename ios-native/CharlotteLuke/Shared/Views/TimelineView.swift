import SwiftUI

// Timeline — timeline.html: moments, newest first, each with a date,
// a title, a story, and optionally a photo from the gallery. Same
// storage as the site (GET/POST /api/timeline). A moment's photo is a
// gallery reference ({id, provider, mediaItemId?}), resolved to a
// fresh URL on load, like the site does.

@MainActor
final class TimelineViewModel: ObservableObject {
    @Published var moments: [TimelineMoment] = []
    @Published var sha: String? = nil
    @Published var resolvedPhotos: [String: ResolvedPhoto] = [:] // by gallery photo id
    @Published var loading = true
    @Published var error: String? = nil
    @Published var status: String? = nil

    private let api = ApiClient.shared
    private let user: String

    init(user: String) {
        self.user = user
    }

    func load() async {
        loading = true
        defer { loading = false }
        do {
            let response = try await api.timeline()
            moments = response.moments
            sha = response.sha
            error = nil
        } catch {
            self.error = "Could not load the timeline."
            return
        }
        await loadGalleryPhotos()
    }

    /// Gallery photos, for resolving a moment's photo reference and
    /// for picking a photo when adding a moment. B2 URLs arrive ready;
    /// Google Photos ones resolve in the background, like the gallery.
    func loadGalleryPhotos() async {
        do {
            let gallery = try await api.gallery()
            var resolved = resolveGalleryPhotos(gallery.photos, baseUrls: [:])
            let googleIds = gallery.photos
                .filter { $0.provider == "google-photos" && !$0.mediaItemId.isEmpty }
                .map { $0.mediaItemId }
            if !googleIds.isEmpty, let token = try? await api.googleToken() {
                var baseUrls: [String: String] = [:]
                for chunk in googleIds.chunked50 {
                    if let part = try? await api.googleBatchGet(accessToken: token.accessToken, ids: chunk) {
                        baseUrls.merge(part) { _, new in new }
                    }
                }
                resolved += resolveGalleryPhotos(gallery.photos, baseUrls: baseUrls)
            }
            var byId: [String: ResolvedPhoto] = [:]
            for photo in resolved where byId[photo.photo.id] == nil {
                byId[photo.photo.id] = photo
            }
            resolvedPhotos = byId
        } catch {
            // Moments still show without photos.
        }
    }

    func photoURL(for moment: TimelineMoment) -> String? {
        if !moment.photo.isEmpty { return moment.photo }
        guard let ref = moment.photoRef else { return nil }
        return resolvedPhotos[ref.id]?.fullUrl
    }

    func add(date: String, title: String, body: String, photo: ResolvedPhoto?) async -> Bool {
        let ref = photo.map {
            TimelinePhotoRef(id: $0.photo.id, provider: $0.photo.provider, mediaItemId: $0.photo.mediaItemId)
        }
        do {
            let saved = try await api.addTimelineMoment(date: date, title: title, body: body, photoRef: ref, author: user)
            moments.insert(saved, at: 0)
            status = "Moment added to the timeline 🌅"
            return true
        } catch {
            status = "Could not add that moment."
            return false
        }
    }

    func delete(_ moment: TimelineMoment) async {
        do {
            try await api.deleteTimelineMoment(id: moment.id, user: user, sha: sha)
            moments.removeAll { $0.id == moment.id }
            status = "Moment deleted."
        } catch {
            status = "Could not delete that moment."
        }
    }
}

private extension Array {
    var chunked50: [[Element]] {
        stride(from: 0, to: count, by: 50).map {
            Array(self[$0..<Swift.min($0 + 50, count)])
        }
    }
}

@MainActor
struct TimelineView: View {
    @EnvironmentObject private var appState: AppState
    @StateObject private var model: TimelineViewModel

    @State private var showingAdd = false
    @State private var newDate = Date()
    @State private var newTitle = ""
    @State private var newBody = ""
    @State private var newPhoto: ResolvedPhoto? = nil
    @State private var showingPhotoPicker = false

    init(user: String) {
        _model = StateObject(wrappedValue: TimelineViewModel(user: user))
    }

    private var user: String { appState.user ?? "Luke" }

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                SiteHero(
                    eyebrow: "Our moments",
                    title: "Timeline",
                    subtitle: "\(model.moments.count) moment\(model.moments.count == 1 ? "" : "s") in our story so far."
                )

                VStack(alignment: .leading, spacing: 16) {
                    SiteButton(title: "🌅 Add a moment") { showingAdd = true }

                    if model.loading {
                        ProgressView().frame(maxWidth: .infinity)
                    } else if let error = model.error {
                        SiteCard {
                            VStack(alignment: .leading, spacing: 8) {
                                Text(error).foregroundColor(Color(red: 0xA1 / 255, green: 0x44 / 255, blue: 0x3A / 255))
                                SiteButton(title: "Try again") { Task { await model.load() } }
                            }
                        }
                    } else if model.moments.isEmpty {
                        SiteCard {
                            Text("No moments yet — add the first one.")
                                .foregroundColor(Site.muted)
                        }
                    } else {
                        ForEach(model.moments) { moment in
                            SiteCard {
                                VStack(alignment: .leading, spacing: 8) {
                                    if let urlString = model.photoURL(for: moment),
                                       let url = URL(string: urlString) {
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
                                        .frame(maxWidth: .infinity, maxHeight: 220)
                                        .clipped()
                                        .cornerRadius(12)
                                    }
                                    HStack {
                                        Text(formatTimelineDate(moment.date))
                                            .font(.caption)
                                            .fontWeight(.bold)
                                            .foregroundColor(Site.sectionGold)
                                        Spacer()
                                        if moment.author.isEmpty || moment.author == "Unknown" || moment.author == user {
                                            Button("Delete") {
                                                Task { await model.delete(moment) }
                                            }
                                            .font(.caption)
                                            .foregroundColor(Color(red: 0xA1 / 255, green: 0x44 / 255, blue: 0x3A / 255))
                                        }
                                    }
                                    Text(moment.title)
                                        .font(.headline)
                                        .foregroundColor(Site.navyHeading)
                                    if !moment.body.isEmpty {
                                        Text(moment.body)
                                            .foregroundColor(Site.navyHeading)
                                    }
                                    Text("by \(moment.author.isEmpty ? "one of us" : moment.author)")
                                        .font(.caption)
                                        .foregroundColor(Site.muted)
                                }
                            }
                        }
                    }

                    StatusText(text: model.status)
                }
                .padding(16)
            }
        }
        .background(Site.cream.ignoresSafeArea())
        .task { await model.load() }
        .refreshable { await model.load() }
        .sheet(isPresented: $showingAdd) {
            NavigationStack {
                Form {
                    DatePicker("Date", selection: $newDate, displayedComponents: .date)
                    TextField("Title", text: $newTitle)
                    TextField("What happened?", text: $newBody, axis: .vertical)
                        .lineLimit(4...)
                    Section("Photo (optional)") {
                        if let photo = newPhoto {
                            HStack {
                                AsyncImage(url: URL(string: photo.thumbUrl)) { phase in
                                    if case .success(let image) = phase {
                                        image.resizable().scaledToFill()
                                    }
                                }
                                .frame(width: 56, height: 56)
                                .clipped()
                                .cornerRadius(8)
                                Text(photo.photo.name.isEmpty ? "Our memory" : photo.photo.name)
                                    .font(.subheadline)
                                Spacer()
                                Button("Remove") { newPhoto = nil }
                                    .font(.caption)
                            }
                        }
                        Button(newPhoto == nil ? "Choose from the gallery" : "Choose a different photo") {
                            showingPhotoPicker = true
                        }
                    }
                }
                .navigationTitle("Add a moment")
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("Cancel") { showingAdd = false }
                    }
                    ToolbarItem(placement: .confirmationAction) {
                        Button("Add") {
                            let title = newTitle.trimmingCharacters(in: .whitespacesAndNewlines)
                            guard !title.isEmpty else { return }
                            Task {
                                if await model.add(
                                    date: perthDateKey(newDate),
                                    title: title,
                                    body: newBody.trimmingCharacters(in: .whitespacesAndNewlines),
                                    photo: newPhoto
                                ) {
                                    newDate = Date()
                                    newTitle = ""
                                    newBody = ""
                                    newPhoto = nil
                                    showingAdd = false
                                }
                            }
                        }
                        .disabled(newTitle.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                    }
                }
            }
            .sheet(isPresented: $showingPhotoPicker) {
                TimelinePhotoPicker(photos: Array(model.resolvedPhotos.values), selected: $newPhoto)
            }
        }
    }

    private func formatTimelineDate(_ dateKey: String) -> String {
        guard let date = dateFromKey(dateKey) else { return dateKey }
        let formatter = DateFormatter()
        formatter.calendar = perthCalendar()
        formatter.timeZone = perthTimeZone
        formatter.locale = Locale(identifier: "en_AU")
        formatter.dateFormat = "d MMMM yyyy"
        return formatter.string(from: date)
    }
}

private struct TimelinePhotoPicker: View {
    let photos: [ResolvedPhoto]
    @Binding var selected: ResolvedPhoto?
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollView {
                if photos.isEmpty {
                    Text("No photos in the gallery yet.")
                        .foregroundColor(Site.muted)
                        .padding()
                } else {
                    LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: 3), spacing: 8) {
                        ForEach(photos.sorted { ($0.photo.uploadedAt, $0.photo.id) > ($1.photo.uploadedAt, $1.photo.id) }) { photo in
                            Button {
                                selected = photo
                                dismiss()
                            } label: {
                                AsyncImage(url: URL(string: photo.thumbUrl)) { phase in
                                    switch phase {
                                    case .success(let image):
                                        image.resizable().scaledToFill()
                                    default:
                                        Rectangle().fill(Site.wash)
                                    }
                                }
                                .aspectRatio(1, contentMode: .fill)
                                .clipped()
                            }
                            .buttonStyle(.plain)
                            .cornerRadius(12)
                            .overlay(
                                RoundedRectangle(cornerRadius: 12)
                                    .stroke(selected?.id == photo.id ? Site.blue : Color.clear, lineWidth: 3)
                            )
                        }
                    }
                    .padding(16)
                }
            }
            .navigationTitle("Choose a photo")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
            }
        }
    }
}
