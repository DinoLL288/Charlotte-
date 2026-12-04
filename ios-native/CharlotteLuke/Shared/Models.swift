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
