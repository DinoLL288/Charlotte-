import XCTest

// Tests for the shared data layer and mood/bathroom logic. They run on
// Luke's Mac with `xcodebuild test -scheme CharlotteLuke` — there is no
// Xcode or Swift toolchain on the build VM, so nothing here has run yet.
final class CharlotteLukeTests: XCTestCase {

    // MARK: - Mood normalisation (Models / MoodLogic)

    func testNormalizePerUserShape() {
        let raw: [String: Any] = [
            "moods": [
                "Luke": ["2026-12-03": [["mood": "😊", "intensity": 4, "note": "good day", "time": "09:00", "id": "a1"]]],
                "Charlotte": ["2026-12-03": [["mood": "🥰", "intensity": 5, "id": "b1"]]],
            ]
        ]
        let out = normalizeMoodData(raw)
        XCTAssertEqual(out["Luke"]?["2026-12-03"]?.count, 1)
        XCTAssertEqual(out["Luke"]?["2026-12-03"]?.first?.mood, "😊")
        XCTAssertEqual(out["Luke"]?["2026-12-03"]?.first?.intensity, 4)
        XCTAssertEqual(out["Charlotte"]?["2026-12-03"]?.first?.mood, "🥰")
    }

    func testNormalizePostShapeUsesEntriesKey() {
        let raw: [String: Any] = [
            "ok": true,
            "entries": ["Luke": ["2026-12-04": [["mood": "💛", "intensity": 3, "id": "c1"]]]],
        ]
        let out = normalizeMoodData(raw)
        XCTAssertEqual(out["Luke"]?["2026-12-04"]?.first?.mood, "💛")
    }

    func testNormalizeSingleObjectDayValue() {
        let raw: [String: Any] = [
            "moods": ["Luke": ["2026-12-02": ["mood": "😴", "intensity": 2, "id": "d1"]]]
        ]
        let out = normalizeMoodData(raw)
        XCTAssertEqual(out["Luke"]?["2026-12-02"]?.count, 1)
    }

    func testNormalizeBareEmojiStringEntry() {
        // Old format: the entry is just the emoji string.
        let raw: [String: Any] = [
            "moods": ["Charlotte": ["2026-12-01": ["😢"]]]
        ]
        let out = normalizeMoodData(raw)
        XCTAssertEqual(out["Charlotte"]?["2026-12-01"]?.first?.mood, "😢")
        XCTAssertEqual(out["Charlotte"]?["2026-12-01"]?.first?.intensity, 3)
    }

    func testNormalizeSingleUserShapeHasBlankPerson() {
        let raw: [String: Any] = [
            "moods": ["2026-12-03": [["mood": "😊", "id": "e1"]]]
        ]
        let out = normalizeMoodData(raw)
        XCTAssertEqual(out[""]?["2026-12-03"]?.first?.mood, "😊")
    }

    // MARK: - Mood stats

    private func entriesFor(days: [String: [MoodEntry]]) -> [String: [MoodEntry]] { days }

    func testMoodStatsStreakSkipsTodayNotLogged() throws {
        // Today is 2026-12-04 (a Friday). Logged 3rd, 2nd, 1st — streak 3.
        let today = try XCTUnwrap(dateFromKey("2026-12-04"))
        let entries = entriesFor(days: [
            "2026-12-03": [MoodEntry(mood: "😊")],
            "2026-12-02": [MoodEntry(mood: "😊")],
            "2026-12-01": [MoodEntry(mood: "😔")],
        ])
        let stats = moodStats(entries, today: today)
        XCTAssertEqual(stats.streak, 3)
        XCTAssertEqual(stats.loggedDays, 3)
        XCTAssertEqual(stats.topMood, "😊")
        XCTAssertEqual(stats.avgIntensity, "3.0")
    }

    func testMoodStatsStreakBreaksOnGap() throws {
        let today = try XCTUnwrap(dateFromKey("2026-12-04"))
        let entries = entriesFor(days: [
            "2026-12-04": [MoodEntry(mood: "😊")],
            "2026-12-02": [MoodEntry(mood: "😊")],
        ])
        XCTAssertEqual(moodStats(entries, today: today).streak, 1)
    }

