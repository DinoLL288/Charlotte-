import Foundation

// Response models for https://charlotte-3ts.pages.dev/api/*
// Everything is defensive: the site has years of odd/old records, so every
// field has a default and unknown keys are ignored, like the Android app.
// Swift's synthesised Decodable init does not use those defaults for
// missing non-optional keys, so the response models below decode with
// decodeOrDefault where a missing key must fall back instead of throwing.

extension KeyedDecodingContainer {
    func decodeOrDefault<T: Decodable>(_ type: T.Type, forKey key: Key, default defaultValue: T) throws -> T {
        try decodeIfPresent(type, forKey: key) ?? defaultValue
    }
}

struct LoginResponse: Decodable {
    var ok: Bool = false
    var user: String = ""
    var error: String? = nil
}

struct SessionResponse: Decodable {
    var user: String? = nil
    var error: String? = nil
}

// MARK: - Moods

/// One logged mood. `mood` is the emoji itself — that is what the server
/// stores, and the label comes from the built-in list or a custom mood.
struct MoodEntry: Codable, Equatable {
    var mood: String = ""
    var intensity: Int = 3
    var note: String = ""
    var time: String = ""
    var id: String = ""

    var stableId: String { id.isEmpty ? "\(time)-\(mood)" : id }
}

/// A custom emotion anyone can add, with a name and an emoji that save
/// forever (functions/api/custom-moods.js). Adding one from the app comes
/// in a later batch; the model already carries it.
struct CustomMood: Codable, Equatable, Identifiable {
    var id: String = ""
    var emoji: String = ""
    var name: String = ""
    var author: String = ""
    var createdAt: String = ""
}

struct CustomMoodsResponse: Decodable {
    var moods: [CustomMood] = []
    var error: String? = nil
}

/// The 13 built-in moods, exactly as mood.html defines them
/// (emojiLabels) — the website is the source of truth.
let builtInMoods: [(emoji: String, label: String)] = [
    ("🥰", "Loved"), ("😊", "Happy"), ("💛", "Calm"), ("🌙", "Tired"),
    ("🤔", "Unsure"), ("😤", "Stressed"), ("😔", "Low"), ("😢", "Sad"),
    ("😰", "Anxious"), ("😠", "Angry"), ("😞", "Depressed"),
    ("😶", "Numb"), ("😭", "Overwhelmed"),
]

/// Label for a mood emoji: built-ins first, then custom moods.
func moodLabel(_ emoji: String, customs: [CustomMood] = []) -> String {
    if let builtin = builtInMoods.first(where: { $0.emoji == emoji }) { return builtin.label }
    return customs.first(where: { $0.emoji == emoji })?.name ?? ""
}

// MARK: - Trackers (hub "Latest moods")

struct TrackersMood: Decodable {
    var emoji: String = ""
    var label: String = ""
    var intensity: Int? = nil
    var date: String = ""
    var time: String? = nil
}

struct TrackersResponse: Decodable {
    var updatedAt: String? = nil
    var mood: [String: TrackersMood?] = [:]
    var error: String? = nil
}

// MARK: - Bathroom

struct BathroomStatus: Codable {
    var active: Bool = false
    var startedAt: String? = nil
    var returnedAt: String? = nil
}

struct BathroomEventModel: Codable, Equatable {
    var id: String = ""
    var user: String = ""
    var action: String = ""
    var at: String = ""
    var addedLater: Bool = false
}

struct BathroomStats: Codable {
    var allTime: [String: Int] = [:]
    var daily: [String: [String: Int]] = [:]
    var baselineLimited: Bool = false
}

/// GET /api/question-room?view=bathroom answers {status, events, stats}.
/// A flip POST answers with the updated bathroom state and/or the new
/// event; the app refetches after a write, like the Android app and the
/// website, so what it shows is always the server's record.
struct BathroomResponse: Codable {
    var status: [String: BathroomStatus] = [:]
    var events: [BathroomEventModel] = []
    var stats: BathroomStats = BathroomStats()
    var error: String? = nil
}

extension BathroomStatus {
    enum CodingKeys: String, CodingKey { case active, startedAt, returnedAt }
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        active = try c.decodeOrDefault(Bool.self, forKey: .active, default: false)
        startedAt = try c.decodeIfPresent(String.self, forKey: .startedAt)
        returnedAt = try c.decodeIfPresent(String.self, forKey: .returnedAt)
    }
}

extension BathroomEventModel {
    enum CodingKeys: String, CodingKey { case id, user, action, at, addedLater }
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decodeOrDefault(String.self, forKey: .id, default: "")
        user = try c.decodeOrDefault(String.self, forKey: .user, default: "")
        action = try c.decodeOrDefault(String.self, forKey: .action, default: "")
        at = try c.decodeOrDefault(String.self, forKey: .at, default: "")
        addedLater = try c.decodeOrDefault(Bool.self, forKey: .addedLater, default: false)
    }
}

