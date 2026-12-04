import Foundation

// Batch 4 API — journal, wishlist, bucket list, timeline, open-when
// letters, notes, love store, watch together, discoveries, and the
// gallery photo upload, on top of ApiClient. Every write is followed
// by a fresh read (or returns the server's fresh state), like the
// website and the Android app, so the screen always shows the
// server's record.

extension ApiClient {

    // MARK: - Journal (functions/api/journal.js)

    /// GET /api/journal — entries, newest first.
    func journal() async throws -> [JournalEntry] {
        let response: JournalResponse = try await get("api/journal")
        if let error = response.error, response.entries.isEmpty {
            throw ApiError.server(error)
        }
        return response.entries
    }

    /// POST {action: "add", user, entry: {title, body}}.
    func addJournalEntry(user: String, title: String, body: String) async throws -> [JournalEntry] {
        let response: JournalResponse = try await post("api/journal", body: [
            "action": "add", "user": user,
            "entry": ["title": title, "body": body],
        ]).value
        if let error = response.error {
            throw ApiError.server(error)
        }
        return response.entries
    }

    /// POST {action: "delete", user, id}.
    func deleteJournalEntry(user: String, id: String) async throws -> [JournalEntry] {
        let response: JournalResponse = try await post("api/journal", body: [
            "action": "delete", "user": user, "id": id,
        ]).value
        if let error = response.error {
            throw ApiError.server(error)
        }
        return response.entries
    }

    // MARK: - Wishlist (functions/api/wishlist.js)

    /// GET /api/wishlist.
    func wishlist() async throws -> [WishlistItem] {
        let response: WishlistResponse = try await get("api/wishlist")
        if let error = response.error, response.items.isEmpty {
            throw ApiError.server(error)
        }
        return response.items
    }

    /// POST {action: "add", name, link, price, addedBy}. Price travels
    /// as the string the user typed, like the website's form.
    func addWishlistItem(name: String, link: String, price: String, addedBy: String) async throws -> [WishlistItem] {
        let response: WishlistResponse = try await post("api/wishlist", body: [
            "action": "add", "name": name, "link": link,
            "price": price, "addedBy": addedBy,
        ]).value
        if let error = response.error {
            throw ApiError.server(error)
        }
        return response.items
    }

    /// POST {action: "bought", id, bought, boughtBy}.
    func setWishlistBought(id: String, bought: Bool, boughtBy: String) async throws -> [WishlistItem] {
        let response: WishlistResponse = try await post("api/wishlist", body: [
            "action": "bought", "id": id, "bought": bought, "boughtBy": boughtBy,
        ]).value
        if let error = response.error {
            throw ApiError.server(error)
        }
        return response.items
    }

    /// POST {action: "remove", id}.
    func removeWishlistItem(id: String) async throws -> [WishlistItem] {
        let response: WishlistResponse = try await post("api/wishlist", body: [
            "action": "remove", "id": id,
        ]).value
        if let error = response.error {
            throw ApiError.server(error)
        }
        return response.items
    }

    // MARK: - Bucket list (functions/api/bucket-list.js)

    /// GET /api/bucket-list.
    func bucketList() async throws -> [BucketItem] {
        let response: BucketListResponse = try await get("api/bucket-list")
        if let error = response.error, response.items.isEmpty {
            throw ApiError.server(error)
        }
        return response.items
    }

    /// POST {action: "add", text, addedBy}.
    func addBucketItem(text: String, addedBy: String) async throws -> [BucketItem] {
        let response: BucketListResponse = try await post("api/bucket-list", body: [
            "action": "add", "text": text, "addedBy": addedBy,
        ]).value
        if let error = response.error {
            throw ApiError.server(error)
        }
        return response.items
    }

    /// POST {action: "toggle", id, done, doneBy}.
    func toggleBucketItem(id: String, done: Bool, doneBy: String) async throws -> [BucketItem] {
        let response: BucketListResponse = try await post("api/bucket-list", body: [
            "action": "toggle", "id": id, "done": done, "doneBy": doneBy,
        ]).value
        if let error = response.error {
            throw ApiError.server(error)
        }
        return response.items
    }

