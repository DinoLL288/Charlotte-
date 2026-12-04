import Foundation

// API client for https://charlotte-3ts.pages.dev
// Mirrors the Android app's Api.kt / Repository.kt and the website's own
// fetch calls: every request sends the Origin header, and the
// gallery_session cookie is sent by hand (URLSession cookie handling is
// off, so nothing leaks into a shared cookie jar).

enum ApiError: LocalizedError {
    case notSignedIn
    case server(String)
    case badResponse
    case offline(Error)

    var errorDescription: String? {
        switch self {
        case .notSignedIn: return "Sign in first."
        case .server(let message): return message
        case .badResponse: return "The site answered in a way I didn't understand."
        case .offline(let underlying): return underlying.localizedDescription
        }
    }
}

let siteBaseURL = URL(string: "https://charlotte-3ts.pages.dev")!
let siteOrigin = "https://charlotte-3ts.pages.dev"

final class ApiClient {
    static let shared = ApiClient()

    private let sessionStore: SessionStore
    private let session: URLSession

    init(sessionStore: SessionStore = .shared) {
        self.sessionStore = sessionStore
        let config = URLSessionConfiguration.default
        // We manage the gallery_session cookie ourselves, exactly like
        // the Android app's AuthInterceptor — no shared cookie storage.
        config.httpCookieStorage = nil
        config.httpCookieAcceptPolicy = .never
        config.httpShouldSetCookies = false
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        self.session = URLSession(configuration: config)
    }

    // MARK: - Raw requests

    private func request(path: String, method: String = "GET", body: Data? = nil) -> URLRequest {
        // URL(string:relativeTo:) — not appendingPathComponent, which
        // would percent-encode the "?" in "api/question-room?view=mood".
        var request = URLRequest(url: URL(string: path, relativeTo: siteBaseURL)!)
        request.httpMethod = method
        request.setValue(siteOrigin, forHTTPHeaderField: "Origin")
        if let token = sessionStore.gallerySession, !token.isEmpty {
            request.setValue("gallery_session=\(token)", forHTTPHeaderField: "Cookie")
        }
        if let body {
            request.httpBody = body
            request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        }
        return request
    }

    private func decode<T: Decodable>(_ type: T.Type, from data: Data) throws -> T {
        let decoder = JSONDecoder()
        return try decoder.decode(type, from: data)
    }

    /// GET that decodes JSON. Throws ApiError.server when the body carries
    /// an `error` field, like the website's own error handling.
    func get<T: Decodable>(_ path: String) async throws -> T {
        do {
            let (data, response) = try await session.data(for: request(path: path))
            try check(response: response, data: data)
            return try decode(T.self, from: data)
        } catch let error as ApiError {
            throw error
        } catch {
            throw wrap(error)
        }
    }

    /// GET that returns the raw JSON object (for the flexible question-room
    /// shapes, where the same endpoint answers in several shapes).
    func getJSON(_ path: String) async throws -> [String: Any] {
        do {
            let (data, response) = try await session.data(for: request(path: path))
            try check(response: response, data: data)
            guard let json = try JSONSerialization.jsonObject(with: data) as? [String: Any] else {
                throw ApiError.badResponse
            }
            return json
        } catch let error as ApiError {
            throw error
        } catch {
            throw wrap(error)
        }
    }

    /// POST with a JSON body, decoded. Returns the HTTP response too, so
    /// login can read the Set-Cookie header.
    func post<T: Decodable>(_ path: String, body: [String: Any]) async throws -> (value: T, response: HTTPURLResponse) {
        let data = try JSONSerialization.data(withJSONObject: body)
        do {
            let (responseData, response) = try await session.data(for: request(path: path, method: "POST", body: data))
            guard let http = response as? HTTPURLResponse else { throw ApiError.badResponse }
            try check(response: response, data: responseData)
            return (try decode(T.self, from: responseData), http)
        } catch let error as ApiError {
            throw error
        } catch {
            throw wrap(error)
        }
    }

    /// POST with a JSON body, raw JSON object back (question-room actions).
    func postJSON(_ path: String, body: [String: Any]) async throws -> [String: Any] {
        let data = try JSONSerialization.data(withJSONObject: body)
        do {
            let (responseData, response) = try await session.data(for: request(path: path, method: "POST", body: data))
            try check(response: response, data: responseData)
            guard let json = try JSONSerialization.jsonObject(with: responseData) as? [String: Any] else {
                throw ApiError.badResponse
            }
            return json
        } catch let error as ApiError {
            throw error
        } catch {
            throw wrap(error)
        }
    }

