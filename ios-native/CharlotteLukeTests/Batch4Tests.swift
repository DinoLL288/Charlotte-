import XCTest

// Tests for the batch-4 logic layer (Batch4Logic, Batch4Models,
// GalleryUpload helpers). They run on Luke's Mac with
// `xcodebuild test -scheme CharlotteLuke` — there is no Xcode or
// Swift toolchain on the build VM, so nothing here has run yet.
final class Batch4Tests: XCTestCase {

    // MARK: - Advent

    func testAdventDoorUnlocksOnItsDay() {
        let dec4 = dateFromKey("2026-12-04")!
        XCTAssertTrue(isAdventDoorUnlocked(day: 4, now: dec4))
        XCTAssertFalse(isAdventDoorUnlocked(day: 5, now: dec4))
        XCTAssertFalse(isAdventDoorUnlocked(day: 25, now: dec4))
        XCTAssertTrue(isAdventDoorUnlocked(day: 25, now: dateFromKey("2026-12-25")!))
        XCTAssertTrue(isAdventDoorUnlocked(day: 1, now: dateFromKey("2026-12-26")!))
    }

    func testAdventDoorLockedBeforeDecemberAndOpenAfterYear() {
        XCTAssertFalse(isAdventDoorUnlocked(day: 1, now: dateFromKey("2026-11-30")!))
        XCTAssertFalse(isAdventDoorUnlocked(day: 1, now: dateFromKey("2025-12-25")!))
        XCTAssertTrue(isAdventDoorUnlocked(day: 25, now: dateFromKey("2027-01-05")!))
        XCTAssertFalse(isAdventDoorUnlocked(day: 0, now: dateFromKey("2026-12-25")!))
        XCTAssertFalse(isAdventDoorUnlocked(day: 26, now: dateFromKey("2026-12-25")!))
    }

    func testAdventDoorOpensLabel() {
        let dec4 = dateFromKey("2026-12-04")!
        XCTAssertEqual(adventDoorOpensLabel(day: 5, now: dec4), "Opens tomorrow")
        XCTAssertEqual(adventDoorOpensLabel(day: 6, now: dec4), "Opens in 2 days")
        XCTAssertEqual(adventDoorOpensLabel(day: 25, now: dec4), "Opens in 21 days")
    }

    func testAdventDoorState() {
        let dec4 = dateFromKey("2026-12-04")!
        XCTAssertEqual(adventDoorState(day: 4, now: dec4, opened: []), .ready)
        XCTAssertEqual(adventDoorState(day: 4, now: dec4, opened: [4]), .opened)
        XCTAssertEqual(adventDoorState(day: 10, now: dec4, opened: []), .locked)
    }

    func testAdventOpenDoorNeverReopensALockedDoor() {
        let dec4 = dateFromKey("2026-12-04")!
        XCTAssertEqual(adventOpenDoor(opened: [], day: 10, now: dec4), [])
        XCTAssertEqual(adventOpenDoor(opened: [4], day: 4, now: dec4), [4])
        XCTAssertEqual(normalizeAdventOpened([0, 3, 3, 26, 1]), [1, 3])
    }

    func testAdventTotalTokens() {
        // 5 + 5 + 10 + 5 + 5 + 10 across the six token doors.
        XCTAssertEqual(adventTotalTokens(), 40)
        XCTAssertEqual(adventSurprises.count, 25)
        XCTAssertEqual(adventGridOrder.count, 25)
        XCTAssertEqual(Set(adventGridOrder), Set(1...25))
    }

    // MARK: - Love store

    func testFindLoveStoreItem() {
        XCTAssertEqual(findLoveStoreItem("hug")?.cost, 6)
        XCTAssertEqual(findLoveStoreItem("fullday")?.cost, 15)
        XCTAssertNil(findLoveStoreItem("nope"))
    }

    func testHiddenKissTask() {
        XCTAssertTrue(isHiddenKissTask("Morning kiss"))
        XCTAssertTrue(isHiddenKissTask("goodnight kiss for Charlotte"))
        XCTAssertFalse(isHiddenKissTask("Hug at school"))
        XCTAssertFalse(isHiddenKissTask("Kiss and tell")) // no morning/goodnight
    }

    func testLovePromiseAssigneeAndTitle() {
        XCTAssertEqual(lovePromiseAssignee(buyer: "Luke"), "Charlotte")
        XCTAssertEqual(lovePromiseAssignee(buyer: "Charlotte"), "Luke")
        XCTAssertEqual(
            lovePromiseCalendarTitle(itemTitle: "Hug at school", other: "Charlotte"),
            "Love promise: Hug at school (for Charlotte)"
        )
    }