    /// POST {action: "remove", id}.
    func removeBucketItem(id: String) async throws -> [BucketItem] {
        let response: BucketListResponse = try await post("api/bucket-list", body: [
            "action": "remove", "id": id,
        ]).value
        if let error = response.error {
            throw ApiError.server(error)
        }
        return response.items
    }

    // MARK: - Timeline (functions/api/timeline.js)

    /// GET /api/timeline — moments, newest first by date then createdAt.
    func timeline() async throws -> TimelineResponse {
        try await get("api/timeline")
    }

    /// POST {moment: {date, title, body, photo, photoRef?, author}}.
    /// No action field — the add is the bare moment object. A photo is
    /// a gallery reference ({id, provider, mediaItemId?}).
    func addTimelineMoment(date: String, title: String, body: String, photoRef: TimelinePhotoRef?, author: String) async throws -> TimelineMoment {
        var moment: [String: Any] = [
            "date": date, "title": title, "body": body, "photo": "", "author": author,
        ]
        if let photoRef {
            var ref: [String: Any] = ["id": photoRef.id, "provider": photoRef.provider]
            if !photoRef.mediaItemId.isEmpty { ref["mediaItemId"] = photoRef.mediaItemId }
            moment["photoRef"] = ref
        }
        let response: TimelineActionResponse = try await post("api/timeline", body: ["moment": moment]).value
        guard response.ok, let saved = response.moment else {
            throw ApiError.server(response.error ?? "Could not add that moment.")
        }
        return saved
    }

    /// POST {action: "delete", id, currentUser, sha?} — only the author
    /// (or Unknown) may delete; the server enforces it.
    func deleteTimelineMoment(id: String, user: String, sha: String?) async throws {
        var body: [String: Any] = ["action": "delete", "id": id, "currentUser": user]
        if let sha { body["sha"] = sha }
        let response: TimelineActionResponse = try await post("api/timeline", body: body).value
        guard response.ok else {
            throw ApiError.server(response.error ?? "Could not delete that moment.")
        }
    }

    // MARK: - Open-when letters (functions/api/open-when.js)

    /// GET /api/open-when — the live site copy of the letters.
    func openWhenLetters() async throws -> [OpenWhenLetterApi] {
        let response: OpenWhenResponse = try await get("api/open-when")
        if let error = response.error, response.letters.isEmpty {
            throw ApiError.server(error)
        }
        return response.letters
    }

    /// POST {action: "edit", user, id, body} — rewrites one letter.
    /// The site only lets Luke edit; the server enforces it.
    func editOpenWhenLetter(user: String, id: String, body: [String]) async throws -> [OpenWhenLetterApi] {
        let response: OpenWhenResponse = try await post("api/open-when", body: [
            "action": "edit", "user": user, "id": id, "body": body,
        ]).value
        if let error = response.error {
            throw ApiError.server(error)
        }
        return response.letters
    }

    // MARK: - Notes / messages (functions/api/notes.js)

    /// GET /api/notes.
    func notes() async throws -> NotesResponse {
        try await get("api/notes")
    }

    /// POST {note: {id, title, body, date, author}, sha?} — a bare
    /// note object is an add; the id is minted on-device, like the
    /// website's (millis + random).
    func addNote(title: String, body: String, author: String, sha: String?) async throws -> NotesResponse {
        var payload: [String: Any] = [
            "note": [
                "id": "\(Int(Date().timeIntervalSince1970 * 1000))-\(Int.random(in: 0..<1_000_000))",
                "title": title,
                "body": body,
                "date": ISO8601DateFormatter().string(from: Date()),
                "author": author,
            ] as [String: Any],
        ]
        if let sha { payload["sha"] = sha }
        let response: NoteActionResponse = try await post("api/notes", body: payload).value
        if let error = response.error {
            throw ApiError.server(error)
        }
        return try await notes()
    }

