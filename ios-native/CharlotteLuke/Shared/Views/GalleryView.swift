import SwiftUI
import PhotosUI

// Gallery — gallery.html, ported the way the Android app did it
// (GalleryScreen.kt): photo lists, albums, photo detail, and the
// Google Photos connection state shown honestly.
//
// The list renders before the slow Google URLs resolve, like the
// site: GET /api/gallery answers with the photos and folders straight
// away (B2 photos already carry signed URLs), and the Google Photos
// ones are resolved in the background with a server-minted token +
// mediaItems:batchGet. A tile Google can no longer find is dropped,
// not shown broken. "Google Photos connected" only ever comes from
// GET /api/google-auth — never from a local guess.
//
// Photo stickers: turn any photo into a sticker from its detail
// sheet, with the background cut out via Vision (see PhotoCutout).
// Uploading new photos is here too (GalleryUpload.swift): pick from
// Photos, choose albums, and it saves to our shared Google Photos
// account with progress. Video upload lives on its own screen
// (VideoUploadView.swift) — pick a video, it goes up to our shared
// YouTube channel as Unlisted, then lands on our video shelf.
@MainActor
final class GalleryViewModel: ObservableObject {
    @Published var photos: [GalleryPhoto] = []
    @Published var folders: [String] = []
    @Published var resolved: [String: ResolvedPhoto] = [:] // by photo.path
    @Published var googlePhotosCount = 0
    @Published var googleConnected: Bool? = nil // nil = not asked yet
    @Published var loading = true
    @Published var error: String? = nil
    @Published var status: String? = nil
    @Published var resolvingGoogle = false
    @Published var uploading = false
    @Published var uploadProgress: Double? = nil

    private let api = ApiClient.shared
    private let user: String

    init(user: String) {
        self.user = user
    }

    /// Load the list first; Google URLs resolve after, in the
    /// background, so the grid is never held up by Google. Offline,
    /// the last saved list is shown instead (read-only — B2 photos
    /// still carry their signed URLs, Google ones wait for a
    /// connection, like the site does offline).
    func load() async {
        loading = true
        defer { loading = false }
        do {
            let response = try await api.gallery()
            applyGalleryResponse(response)
            OfflineStore.shared.saveCachedGallery(response)
            error = nil
        } catch {
            if isOfflineError(error), let cached = OfflineStore.shared.loadCachedGallery() {
                applyGalleryResponse(cached)
                self.error = "You're offline — showing the last saved gallery. Changes need a connection."
                return
            }
            self.error = "Could not load the gallery."
            return
        }
        await loadGoogleStatus()
        await resolveGoogleUrls()
    }

    private func applyGalleryResponse(_ response: GalleryResponse) {
        photos = response.photos
        folders = response.folders
        googlePhotosCount = response.googlePhotosCount
        // B2 photos already have URLs; show them immediately.
        var resolvedNow: [String: ResolvedPhoto] = [:]
        for photo in resolveGalleryPhotos(photos, baseUrls: [:]) {
            resolvedNow[photo.photo.path] = photo
        }
        resolved = resolvedNow
    }

    func loadGoogleStatus() async {
        if let status = try? await api.googleAuthStatus() {
            googleConnected = status.connected
        }
    }

    /// Resolve the Google Photos URLs in the background (up to 50
    /// ids per batchGet). A failure leaves the B2 photos in place
    /// and says so — the list is not held hostage by Google.
    func resolveGoogleUrls() async {
        guard googleConnected != false else { return }
        let googleIds = photos
            .filter { $0.provider == "google-photos" && !$0.mediaItemId.isEmpty }
            .map { $0.mediaItemId }
        guard !googleIds.isEmpty else { return }
        resolvingGoogle = true
        defer { resolvingGoogle = false }
        do {
            let token = try await api.googleToken()
            var baseUrls: [String: String] = [:]
            for chunk in googleIds.chunked(into: 50) {
                let resolvedChunk = try await api.googleBatchGet(accessToken: token.accessToken, ids: chunk)
                baseUrls.merge(resolvedChunk) { _, new in new }
            }
            let newlyResolved = resolveGalleryPhotos(photos, baseUrls: baseUrls)
            for photo in newlyResolved {
                resolved[photo.photo.path] = photo
            }
        } catch {
            status = "Google Photos is not connected, so some photos can’t be shown yet."
        }
    }