    // MARK: - Secrets

    func testSecretsProgressStages() {
        var progress = secretsProgress(found: [])
        XCTAssertEqual(progress.stage, 1)
        XCTAssertFalse(progress.complete)
        progress = secretsProgress(found: ["w1", "w2", "w3"])
        XCTAssertEqual(progress.stage, 2)
        XCTAssertEqual(progress.whispers, 3)
        progress = secretsProgress(found: ["w1", "w2", "w3", "riddle"])
        XCTAssertEqual(progress.stage, 3)
        XCTAssertTrue(progress.riddleSolved)
        progress = secretsProgress(found: ["w1", "w2", "w3", "riddle", "1", "2", "3", "4", "5"])
        XCTAssertTrue(progress.complete)
        XCTAssertEqual(secretsStageLabel(progress), "All secrets found! 🎉")
    }

    func testSecretsRiddleAnswer() {
        XCTAssertTrue(isSecretsRiddleAnswer("memory"))
        XCTAssertTrue(isSecretsRiddleAnswer("Memories!"))
        XCTAssertTrue(isSecretsRiddleAnswer("  MEMORY "))
        XCTAssertFalse(isSecretsRiddleAnswer("memorie"))
        XCTAssertFalse(isSecretsRiddleAnswer(""))
    }

    func testSecretsMergeFound() {
        XCTAssertEqual(secretsMergeFound(["w1"], ids: ["w2", "w1", ""]), ["w1", "w2"])
    }

    // MARK: - Journey

    func testJourneyFinalMessage() {
        XCTAssertEqual(journeyFinalMessage, "YOU ARE MY FAVOURITE ADVENTURE")
        XCTAssertEqual(journeyStops.count, 5)
    }

    func testJourneyAnswers() {
        XCTAssertTrue(isJourneyCorrectAnswer(journeyStops[0], guess: "you"))
        XCTAssertTrue(isJourneyCorrectAnswer(journeyStops[0], guess: "You!"))
        XCTAssertFalse(isJourneyCorrectAnswer(journeyStops[0], guess: "me"))
        XCTAssertTrue(isJourneyCorrectAnswer(journeyStops[3], guess: "favorite"))
        XCTAssertTrue(isJourneyCorrectAnswer(journeyStops[3], guess: "favourite"))
        XCTAssertTrue(isJourneyCorrectAnswer(journeyStops[4], guess: "adventure"))
    }

    func testJourneyCollectedWords() {
        let solved: Set<String> = ["journey-1", "journey-3"]
        XCTAssertEqual(journeyCollectedWords(solved), ["YOU", nil, "MY", nil, nil])
        XCTAssertEqual(journeySolvedCount(solved), 2)
        XCTAssertFalse(isJourneyComplete(solved))
        XCTAssertEqual(journeyNextUnsolvedStop(solved)?.id, "journey-2")
        XCTAssertTrue(isJourneyComplete(Set(journeyStops.map { $0.id })))
    }

    // MARK: - Milestones

    func testDaysTogether() {
        XCTAssertEqual(daysTogether(now: dateFromKey("2026-12-04")!), 39)
        XCTAssertEqual(daysTogether(now: dateFromKey("2026-10-26")!), 0)
        XCTAssertEqual(daysTogether(now: dateFromKey("2026-10-25")!), 0)
    }

    func testNextMilestone() {
        let next = nextMilestone(days: 39)!
        XCTAssertEqual(next.target, 50)
        XCTAssertEqual(next.inDays, 11)
        XCTAssertEqual(perthDateKey(next.date), "2026-12-15")
        XCTAssertEqual(nextMilestone(days: 1000)?.target, 1095) // 365 × 3 beats 1100
    }

    func testMoodStreaks() {
        let today = dateFromKey("2026-12-04")!
        let three = moodStreaks(dateKeys: ["2026-12-04", "2026-12-03", "2026-12-02"], today: today)
        XCTAssertEqual(three, MoodStreaks(current: 3, longest: 3))
        // Today unlogged: the streak still counts back from yesterday.
        let two = moodStreaks(dateKeys: ["2026-12-03", "2026-12-02", "2026-11-28"], today: today)
        XCTAssertEqual(two, MoodStreaks(current: 2, longest: 2))
        // A gap breaks the current streak but not the longest.
        let gapped = moodStreaks(dateKeys: ["2026-12-04", "2026-12-01", "2026-11-30", "2026-11-29"], today: today)
        XCTAssertEqual(gapped, MoodStreaks(current: 1, longest: 3))
    }