    private func check(response: URLResponse, data: Data) throws {
        guard let http = response as? HTTPURLResponse else { throw ApiError.badResponse }
        guard (200..<300).contains(http.statusCode) else {
            let message = (try? JSONSerialization.jsonObject(with: data) as? [String: Any])
                .flatMap { $0["error"] as? String }
                ?? "The site said no (\(http.statusCode))."
            throw ApiError.server(message)
        }
    }

    private func wrap(_ error: Error) -> ApiError {
        if let urlError = error as? URLError,
           [.notConnectedToInternet, .networkConnectionLost, .timedOut, .cannotFindHost, .cannotConnectToHost].contains(urlError.code) {
            return .offline(error)
        }
        // Anything else answered or failed locally (a decode error, a
        // bad URL): it is NOT "offline". Calling it offline would make
        // the offline queue swallow a write the server would reject,
        // and replay it forever instead of dropping it.
        if let apiError = error as? ApiError {
            return apiError
        }
        return .server(error.localizedDescription)
    }

    // MARK: - Auth (functions/api/auth/*.js, login.html)

    /// Sign in exactly like the website does; saves the session cookie.
    /// The server only knows two users, Luke and Charlotte.
    func login(user: String, password: String) async throws -> String {
        let (body, http): (LoginResponse, HTTPURLResponse) = try await post(
            "api/auth/login", body: ["user": user, "password": password])
        guard body.ok else {
            throw ApiError.server(body.error ?? "Wrong username or password.")
        }
        guard let token = cookieValue(named: "gallery_session", in: http),
              !token.isEmpty else {
            throw ApiError.server("Signed in, but no session came back. Try again.")
        }
        sessionStore.user = body.user.isEmpty ? user : body.user
        sessionStore.gallerySession = token
        return sessionStore.user ?? user
    }

    /// GET /api/auth/session — is the stored session still good?
    func refreshSession() async -> Bool {
        do {
            let session: SessionResponse = try await get("api/auth/session")
            return !(session.user ?? "").isEmpty
        } catch {
            return false
        }
    }

    func logout() async {
        _ = try? await postJSON("api/auth/logout", body: [:])
        sessionStore.clear()
    }

    /// Pull `name=value` out of a Set-Cookie header. URLSession hands the
    /// headers back as a dictionary; there is only ever one Set-Cookie
    /// here (gallery_session), so a plain scan is enough.
    func cookieValue(named name: String, in response: HTTPURLResponse) -> String? {
        for (key, value) in response.allHeaderFields {
            guard let key = key as? String, key.lowercased() == "set-cookie",
                  let value = value as? String else { continue }
            // A header can carry several cookies separated by commas only
            // when none of the values contain a comma — ours never does,
            // and the value itself is cut at the first ';' either way.
            for part in value.split(separator: ",") {
                let trimmed = part.trimmingCharacters(in: .whitespaces)
                if trimmed.hasPrefix("\(name)=") {
                    return String(trimmed.dropFirst(name.count + 1)).split(separator: ";").first.map(String.init)
                }
            }
        }
        return nil
    }

    // MARK: - Moods (question-room-worker, mood.html)

    /// GET /api/question-room?view=mood&user=… — the whole household's
    /// entries, normalised to person -> date -> entries.
    func moodEntries(user: String) async throws -> [String: [String: [MoodEntry]]] {
        let json = try await getJSON("api/question-room?view=mood&user=\(user)")
        return normalizeMoodData(json)
    }

    /// POST {action: "mood", user, date, mood, intensity, note}.
    /// Answers with the fresh entries, like the website's save handler.
    func saveMood(user: String, date: String, mood: String, intensity: Int, note: String) async throws -> [String: [String: [MoodEntry]]] {
        let json = try await postJSON("api/question-room", body: [
            "action": "mood", "user": user, "date": date,
            "mood": mood, "intensity": intensity, "note": note,
        ])
        return normalizeMoodData(json)
    }