    /// POST {action: "edit", id, note: {title, body}, currentUser, sha?}.
    func editNote(id: String, title: String, body: String, user: String, sha: String?) async throws -> NotesResponse {
        var payload: [String: Any] = [
            "action": "edit", "id": id,
            "note": ["title": title, "body": body],
            "currentUser": user,
        ]
        if let sha { payload["sha"] = sha }
        let response: NoteActionResponse = try await post("api/notes", body: payload).value
        if let error = response.error {
            throw ApiError.server(error)
        }
        return try await notes()
    }

    /// POST {action: "delete", id, note, currentUser, sha?} — only the
    /// writer may delete, unless the other person protected the note.
    func deleteNote(_ note: Note, user: String, sha: String?) async throws -> NotesResponse {
        let encoder = JSONEncoder()
        let noteData = try encoder.encode(note)
        guard let noteDict = try JSONSerialization.jsonObject(with: noteData) as? [String: Any] else {
            throw ApiError.badResponse
        }
        var payload: [String: Any] = [
            "action": "delete", "id": note.id, "note": noteDict, "currentUser": user,
        ]
        if let sha { payload["sha"] = sha }
        let response: NoteActionResponse = try await post("api/notes", body: payload).value
        if let error = response.error {
            throw ApiError.server(error)
        }
        return try await notes()
    }

    /// POST {action: "lock"|"unlock", id, currentUser, sha?}.
    func setNoteLock(_ note: Note, lock: Bool, user: String, sha: String?) async throws -> NotesResponse {
        var payload: [String: Any] = [
            "action": lock ? "lock" : "unlock", "id": note.id, "currentUser": user,
        ]
        if let sha { payload["sha"] = sha }
        let response: NoteActionResponse = try await post("api/notes", body: payload).value
        if let error = response.error {
            throw ApiError.server(error)
        }
        return try await notes()
    }

    // MARK: - Love store (question-room-worker love-tasks)

    /// GET /api/question-room?view=love-tasks — bought promises.
    func loveTasks() async throws -> [LoveTask] {
        let response: LoveTasksResponse = try await get("api/question-room?view=love-tasks")
        if let error = response.error {
            throw ApiError.server(error)
        }
        return response.tasks
    }

    /// POST {action: "love-buy", user, item, cost, dueDate, dueTime,
    /// note} — the worker deducts the tokens and creates the promise
    /// (assignee is the other person). Returns the new token balance.
    /// The calendar event for the promise is added by the caller, like
    /// the website does after a buy.
    func buyLovePromise(user: String, item: LoveStoreItem, dueDate: String, dueTime: String, note: String) async throws -> Int {
        let json = try await postJSON("api/question-room", body: [
            "action": "love-buy", "user": user, "item": item.title,
            "cost": item.cost, "dueDate": dueDate, "dueTime": dueTime, "note": note,
        ])
        guard json["ok"] as? Bool == true else {
            throw ApiError.server((json["error"] as? String) ?? "Could not buy that.")
        }
        guard let tokens = (json["state"] as? [String: Any])?["tokens"] as? [String: Any],
              let balance = tokens[user] as? Int else {
            throw ApiError.server("Bought, but the new balance did not come back.")
        }
        return balance
    }

    /// POST {action: "love-complete", user, id}.
    func completeLovePromise(user: String, id: String) async throws {
        let json = try await postJSON("api/question-room", body: [
            "action": "love-complete", "user": user, "id": id,
        ])
        guard json["ok"] as? Bool == true else {
            throw ApiError.server((json["error"] as? String) ?? "Could not mark that done.")
        }
    }

    // MARK: - Kiss permission (functions/api/kiss-permission.js)

    /// GET /api/kiss-permission?user=… — Charlotte's kiss-welcome state.
    func kissState(user: String) async throws -> KissState? {
        let response: KissPermissionResponse = try await get("api/kiss-permission?user=\(user)")
        return response.state
    }

    /// POST {user: "Charlotte", welcome} — Charlotte only; the server
    /// enforces it.
    func setKissWelcome(_ welcome: Bool) async throws -> KissState? {
        let response: KissPermissionResponse = try await post(
            "api/kiss-permission", body: ["user": "Charlotte", "welcome": welcome]
        ).value
        guard response.ok else {
            throw ApiError.server(response.error ?? "Could not update this setting.")
        }
        return response.state
    }