extension BathroomStats {
    enum CodingKeys: String, CodingKey { case allTime, daily, baselineLimited }
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        allTime = try c.decodeOrDefault([String: Int].self, forKey: .allTime, default: [:])
        daily = try c.decodeOrDefault([String: [String: Int]].self, forKey: .daily, default: [:])
        baselineLimited = try c.decodeOrDefault(Bool.self, forKey: .baselineLimited, default: false)
    }
}

extension BathroomResponse {
    enum CodingKeys: String, CodingKey { case status, events, stats, error }
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        status = try c.decodeOrDefault([String: BathroomStatus].self, forKey: .status, default: [:])
        events = try c.decodeOrDefault([BathroomEventModel].self, forKey: .events, default: [])
        stats = try c.decodeOrDefault(BathroomStats.self, forKey: .stats, default: BathroomStats())
        error = try c.decodeIfPresent(String.self, forKey: .error)
    }
}

// MARK: - Question room live messages

/// The "type" of a live-room message, or nil when it has none.
func liveMessageType(_ json: [String: Any]) -> String? {
    json["type"] as? String
}

/// The event ids carried by a {type: "bathroom"} message: the worker sends
/// one event object for a single check-in, or an array of them for a
/// history session added with both times (broadcastBathroom). Empty when
/// the message carries no event.
func parseBathroomMessage(_ json: [String: Any]) -> [String] {
    guard let event = json["event"] else { return [] }
    let elements: [[String: Any]]
    if let arr = event as? [[String: Any]] {
        elements = arr
    } else if let obj = event as? [String: Any] {
        elements = [obj]
    } else {
        return []
    }
    return elements.compactMap { ($0["id"] as? String)?.nilIfBlank }
}

/// Parse a room "state" message without a socket, for tests.
func parseRoomState(_ json: [String: Any]) -> (online: [String], ready: [String: Bool], open: Bool) {
    let online = (json["online"] as? [String]) ?? []
    let ready = (json["ready"] as? [String: Any])?.compactMapValues { $0 as? Bool } ?? [:]
    let open = json["open"] as? Bool ?? false
    return (online, ready, open)
}

extension String {
    var nilIfBlank: String? { isEmpty ? nil : self }
}

// MARK: - Calendar (functions/api/calendar.js, calendar.html)

/// One stored calendar event. `for` is the site's field name, so it
/// decodes through CodingKeys; `time` holds the free-text details.
struct CalendarEvent: Codable, Equatable {
    var id: String? = nil
    var title: String = ""
    var startTime: String = ""
    var endTime: String = ""
    var time: String = ""
    var author: String = ""
    var forPerson: String? = nil
    var quietDay: Bool = false
    var kind: String? = nil
    var callType: String? = nil
    var durationMinutes: Int? = nil
    var initiatedBy: String? = nil
    var repeatId: String? = nil
    var specialDate: Bool = false

    enum CodingKeys: String, CodingKey {
        case id, title, startTime, endTime, time, author, quietDay, kind,
             callType, durationMinutes, initiatedBy, repeatId, specialDate
        case forPerson = "for"
    }

    /// "WhatsApp voice call" style title, like the feed writes it.
    var displayTitle: String {
        if kind == "whatsapp-call" {
            return "WhatsApp \(callType ?? "") call".trimmingCharacters(in: .whitespaces)
        }
        return title.isEmpty ? "Something" : title
    }
}

struct CalendarResponse: Codable {
    var events: [String: [CalendarEvent]] = [:]
    var sha: String? = nil
    var error: String? = nil
}

extension CalendarEvent {
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decodeIfPresent(String.self, forKey: .id)
        title = try c.decodeOrDefault(String.self, forKey: .title, default: "")
        startTime = try c.decodeOrDefault(String.self, forKey: .startTime, default: "")
        endTime = try c.decodeOrDefault(String.self, forKey: .endTime, default: "")
        time = try c.decodeOrDefault(String.self, forKey: .time, default: "")
        author = try c.decodeOrDefault(String.self, forKey: .author, default: "")
        forPerson = try c.decodeIfPresent(String.self, forKey: .forPerson)
        quietDay = try c.decodeOrDefault(Bool.self, forKey: .quietDay, default: false)
        kind = try c.decodeIfPresent(String.self, forKey: .kind)
        callType = try c.decodeIfPresent(String.self, forKey: .callType)
        durationMinutes = try c.decodeIfPresent(Int.self, forKey: .durationMinutes)
        initiatedBy = try c.decodeIfPresent(String.self, forKey: .initiatedBy)
        repeatId = try c.decodeIfPresent(String.self, forKey: .repeatId)
        specialDate = try c.decodeOrDefault(Bool.self, forKey: .specialDate, default: false)
    }
}

