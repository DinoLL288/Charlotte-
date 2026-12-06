import SwiftUI
import PhotosUI
import UniformTypeIdentifiers

// Video upload — assets/js/gallery-videos.js, done natively the way
// the Android app does it (VideoUploadScreen.kt): pick a video from
// this device, give it a title, and it uploads to our shared YouTube
// channel as Unlisted with a resumable upload, then lands on our
// video shelf. No WebView, no browser, no Google sign-in popup —
// the token comes from the server's stored connection, the same way
// photo uploads already work.
//
// Until the shared Google account carries the YouTube upload scope,
// this screen says so plainly instead of failing halfway through:
// it checks GET /api/google-auth's youtubeUpload flag first, and the
// minted token's scope is checked again before anything uploads.
// (Both are done now — PR #2 merged, account re-connected 2026-12-04
// — but the checks stay, so a revoked scope can never silently
// pretend to upload.)
private struct PickedVideoFile: Transferable {
    let url: URL
    let name: String

    static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(contentType: .movie) { picked in
            SentTransferredFile(picked.url)
        } importing: { received in
            let dest = FileManager.default.temporaryDirectory
                .appendingPathComponent("video-upload-\(UUID().uuidString)-\(received.file.lastPathComponent)")
            try FileManager.default.copyItem(at: received.file, to: dest)
            return PickedVideoFile(url: dest, name: received.file.lastPathComponent)
        }
    }
}

@MainActor
final class VideoUploadViewModel: ObservableObject {
    @Published var connected: Bool? = nil
    @Published var status: String? = nil
    @Published var title = ""
    @Published var description = ""
    @Published var album = "General"
    @Published var pickedName: String? = nil
    @Published var pickedSize: Int64 = 0
    @Published var pickedType = "video/mp4"
    @Published var pickedURL: URL? = nil
    @Published var uploadedFraction: Double? = nil
    @Published var uploading = false
    @Published var done = false
    @Published var channel: YoutubeChannel? = nil
    @Published var showChannelConfirm = false

    private var pendingToken: String? = nil

    func checkConnected() async {
        connected = nil
        do {
            connected = try await youtubeUploadConnected()
            if connected == false {
                status = nil
            }
        } catch {
            connected = false
            status = error.localizedDescription
        }
    }

    /// Copy a picked video out of the Photos picker's temporary file
    /// into our own temp file (the picker's copy can disappear), and
    /// prefill the title from the file name like the site does.
    func pick(item: PhotosPickerItem) async {
        do {
            guard let picked = try await item.loadTransferable(type: PickedVideoFile.self) else {
                status = "That video could not be read."
                return
            }
            let dest = picked.url
            let ext = dest.pathExtension.isEmpty ? "mp4" : dest.pathExtension
            let values = try? dest.resourceValues(forKeys: [URLResourceKey.fileSizeKey])
            let size = Int64(values?.fileSize ?? 0)
            pickedURL = dest
            pickedName = picked.name
            pickedSize = size
            pickedType = UTType(filenameExtension: ext)?.preferredMIMEType ?? "video/mp4"
            if title.isEmpty, let name = pickedName {
                title = videoTitleFromFileName(name)
            }
            status = nil
            done = false
        } catch {
            status = "Could not read that video: \(error.localizedDescription)"
        }
    }

    func startUpload() async {
        guard let fileURL = pickedURL else {
            status = "Choose a video file first."
            return
        }
        guard pickedSize > 0 else {
            status = "Choose a video file first."
            return
        }
        guard !title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            status = "Give the video a title first."
            return
        }
        uploading = true
        done = false
        uploadedFraction = 0
        status = "Getting our YouTube connection…"
        do {
            let token = try await mintYoutubeToken()
            let found = try await youtubeChannel(accessToken: token.accessToken)
            channel = found
            pendingToken = token.accessToken
            if isExpectedYoutubeChannel(found.handle) {
                await runUpload(accessToken: token.accessToken)
            } else {
                // Not our shared channel: ask first, like the website does.
                uploading = false
                uploadedFraction = nil
                showChannelConfirm = true
            }
        } catch {
            uploading = false
            uploadedFraction = nil
            status = error.localizedDescription
        }
    }

    /// Run the upload after the channel was confirmed (or was already
    /// our shared one). Called from the confirm dialog too.
    func confirmChannelAndUpload() async {
        guard let token = pendingToken else { return }
        await runUpload(accessToken: token)
    }

    private func runUpload(accessToken: String) async {
        guard let fileURL = pickedURL else {
            uploading = false
            status = "Choose a video file first."
            return
        }
        uploading = true
        done = false
        uploadedFraction = 0
        status = "Starting an Unlisted upload…"
        do {
            _ = try await uploadVideoToYoutube(
                accessToken: accessToken,
                fileURL: fileURL,
                contentType: pickedType,
                title: title.trimmingCharacters(in: .whitespacesAndNewlines),
                description: description.trimmingCharacters(in: .whitespacesAndNewlines),
                album: album.trimmingCharacters(in: .whitespacesAndNewlines),
                onProgress: { [weak self] fraction in
                    Task { @MainActor in self?.uploadedFraction = fraction }
                }
            )
            uploading = false
            uploadedFraction = nil
            done = true
            status = "Uploaded as Unlisted and added to our gallery ✨"
            pickedURL = nil
            pickedName = nil
            title = ""
            description = ""
        } catch {
            uploading = false
            uploadedFraction = nil
            status = error.localizedDescription
        }
    }
}

