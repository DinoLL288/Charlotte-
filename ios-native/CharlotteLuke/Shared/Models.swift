import Foundation

// Response models for https://charlotte-3ts.pages.dev/api/*
// Everything is defensive: the site has years of odd/old records, so every
// field has a default and unknown keys are ignored, like the Android app.
// (Swift's synthesised Decodable init uses decodeIfPresent for properties
// that carry a default value, so a missing key falls back to the default.)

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

struct BathroomStatus: Decodable {
    var active: Bool = false
    var startedAt: String? = nil
    var returnedAt: String? = nil
}

struct BathroomEventModel: Decodable, Equatable {
    var id: String = ""
    var user: String = ""
    var action: String = ""
    var at: String = ""
    var addedLater: Bool = false
}

struct BathroomStats: Decodable {
    var allTime: [String: Int] = [:]
    var daily: [String: [String: Int]] = [:]
    var baselineLimited: Bool = false
}

/// GET /api/question-room?view=bathroom answers {status, events, stats}.
/// A flip POST answers with the updated bathroom state and/or the new
/// event; the app refetches after a write, like the Android app and the
/// website, so what it shows is always the server's record.
struct BathroomResponse: Decodable {
    var status: [String: BathroomStatus] = [:]
    var events: [BathroomEventModel] = []
    var stats: BathroomStats = BathroomStats()
    var error: String? = nil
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

struct CalendarResponse: Decodable {
    var events: [String: [CalendarEvent]] = [:]
    var sha: String? = nil
    var error: String? = nil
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

struct GalleryStorage: Decodable {
    var bytes: Int = 0
    var photos: Int = 0
    var freeAllowanceBytes: Int = 0
}

struct GalleryResponse: Decodable {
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