extension CalendarResponse {
    enum CodingKeys: String, CodingKey { case events, sha, error }
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        events = try c.decodeOrDefault([String: [CalendarEvent]].self, forKey: .events, default: [:])
        sha = try c.decodeIfPresent(String.self, forKey: .sha)
        error = try c.decodeIfPresent(String.self, forKey: .error)
    }
}

/// Answer to a calendar add/update/delete POST.
struct CalendarActionResponse: Decodable {
    var ok: Bool = false
    var sha: String? = nil
    var id: String? = nil
    var count: Int? = nil
    var error: String? = nil
}

/// Answer to POST /api/calendar-sync (functions/api/calendar-sync.js):
/// the private, tokenised .ics feed link and its webcal: twin.
struct CalendarFeedLinkResponse: Decodable {
    var ok: Bool = false
    var url: String? = nil
    var webcalUrl: String? = nil
    var error: String? = nil
}

// MARK: - Apart quiet days (functions/api/apart.js)

struct ApartEntry: Codable, Equatable {
    var id: String = ""
    var from: String = ""
    var until: String = ""
    var note: String = ""
    var author: String = ""
    var createdAt: String = ""
}

struct ApartResponse: Decodable {
    var ok: Bool = false
    var entries: [ApartEntry] = []
    var sha: String? = nil
    var error: String? = nil
}

// MARK: - Plant (functions/api/plant.js, assets/js/plant.js)

struct PlantLogEntry: Codable, Equatable {
    var by: String = ""
    var at: String = ""
}

/// GET /api/plant and the water/rename POSTs all answer with the whole
/// plant state: name, when it was planted, total waters, who last
/// watered on which Perth day, and the watering log (newest last,
/// capped at 200 on the server).
struct PlantResponse: Decodable {
    var name: String = ""
    var plantedAt: String = ""
    var totalWaters: Int = 0
    var lastWatered: [String: String] = [:]
    var log: [PlantLogEntry] = []
    var ok: Bool = false
    var sha: String? = nil
    var error: String? = nil
}

extension PlantLogEntry {
    enum CodingKeys: String, CodingKey { case by, at }
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        by = try c.decodeOrDefault(String.self, forKey: .by, default: "")
        at = try c.decodeOrDefault(String.self, forKey: .at, default: "")
    }
}

extension PlantResponse {
    enum CodingKeys: String, CodingKey { case name, plantedAt, totalWaters, lastWatered, log, ok, sha, error }
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        name = try c.decodeOrDefault(String.self, forKey: .name, default: "")
        plantedAt = try c.decodeOrDefault(String.self, forKey: .plantedAt, default: "")
        totalWaters = try c.decodeOrDefault(Int.self, forKey: .totalWaters, default: 0)
        lastWatered = try c.decodeOrDefault([String: String].self, forKey: .lastWatered, default: [:])
        log = try c.decodeOrDefault([PlantLogEntry].self, forKey: .log, default: [])
        ok = try c.decodeOrDefault(Bool.self, forKey: .ok, default: false)
        sha = try c.decodeIfPresent(String.self, forKey: .sha)
        error = try c.decodeIfPresent(String.self, forKey: .error)
    }
}

// MARK: - Gallery (functions/api/gallery.js, gallery.html)

/// One gallery photo, as /api/gallery returns it. A photo in several
/// albums comes back once per album (`path` is "id::album"), so the
/// same id can appear more than once — the list dedupes by id.
/// B2 photos carry short-lived signed URLs; Google Photos photos
/// arrive with empty URLs until they are resolved with a Google token
/// (see GalleryLogic).
struct GalleryPhoto: Codable, Equatable, Identifiable {
    var id: String = ""
    var path: String = ""
    var name: String = ""
    var album: String = ""
    var uploadedBy: String = ""
    var uploader: String = ""
    var uploadedAt: String = ""
    var caption: String = ""
    var width: Int? = nil
    var height: Int? = nil
    var size: Int? = nil
    var provider: String = "b2"
    var mediaItemId: String = ""
    var url: String = ""
    var fullUrl: String = ""

    /// The website shows who added a photo as
    /// `photo.uploadedBy || photo.uploader || 'One of us'`.
    var uploadedByName: String {
        if !uploadedBy.isEmpty { return uploadedBy }
        if !uploader.isEmpty { return uploader }
        return "One of us"
    }
}

struct GalleryStorage: Codable {
    var bytes: Int = 0
    var photos: Int = 0
    var freeAllowanceBytes: Int = 0
}

struct GalleryResponse: Codable {
    var photos: [GalleryPhoto] = []
    var folders: [String] = []
    var storage: GalleryStorage? = nil
    var googlePhotosCount: Int = 0
    var error: String? = nil
}

