import Foundation

// The question-night live room (question-night.html connectRoom), kept
// open with URLSessionWebSocketTask — no WebView anywhere.
// The website holds a WebSocket to /api/question-room for the day's
// session: the server sends {type: "state", online, ready, open} and
// {type: "refresh"}; the client sends {type: "ready", ready} and pings.
// The questions only open when both are online and ready — that state
// cannot be polled, so the native app keeps the same socket open.
//
// The same socket is the live channel for the mood tracker and the
// bathroom tracker, exactly like the site (mood.html and bathroom.js
// each open their own socket):
// - Mood joins room [MOOD_ROOM_SESSION_DATE] ("2000-01-07") and reloads
//   on {type: "refresh"}. The worker sends that refresh to every
//   connected socket whenever a mood is saved or deleted
//   (question-room-worker/index.js broadcastRefresh), so the other
//   person's new mood arrives without a manual refresh.
// - Bathroom joins room [BATHROOM_ROOM_SESSION_DATE] ("2000-01-01") and
//   reloads on {type: "bathroom", status, stats, event}. The worker sends
//   that to every connected socket whenever a check-in or history entry
//   is saved (broadcastBathroom). Adding or removing a custom mood does
//   not broadcast, on the site or here — customs are reloaded with the
//   next refresh instead.
// The "state" messages these dummy rooms get are ignored by the mood
// and bathroom screens (pass a no-op onState); only question night
// uses presence. (Port of the Android app's QuestionRoomSocket.kt.)

// The dummy room dates the site uses for its always-on sockets
// (mood.html and bathroom.js). The worker broadcasts refresh /
// bathroom messages to every socket regardless of room, so these
// dates only label the connection, like on the site.
let moodRoomSessionDate = "2000-01-07"
let bathroomRoomSessionDate = "2000-01-01"

/// One live-room connection. Reconnects on its own after a drop (with a
/// short back-off), pings every 30 seconds, and reports status text the
/// screens can show, like the Android app.
@MainActor
final class QuestionRoomSocket: ObservableObject {
    @Published private(set) var status: String = "Connecting to our shared room…"
    @Published private(set) var isConnected: Bool = false

    private let sessionStore: SessionStore
    private let onState: (([String], [String: Bool], Bool) -> Void)?
    private let onRefresh: (() -> Void)?
    private let onBathroom: (([String: Any]) -> Void)?

    private var task: URLSessionWebSocketTask?
    private var session: URLSession?
    private var user = ""
    private var sessionDate = ""
    private var closed = true
    private var reconnectAttempts = 0
    private var reconnectWork: Task<Void, Never>?
    private var pingWork: Task<Void, Never>?

    init(
        sessionStore: SessionStore = .shared,
        onState: (([String], [String: Bool], Bool) -> Void)? = nil,
        onRefresh: (() -> Void)? = nil,
        onBathroom: (([String: Any]) -> Void)? = nil
    ) {
        self.sessionStore = sessionStore
        self.onState = onState
        self.onRefresh = onRefresh
        self.onBathroom = onBathroom
    }

    func connect(user: String, sessionDate: String) {
        self.user = user
        self.sessionDate = sessionDate
        closed = false
        reconnectAttempts = 0
        openSocket()
    }

    private func openSocket() {
        guard !closed else { return }
        var components = URLComponents(string: "wss://charlotte-3ts.pages.dev/api/question-room")!
        components.queryItems = [
            URLQueryItem(name: "user", value: user),
            URLQueryItem(name: "sessionDate", value: sessionDate),
        ]
        var request = URLRequest(url: components.url!)
        request.setValue(siteOrigin, forHTTPHeaderField: "Origin")
        if let token = sessionStore.gallerySession, !token.isEmpty {
            request.setValue("gallery_session=\(token)", forHTTPHeaderField: "Cookie")
        }
        status = "Connecting to our shared room…"
        let session = URLSession(configuration: .default)
        self.session = session
        let task = session.webSocketTask(with: request)
        self.task = task
        task.resume()
        listen()
        startPinging()
    }

    private func listen() {
        task?.receive { [weak self] result in
            guard let self else { return }
            Task { @MainActor in
                switch result {
                case .success(let message):
                    // URLSessionWebSocketTask has no onOpen callback, so
                    // the first message that arrives marks us live.
                    self.isConnected = true
                    self.status = "Live room connected."
                    switch message {
                    case .string(let text):
                        self.handle(text)
                    case .data(let data):
                        if let text = String(data: data, encoding: .utf8) { self.handle(text) }
                    @unknown default:
                        break
                    }
                    if !self.closed { self.listen() }
                case .failure:
                    self.noteDisconnected()
                }
            }
        }
    }

    private func handle(_ text: String) {
        guard let data = text.data(using: .utf8),
              let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return }
        switch liveMessageType(json) {
        case "state":
            let (online, ready, open) = parseRoomState(json)
            onState?(online, ready, open)
        case "refresh":
            onRefresh?()
        case "bathroom":
            onBathroom?(json)
        default:
            break
        }
    }

    private func noteDisconnected() {
        guard !closed else { return }
        isConnected = false
        status = "Room disconnected. Reconnecting…"
        scheduleReconnect()
    }

    private func scheduleReconnect() {
        reconnectWork?.cancel()
        reconnectAttempts += 1
        // 2s, then 5s, then 10s, capped — the room is a nicety, not a spin loop.
        let delay: UInt64 = [2, 5, 10][min(reconnectAttempts - 1, 2)] * 1_000_000_000
        reconnectWork = Task { [weak self] in
            try? await Task.sleep(nanoseconds: delay)
            guard let self, !Task.isCancelled, !self.closed else { return }
            await MainActor.run { self.openSocket() }
        }
    }

    private func startPinging() {
        pingWork?.cancel()
        pingWork = Task { [weak self] in
            while let self, !Task.isCancelled, !self.closed {
                try? await Task.sleep(nanoseconds: 30 * 1_000_000_000)
                guard !Task.isCancelled, !self.closed else { return }
                await MainActor.run { self.sendPing() }
            }
        }
    }

    /// The status is set live on the first message; until then the
    /// screens show "Connecting…", which is honest.
    func sendReady(_ ready: Bool) {
        send(["type": "ready", "ready": ready])
    }

    func sendPing() {
        send(["type": "ping"])
    }

    func sendRefresh() {
        send(["type": "refresh"])
    }

    private func send(_ json: [String: Any]) {
        guard let data = try? JSONSerialization.data(withJSONObject: json),
              let text = String(data: data, encoding: .utf8) else { return }
        task?.send(.string(text)) { [weak self] error in
            if error != nil {
                Task { @MainActor in self?.noteDisconnected() }
            }
        }
    }

    func close() {
        closed = true
        reconnectWork?.cancel()
        pingWork?.cancel()
        task?.cancel(with: .goingAway, reason: nil)
        task = nil
        session?.invalidateAndCancel()
        session = nil
        isConnected = false
    }
}
