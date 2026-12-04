import Foundation

// Batch 4 models — journal, wishlist, bucket list, timeline, open-when
// letters, notes/messages, love store, watch together, discoveries.
// Shapes from functions/api/journal.js, wishlist.js, bucket-list.js,
// timeline.js, open-when.js, notes.js, watch-together.js and the
// question-room worker (love-tasks, playful-state, discoveries), as
// already ported by the Android app's data/Models.kt. Defensive like
// everything else here: every field has a default, unknown keys are
// ignored.

// MARK: - Journal (functions/api/journal.js)

/// One journal entry. The site stores entries newest first.
struct JournalEntry: Codable, Equatable, Identifiable {
    var id: String = ""
    var title: String = ""
    var body: String = ""
    var author: String = ""
    var createdAt: String = ""
}

struct JournalResponse: Decodable {
    var ok: Bool = false
    var entries: [JournalEntry] = []
    var sha: String? = nil
    var entry: JournalEntry? = nil
    var error: String? = nil
}

// MARK: - Wishlist (functions/api/wishlist.js)

struct WishlistItem: Codable, Equatable, Identifiable {
    var id: String = ""
    var name: String = ""
    var link: String = ""
    var price: Double? = nil
    var addedBy: String = ""
    var addedAt: String = ""
    var bought: Bool = false
    var boughtBy: String = ""
    var boughtAt: String = ""
}

struct WishlistResponse: Decodable {
    var ok: Bool = false
    var items: [WishlistItem] = []
    var sha: String? = nil
    var item: WishlistItem? = nil
    var error: String? = nil
}

// MARK: - Bucket list (functions/api/bucket-list.js)

struct BucketItem: Codable, Equatable, Identifiable {
    var id: String = ""
    var text: String = ""
    var addedBy: String = ""
    var addedAt: String = ""
    var done: Bool = false
    var doneAt: String? = nil
    var doneBy: String = ""
}

struct BucketListResponse: Decodable {
    var ok: Bool = false
    var items: [BucketItem] = []
    var sha: String? = nil
    var item: BucketItem? = nil
    var error: String? = nil
}

// MARK: - Timeline (functions/api/timeline.js)

struct TimelinePhotoRef: Codable, Equatable {
    var id: String = ""
    var provider: String = ""
    var mediaItemId: String = ""
}

struct TimelineMoment: Codable, Equatable, Identifiable {
    var id: String = ""
    var date: String = ""
    var title: String = ""
    var body: String = ""
    var photo: String = ""
    var photoRef: TimelinePhotoRef? = nil
    var author: String = ""
    var createdAt: String = ""
}

struct TimelineResponse: Decodable {
    var moments: [TimelineMoment] = []
    var sha: String? = nil
    var error: String? = nil
}

struct TimelineActionResponse: Decodable {
    var ok: Bool = false
    var sha: String? = nil
    var moment: TimelineMoment? = nil
    var error: String? = nil
}

// MARK: - Open-when letters (functions/api/open-when.js)

/// One letter as GET /api/open-when returns it. The body is a list of
/// paragraphs, in Luke's own words.
struct OpenWhenLetterApi: Codable, Equatable, Identifiable {
    var id: String = ""
    var emoji: String = ""
    var title: String = ""
    var body: [String] = []
    var written: String = ""
}

struct OpenWhenResponse: Decodable {
    var letters: [OpenWhenLetterApi] = []
    var sha: String? = nil
    var ok: Bool = false
    var error: String? = nil
}

// MARK: - Notes / messages (functions/api/notes.js, messages.html)

/// A note on the messages page. Only the writer can delete one —
//  unless the other person protects it (locked). The server enforces
/// both rules; the app mirrors them so the buttons never lie.
struct Note: Codable, Equatable, Identifiable {
    var id: String = ""
    var title: String = ""
    var body: String = ""
    var date: String = ""
    var author: String = ""
    var editedAt: String? = nil
    var locked: Bool = false
    var lockedBy: String? = nil
    var lockedAt: String? = nil

    func canDelete(currentUser: String) -> Bool {
        if locked { return false }
        return author.isEmpty || author == "Unknown" || author == currentUser
    }

    func canEdit(currentUser: String) -> Bool {
        !id.isEmpty && (author.isEmpty || author == "Unknown" || author == currentUser)
    }

    /// Protecting a note is the other person's move: you lock a note
    /// you did not write, so it cannot be deleted.
    func canLock(currentUser: String) -> Bool {
        !id.isEmpty && !locked &&
            (author.isEmpty || author == "Unknown" || author != currentUser)
    }

    func canUnlock(currentUser: String) -> Bool {
        !id.isEmpty && locked && lockedBy == currentUser
    }
}

struct NotesResponse: Decodable {
    var notes: [Note] = []
    var sha: String? = nil
    var error: String? = nil
}

struct NoteActionResponse: Decodable {
    var ok: Bool = false
    var sha: String? = nil
    var note: Note? = nil
    var error: String? = nil
}

// MARK: - Love store (love-store.html, question-room-worker love-tasks)

// A bought promise: {id, item, buyer, assignee, dueDate, dueTime,
// note, status, createdAt, completedAt}. Buying posts
// {action: "love-buy", user, item, cost, dueDate, dueTime, note} and
// answers {ok, task, state}; completing posts
// {action: "love-complete", user, id}.
struct LoveTask: Codable, Equatable, Identifiable {
    var id: String = ""
    var item: String = ""
    var buyer: String = ""
    var assignee: String = ""
    var dueDate: String = ""
    var dueTime: String = ""
    var note: String = ""
    var status: String = "pending"
    var createdAt: String = ""
    var completedAt: String? = nil

    var isDone: Bool { status == "done" }
}

struct LoveTasksResponse: Decodable {
    var tasks: [LoveTask] = []
    var error: String? = nil
}

/// Kiss welcome setting (functions/api/kiss-permission.js): GET
/// /api/kiss-permission?user=… returns {state: {welcome, updatedAt,
/// updatedBy}}; POST {user: "Charlotte", welcome} (Charlotte only).
struct KissState: Codable, Equatable {
    var welcome: Bool = false
    var updatedAt: String? = nil
    var updatedBy: String = "Charlotte"
}

struct KissPermissionResponse: Decodable {
    var state: KissState? = nil
    var ok: Bool = false
    var error: String? = nil
}

// MARK: - Watch together (functions/api/watch-together.js)

struct WatchVideo: Codable, Equatable, Identifiable {
    var id: String = ""
    var videoId: String = ""
    var title: String = ""
    var addedBy: String = ""
    var addedAt: String = ""
    var watched: Bool = false
}

struct WatchNowPlaying: Codable, Equatable {
    var videoId: String = ""
    var state: String = ""
    var position: Double = 0
    var updatedAt: String = ""
    var updatedBy: String = ""
}

struct WatchQueueResponse: Decodable {
    var ok: Bool = false
    var queue: [WatchVideo] = []
    var nowPlaying: WatchNowPlaying? = nil
    var duplicate: Bool = false
    var error: String? = nil
}

// MARK: - Discoveries / playful finds (question-room-worker)

// GET /api/question-room?view=discoveries returns {found: [ids]} for
// one user; POST {action: "discover", user, id} mirrors a find
// best-effort. The playful state also carries finds as objects
// {user, emoji, rare, at} — see PlayfulStateResponse in GamesApi.swift.
struct DiscoveriesResponse: Decodable {
    var found: [String] = []
    var error: String? = nil
}

struct PlayfulFind: Decodable, Equatable {
    var user: String = ""
    var emoji: String = ""
    var rare: Bool = false
    var at: String = ""
}