    /// POST {action: "mood-delete", user, date, id}.
    func deleteMood(user: String, date: String, id: String) async throws -> [String: [String: [MoodEntry]]] {
        let json = try await postJSON("api/question-room", body: [
            "action": "mood-delete", "user": user, "date": date, "id": id,
        ])
        return normalizeMoodData(json)
    }

    /// GET /api/custom-moods — the shared custom emotions.
    func customMoods() async throws -> [CustomMood] {
        let response: CustomMoodsResponse = try await get("api/custom-moods")
        return response.moods
    }

    /// POST {action: "add", user, mood: {emoji, name}} — adding a custom
    /// emotion from the app comes in a later batch; the call is here so
    /// the data layer is already complete.
    func addCustomMood(emoji: String, name: String, user: String) async throws -> [CustomMood] {
        let response: CustomMoodsResponse = try await post(
            "api/custom-moods",
            body: ["action": "add", "user": user, "mood": ["emoji": emoji, "name": name]]
        ).value
        return response.moods
    }

    // MARK: - Bathroom (question-room-worker getBathroomData)

    /// GET /api/question-room?view=bathroom — {status, events, stats}.
    func bathroom() async throws -> BathroomResponse {
        try await get("api/question-room?view=bathroom")
    }

    /// POST {action: "bathroom", user, active} flips one person's
    /// check-in. The worker answers the flip with the updated state
    /// and/or the new event; like the calendar, the app refetches after
    /// a write so what it shows is always the server's record.
    func flipBathroom(user: String, active: Bool) async throws -> BathroomResponse {
        let json = try await postJSON("api/question-room", body: [
            "action": "bathroom", "user": user, "active": active,
        ])
        if let error = json["error"] as? String {
            throw ApiError.server(error)
        }
        return try await bathroom()
    }

    // MARK: - Hub

    /// GET /api/trackers — latest mood per person (and bathroom state)
    /// for the hub's "Latest moods" panel.
    func trackers() async throws -> TrackersResponse {
        try await get("api/trackers")
    }

    // MARK: - Calendar (functions/api/calendar.js)

    /// GET /api/calendar — {events: {date: [event]}, sha}.
    func calendar() async throws -> CalendarResponse {
        try await get("api/calendar")
    }

    /// A calendar write, then a fresh read — like the Android app and
    /// the website, the app shows the server's record after a write.
    private func calendarWrite(_ body: [String: Any]) async throws -> CalendarResponse {
        let _: CalendarActionResponse = try await post("api/calendar", body: body).value
        return try await calendar()
    }

    /// The event object the website sends in a calendar add/update
    /// (calendar.html save handler): title, start/end times as "HH:MM",
    /// details in `time`, who it is for, author, and an optional repeat
    /// spec ({frequency, until, interval}) that the server expands.
    static func calendarEventBody(
        title: String, startTime: String, endTime: String, details: String,
        forPerson: String, author: String, repeatBody: [String: Any]? = nil
    ) -> [String: Any] {
        var event: [String: Any] = [
            "title": title,
            "startTime": startTime,
            "endTime": endTime,
            "time": details,
            "for": forPerson,
            "author": author,
        ]
        if let repeatBody { event["repeat"] = repeatBody }
        return event
    }

    /// Repeat spec for an add: {frequency, until, interval?}.
    static func calendarRepeatBody(frequency: String, until: String, interval: Int? = nil) -> [String: Any] {
        var body: [String: Any] = ["frequency": frequency, "until": until]
        if let interval { body["interval"] = interval }
        return body
    }

    /// POST {action: "add", date, event}.
    func addCalendarEvent(dateKey: String, event: [String: Any]) async throws -> CalendarResponse {
        try await calendarWrite(["action": "add", "date": dateKey, "event": event])
    }

    /// POST {action: "update", date, id, index, event, newDate?}.
    /// newDate moves the event to another day — that is also how a
    /// drag-to-move lands.
    func updateCalendarEvent(
        dateKey: String, index: Int, id: String?,
        newDateKey: String, event: [String: Any]
    ) async throws -> CalendarResponse {
        var body: [String: Any] = [
            "action": "update", "date": dateKey, "index": index, "event": event,
        ]
        if let id { body["id"] = id }
        if newDateKey != dateKey { body["newDate"] = newDateKey }
        return try await calendarWrite(body)
    }

