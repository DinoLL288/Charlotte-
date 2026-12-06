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

    // MARK: - Calendar month grid

    func testMonthGridDecember2026() throws {
        // 1 Dec 2026 is a Tuesday, so the grid starts Sunday 29 Nov,
        // runs 5 weeks, and ends Saturday 2 Jan 2027.
        let grid = monthGrid(year: 2026, month: 12)
        XCTAssertEqual(grid.count, 5)
        XCTAssertEqual(grid.flatMap { $0 }.count, 35)
        XCTAssertEqual(perthDateKey(grid[0][0].date), "2026-11-29")
        XCTAssertFalse(grid[0][0].inMonth)
        XCTAssertEqual(perthDateKey(grid[0][2].date), "2026-12-01")
        XCTAssertTrue(grid[0][2].inMonth)
        XCTAssertEqual(perthDateKey(grid[4][6].date), "2027-01-02")
        XCTAssertFalse(grid[4][6].inMonth)
    }

    func testFormatEventTime() {
        XCTAssertEqual(formatEventTime(CalendarEvent(title: "Shift", startTime: "15:00", endTime: "16:30")), "3:00 PM – 4:30 PM")
        XCTAssertEqual(formatEventTime(CalendarEvent(title: "Call", startTime: "9:05")), "9:05 AM")
        XCTAssertEqual(formatEventTime(CalendarEvent(title: "Note", time: "after dinner")), "after dinner")
        XCTAssertEqual(formatEventTime(CalendarEvent(title: "Day off")), "All day")
    }

    func testDragMoveAllowed() {
        XCTAssertTrue(dragMoveAllowed(CalendarEvent(id: "abc", title: "Shift")))
        XCTAssertFalse(dragMoveAllowed(CalendarEvent(title: "No id")))
        XCTAssertFalse(dragMoveAllowed(CalendarEvent(id: "abc", specialDate: true)))
        XCTAssertFalse(dragMoveAllowed(CalendarEvent(id: "abc", quietDay: true)))
    }

    func testIsValidDateKey() {
        XCTAssertTrue(isValidDateKey("2026-12-25"))
        XCTAssertFalse(isValidDateKey("2026-02-30"))
        XCTAssertFalse(isValidDateKey("25-12-2026"))
        XCTAssertFalse(isValidDateKey("2026-12-4"))
    }

    // MARK: - Device-calendar sync items

    func testDeviceEventTimes() throws {
        let day = try XCTUnwrap(dateFromKey("2026-12-04"))
        let calendar = perthCalendar()
        let timed = deviceEventTimes(day: day, startTime: "15:00", endTime: "16:30")
        XCTAssertFalse(timed.allDay)
        XCTAssertEqual(calendar.component(.hour, from: timed.start), 15)
        XCTAssertEqual(calendar.component(.hour, from: timed.end), 16)
        XCTAssertEqual(calendar.component(.minute, from: timed.end), 30)
        // No end time → 60 minutes.
        let noEnd = deviceEventTimes(day: day, startTime: "15:00", endTime: "")
        XCTAssertEqual(calendar.component(.hour, from: noEnd.end), 16)
        // End at or before start rolls to the next day.
        let overnight = deviceEventTimes(day: day, startTime: "22:00", endTime: "02:00")
        XCTAssertEqual(perthDateKey(overnight.end), "2026-12-05")
        // No start time → all day.
        let allDay = deviceEventTimes(day: day, startTime: "", endTime: "")
        XCTAssertTrue(allDay.allDay)
        XCTAssertEqual(perthDateKey(allDay.start), "2026-12-04")
        XCTAssertEqual(perthDateKey(allDay.end), "2026-12-05")
    }

    func testBuildSyncItems() throws {
        let events: [String: [CalendarEvent]] = [
            "2026-12-04": [
                CalendarEvent(id: "e1", title: "Shift", startTime: "15:00", endTime: "20:00"),
                CalendarEvent(title: "No id — skipped"),
                CalendarEvent(id: "e2", title: "Special", specialDate: true),
            ]
        ]
        let apart = [ApartEntry(id: "a1", from: "2026-12-10", until: "2026-12-12", note: "Quiet", author: "Luke")]
        let items = buildSyncItems(events: events, apartEntries: apart, year: 2026)
        // 1 stored event + 1 quiet range + 3 yearly specials.
        XCTAssertEqual(items.count, 5)
        XCTAssertEqual(items.first { $0.key == "event:e1" }?.title, "Shift")
        XCTAssertNil(items.first { $0.key == "event:e2" })
        XCTAssertEqual(items.first { $0.key == "quiet:a1" }?.title, "🌙 Luke · quiet days")
        let birthday = items.first { $0.key == "special:charlotte-birthday" }
        XCTAssertEqual(birthday?.rrule, "FREQ=YEARLY")
        XCTAssertEqual(perthDateKey(birthday?.start ?? Date()), "2026-03-09")
        XCTAssertTrue(birthday?.allDay ?? false)
    }

    func testDeviceSyncTitleAndDescription() {
        let call = CalendarEvent(title: "WhatsApp voice call", time: "", kind: "whatsapp-call", callType: "voice", durationMinutes: 45, initiatedBy: "Luke")
        XCTAssertEqual(deviceSyncTitle(call), "WhatsApp voice call")
        XCTAssertEqual(deviceSyncDescription(call), "Duration: 45 minutes · Started by: Luke")
        XCTAssertEqual(deviceSyncTitle(CalendarEvent(title: "")), "Our event")
    }

    // MARK: - Plant stages

    func testPlantStages() {
        XCTAssertEqual(plantStageFor(totalWaters: 0).stage.name, "A tiny seed")
        XCTAssertEqual(plantStageFor(totalWaters: 1).stage.name, "First sprout")
        XCTAssertEqual(plantStageFor(totalWaters: 3).stage.name, "Little leaves")
        XCTAssertEqual(plantStageFor(totalWaters: 6).stage.name, "Growing strong")
        XCTAssertEqual(plantStageFor(totalWaters: 10).stage.name, "First buds")
        XCTAssertEqual(plantStageFor(totalWaters: 15).stage.name, "In full bloom")
        XCTAssertEqual(plantStageFor(totalWaters: 25).stage.name, "Tall and sunny")
        XCTAssertEqual(plantStageFor(totalWaters: 100).stage.name, "Tall and sunny")
        XCTAssertNil(plantStageFor(totalWaters: 25).next)
        XCTAssertEqual(watersToNextStage(totalWaters: 0), 1)
        XCTAssertEqual(watersToNextStage(totalWaters: 14), 1)
        XCTAssertNil(watersToNextStage(totalWaters: 25))
        // 12 waters is 2/5 of the way from 10 (First buds) to 15 (In full bloom).
        XCTAssertEqual(plantStageFor(totalWaters: 12).progress, 0.4, accuracy: 0.001)
    }

    func testPlantWateredToday() {
        let plant = PlantResponse(lastWatered: ["Luke": "2026-12-04", "Charlotte": "2026-12-03"])
        XCTAssertTrue(plantWateredToday(plant, user: "Luke", today: "2026-12-04"))
        XCTAssertFalse(plantWateredToday(plant, user: "Charlotte", today: "2026-12-04"))
    }

    // MARK: - Gallery resolving

    func testResolveGalleryPhotos() {
        let photos = [
            GalleryPhoto(id: "b1", path: "b1::General", name: "Beach", provider: "b2", url: "https://b2/thumb", fullUrl: "https://b2/full"),
            GalleryPhoto(id: "g1", path: "g1::General", name: "Park", provider: "google-photos", mediaItemId: "mid-1"),
            GalleryPhoto(id: "g2", path: "g2::General", name: "Gone", provider: "google-photos", mediaItemId: "mid-gone"),
        ]
        let resolved = resolveGalleryPhotos(photos, baseUrls: ["mid-1": "https://photos/base"])
        XCTAssertEqual(resolved.count, 2)
        XCTAssertEqual(resolved.first { $0.photo.id == "g1" }?.thumbUrl, "https://photos/base=w400-h400")
        XCTAssertEqual(resolved.first { $0.photo.id == "g1" }?.fullUrl, "https://photos/base=d")
        XCTAssertNil(resolved.first { $0.photo.id == "g2" })
    }

    func testDistinctGalleryPhotos() {
        let photos = [
            GalleryPhoto(id: "p1", path: "p1::General"),
            GalleryPhoto(id: "p1", path: "p1::Trips"),
            GalleryPhoto(id: "p2", path: "p2::General"),
        ]
        XCTAssertEqual(distinctGalleryPhotos(photos).count, 2)
    }

    func testStickerDownscaleSize() {
        XCTAssertEqual(stickerDownscaleSize(width: 1000, height: 500, maxSide: 512).width, 512)
        XCTAssertEqual(stickerDownscaleSize(width: 1000, height: 500, maxSide: 512).height, 256)
        XCTAssertEqual(stickerDownscaleSize(width: 100, height: 100, maxSide: 512).width, 100)
        XCTAssertTrue(stickerDataUrlFits(String(repeating: "a", count: 100)))
        XCTAssertFalse(stickerDataUrlFits(String(repeating: "a", count: 400_000)))
    }

    // MARK: - Whiteboard normalising

    func testWhiteboardNormalise() {
        XCTAssertEqual(normalizeWhiteboardCoordinate(1.5), 1)
        XCTAssertEqual(normalizeWhiteboardCoordinate(-0.2), 0)
        XCTAssertEqual(normalizeWhiteboardCoordinate(0.123456), 0.1235)
        XCTAssertEqual(normalizeWhiteboardCoordinate(Double.nan), 0)
        XCTAssertEqual(normalizeWhiteboardColor("#FF8800"), "#ff8800")
        XCTAssertEqual(normalizeWhiteboardColor("red"), "#143f5f")
        XCTAssertEqual(normalizeWhiteboardColor("#12345"), "#143f5f")
        XCTAssertEqual(normalizeWhiteboardSize(0.5), 0.03)
        XCTAssertEqual(normalizeWhiteboardSize(0.0001), 0.002)
        XCTAssertEqual(normalizeWhiteboardSize(Double.nan), 0.009)
        let points = normalizeWhiteboardPoints([[2, -1], [0.5, 0.5]])
        XCTAssertEqual(points, [[1, 0], [0.5, 0.5]])
        let many = Array(repeating: [0.1, 0.1], count: 3000)
        XCTAssertEqual(normalizeWhiteboardPoints(many).count, 2000)
        let strokes = (0..<600).map { WhiteboardStroke(id: "\($0)") }
        XCTAssertEqual(capWhiteboardStrokes(strokes).count, 500)
        XCTAssertEqual(capWhiteboardStrokes(strokes).first?.id, "100")
    }

    func testWhiteboardHsvRoundTrip() {
        // Hex -> HSV -> hex, for the site's navy and a gold.
        for hex in ["#143f5f", "#ffc94d", "#c0392b", "#27ae60", "#222222"] {
            let hsv = whiteboardHexToHsv(hex)
            XCTAssertEqual(whiteboardHsvToHex(hue: hsv.hue, saturation: hsv.saturation, value: hsv.value), hex)
        }
        XCTAssertEqual(whiteboardHsvToHex(hue: 0, saturation: 0, value: 0), "#000000")
        XCTAssertEqual(whiteboardHsvToHex(hue: 0, saturation: 0, value: 1), "#ffffff")
        XCTAssertEqual(whiteboardHsvToHex(hue: 120, saturation: 1, value: 1), "#00ff00")
    }

    // MARK: - Custom-mood validation

    func testCustomEmojiValidation() {
        XCTAssertTrue(isValidCustomEmoji("🥹"))
        XCTAssertTrue(isValidCustomEmoji("😶‍🌫️"))
        XCTAssertTrue(isValidCustomEmoji("❤️"))
        XCTAssertTrue(isValidCustomEmoji("🫶"))
        XCTAssertFalse(isValidCustomEmoji("ab"))
        XCTAssertFalse(isValidCustomEmoji("12"))
        XCTAssertFalse(isValidCustomEmoji("😀😀"))
        XCTAssertFalse(isValidCustomEmoji("😀 😀"))
        XCTAssertFalse(isValidCustomEmoji(""))
        XCTAssertFalse(isValidCustomEmoji("a"))
    }

    func testCustomMoodNameValidation() {
        XCTAssertTrue(isValidCustomMoodName("Touched"))
        XCTAssertFalse(isValidCustomMoodName(""))
        XCTAssertFalse(isValidCustomMoodName("   "))
        XCTAssertFalse(isValidCustomMoodName(String(repeating: "a", count: 31)))
        XCTAssertFalse(isValidCustomMoodName("Two\nlines"))
    }

    // MARK: - Vault crypto

    func testVaultBase64UrlRoundTrip() throws {
        let bytes = Data([0, 1, 2, 250, 251, 252, 253, 254, 255])
        let encoded = vaultBase64UrlEncode(bytes)
        XCTAssertFalse(encoded.contains("+"))
        XCTAssertFalse(encoded.contains("/"))
        XCTAssertFalse(encoded.contains("="))
        XCTAssertEqual(try XCTUnwrap(vaultBase64UrlDecode(encoded)), bytes)
    }

    func testVaultSealUnsealRoundTrip() throws {
        let json = #"{"version": 1, "entries": [{"id": "1", "title": "Test login", "username": "luke", "password": "secret", "notes": "", "createdAt": "2026-12-04T00:00:00Z", "updatedAt": "2026-12-04T00:00:00Z"}], "updatedAt": "2026-12-04T00:00:00Z"}"#
        let blob = try vaultSeal(plaintextJson: json, passphrase: "our-shared-passphrase")
        XCTAssertEqual(blob.version, 1)
        XCTAssertEqual(blob.kdf, "PBKDF2-SHA256")
        XCTAssertEqual(blob.iterations, 310000)
        XCTAssertEqual(try vaultUnseal(blob, passphrase: "our-shared-passphrase"), json)
    }

    func testVaultUnsealWrongPassphraseThrows() throws {
        let blob = try vaultSeal(plaintextJson: #"{"version": 1, "entries": []}"#, passphrase: "correct horse battery")
        XCTAssertThrowsError(try vaultUnseal(blob, passphrase: "wrong passphrase")) { error in
            XCTAssertEqual(error as? VaultCryptoError, .wrongPassphrase)
        }
    }

    func testVaultSealUsesFreshSaltAndIv() throws {
        let blob1 = try vaultSeal(plaintextJson: "{}", passphrase: "same passphrase")
        let blob2 = try vaultSeal(plaintextJson: "{}", passphrase: "same passphrase")
        XCTAssertNotEqual(blob1.salt, blob2.salt)
        XCTAssertNotEqual(blob1.iv, blob2.iv)
        XCTAssertNotEqual(blob1.ciphertext, blob2.ciphertext)
    }

    func testVaultCleanEntry() {
        let entry = VaultEntry(id: "", title: "  ", username: String(repeating: "u", count: 200), password: "pw", notes: "")
        let cleaned = vaultCleanEntry(entry, nowIso: "2026-12-04T00:00:00Z", newId: "new-id")
        XCTAssertEqual(cleaned.id, "new-id")
        XCTAssertEqual(cleaned.title, "Untitled login")
        XCTAssertEqual(cleaned.username.count, 160)
        XCTAssertEqual(cleaned.createdAt, "2026-12-04T00:00:00Z")
    }

    func testVaultStrengthLabel() {
        XCTAssertEqual(vaultStrengthLabel(""), "")
        XCTAssertEqual(vaultStrengthLabel("shortpass"), "Strength: a little short")
        XCTAssertEqual(vaultStrengthLabel("a much longer passphrase here"), "Strength: lovely and long")
    }

    func testVaultGeneratePassword() {
        let password = vaultGeneratePassword()
        XCTAssertEqual(password.count, 20)
        XCTAssertTrue(password.contains { $0.isLowercase })
        XCTAssertTrue(password.contains { $0.isUppercase })
        XCTAssertTrue(password.contains { $0.isNumber })
        XCTAssertTrue(password.contains { "!@#$%^&*-_+=?".contains($0) })
        XCTAssertNotEqual(vaultGeneratePassword(), vaultGeneratePassword())
    }

    // MARK: - New response models

    func testCalendarResponseDecodes() throws {
        let data = #"{"events": {"2026-12-04": [{"id": "e1", "title": "Shift", "startTime": "15:00", "for": "Luke"}]}, "sha": "abc"}"#.data(using: .utf8)!
        let response = try JSONDecoder().decode(CalendarResponse.self, from: data)
        XCTAssertEqual(response.events["2026-12-04"]?.first?.title, "Shift")
        XCTAssertEqual(response.events["2026-12-04"]?.first?.forPerson, "Luke")
    }

    func testPlantResponseDecodes() throws {
        let data = #"{"name": "Fern", "plantedAt": "2026-11-24", "totalWaters": 7, "lastWatered": {"Luke": "2026-12-04"}, "log": [{"by": "Luke", "at": "2026-12-04T01:00:00Z"}]}"#.data(using: .utf8)!
        let response = try JSONDecoder().decode(PlantResponse.self, from: data)
        XCTAssertEqual(response.name, "Fern")
        XCTAssertEqual(response.totalWaters, 7)
        XCTAssertEqual(response.log.count, 1)
    }

    func testWhiteboardResponseDecodes() throws {
        let data = ##"{"strokes": [{"id": "s1", "author": "Luke", "color": "#143f5f", "size": 0.009, "points": [[0.1, 0.2], [0.3, 0.4]]}], "clearedBy": ""}"##.data(using: .utf8)!
        let response = try JSONDecoder().decode(WhiteboardResponse.self, from: data)
        XCTAssertEqual(response.strokes.count, 1)
        XCTAssertEqual(response.strokes[0].points, [[0.1, 0.2], [0.3, 0.4]])
    }

    func testVaultBlobDecodes() throws {
        let data = #"{"version": 1, "kdf": "PBKDF2-SHA256", "iterations": 310000, "salt": "AAECAwQFBgcICQoLDA0ODw", "iv": "AAECAwQFBgcICQoLDA", "ciphertext": "AAEC"}"#.data(using: .utf8)!
        let blob = try JSONDecoder().decode(VaultBlob.self, from: data)
        XCTAssertEqual(blob.iterations, 310000)
        XCTAssertEqual(blob.kdf, "PBKDF2-SHA256")
    }
}