    func testTotalMoodsAndEvents() {
        let moods: [String: [String: [MoodEntry]]] = [
            "Luke": ["2026-12-03": [MoodEntry(mood: "😊"), MoodEntry(mood: "💛")]],
            "Charlotte": ["2026-12-03": [MoodEntry(mood: "🥰")]],
        ]
        XCTAssertEqual(totalMoods(moods), 3)
        XCTAssertEqual(totalEvents(["2026-12-03": [CalendarEvent(), CalendarEvent()]]), 2)
    }

    // MARK: - Achievements

    func testAchievementSplit() {
        var stats = AchievementStats(days: 39)
        let (earned, locked) = splitAchievements(stats)
        XCTAssertTrue(earned.contains { $0.id == "days-7" })
        XCTAssertTrue(earned.contains { $0.id == "days-30" })
        XCTAssertFalse(earned.contains { $0.id == "days-100" })
        XCTAssertTrue(locked.contains { $0.id == "days-100" })
        stats.notes = 1
        XCTAssertTrue(splitAchievements(stats).earned.contains { $0.id == "first-note" })
        stats.tokens = 200
        XCTAssertTrue(splitAchievements(stats).earned.contains { $0.id == "token-200" })
        XCTAssertEqual(achievementBadges.count, 18)
    }

    // MARK: - On this day

    func testDescribeWhen() {
        let today = dateFromKey("2026-12-04")!
        XCTAssertEqual(describeWhen(date: dateFromKey("2026-12-04")!, today: today), "today")
        XCTAssertEqual(describeWhen(date: dateFromKey("2025-12-04")!, today: today), "a year ago today")
        XCTAssertEqual(describeWhen(date: dateFromKey("2024-12-04")!, today: today), "2 years ago today")
        XCTAssertEqual(describeWhen(date: dateFromKey("2026-12-03")!, today: today), "yesterday")
        XCTAssertEqual(describeWhen(date: dateFromKey("2026-12-01")!, today: today), "3 days ago")
        XCTAssertEqual(describeWhen(date: dateFromKey("2026-11-25")!, today: today), "last week")
        XCTAssertEqual(describeWhen(date: dateFromKey("2026-11-04")!, today: today), "4 weeks ago")
        XCTAssertEqual(describeWhen(date: dateFromKey("2026-06-04")!, today: today), "6 months ago")
        XCTAssertEqual(describeWhen(date: dateFromKey("2023-05-01")!, today: today), "on 1 May 2023")
    }

    func testPickOnThisDaySameDayWins() {
        let moods: [String: [String: [MoodEntry]]] = [
            "Luke": [
                "2025-12-04": [MoodEntry(mood: "😊", note: "a year ago")],
                "2026-12-01": [MoodEntry(mood: "💛")],
            ],
        ]
        let result = pickOnThisDay(moods: moods, photos: [], today: dateFromKey("2026-12-04")!)
        XCTAssertEqual(result.kind, "same-day")
        XCTAssertEqual(result.heading, "a year ago today")
        XCTAssertEqual(result.moods.count, 1)
        XCTAssertEqual(result.moods.first?.emoji, "😊")
    }

    func testPickOnThisDayNone() {
        let result = pickOnThisDay(moods: [:], photos: [], today: dateFromKey("2026-12-04")!)
        XCTAssertEqual(result.kind, "none")
    }

    func testPickOnThisDayRecentFallback() {
        let moods: [String: [String: [MoodEntry]]] = [
            "Charlotte": ["2026-12-02": [MoodEntry(mood: "🥰", note: "good day")]],
        ]
        let result = pickOnThisDay(moods: moods, photos: [], today: dateFromKey("2026-12-04")!)
        XCTAssertEqual(result.kind, "recent")
        XCTAssertEqual(result.moods.first?.whenText, "2 days ago")
    }

    // MARK: - Photo of the day