struct VideoUploadView: View {
    @StateObject private var model = VideoUploadViewModel()
    @State private var showingPicker = false
    @State private var pickerItem: PhotosPickerItem? = nil

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                SiteHero(
                    eyebrow: "Our video shelf",
                    title: "Upload a video",
                    subtitle: "Pick a video from this device and it goes up to our shared YouTube channel as Unlisted, then lands on our video shelf."
                )

                VStack(alignment: .leading, spacing: 16) {
                    switch model.connected {
                    case nil:
                        ProgressView("Checking our YouTube connection…")
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 24)
                    case false:
                        SiteCard {
                            VStack(alignment: .leading, spacing: 10) {
                                Text("Video upload isn't connected yet.")
                                    .font(.headline)
                                    .foregroundColor(Site.navyHeading)
                                Text("The website change that asks Google for the YouTube upload permission has to be merged first, and then our shared Google account needs connecting again on the website (Gallery → Connect our shared Google Photos). After that, this screen will let you upload straight from your phone.")
                                    .font(.subheadline)
                                    .foregroundColor(Site.muted)
                                if let status = model.status {
                                    Text(status)
                                        .font(.subheadline)
                                        .foregroundColor(Site.muted)
                                }
                                SiteButton(title: "Check again") {
                                    Task { await model.checkConnected() }
                                }
                            }
                        }
                    case true:
                        SiteCard {
                            VStack(alignment: .leading, spacing: 12) {
                                Text("Upload to our shared YouTube channel as Unlisted, and it will show up on our video shelf.")
                                    .font(.subheadline)
                                    .foregroundColor(Site.muted)
                                SiteButton(title: model.pickedName == nil ? "Choose a video" : "Choose a different video", isEnabled: !model.uploading) {
                                    pickerItem = nil
                                    showingPicker = true
                                }
                                if let name = model.pickedName {
                                    Text("\(name) · \(String(format: "%.1f", Double(model.pickedSize) / 1024 / 1024)) MB")
                                        .font(.subheadline)
                                        .foregroundColor(Site.navyHeading)
                                }
                                TextField("Title", text: $model.title)
                                    .textFieldStyle(.roundedBorder)
                                    .disabled(model.uploading)
                                TextField("Description (optional)", text: $model.description, axis: .vertical)
                                    .textFieldStyle(.roundedBorder)
                                    .disabled(model.uploading)
                                TextField("Album", text: $model.album)
                                    .textFieldStyle(.roundedBorder)
                                    .disabled(model.uploading)
                                if let fraction = model.uploadedFraction {
                                    ProgressView(value: fraction)
                                        .tint(Site.blue)
                                    Text("Uploading… \(Int(fraction * 100))%")
                                        .font(.caption)
                                        .foregroundColor(Site.muted)
                                }
                                if let channel = model.channel, model.uploading || model.done {
                                    Text("Google channel: \(channel.title)\(channel.handle.isEmpty ? "" : " · \(channel.handle)")")
                                        .font(.caption)
                                        .foregroundColor(Site.muted)
                                }
                                SiteButton(title: model.uploading ? "Uploading…" : "Upload as Unlisted", isEnabled: model.pickedURL != nil && !model.uploading) {
                                    Task { await model.startUpload() }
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
        .photosPicker(isPresented: $showingPicker, selection: $pickerItem, matching: .videos)
        .onChange(of: pickerItem) { item in
            guard let item else { return }
            Task { await model.pick(item: item) }
        }
        .alert("Upload to this channel?", isPresented: $model.showChannelConfirm) {
            Button("Upload it") {
                Task { await model.confirmChannelAndUpload() }
            }
            Button("Cancel", role: .cancel) {
                model.status = "Upload cancelled."
            }
        } message: {
            if let channel = model.channel {
                Text("Upload this as an unlisted video to \(channel.title)\(channel.handle.isEmpty ? "" : " (\(channel.handle))")?\n\nThis may not be the shared @secretdino.ll27 channel.")
            }
        }
        .task { await model.checkConnected() }
    }
}
