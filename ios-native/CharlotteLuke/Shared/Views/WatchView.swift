import SwiftUI
#if os(iOS)
import UIKit
#elseif os(macOS)
import AppKit
#endif

// Watch together — watch-together.html: a shared queue of videos and
// one shared now-playing state. There is no embedded player here:
// Google killed the Android Player API in May 2023, so — like the
// Android app — the video opens in the YouTube app at the shared sync
// position, and the play/pause press is broadcast to the shared
// now-playing state so the other phone can follow along.

@MainActor
final class WatchViewModel: ObservableObject {
    @Published var queue: [WatchVideo] = []
    @Published var nowPlaying: WatchNowPlaying? = nil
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
        await refresh()
    }

    /// Silent refresh for the poll loop — never flashes the spinner.
    func refresh() async {
        do {
            let response = try await api.watchQueue()
            queue = response.queue
            nowPlaying = response.nowPlaying
            error = nil
        } catch {
            if queue.isEmpty {
                self.error = "Could not load the watch queue."
            }
        }
    }

    func add(videoId: String) async -> Bool {
        do {
            let response = try await api.addWatchVideo(videoId: videoId, addedBy: user)
            if response.duplicate {
                status = "That video is already in the queue."
            } else {
                queue = response.queue
                nowPlaying = response.nowPlaying
                status = "Added to the queue ▶️"
            }
            return true
        } catch {
            status = "Could not add that video."
            return false
        }
    }

    func setWatched(_ video: WatchVideo, watched: Bool) async {
        do {
            let response = try await api.setWatchWatched(id: video.id, watched: watched)
            queue = response.queue
            nowPlaying = response.nowPlaying
        } catch {
            status = "Could not update that video."
        }
    }

    func remove(_ video: WatchVideo) async {
        do {
            let response = try await api.removeWatchVideo(id: video.id)
            queue = response.queue
            nowPlaying = response.nowPlaying
            status = "Removed from the queue."
        } catch {
            status = "Could not remove that video."
        }
    }

    /// Broadcast "I pressed play" and open the YouTube app at the
    /// shared sync position. A different video starts at 0:00; the
    /// same video resumes where the shared state says it is.
    func play(_ video: WatchVideo) async {
        let position: Double
        if let nowPlaying, nowPlaying.videoId == video.videoId {
            position = watchSyncPosition(nowPlaying: NowPlayingState(
                videoId: nowPlaying.videoId, state: nowPlaying.state,
                position: nowPlaying.position, updatedAt: nowPlaying.updatedAt
            )) ?? nowPlaying.position
        } else {
            position = 0
        }
        do {
            let response = try await api.playWatchVideo(videoId: video.videoId, state: "playing", position: position, updatedBy: user)
            queue = response.queue
            nowPlaying = response.nowPlaying
        } catch {
            status = "Could not tell the other phone — opening it anyway."
        }
        openYouTube(videoId: video.videoId, position: position)
    }

    func stop() async {
        do {
            let response = try await api.stopWatch()
            queue = response.queue
            nowPlaying = response.nowPlaying
            status = "Stopped watching together."
        } catch {
            status = "Could not stop the shared player."
        }
    }

    /// The shared position for a video, right now: the stored position
    /// plus the time since it was written, when it is playing.
    func syncPositionFor(_ videoId: String) -> Double {
        guard let nowPlaying, nowPlaying.videoId == videoId else { return 0 }
        return watchSyncPosition(nowPlaying: NowPlayingState(
            videoId: nowPlaying.videoId, state: nowPlaying.state,
            position: nowPlaying.position, updatedAt: nowPlaying.updatedAt
        )) ?? nowPlaying.position
    }
}

/// Open a video in the YouTube app at a position (the `t` parameter),
/// falling back to the web watch URL when the app is not installed.
func openYouTube(videoId: String, position: Double) {
    let webURL = URL(string: watchUrlAt(videoId: videoId, positionSeconds: position))!
#if os(iOS)
    if let appURL = watchAppUrl(videoId: videoId, positionSeconds: position),
       UIApplication.shared.canOpenURL(appURL) {
        UIApplication.shared.open(appURL)
        return
    }
    UIApplication.shared.open(webURL)
#elseif os(macOS)
    NSWorkspace.shared.open(webURL)
#endif
}

@MainActor
struct WatchView: View {
    @EnvironmentObject private var appState: AppState
    @StateObject private var model: WatchViewModel

    @State private var newVideoText = ""
    @State private var polling = false

    init(user: String) {
        _model = StateObject(wrappedValue: WatchViewModel(user: user))
    }

    private var user: String { appState.user ?? "Luke" }