    func testPickPhotoOfTheDayIsDeterministic() {
        func photo(_ id: String) -> ResolvedPhoto {
            ResolvedPhoto(
                photo: GalleryPhoto(id: id, name: id, album: "General", uploadedAt: "2026-11-01T00:00:00.000Z", url: "https://example.test/\(id)", fullUrl: "https://example.test/\(id)"),
                thumbUrl: "https://example.test/\(id)",
                fullUrl: "https://example.test/\(id)"
            )
        }
        let photos = [photo("c"), photo("a"), photo("b")]
        let first = pickPhotoOfTheDay(photos: photos, dateKey: "2026-12-04")
        let second = pickPhotoOfTheDay(photos: photos, dateKey: "2026-12-04")
        XCTAssertEqual(first?.photo.id, second?.photo.id)
        XCTAssertNil(pickPhotoOfTheDay(photos: [], dateKey: "2026-12-04"))
        XCTAssertEqual(photoDayCaption(photo("a")), "From Our memories")
    }

    func testPhotoOfTheDayDateFromNameStamp() {
        let photo = ResolvedPhoto(
            photo: GalleryPhoto(id: "x", name: "1764300000000-memory.jpg", uploadedAt: ""),
            thumbUrl: "", fullUrl: "https://example.test/x"
        )
        XCTAssertNotNil(photoOfTheDayDate(photo))
    }

    // MARK: - Story

    func testStoryCalendarEventFilter() {
        var call = CalendarEvent(title: "Call with Charlotte")
        call.kind = "whatsapp-call"
        XCTAssertFalse(isStoryCalendarEvent(call))
        XCTAssertFalse(isStoryCalendarEvent(CalendarEvent(title: "My job shift")))
        XCTAssertFalse(isStoryCalendarEvent(CalendarEvent(title: "Test event")))
        XCTAssertFalse(isStoryCalendarEvent(CalendarEvent(title: "Wash hair")))
        XCTAssertTrue(isStoryCalendarEvent(CalendarEvent(title: "Dinner together")))
        XCTAssertFalse(isStoryCalendarEvent(CalendarEvent(title: "")))
    }

    func testStoryAddsTogetherSinceWhenMissing() {
        let entries = buildStoryEntries(StoryInput(now: dateFromKey("2026-12-04")!))
        XCTAssertTrue(entries.contains { $0.id == "milestone-together" })
        XCTAssertTrue(entries.contains { $0.id == "milestone-birthday" })
        XCTAssertTrue(entries.contains { $0.id == "milestone-anniversary" })
        // A moment already marking that day replaces the fixed one.
        let withMoment = buildStoryEntries(StoryInput(
            moments: [TimelineMoment(id: "m1", date: "2026-10-26", title: "We started Dating", body: "", author: "Luke")],
            now: dateFromKey("2026-12-04")!
        ))
        XCTAssertFalse(withMoment.contains { $0.id == "milestone-together" })
        XCTAssertTrue(withMoment.contains { $0.id == "moment-m1" })
    }

    func testStoryNextOccurrence() {
        XCTAssertEqual(perthDateKey(storyNextOccurrence(monthDay: "03-09", now: dateFromKey("2026-12-04")!)!), "2027-03-09")
        XCTAssertEqual(perthDateKey(storyNextOccurrence(monthDay: "12-04", now: dateFromKey("2026-12-04")!)!), "2026-12-04")
        XCTAssertEqual(perthDateKey(storyNextOccurrence(monthDay: "10-26", now: dateFromKey("2026-12-04")!)!), "2027-10-26")
    }

    func testStoryShareText() {
        let text = buildStoryShareText(now: dateFromKey("2026-12-04")!, momentCount: 3)
        XCTAssertTrue(text.contains("39 days and counting"))
        XCTAssertTrue(text.contains("3 moments in our story"))
    }

    func testFirstMoodPerMonth() {
        let moods: [String: [String: [MoodEntry]]] = [
            "Luke": [
                "2026-11-05": [MoodEntry(mood: "😊")],
                "2026-11-20": [MoodEntry(mood: "💛")],
                "2026-12-01": [MoodEntry(mood: "🥰")],
            ],
        ]
        let markers = firstMoodPerMonth(moods)
        XCTAssertEqual(markers.count, 2)
        XCTAssertEqual(markers.first?.dateKey, "2026-11-05")
        XCTAssertEqual(markers.last?.dateKey, "2026-12-01")
    }

    // MARK: - Watch together