    func testMoodTrendTopSix() throws {
        let today = try XCTUnwrap(dateFromKey("2026-12-04"))
        let entries: [String: [MoodEntry]] = [
            "2026-12-01": [MoodEntry(mood: "😊"), MoodEntry(mood: "😊"), MoodEntry(mood: "😊")],
            "2026-12-02": [MoodEntry(mood: "🥰"), MoodEntry(mood: "🥰")],
            "2026-12-03": [MoodEntry(mood: "😔")],
            "2026-12-04": [MoodEntry(mood: "😢")],
        ]
        let trend = moodTrend(entries, today: today)
        XCTAssertEqual(trend.first?.mood, "😊")
        XCTAssertEqual(trend.first?.count, 3)
        XCTAssertLessThanOrEqual(trend.count, 6)
    }

    // MARK: - Perth dates

    func testPerthDateKey() {
        // 2026-12-04 00:30 UTC is 2026-12-04 08:30 in Perth (+08:00).
        let date = Date(timeIntervalSince1970: 1796344200) // 2026-12-04T00:30:00Z
        XCTAssertEqual(perthDateKey(date), "2026-12-04")
    }

    // MARK: - Bathroom breaks

    func testBuildBreaksPairsStartAndReturn() {
        let events = [
            BathroomEventModel(id: "1", user: "Luke", action: "start", at: "2026-12-04T01:00:00Z"),
            BathroomEventModel(id: "2", user: "Luke", action: "return", at: "2026-12-04T01:05:00Z"),
        ]
        let breaks = buildBathroomBreaks(events)
        XCTAssertEqual(breaks.count, 1)
        XCTAssertEqual(breaks[0].startAt, "2026-12-04T01:00:00Z")
        XCTAssertEqual(breaks[0].endAt, "2026-12-04T01:05:00Z")
        XCTAssertFalse(breaks[0].returnMissing)
    }

    func testBuildBreaksOpenBreakIsReturnMissing() {
        let events = [
            BathroomEventModel(id: "1", user: "Charlotte", action: "start", at: "2026-12-04T01:00:00Z"),
        ]
        let breaks = buildBathroomBreaks(events)
        XCTAssertEqual(breaks.count, 1)
        XCTAssertTrue(breaks[0].returnMissing)
        XCTAssertNil(breaks[0].endAt)
    }

    func testBuildBreaksSecondStartMarksFirstReturnMissing() {
        let events = [
            BathroomEventModel(id: "1", user: "Luke", action: "start", at: "2026-12-04T01:00:00Z"),
            BathroomEventModel(id: "2", user: "Luke", action: "start", at: "2026-12-04T02:00:00Z"),
            BathroomEventModel(id: "3", user: "Luke", action: "return", at: "2026-12-04T02:04:00Z"),
        ]
        let breaks = buildBathroomBreaks(events)
        XCTAssertEqual(breaks.count, 2)
        // Newest first: the finished break, then the return-missing one.
        XCTAssertFalse(breaks[0].returnMissing)
        XCTAssertTrue(breaks[1].returnMissing)
    }

    func testBuildBreaksDedupesAddedLaterSameMinute() {
        let events = [
            BathroomEventModel(id: "1", user: "Luke", action: "start", at: "2026-12-03T01:00:10Z", addedLater: true),
            BathroomEventModel(id: "2", user: "Luke", action: "start", at: "2026-12-03T01:00:45Z", addedLater: true),
            BathroomEventModel(id: "3", user: "Luke", action: "return", at: "2026-12-03T01:05:00Z", addedLater: true),
        ]
        XCTAssertEqual(buildBathroomBreaks(events).count, 1)
    }

    func testBuildBreaksReturnWithoutStart() {
        let events = [
            BathroomEventModel(id: "1", user: "Luke", action: "return", at: "2026-12-04T01:05:00Z"),
        ]
        let breaks = buildBathroomBreaks(events)
        XCTAssertEqual(breaks.count, 1)
        XCTAssertNil(breaks[0].startAt)
        XCTAssertEqual(breaks[0].endAt, "2026-12-04T01:05:00Z")
    }

    // MARK: - Bathroom leaderboard