    private var isPlaying: Bool {
        model.nowPlaying?.state == "playing" && !(model.nowPlaying?.videoId.isEmpty ?? true)
    }

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                SiteHero(
                    eyebrow: "Press play together",
                    title: "Watch together",
                    subtitle: "A shared queue — press play and it opens in the YouTube app at the same spot for both of us."
                )

                VStack(alignment: .leading, spacing: 16) {
                    if let nowPlaying = model.nowPlaying, !nowPlaying.videoId.isEmpty {
                        SiteCard {
                            VStack(alignment: .leading, spacing: 8) {
                                HStack {
                                    Text(nowPlaying.state == "playing" ? "▶️ Now playing" : "⏸️ Paused")
                                        .font(.headline)
                                        .foregroundColor(Site.navyHeading)
                                    Spacer()
                                    Text("by \(nowPlaying.updatedBy.isEmpty ? "one of us" : nowPlaying.updatedBy)")
                                        .font(.caption)
                                        .foregroundColor(Site.muted)
                                }
                                Text("At \(formatPosition(model.syncPositionFor(nowPlaying.videoId)))")
                                    .font(.subheadline)
                                    .foregroundColor(Site.muted)
                                HStack(spacing: 8) {
                                    SiteButton(title: "Open in YouTube ▶️") {
                                        openYouTube(videoId: nowPlaying.videoId, position: model.syncPositionFor(nowPlaying.videoId))
                                    }
                                    SiteButton(title: "Stop", isSecondary: true) {
                                        Task { await model.stop() }
                                    }
                                }
                            }
                        }
                    }

                    SiteSectionTitle(text: "Add a video")
                    HStack(spacing: 8) {
                        TextField("Paste a YouTube link or video id…", text: $newVideoText)
                            .textFieldStyle(.roundedBorder)
                            .autocapitalization(.none)
                        SiteButton(title: "Add") {
                            guard let videoId = parseYouTubeId(newVideoText) else {
                                model.status = "That doesn't look like a YouTube link."
                                return
                            }
                            let id = videoId
                            Task {
                                if await model.add(videoId: id) {
                                    newVideoText = ""
                                }
                            }
                        }
                        .disabled(newVideoText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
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
                    } else if model.queue.isEmpty {
                        SiteCard {
                            Text("Nothing in the queue yet — add the first video.")
                                .foregroundColor(Site.muted)
                        }
                    } else {
                        SiteSectionTitle(text: "Queue (\(model.queue.count))")
                        ForEach(model.queue) { video in
                            SiteCard {
                                HStack(spacing: 12) {
                                    AsyncImage(url: URL(string: watchThumbnailUrl(video.videoId))) { phase in
                                        switch phase {
                                        case .success(let image):
                                            image.resizable().scaledToFill()
                                        default:
                                            Rectangle().fill(Site.wash)
                                        }
                                    }
                                    .frame(width: 96, height: 54)
                                    .clipped()
                                    .cornerRadius(8)
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(video.title.isEmpty ? "YouTube video" : video.title)
                                            .font(.headline)
                                            .foregroundColor(Site.navyHeading)
                                            .lineLimit(2)
                                        Text("Added by \(video.addedBy.isEmpty ? "one of us" : video.addedBy)")
                                            .font(.caption)
                                            .foregroundColor(Site.muted)
                                        if video.watched {
                                            Text("✓ Watched")
                                                .font(.caption)
                                                .foregroundColor(Site.blue)
                                        }
                                    }
                                    Spacer()
                                    VStack(spacing: 6) {
                                        SiteButton(title: "Play ▶️") {
                                            Task { await model.play(video) }
                                        }
                                        Button(video.watched ? "Unwatch" : "Watched") {
                                            Task { await model.setWatched(video, watched: !video.watched) }
                                        }
                                        .font(.caption)
                                        Button("Remove") {
                                            Task { await model.remove(video) }
                                        }
                                        .font(.caption)
                                        .foregroundColor(Color(red: 0xA1 / 255, green: 0x44 / 255, blue: 0x3A / 255))
                                    }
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
        .task {
            await model.load()
            // Poll the shared state while the screen is open: fast
            // while something is playing, slower when it is not.
            polling = true
            while polling && !Task.isCancelled {
                let delayMs = watchPollDelayMs(isPlaying: isPlaying, hasVideo: !(model.nowPlaying?.videoId.isEmpty ?? true))
                try? await Task.sleep(nanoseconds: UInt64(delayMs) * 1_000_000)
                guard !Task.isCancelled else { break }
                await model.refresh()
            }
        }
        .onDisappear {
            polling = false
        }
        .refreshable { await model.refresh() }
    }

    private func formatPosition(_ seconds: Double) -> String {
        let total = Int(seconds)
        let minutes = total / 60
        let secs = total % 60
        return String(format: "%d:%02d", minutes, secs)
    }
}