    func testParseYouTubeId() {
        XCTAssertEqual(parseYouTubeId("https://www.youtube.com/watch?v=dQw4w9WgXcQ"), "dQw4w9WgXcQ")
        XCTAssertEqual(parseYouTubeId("https://youtu.be/dQw4w9WgXcQ"), "dQw4w9WgXcQ")
        XCTAssertEqual(parseYouTubeId("https://www.youtube.com/shorts/dQw4w9WgXcQ"), "dQw4w9WgXcQ")
        XCTAssertEqual(parseYouTubeId("https://www.youtube.com/embed/dQw4w9WgXcQ"), "dQw4w9WgXcQ")
        XCTAssertEqual(parseYouTubeId("dQw4w9WgXcQ"), "dQw4w9WgXcQ")
        XCTAssertNil(parseYouTubeId("hello"))
        XCTAssertNil(parseYouTubeId("https://example.com/watch?v=dQw4w9WgXcQ"))
        XCTAssertNil(parseYouTubeId(""))
    }

    func testWatchUrlAt() {
        XCTAssertEqual(watchUrlAt(videoId: "dQw4w9WgXcQ", positionSeconds: 0), "https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        XCTAssertEqual(watchUrlAt(videoId: "dQw4w9WgXcQ", positionSeconds: 65), "https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=65s")
    }

    func testWatchSyncPosition() {
        let paused = NowPlayingState(videoId: "abc", state: "paused", position: 42, updatedAt: "2026-12-04T00:00:00.000Z")
        XCTAssertEqual(watchSyncPosition(nowPlaying: paused), 42)
        XCTAssertNil(watchSyncPosition(nowPlaying: nil))
        XCTAssertNil(watchSyncPosition(nowPlaying: NowPlayingState(videoId: "", state: "playing", position: 0, updatedAt: "")))
        // Playing 10 seconds ago: position + ~10.
        let tenAgo = ISO8601DateFormatter().string(from: Date().addingTimeInterval(-10))
        let playing = NowPlayingState(videoId: "abc", state: "playing", position: 100, updatedAt: tenAgo)
        let synced = watchSyncPosition(nowPlaying: playing)!
        XCTAssertGreaterThanOrEqual(synced, 109)
        XCTAssertLessThan(synced, 112)
    }

    func testWatchPollDelay() {
        XCTAssertEqual(watchPollDelayMs(isPlaying: true, hasVideo: true), 5_000)
        XCTAssertEqual(watchPollDelayMs(isPlaying: false, hasVideo: true), 15_000)
        XCTAssertEqual(watchPollDelayMs(isPlaying: false, hasVideo: false), 30_000)
    }

    // MARK: - Helpers

    func testChunked() {
        XCTAssertEqual(chunked([1, 2, 3, 4, 5], into: 2), [[1, 2], [3, 4], [5]])
        XCTAssertEqual(chunked([Int](), into: 50), [[Int]]())
    }

    func testSanitizedUploadFileName() {
        XCTAssertEqual(sanitizedUploadFileName("My photo #1!.jpg"), "My_photo__1_.jpg")
        XCTAssertEqual(sanitizedUploadFileName(""), "memory.jpg")
    }

    func testFormatIsoDay() {
        XCTAssertEqual(formatIsoDay("2026-12-04T10:00:00.000Z"), "4 Dec 2026")
        XCTAssertEqual(formatIsoDay("2026-12-04"), "4 Dec 2026")
    }

    func testOpenWhenBuiltinLetters() {
        XCTAssertEqual(openWhenLettersBuiltin.count, 8)
        XCTAssertEqual(openWhenLettersBuiltin.first?.id, "miss-me")
        XCTAssertTrue(openWhenLettersBuiltin.allSatisfy { !$0.body.isEmpty })
    }

    func testNotePermissions() {
        let mine = Note(id: "1", author: "Luke")
        XCTAssertTrue(mine.canDelete(currentUser: "Luke"))
        XCTAssertTrue(mine.canEdit(currentUser: "Luke"))
        XCTAssertFalse(mine.canLock(currentUser: "Luke"))
        let theirs = Note(id: "2", author: "Charlotte")
        XCTAssertFalse(theirs.canDelete(currentUser: "Luke"))
        XCTAssertTrue(theirs.canLock(currentUser: "Luke"))
        let locked = Note(id: "3", author: "Charlotte", locked: true, lockedBy: "Luke")
        XCTAssertFalse(locked.canDelete(currentUser: "Luke"))
        XCTAssertTrue(locked.canUnlock(currentUser: "Luke"))
        XCTAssertFalse(locked.canUnlock(currentUser: "Charlotte"))
    }
}