    /// Upload a picked photo to our shared Google Photos account and
    /// register it in the gallery, with progress. The gallery reloads
    /// after, so the new photo appears in the grid.
    func upload(photo: PickedPhoto, albums: [String]) async {
        uploading = true
        uploadProgress = 0
        defer {
            uploading = false
            uploadProgress = nil
        }
        do {
            try await uploadPhotoToGooglePhotos(photo, albums: albums) { [weak self] fraction in
                Task { @MainActor in self?.uploadProgress = fraction }
            }
            status = "Added to the gallery 💛"
            await load()
        } catch {
            status = error.localizedDescription
        }
    }

    /// Make a sticker from a resolved photo. Tries the Vision cut-out
    /// first; when that is unavailable (or finds no subject) it falls
    /// back to the whole photo and says so, like the website does.
    func makeSticker(from resolvedPhoto: ResolvedPhoto, cutout: Bool) async {
        status = "Getting the photo ready…"
        do {
            let bytes = try await api.stickerPhotoBytes(url: resolvedPhoto.fullUrl)
            guard let image = cgImage(from: bytes) else {
                status = "That photo could not be read for a sticker."
                return
            }
            var usedCutout = false
            var working: CGImage? = nil
            if cutout {
                working = await foregroundCutoutImage(from: image)
                usedCutout = working != nil
            }
            let source = working ?? image
            // Downscale through 512 → 384 → 256 → 192 until the data
            // URL fits the server's limit.
            var dataUrl: String? = nil
            for attempt in 0..<stickerSizeSteps.count {
                guard let maxSide = stickerSizeStepForAttempt(attempt),
                      let scaled = downscaledCGImage(source, maxSide: maxSide) else { break }
                let candidate = usedCutout ? pngDataURL(for: scaled) : jpegDataURL(for: scaled)
                if let candidate, stickerDataUrlFits(candidate) {
                    dataUrl = candidate
                    break
                }
            }
            guard let dataUrl else {
                status = "That photo is too large to save as a sticker."
                return
            }
            _ = try await api.importSticker(user: user, name: stickerNameFor(resolvedPhoto.photo), dataUrl: dataUrl)
            status = usedCutout
                ? "Sticker saved! ✂️"
                : "Sticker saved — the cut-out isn’t available on this device, so the whole photo was used instead."
        } catch {
            status = "Could not save that sticker."
        }
    }
}

private extension Array {
    func chunked(into size: Int) -> [[Element]] {
        stride(from: 0, to: count, by: size).map {
            Array(self[$0..<Swift.min($0 + size, count)])
        }
    }
}

@MainActor
struct GalleryView: View {
    @EnvironmentObject private var appState: AppState
    @StateObject private var model: GalleryViewModel

    @State private var selectedAlbum = "all"
    @State private var selectedPhoto: ResolvedPhoto? = nil
    @State private var makingSticker = false
    @State private var showingUpload = false
    @State private var showingPicker = false
    @State private var pickerItem: PhotosPickerItem? = nil
    @State private var pickedPhoto: PickedPhoto? = nil
    @State private var pickedInfo: String? = nil
    @State private var selectedUploadAlbums: Set<String> = ["General"]
    @State private var extraFolders: [String] = []
    @State private var newFolder = ""

    init(user: String) {
        _model = StateObject(wrappedValue: GalleryViewModel(user: user))
    }

    private var user: String { appState.user ?? "Luke" }

    private var albumNames: [String] {
        var names = ["all"]
        names += model.folders.filter { $0 != "General" }
        if model.folders.contains("General") { names.append("General") }
        return names
    }

    private var visiblePhotos: [ResolvedPhoto] {
        let all = model.resolved.values.sorted { ($0.photo.uploadedAt, $0.photo.id) > ($1.photo.uploadedAt, $1.photo.id) }
        if selectedAlbum == "all" { return all }
        return all.filter { $0.photo.album == selectedAlbum }
    }

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                SiteHero(
                    eyebrow: "Our memories",
                    title: "Gallery",
                    subtitle: "\(distinctGalleryPhotos(model.photos).count) memories"
                )

                VStack(alignment: .leading, spacing: 16) {
                    googleStatusRow

                    uploadCard

                    if model.loading {
                        ProgressView().frame(maxWidth: .infinity)
                    } else if let error = model.error {
                        SiteCard {
                            VStack(alignment: .leading, spacing: 8) {
                                Text(error).foregroundColor(Color(red: 0xA1 / 255, green: 0x44 / 255, blue: 0x3A / 255))
                                SiteButton(title: "Try again") { Task { await model.load() } }
                            }
                        }
                    } else {
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 8) {
                                ForEach(albumNames, id: \.self) { album in
                                    Button(album == "all" ? "All albums" : album) { selectedAlbum = album }
                                        .font(.subheadline)
                                        .fontWeight(selectedAlbum == album ? .bold : .regular)
                                        .padding(.horizontal, 12)
                                        .padding(.vertical, 6)
                                        .background(selectedAlbum == album ? Site.blue : .white)
                                        .foregroundColor(selectedAlbum == album ? .white : Site.navyHeading)
                                        .cornerRadius(999)
                                }
                            }
                        }