/// GET /api/google-auth — whether the shared Google Photos account is
/// connected on the server. Only the server's answer counts: the app
/// must never show "Google Photos connected" from a local guess.
struct GoogleAuthStatus: Decodable {
    var ok: Bool = false
    var serverConfigured: Bool = false
    var connected: Bool = false
    var youtubeUpload: Bool = false
    var error: String? = nil
}

/// POST /api/google-auth {action: "token"} — a short-lived token for
/// reading Google Photos (and, when granted, YouTube uploads).
struct GoogleTokenResponse: Decodable {
    var ok: Bool = false
    var accessToken: String = ""
    var expiresIn: Int = 3600
    var scope: String = ""
    var error: String? = nil

    enum CodingKeys: String, CodingKey {
        case ok, scope, error
        case accessToken = "access_token"
        case expiresIn = "expires_in"
    }
}

/// One result from Google Photos mediaItems:batchGet.
struct GoogleMediaItemResult: Decodable {
    struct MediaItem: Decodable {
        var id: String = ""
        var baseUrl: String = ""
    }
    var mediaItem: MediaItem? = nil
}

struct GoogleBatchGetResponse: Decodable {
    var mediaItemResults: [GoogleMediaItemResult] = []
}

// MARK: - Whiteboard (functions/api/whiteboard.js)

/// One stroke. Points are normalised 0–1 so the same drawing renders
/// the same on any screen size; size is a fraction of the board width.
struct WhiteboardStroke: Codable, Equatable, Identifiable {
    var id: String = ""
    var author: String = ""
    var color: String = "#143f5f"
    var size: Double = 0.009
    var eraser: Bool = false
    var points: [[Double]] = []
    var createdAt: String = ""
}

struct WhiteboardResponse: Decodable {
    var strokes: [WhiteboardStroke] = []
    var clearedAt: String? = nil
    var clearedBy: String = ""
    var sha: String? = nil
    var version: Int? = nil
    var ok: Bool = false
    var id: String? = nil
    var error: String? = nil
}

extension WhiteboardStroke {
    enum CodingKeys: String, CodingKey { case id, author, color, size, eraser, points, createdAt }
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decodeOrDefault(String.self, forKey: .id, default: "")
        author = try c.decodeOrDefault(String.self, forKey: .author, default: "")
        color = try c.decodeOrDefault(String.self, forKey: .color, default: "#143f5f")
        size = try c.decodeOrDefault(Double.self, forKey: .size, default: 0.009)
        eraser = try c.decodeOrDefault(Bool.self, forKey: .eraser, default: false)
        points = try c.decodeOrDefault([[Double]].self, forKey: .points, default: [])
        createdAt = try c.decodeOrDefault(String.self, forKey: .createdAt, default: "")
    }
}

extension WhiteboardResponse {
    enum CodingKeys: String, CodingKey { case strokes, clearedAt, clearedBy, sha, version, ok, id, error }
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        strokes = try c.decodeOrDefault([WhiteboardStroke].self, forKey: .strokes, default: [])
        clearedAt = try c.decodeIfPresent(String.self, forKey: .clearedAt)
        clearedBy = try c.decodeOrDefault(String.self, forKey: .clearedBy, default: "")
        sha = try c.decodeIfPresent(String.self, forKey: .sha)
        version = try c.decodeIfPresent(Int.self, forKey: .version)
        ok = try c.decodeOrDefault(Bool.self, forKey: .ok, default: false)
        id = try c.decodeIfPresent(String.self, forKey: .id)
        error = try c.decodeIfPresent(String.self, forKey: .error)
    }
}

// MARK: - Vault (functions/api/vault.js, assets/js/vault.js)

// GET /api/vault returns {ok, vault: <opaque AES-GCM blob>|null}. The
// blob is encrypted on-device; the server only ever sees
// {version, kdf, iterations, salt, iv, ciphertext} as base64url.
struct VaultBlob: Codable, Equatable {
    var version: Int = 1
    var kdf: String = "PBKDF2-SHA256"
    var iterations: Int = 0
    var salt: String = ""
    var iv: String = ""
    var ciphertext: String = ""
    var updatedAt: String? = nil
    var updatedBy: String? = nil
}

struct VaultResponse: Decodable {
    var ok: Bool = false
    var vault: VaultBlob? = nil
    var error: String? = nil
}

/// One login inside the safe. The plaintext the blob seals is
/// {version: 1, entries: [...], updatedAt}.
struct VaultEntry: Codable, Equatable, Identifiable {
    var id: String = ""
    var title: String = ""
    var username: String = ""
    var password: String = ""
    var notes: String = ""
    var createdAt: String = ""
    var updatedAt: String = ""
}

struct VaultData: Codable {
    var version: Int = 1
    var entries: [VaultEntry] = []
    var updatedAt: String = ""
}
