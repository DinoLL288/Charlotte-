import XCTest

// Tests for the batch 5 data layer: YouTube upload helpers, the
// offline queue, and the update check. They run on Luke's Mac with
// `xcodebuild test -scheme CharlotteLuke` — there is no Xcode or
// Swift toolchain on the build VM, so nothing here has run yet.
final class Batch5Tests: XCTestCase {

    // MARK: - YouTube upload helpers (YoutubeUpload)

    func testHasYoutubeUploadScopeNeedsBoth() {
        XCTAssertTrue(hasYoutubeUploadScope("https://www.googleapis.com/auth/youtube.upload https://www.googleapis.com/auth/youtube.readonly"))
        XCTAssertFalse(hasYoutubeUploadScope("https://www.googleapis.com/auth/youtube.upload"))
        XCTAssertFalse(hasYoutubeUploadScope("https://www.googleapis.com/auth/youtube.readonly"))
        XCTAssertFalse(hasYoutubeUploadScope(""))
        XCTAssertFalse(hasYoutubeUploadScope("https://www.googleapis.com/auth/photoslibrary.appendonly"))
    }

    func testYoutubeUploadMetadataIsUnlistedNotForKids() {
        let data = youtubeUploadMetadataJSON(title: "Our day", description: "A little film")
        let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any]
        let snippet = json?["snippet"] as? [String: Any]
        let status = json?["status"] as? [String: Any]
        XCTAssertEqual(snippet?["title"] as? String, "Our day")
        XCTAssertEqual(snippet?["description"] as? String, "A little film")
        XCTAssertEqual(snippet?["categoryId"] as? String, "22")
        XCTAssertEqual(status?["privacyStatus"] as? String, "unlisted")
        XCTAssertEqual(status?["selfDeclaredMadeForKids"] as? Bool, false)
    }

    func testYoutubeContentRange() {
        XCTAssertEqual(youtubeContentRange(offset: 0, endExclusive: 16 * 1024 * 1024, total: 40_000_000), "bytes 0-16777215/40000000")
        XCTAssertEqual(youtubeContentRange(offset: 16 * 1024 * 1024, endExclusive: 40_000_000, total: 40_000_000), "bytes 16777216-39999999/40000000")
        XCTAssertEqual(youtubeResumeRange(total: 40_000_000), "bytes */40000000")
    }

    func testParseResumeOffset() {
        XCTAssertEqual(parseResumeOffset("bytes=0-16777215"), 16_777_216)
        XCTAssertEqual(parseResumeOffset("bytes=0-0"), 1)
        XCTAssertNil(parseResumeOffset(nil))
        XCTAssertNil(parseResumeOffset(""))
        XCTAssertNil(parseResumeOffset("bytes=0-"))
        XCTAssertNil(parseResumeOffset("garbage"))
    }

    func testIsExpectedYoutubeChannel() {
        XCTAssertTrue(isExpectedYoutubeChannel("@secretdino.ll27"))
        XCTAssertTrue(isExpectedYoutubeChannel("SecretDino.LL27"))
        XCTAssertTrue(isExpectedYoutubeChannel("https://www.youtube.com/@secretdino.ll27"))
        XCTAssertFalse(isExpectedYoutubeChannel("@someone.else"))
        XCTAssertFalse(isExpectedYoutubeChannel(nil))
        XCTAssertFalse(isExpectedYoutubeChannel(""))
    }

    func testYoutubeVideoIdValidation() {
        XCTAssertTrue(isValidYoutubeVideoId("dQw4w9WgXcQ"))
        XCTAssertTrue(isValidYoutubeVideoId("aB3-_-x9yZ0"))
        XCTAssertFalse(isValidYoutubeVideoId("too-short"))
        XCTAssertFalse(isValidYoutubeVideoId("dQw4w9WgXcQ1"))
        XCTAssertFalse(isValidYoutubeVideoId("dQw4w9WgXc!"))
        XCTAssertFalse(isValidYoutubeVideoId(""))
    }

    func testParseYoutubeUploadVideoId() {
        XCTAssertEqual(parseYoutubeUploadVideoId(Data("{\"id\": \"dQw4w9WgXcQ\"}".utf8)), "dQw4w9WgXcQ")
        XCTAssertNil(parseYoutubeUploadVideoId(Data("{\"id\": \"nope\"}".utf8)))
        XCTAssertNil(parseYoutubeUploadVideoId(Data("not json".utf8)))
        XCTAssertNil(parseYoutubeUploadVideoId(Data("{}".utf8)))
    }

    func testYoutubeApiErrorMessage() {
        XCTAssertEqual(
            youtubeApiErrorMessage(Data("{\"error\": {\"message\": \"The user has exceeded the quota.\"}}".utf8), fallback: "Fallback"),
            "The user has exceeded the quota."
        )
        XCTAssertEqual(youtubeApiErrorMessage(Data("{}".utf8), fallback: "Fallback"), "Fallback")
        XCTAssertEqual(youtubeApiErrorMessage(Data("not json".utf8), fallback: "Fallback"), "Fallback")
    }

    func testVideoTitleFromFileName() {
        XCTAssertEqual(videoTitleFromFileName("our-day-at-the-beach.mp4"), "our-day-at-the-beach")
        XCTAssertEqual(videoTitleFromFileName("IMG_1234.MOV"), "IMG_1234")
        XCTAssertEqual(videoTitleFromFileName("no-extension"), "no-extension")
        XCTAssertEqual(videoTitleFromFileName(String(repeating: "a", count: 150) + ".mp4"), String(repeating: "a", count: 100))
    }

    // MARK: - Offline queue (OfflineQueue)

    func testEnqueueBathroomCollapsesToLatestState() {
        let first = QueuedOp(kind: queueKindBathroomState, user: "Luke", active: true, createdAt: 100)
        let second = QueuedOp(kind: queueKindBathroomState, user: "Luke", active: false, createdAt: 200)
        let ops = enqueueOp(enqueueOp([], first), second)
        XCTAssertEqual(ops.count, 1)
        XCTAssertEqual(ops.first?.active, false)
        XCTAssertEqual(ops.first?.id, second.id)
    }

    func testEnqueueBathroomKeepsOtherUsersSeparate() {
        let luke = QueuedOp(kind: queueKindBathroomState, user: "Luke", active: true, createdAt: 100)
        let charlotte = QueuedOp(kind: queueKindBathroomState, user: "Charlotte", active: true, createdAt: 200)
        let ops = enqueueOp(enqueueOp([], luke), charlotte)
        XCTAssertEqual(ops.count, 2)
    }

    func testEnqueueMoodDeleteCancelsQueuedLog() {
        let log = QueuedOp(kind: queueKindMoodLog, user: "Luke", date: "2026-12-04", mood: "😊", entryId: "temp-1", createdAt: 100)
        let del = QueuedOp(kind: queueKindMoodDelete, user: "Luke", date: "2026-12-04", entryId: "temp-1", createdAt: 200)
        let ops = enqueueOp(enqueueOp([], log), del)
        XCTAssertTrue(ops.isEmpty)
    }

    func testEnqueueMoodDeleteForServerEntryStaysQueued() {
        let del = QueuedOp(kind: queueKindMoodDelete, user: "Luke", date: "2026-12-04", entryId: "server-9", createdAt: 200)
        let ops = enqueueOp([], del)
        XCTAssertEqual(ops.count, 1)
        XCTAssertEqual(ops.first?.kind, queueKindMoodDelete)
    }

    func testCollapseOpsKeepsLatestBathroomAndDropsCancelledLogs() {
        let log = QueuedOp(kind: queueKindMoodLog, user: "Luke", date: "2026-12-04", mood: "😊", entryId: "temp-1", createdAt: 100)
        let del = QueuedOp(kind: queueKindMoodDelete, user: "Luke", date: "2026-12-04", entryId: "temp-1", createdAt: 200)
        let bath1 = QueuedOp(kind: queueKindBathroomState, user: "Luke", active: true, createdAt: 300)
        let bath2 = QueuedOp(kind: queueKindBathroomState, user: "Luke", active: false, createdAt: 400)
        let collapsed = collapseOps([log, del, bath1, bath2])
        XCTAssertEqual(collapsed.count, 1)
        XCTAssertEqual(collapsed.first?.kind, queueKindBathroomState)
        XCTAssertEqual(collapsed.first?.active, false)
    }

    func testApplyMoodLogAndDeleteToCache() {
        var entries: [String: [String: [MoodEntry]]] = [:]
        let op = QueuedOp(kind: queueKindMoodLog, user: "Luke", date: "2026-12-04", mood: "😊", intensity: 4, note: "good day", entryId: "temp-1")
        entries = applyMoodLogToCache(entries, op: op, nowIso: "2026-12-04T09:00:00Z")
        XCTAssertEqual(entries["Luke"]?["2026-12-04"]?.count, 1)
        XCTAssertEqual(entries["Luke"]?["2026-12-04"]?.first?.id, "temp-1")
        entries = applyMoodDeleteToCache(entries, user: "Luke", date: "2026-12-04", entryId: "temp-1")
        XCTAssertNil(entries["Luke"])
    }

    func testApplyBathroomStateToCache() {
        let base = BathroomResponse()
        let away = applyBathroomStateToCache(base, user: "Luke", active: true, nowIso: "2026-12-04T09:00:00Z")
        XCTAssertTrue(away.status["Luke"]?.active == true)
        XCTAssertEqual(away.status["Luke"]?.startedAt, "2026-12-04T09:00:00Z")
        XCTAssertNil(away.status["Luke"]?.returnedAt)
        let back = applyBathroomStateToCache(away, user: "Luke", active: false, nowIso: "2026-12-04T09:05:00Z")
        XCTAssertFalse(back.status["Luke"]?.active == true)
        XCTAssertNil(back.status["Luke"]?.startedAt)
        XCTAssertEqual(back.status["Luke"]?.returnedAt, "2026-12-04T09:05:00Z")
    }

    func testIsOfflineErrorOnlyForNetworkFailures() {
        XCTAssertTrue(isOfflineError(ApiError.offline(URLError(.notConnectedToInternet))))
        XCTAssertFalse(isOfflineError(ApiError.server("The site said no.")))
        XCTAssertFalse(isOfflineError(ApiError.badResponse))
        XCTAssertTrue(isOfflineError(URLError(.networkConnectionLost)))
        XCTAssertFalse(isOfflineError(URLError(.cancelled)))
    }

    // MARK: - Offline store round-trip (OfflineStore)

    func testOfflineStoreQueueRoundTrip() {
        let defaults = UserDefaults(suiteName: "charlotte-batch5-tests")!
        defaults.removePersistentDomain(forName: "charlotte-batch5-tests")
        defer { defaults.removePersistentDomain(forName: "charlotte-batch5-tests") }
        let store = OfflineStore(userDefaults: defaults)
        XCTAssertTrue(store.loadQueue().isEmpty)
        let op = QueuedOp(kind: queueKindMoodLog, user: "Luke", date: "2026-12-04", mood: "😊", entryId: "temp-1")
        store.saveQueue([op])
        let loaded = store.loadQueue()
        XCTAssertEqual(loaded.count, 1)
        XCTAssertEqual(loaded.first?.entryId, "temp-1")
        XCTAssertEqual(loaded.first?.mood, "😊")
        store.saveQueue([])
        XCTAssertTrue(store.loadQueue().isEmpty)
    }

    func testOfflineStoreCachedMoodRoundTrip() {
        let defaults = UserDefaults(suiteName: "charlotte-batch5-tests")!
        defaults.removePersistentDomain(forName: "charlotte-batch5-tests")
        defer { defaults.removePersistentDomain(forName: "charlotte-batch5-tests") }
        let store = OfflineStore(userDefaults: defaults)
        XCTAssertNil(store.loadCachedMood())
        let entries: [String: [String: [MoodEntry]]] = [
            "Luke": ["2026-12-04": [MoodEntry(mood: "😊", intensity: 4, note: "good", time: "09:00", id: "a1")]],
        ]
        store.saveCachedMood(entries)
        XCTAssertEqual(store.loadCachedMood()?["Luke"]?["2026-12-04"]?.first?.mood, "😊")
    }

    func testOfflineStoreCachedBathroomRoundTrip() {
        let defaults = UserDefaults(suiteName: "charlotte-batch5-tests")!
        defaults.removePersistentDomain(forName: "charlotte-batch5-tests")
        defer { defaults.removePersistentDomain(forName: "charlotte-batch5-tests") }
        let store = OfflineStore(userDefaults: defaults)
        XCTAssertNil(store.loadCachedBathroom())
        var data = BathroomResponse()
        data.status["Luke"] = BathroomStatus(active: true, startedAt: "2026-12-04T09:00:00Z", returnedAt: nil)
        store.saveCachedBathroom(data)
        XCTAssertTrue(store.loadCachedBathroom()?.status["Luke"]?.active == true)
    }

    // MARK: - Update check (UpdateCheck)

    func testIsUpdateAvailable() {
        XCTAssertTrue(isUpdateAvailable(currentSha: "aaaaaaa1111111", headSha: "bbbbbbb2222222"))
        XCTAssertFalse(isUpdateAvailable(currentSha: "aaaaaaa1111111", headSha: "AAAAAAA1111111"))
        XCTAssertFalse(isUpdateAvailable(currentSha: "unknown", headSha: "bbbbbbb2222222"))
        XCTAssertFalse(isUpdateAvailable(currentSha: "", headSha: "bbbbbbb2222222"))
        XCTAssertFalse(isUpdateAvailable(currentSha: "aaaaaaa1111111", headSha: ""))
    }

    func testShortSha() {
        XCTAssertEqual(shortSha("979ecd5abc1234"), "979ecd5")
        XCTAssertEqual(shortSha("abc"), "abc")
    }

    func testParseBranchHead() {
        let json: [String: Any] = [
            "commit": [
                "sha": "979ecd5abc1234567890",
                "commit": ["committer": ["date": "2026-12-04T05:12:00Z"]],
            ],
        ]
        let parsed = parseBranchHead(json)
        XCTAssertEqual(parsed?.sha, "979ecd5abc1234567890")
        XCTAssertEqual(parsed?.date, "2026-12-04T05:12:00Z")
        XCTAssertNil(parseBranchHead([:]))
        XCTAssertNil(parseBranchHead(["commit": ["sha": ""]]))
    }

    func testFormatUpdateHeadDate() {
        XCTAssertEqual(formatUpdateHeadDate("2026-12-04T05:12:00Z"), "4 Dec 2026")
        XCTAssertEqual(formatUpdateHeadDate(""), "")
        XCTAssertEqual(formatUpdateHeadDate("not a date"), "")
    }

    func testUpdateStatusText() {
        XCTAssertEqual(updateStatusText(for: .upToDate), "You're on the latest build.")
        XCTAssertTrue(updateStatusText(for: .unreachable).contains("Could not reach GitHub"))
        XCTAssertTrue(updateStatusText(for: .unknownBuild).contains("doesn't know its own version"))
        let available = updateStatusText(for: .available(headSha: "979ecd5abc1234", headDate: "2026-12-04T05:12:00Z"))
        XCTAssertTrue(available.contains("4 Dec 2026"))
        XCTAssertTrue(available.contains("979ecd5"))
        XCTAssertTrue(available.contains("can't update itself"))
    }
}