                        if visiblePhotos.isEmpty {
                            SiteCard {
                                Text(model.resolvingGoogle
                                     ? "Loading our photos…"
                                     : "No photos yet.")
                                    .foregroundColor(Site.muted)
                            }
                        } else {
                            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: 3), spacing: 8) {
                                ForEach(visiblePhotos) { photo in
                                    photoTile(photo)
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
        .sheet(item: $selectedPhoto) { photo in
            PhotoDetailSheet(
                photo: photo,
                model: model,
                makingSticker: $makingSticker,
                onMakeSticker: { cutout in
                    Task {
                        makingSticker = true
                        defer { makingSticker = false }
                        await model.makeSticker(from: photo, cutout: cutout)
                    }
                }
            )
        }
    }

    private var googleStatusRow: some View {
        SiteCard {
            HStack(spacing: 10) {
                if let connected = model.googleConnected {
                    Text(connected ? "Google Photos connected ✓" : "Google Photos is not connected")
                        .fontWeight(.semibold)
                        .foregroundColor(Site.navyHeading)
                } else {
                    Text("Checking Google Photos…").foregroundColor(Site.muted)
                }
                Spacer()
                if model.resolvingGoogle {
                    ProgressView()
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            if model.googleConnected == false && model.googlePhotosCount > 0 {
                Text("Some of our photos live in Google Photos. Connect our shared Google Photos account on the website to see them here.")
                    .font(.subheadline)
                    .foregroundColor(Site.muted)
            }
        }
    }

    /// "Add to our gallery" — picks a photo from the device, saves it
    /// to our shared Google Photos account and registers it in the
    /// gallery, with album checkboxes. Videos go up to YouTube as
    /// Unlisted from the video upload screen instead.
    private var uploadCard: some View {
        let folders = (["General"] + model.folders.filter { $0 != "General" && $0 != "Old Photos" } + extraFolders)
        return SiteCard {
            VStack(alignment: .leading, spacing: 10) {
                Button(showingUpload ? "Close upload" : "＋ Add to our gallery") {
                    showingUpload.toggle()
                }
                .fontWeight(.bold)
                .foregroundColor(Site.navyHeading)
                Button("🎬 Upload a video to YouTube") {
                    appState.route = .videoUpload
                }
                .fontWeight(.bold)
                .foregroundColor(Site.navyHeading)
                if showingUpload {
                    Text("Add a little memory 💌")
                        .font(.headline)
                        .foregroundColor(Site.navyHeading)
                    Text("New photos save to our shared Google Photos account. Videos go up to our shared YouTube channel as Unlisted — tap “Upload a video to YouTube” above.")
                        .font(.subheadline)
                        .foregroundColor(Site.muted)
                    Button(pickedPhoto == nil ? "＋ Choose photo" : "Change photo") {
                        // The PhotosPicker sheet opens below.
                        pickerItem = nil
                        showingPicker = true
                    }
                    if let pickedInfo {
                        Text(pickedInfo)
                            .font(.subheadline)
                            .foregroundColor(Site.navyHeading)
                    }
                    Text("Albums")
                        .fontWeight(.bold)
                        .foregroundColor(Site.navyHeading)
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(folders, id: \.self) { folder in
                                let selected = selectedUploadAlbums.contains(folder)
                                Button(folder) {
                                    if selected {
                                        selectedUploadAlbums.remove(folder)
                                    } else {
                                        selectedUploadAlbums.insert(folder)
                                    }
                                }
                                .font(.subheadline)
                                .fontWeight(selected ? .bold : .regular)
                                .padding(.horizontal, 12)
                                .padding(.vertical, 6)
                                .background(selected ? Site.blue : .white)
                                .foregroundColor(selected ? .white : Site.navyHeading)
                                .cornerRadius(999)
                            }
                        }
                    }
                    HStack(spacing: 8) {
                        TextField("New album name", text: $newFolder)
                            .textFieldStyle(.roundedBorder)
                        SiteButton(title: "Create") {
                            let name = newFolder.trimmingCharacters(in: .whitespacesAndNewlines)
                            guard !name.isEmpty else { return }
                            if name.caseInsensitiveCompare("General") == .orderedSame ||
                                name.caseInsensitiveCompare("Old Photos") == .orderedSame {
                                model.status = "That album name is already reserved."
                                return
                            }
                            if !folders.contains(where: { $0.caseInsensitiveCompare(name) == .orderedSame }) {
                                extraFolders.append(name)
                            }
                            selectedUploadAlbums.insert(name)
                            newFolder = ""
                        }
                    }
                    if let progress = model.uploadProgress {
                        ProgressView(value: progress)
                            .tint(Site.blue)
                        Text("Uploading… \(Int(progress * 100))%")
                            .font(.caption)
                            .foregroundColor(Site.muted)
                    }
                    SiteButton(
                        title: model.uploading ? "Uploading…" : "Save to the gallery",
                        isEnabled: pickedPhoto != nil && !selectedUploadAlbums.isEmpty && !model.uploading
                    ) {
                        guard let photo = pickedPhoto else { return }
                        Task {
                            await model.upload(photo: photo, albums: Array(selectedUploadAlbums))
                            pickedPhoto = nil
                            pickedInfo = nil
                            showingUpload = false
                        }
                    }
                }
            }
        }
        .photosPicker(isPresented: $showingPicker, selection: $pickerItem, matching: .images)
        .onChange(of: pickerItem) { item in
            guard let item else { return }
            Task {
                guard let data = try? await item.loadTransferable(type: Data.self) else {
                    model.status = "That photo could not be read."
                    return
                }
                guard let prepared = preparePhotoForUpload(imageData: data, originalName: nil) else {
                    model.status = "That photo could not be read."
                    return
                }
                pickedPhoto = prepared
                let mb = Double(prepared.data.count) / 1024 / 1024
                pickedInfo = "\(prepared.fileName) · \(String(format: "%.1f", mb)) MB"
            }
        }
    }

    private func photoTile(_ photo: ResolvedPhoto) -> some View {
        Button { selectedPhoto = photo } label: {
            ZStack {
                Rectangle()
                    .fill(Site.wash)
                    .aspectRatio(1, contentMode: .fit)
                AsyncImage(url: URL(string: photo.thumbUrl)) { phase in
                    switch phase {
                    case .success(let image):
                        image.resizable().scaledToFill()
                    case .failure:
                        Text("📷").font(.largeTitle)
                    case .empty:
                        ProgressView()
                    @unknown default:
                        Text("📷").font(.largeTitle)
                    }
                }
                .aspectRatio(1, contentMode: .fill)
                .clipped()
            }
            .cornerRadius(12)
        }
        .buttonStyle(.plain)
    }
}