    /// POST {action: "delete", date, id, index}.
    func deleteCalendarEvent(dateKey: String, index: Int, id: String?) async throws -> CalendarResponse {
        var body: [String: Any] = ["action": "delete", "date": dateKey, "index": index]
        if let id { body["id"] = id }
        return try await calendarWrite(body)
    }

    /// POST /api/calendar-sync {action: "get"|"rotate"} — the private,
    /// tokenised .ics feed link (and its webcal: twin). Rotating kills
    /// the old link. There is no Google/Apple API sync: the feed link
    /// is the cloud route, and the app's own device-calendar copy is
    /// the other one (see CalendarSync).
    func calendarFeedLink(rotate: Bool = false) async throws -> CalendarFeedLinkResponse {
        let response: CalendarFeedLinkResponse = try await post(
            "api/calendar-sync", body: ["action": rotate ? "rotate" : "get"]
        ).value
        if !response.ok, let error = response.error {
            throw ApiError.server(error)
        }
        return response
    }

    /// GET /api/apart — quiet-day ranges (used by the device-calendar
    /// sync so the copied calendar matches the feed).
    func apart() async throws -> ApartResponse {
        try await get("api/apart")
    }

    // MARK: - Plant (functions/api/plant.js)

    /// GET /api/plant — the whole plant state.
    func plant() async throws -> PlantResponse {
        try await get("api/plant")
    }

    /// POST {action: "water", user} — once per person per Perth day;
    /// the server answers 400 when they already watered today.
    func waterPlant(user: String) async throws -> PlantResponse {
        try await post("api/plant", body: ["action": "water", "user": user]).value
    }

    /// POST {action: "rename", user, name} — up to 30 characters.
    func renamePlant(name: String, user: String) async throws -> PlantResponse {
        try await post("api/plant", body: ["action": "rename", "user": user, "name": name]).value
    }

    // MARK: - Gallery (functions/api/gallery.js, functions/api/google-auth.js)