    // MARK: - Playful state + discoveries (question-room-worker)

    /// GET /api/question-room?view=playful-state — tokens and finds.
    func playfulState() async throws -> PlayfulStateResponse {
        try await get("api/question-room?view=playful-state")
    }

    /// GET /api/question-room?view=discoveries&user=… — found ids.
    func discoveries(user: String) async throws -> [String] {
        let response: DiscoveriesResponse = try await get("api/question-room?view=discoveries&user=\(user)")
        return response.found
    }

    /// POST {action: "discover", user, id} — best-effort mirror of a
    /// local find, so it stays shared between both phones when online.
    func reportDiscovery(user: String, id: String) async {
        _ = try? await postJSON("api/question-room", body: [
            "action": "discover", "user": user, "id": id,
        ])
    }

    /// POST {action: "playful-find", user, emoji, rare} — best-effort
    /// mirror of a rare playful find.
    func reportRareFind(user: String, emoji: String) async {
        _ = try? await postJSON("api/question-room", body: [
            "action": "playful-find", "user": user, "emoji": emoji, "rare": true,
        ])
    }

    // MARK: - Watch together (functions/api/watch-together.js)

    /// GET /api/watch-together — the shared queue + now-playing state.
    func watchQueue() async throws -> WatchQueueResponse {
        let response: WatchQueueResponse = try await get("api/watch-together")
        if let error = response.error {
            throw ApiError.server(error)
        }
        return response
    }

    private func watchAction(_ body: [String: Any]) async throws -> WatchQueueResponse {
        let response: WatchQueueResponse = try await post("api/watch-together", body: body).value
        if let error = response.error {
            throw ApiError.server(error)
        }
        return response
    }

    /// POST {action: "add", videoId, addedBy}.
    func addWatchVideo(videoId: String, addedBy: String) async throws -> WatchQueueResponse {
        try await watchAction(["action": "add", "videoId": videoId, "addedBy": addedBy])
    }

    /// POST {action: "watch", id, watched}.
    func setWatchWatched(id: String, watched: Bool) async throws -> WatchQueueResponse {
        try await watchAction(["action": "watch", "id": id, "watched": watched])
    }

    /// POST {action: "remove", id}.
    func removeWatchVideo(id: String) async throws -> WatchQueueResponse {
        try await watchAction(["action": "remove", "id": id])
    }

    /// POST {action: "play", videoId, state, position, updatedBy} —
    /// broadcasts "I pressed play/pause" to the shared now-playing
    /// state, exactly like watch.html does. Playback itself opens in
    /// the YouTube app; there is no embedded player.
    func playWatchVideo(videoId: String, state: String, position: Double, updatedBy: String) async throws -> WatchQueueResponse {
        try await watchAction([
            "action": "play", "videoId": videoId, "state": state,
            "position": position, "updatedBy": updatedBy,
        ])
    }

    /// POST {action: "stop"}.
    func stopWatch() async throws -> WatchQueueResponse {
        try await watchAction(["action": "stop"])
    }

    // MARK: - Gallery photo upload (gallery.js upload flow)

    /// POST /api/gallery {action: "register-google-photo", mediaItemId,
    /// name, contentType, size, albums} — registers a photo already
    /// uploaded to Google Photos in the gallery index. The server
    /// requires at least one album and a known image content type.
    func registerGooglePhoto(mediaItemId: String, name: String, contentType: String, size: Int, albums: [String]) async throws {
        let json = try await postJSON("api/gallery", body: [
            "action": "register-google-photo",
            "mediaItemId": mediaItemId,
            "name": name,
            "contentType": contentType,
            "size": size,
            "albums": albums,
        ])
        guard json["ok"] as? Bool == true else {
            throw ApiError.server((json["error"] as? String) ?? "Google Photos saved the image, but our gallery could not index it.")
        }
    }
}