private struct PhotoDetailSheet: View {
    let photo: ResolvedPhoto
    @ObservedObject var model: GalleryViewModel
    @Binding var makingSticker: Bool
    let onMakeSticker: (Bool) -> Void

    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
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

                    Text(photo.photo.name.isEmpty ? "Our memory" : photo.photo.name)
                        .font(.siteTitle3)
                        .foregroundColor(Site.navyHeading)
                    if !photo.photo.caption.isEmpty {
                        Text(photo.photo.caption).foregroundColor(Site.navyHeading)
                    }
                    Text("\(photo.photo.uploadedByName) · \(formatPhotoDate(photo.photo.uploadedAt)) · \(photo.photo.album.isEmpty ? "General" : photo.photo.album)")
                        .font(.subheadline)
                        .foregroundColor(Site.muted)

                    Divider()

                    Text("Make a sticker").font(.headline).foregroundColor(Site.navyHeading)
                    Text("Turn this photo into a sticker for the whiteboard and ball course.")
                        .font(.subheadline)
                        .foregroundColor(Site.muted)
                    HStack(spacing: 8) {
                        SiteButton(title: makingSticker ? "Saving…" : "✂️ Cut-out sticker", isEnabled: !makingSticker) {
                            onMakeSticker(true)
                        }
                        SiteButton(title: "Whole photo", isSecondary: true, isEnabled: !makingSticker) {
                            onMakeSticker(false)
                        }
                    }
                    StatusText(text: model.status)
                }
                .padding(16)
            }
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Close") { dismiss() }
                }
            }
        }
    }

    private func formatPhotoDate(_ iso: String) -> String {
        let parser = ISO8601DateFormatter()
        parser.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let date = parser.date(from: iso) ?? ISO8601DateFormatter().date(from: iso)
        guard let date else { return iso }
        let formatter = DateFormatter()
        formatter.calendar = perthCalendar()
        formatter.timeZone = perthTimeZone
        formatter.locale = Locale(identifier: "en_AU")
        formatter.dateFormat = "d MMM yyyy"
        return formatter.string(from: date)
    }
}