    /// GET /api/gallery — the raw list (photos + folders) without
    /// resolving Google URLs. The screen shows this list first and
    /// resolves the slow Google URLs in the background, like the site.
    func gallery(folder: String? = nil) async throws -> GalleryResponse {
        if let folder, !folder.isEmpty,
           let encoded = folder.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) {
            return try await get("api/gallery?folder=\(encoded)")
        }
        return try await get("api/gallery")
    }

    /// GET /api/google-auth — is the shared Google Photos account
    /// connected on the server? Only this answer counts.
    func googleAuthStatus() async throws -> GoogleAuthStatus {
        try await get("api/google-auth")
    }

    /// POST /api/google-auth {action: "token"} — a short-lived token
    /// for reading Google Photos.
    func googleToken() async throws -> GoogleTokenResponse {
        let response: GoogleTokenResponse = try await post(
            "api/google-auth", body: ["action": "token"]
        ).value
        if response.accessToken.isEmpty {
            throw ApiError.server(response.error ?? "Google Photos is not connected.")
        }
        return response
    }

    /// Google Photos mediaItems:batchGet — resolve media item ids to
    /// base URLs, up to 50 at a time. A separate call, straight to
    /// Google with the server-minted token, no site cookie.
    func googleBatchGet(accessToken: String, ids: [String]) async throws -> [String: String] {
        var components = URLComponents(string: "https://photoslibrary.googleapis.com/v1/mediaItems:batchGet")!
        components.queryItems = ids.map { URLQueryItem(name: "mediaItemIds", value: $0) }
        guard let url = components.url else { throw ApiError.badResponse }
        var request = URLRequest(url: url)
        request.setValue("Bearer \(accessToken)", forHTTPHeaderField: "Authorization")
        do {
            let (data, response) = try await session.data(for: request)
            try check(response: response, data: data)
            let decoded = try decode(GoogleBatchGetResponse.self, from: data)
            var out: [String: String] = [:]
            for result in decoded.mediaItemResults {
                if let item = result.mediaItem, !item.baseUrl.isEmpty {
                    out[item.id] = item.baseUrl
                }
            }
            return out
        } catch let error as ApiError {
            throw error
        } catch {
            throw wrap(error)
        }
    }

    /// POST with a JSON body, raw bytes back (the sticker-photo proxy
    /// answers with the image itself, not JSON).
    func postRaw(_ path: String, body: [String: Any]) async throws -> Data {
        let data = try JSONSerialization.data(withJSONObject: body)
        do {
            let (responseData, response) = try await session.data(for: request(path: path, method: "POST", body: data))
            try check(response: response, data: responseData)
            return responseData
        } catch let error as ApiError {
            throw error
        } catch {
            throw wrap(error)
        }
    }

    /// POST /api/sticker-photo {url} — the same-origin proxy that reads
    /// a gallery photo server-side so it can become a sticker (the
    /// photo hosts send no CORS headers; the proxy allow-lists them).
    func stickerPhotoBytes(url: String) async throws -> Data {
        try await postRaw("api/sticker-photo", body: ["url": url])
    }

    /// POST /api/question-room {action: "sticker-import", user, name,
    /// dataUrl} — save a photo as a sticker in the shared store.
    /// Returns the saved sticker's id.
    func importSticker(user: String, name: String, dataUrl: String) async throws -> String {
        let json = try await postJSON("api/question-room", body: [
            "action": "sticker-import", "user": user, "name": name, "dataUrl": dataUrl,
        ])
        if let error = json["error"] as? String {
            throw ApiError.server(error)
        }
        guard let sticker = json["sticker"] as? [String: Any],
              let id = sticker["id"] as? String, !id.isEmpty else {
            throw ApiError.server("Could not save that sticker.")
        }
        return id
    }

    // MARK: - Whiteboard (functions/api/whiteboard.js)

    /// GET /api/whiteboard — the whole board. Clients poll this every
    /// couple of seconds (the site's POLL_MS is 2s).
    func whiteboard() async throws -> WhiteboardResponse {
        try await get("api/whiteboard")
    }

    private func whiteboardAction(_ body: [String: Any]) async throws -> WhiteboardResponse {
        let response: WhiteboardResponse = try await post("api/whiteboard", body: body).value
        if let error = response.error {
            throw ApiError.server(error)
        }
        return response
    }

    /// POST {action: "add", user, stroke}. The server retries version
    /// clashes itself, so one call per stroke is enough.
    func addWhiteboardStroke(user: String, stroke: WhiteboardStroke) async throws -> WhiteboardResponse {
        let encoder = JSONEncoder()
        let strokeData = try encoder.encode(stroke)
        guard let strokeDict = try JSONSerialization.jsonObject(with: strokeData) as? [String: Any] else {
            throw ApiError.badResponse
        }
        return try await whiteboardAction(["action": "add", "user": user, "stroke": strokeDict])
    }

    /// POST {action: "undo", user} — only your own last stroke.
    func undoWhiteboardStroke(user: String) async throws -> WhiteboardResponse {
        try await whiteboardAction(["action": "undo", "user": user])
    }

    /// POST {action: "clear", user} — wipes the board for both of you.
    func clearWhiteboard(user: String) async throws -> WhiteboardResponse {
        try await whiteboardAction(["action": "clear", "user": user])
    }

    // MARK: - Vault (functions/api/vault.js)

    /// GET /api/vault — {ok, vault: blob|null}. The blob is opaque
    /// here; it is only ever unsealed on-device (see VaultCrypto).
    func vault() async throws -> VaultResponse {
        try await get("api/vault")
    }

    /// POST {action: "save", vault: blob}.
    func saveVault(_ blob: VaultBlob) async throws {
        let encoder = JSONEncoder()
        let blobData = try encoder.encode(blob)
        guard let blobDict = try JSONSerialization.jsonObject(with: blobData) as? [String: Any] else {
            throw ApiError.badResponse
        }
        let json = try await postJSON("api/vault", body: ["action": "save", "vault": blobDict])
        if let error = json["error"] as? String {
            throw ApiError.server(error)
        }
    }

    /// POST {action: "erase"} — deletes the safe for both of us.
    func eraseVault() async throws {
        let json = try await postJSON("api/vault", body: ["action": "erase"])
        if let error = json["error"] as? String {
            throw ApiError.server(error)
        }
    }

    // MARK: - Custom moods (functions/api/custom-moods.js)

    /// POST {action: "delete", user, id} — only the author may delete.
    func deleteCustomMood(id: String, user: String) async throws -> [CustomMood] {
        let response: CustomMoodsResponse = try await post(
            "api/custom-moods",
            body: ["action": "delete", "user": user, "id": id]
        ).value
        if let error = response.error {
            throw ApiError.server(error)
        }
        return response.moods
    }
}