    func testLeaderboardCountsByPeriod() throws {
        let today = try XCTUnwrap(dateFromKey("2026-12-04"))
        let daily = [
            "2026-12-04": ["Luke": 2, "Charlotte": 1],
            "2026-12-01": ["Luke": 1, "Charlotte": 3],
            "2026-11-30": ["Luke": 5, "Charlotte": 0],
            "2025-12-04": ["Luke": 9, "Charlotte": 9],
        ]
        let allTime = ["Luke": 50, "Charlotte": 40]
        XCTAssertEqual(bathroomLeaderboardCounts(daily: daily, allTime: allTime, period: "day", today: today)["Luke"], 2)
        XCTAssertEqual(bathroomLeaderboardCounts(daily: daily, allTime: allTime, period: "month", today: today)["Charlotte"], 4)
        XCTAssertEqual(bathroomLeaderboardCounts(daily: daily, allTime: allTime, period: "year", today: today)["Luke"], 8)
        XCTAssertEqual(bathroomLeaderboardCounts(daily: daily, allTime: allTime, period: "all", today: today)["Luke"], 50)
    }

    func testBathroomDayLabels() throws {
        let today = try XCTUnwrap(dateFromKey("2026-12-04"))
        XCTAssertEqual(bathroomDayLabel("2026-12-04", today: today), "Today")
        XCTAssertEqual(bathroomDayLabel("2026-12-03", today: today), "Yesterday")
        XCTAssertEqual(bathroomDayLabel("2026-11-30", today: today), "Monday, 30 November 2026")
    }

    // MARK: - Live-room message parsing

    func testParseRoomState() {
        let json: [String: Any] = [
            "type": "state",
            "online": ["Luke", "Charlotte"],
            "ready": ["Luke": true, "Charlotte": false],
            "open": true,
        ]
        let (online, ready, open) = parseRoomState(json)
        XCTAssertEqual(online, ["Luke", "Charlotte"])
        XCTAssertEqual(ready["Luke"], true)
        XCTAssertEqual(ready["Charlotte"], false)
        XCTAssertTrue(open)
    }

    func testParseBathroomMessageSingleEvent() {
        let json: [String: Any] = [
            "type": "bathroom",
            "event": ["id": "ev-1", "user": "Luke", "action": "start"],
        ]
        XCTAssertEqual(parseBathroomMessage(json), ["ev-1"])
    }

    func testParseBathroomMessageEventArray() {
        let json: [String: Any] = [
            "type": "bathroom",
            "event": [["id": "ev-1"], ["id": "ev-2"]],
        ]
        XCTAssertEqual(parseBathroomMessage(json), ["ev-1", "ev-2"])
    }

    func testParseBathroomMessageNoEvent() {
        XCTAssertEqual(parseBathroomMessage(["type": "bathroom"]), [])
    }

    func testLiveMessageType() {
        XCTAssertEqual(liveMessageType(["type": "refresh"]), "refresh")
        XCTAssertNil(liveMessageType(["status": [:]]))
    }

    // MARK: - Models

    func testBuiltInMoodsAreThirteen() {
        XCTAssertEqual(builtInMoods.count, 13)
        XCTAssertEqual(builtInMoods.map { $0.label },
                       ["Loved", "Happy", "Calm", "Tired", "Unsure", "Stressed", "Low",
                        "Sad", "Anxious", "Angry", "Depressed", "Numb", "Overwhelmed"])
    }

    func testMoodLabelFallsBackToCustom() {
        let customs = [CustomMood(id: "c1", emoji: "🥹", name: "Touched", author: "Luke")]
        XCTAssertEqual(moodLabel("🥹", customs: customs), "Touched")
        XCTAssertEqual(moodLabel("😊"), "Happy")
        XCTAssertEqual(moodLabel("🦄"), "")
    }

    func testBathroomResponseDecodesWithDefaults() throws {
        // Missing keys must fall back to defaults, not throw — the site
        // has years of odd records.
        let data = #"{"status": {"Luke": {"active": true, "startedAt": "2026-12-04T01:00:00Z"}}}"#.data(using: .utf8)!
        let response = try JSONDecoder().decode(BathroomResponse.self, from: data)
        XCTAssertTrue(response.status["Luke"]?.active ?? false)
        XCTAssertTrue(response.events.isEmpty)
        XCTAssertTrue(response.stats.allTime.isEmpty)
    }

    func testLoginResponseDecodes() throws {
        let data = #"{"ok": true, "user": "Luke"}"#.data(using: .utf8)!
        let response = try JSONDecoder().decode(LoginResponse.self, from: data)
        XCTAssertTrue(response.ok)
        XCTAssertEqual(response.user, "Luke")
    }
}
