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
        return .offline(error)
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
}
