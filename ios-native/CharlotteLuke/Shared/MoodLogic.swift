import Foundation

// Mood logic — port of mood.html's normalizeEntries / renderStats /
// renderTrend and the Android app's MoodStats.kt. All dates are Perth
// (Australia/Perth), like the website: a "day" is a Perth day.

let perthTimeZone = TimeZone(identifier: "Australia/Perth")!

func perthCalendar() -> Calendar {
    var calendar = Calendar(identifier: .gregorian)
    calendar.timeZone = perthTimeZone
    return calendar
}

/// "YYYY-MM-DD" for a Date, in Perth time.
func perthDateKey(_ date: Date = Date()) -> String {
    let formatter = DateFormatter()
    formatter.calendar = perthCalendar()
    formatter.timeZone = perthTimeZone
    formatter.dateFormat = "yyyy-MM-dd"
    return formatter.string(from: date)
}

/// Today's Perth date as DateComponents (year/month/day), for calendars.
func perthTodayComponents() -> DateComponents {
    perthCalendar().dateComponents([.year, .month, .day], from: Date())
}

func dateFromKey(_ key: String) -> Date? {
    let formatter = DateFormatter()
    formatter.calendar = perthCalendar()
    formatter.timeZone = perthTimeZone
    formatter.dateFormat = "yyyy-MM-dd"
    return formatter.date(from: key)
}

// MARK: - Normalising the mood endpoints' many shapes

/// The mood endpoints answer in several shapes; normalise them all to
/// person -> date -> entries. Real shapes (question-room-worker +
/// mood.html):
/// - GET ?view=mood returns {moods: {Luke: {date: [entry]}, Charlotte: {...}}}
/// - POST returns {ok, entries: {Luke: {...}, Charlotte: {...}}, moods: {date: [...]}}
/// - Old data may hold a single object (not an array) for a date, or a bare
///   emoji string as an entry (mood.html's normalizeEntry handles both).
func normalizeMoodData(_ raw: [String: Any]) -> [String: [String: [MoodEntry]]] {
    var out: [String: [String: [MoodEntry]]] = [:]

    func add(person: String, date: String, entries: [MoodEntry]) {
        guard !entries.isEmpty else { return }
        out[person, default: [:]][date, default: []].append(contentsOf: entries)
    }

    // One day's value: an array of entries, a single entry object, or a
    // bare emoji string (old format).
    func parseDayValue(_ value: Any) -> [MoodEntry] {
        if let array = value as? [Any] {
            return array.compactMap { parseMoodEntry($0) }
        }
        if let entry = parseMoodEntry(value) { return [entry] }
        return []
    }

    let root = (raw["entries"] as? [String: Any])
        ?? (raw["moods"] as? [String: Any])
        ?? raw
    let dateKeyPattern = #"^\d{4}-\d{2}-\d{2}$"#
    for (key, value) in root {
        guard let dayMap = value as? [String: Any] else { continue }
        if key.range(of: dateKeyPattern, options: .regularExpression) != nil {
            // Single-user shape: {date: dayValue} — person unknown.
            add(person: "", date: key, entries: parseDayValue(value))
        } else {
            // Per-user shape: {person: {date: dayValue}}.
            for (date, dayValue) in dayMap {
                add(person: key, date: date, entries: parseDayValue(dayValue))
            }
        }
    }
    return out
}

private func parseMoodEntry(_ item: Any) -> MoodEntry? {
    // Old format: the entry is just the emoji string.
    if let emoji = item as? String {
        return emoji.isEmpty ? nil : MoodEntry(mood: emoji)
    }
    guard let dict = item as? [String: Any] else { return nil }
    let mood = (dict["mood"] as? String).flatMap { $0.isEmpty ? nil : $0 }
        ?? (dict["emoji"] as? String) ?? ""
    guard !mood.isEmpty else { return nil }
    return MoodEntry(
        mood: mood,
        intensity: (dict["intensity"] as? Int) ?? (dict["intensity"] as? NSNumber)?.intValue ?? 3,
        note: dict["note"] as? String ?? "",
        time: dict["time"] as? String ?? "",
        id: dict["id"] as? String ?? ""
    )
}

// MARK: - Stats (mood.html renderStats / renderTrend)

// "This month" and the 30-day trend both look at the last 30 days
// (today minus 29 days), exactly like the website.
struct MoodStats {
    let loggedDays: Int
    let streak: Int
    let topMood: String?
    /// "3.4" or "—"
    let avgIntensity: String
}

struct MoodTrendRow: Equatable {
    let mood: String
    let count: Int
}

/// Entries from the last 30 days, as (dateKey, entries) pairs, oldest first.
func recentMoodDays(
    _ entries: [String: [MoodEntry]],
    today: Date = Date()
) -> [(String, [MoodEntry])] {
    let calendar = perthCalendar()
    let start = calendar.date(byAdding: .day, value: -29, to: calendar.startOfDay(for: today))!
    return entries
        .compactMap { (key, value) -> (String, [MoodEntry], Date)? in
            guard let date = dateFromKey(key) else { return nil }
            return (key, value, date)
        }
        .filter { $0.2 >= start }
        .sorted { $0.0 < $1.0 }
        .map { ($0.0, $0.1) }
}

func moodStats(_ myEntries: [String: [MoodEntry]], today: Date = Date()) -> MoodStats {
    let calendar = perthCalendar()
    let recent = recentMoodDays(myEntries, today: today)
    var streak = 0
    for i in 0..<400 {
        let date = calendar.date(byAdding: .day, value: -i, to: calendar.startOfDay(for: today))!
        let key = perthDateKey(date)
        if !(myEntries[key]?.isEmpty ?? true) {
            streak += 1
        } else if i == 0 {
            continue // today not logged yet: the streak runs from yesterday
        } else {
            break
        }
    }
    var counts: [String: Int] = [:]
    let all = recent.flatMap { $0.1 }
    for entry in all { counts[entry.mood, default: 0] += 1 }
    let top = counts.max(by: { $0.value < $1.value })?.key
    let average = all.isEmpty
        ? "—"
        : String(format: "%.1f", Double(all.map { $0.intensity }.reduce(0, +)) / Double(all.count))
    return MoodStats(loggedDays: recent.count, streak: streak, topMood: top, avgIntensity: average)
}

/// The 30-day trend: mood counts, most common first, top 6.
func moodTrend(_ myEntries: [String: [MoodEntry]], today: Date = Date()) -> [MoodTrendRow] {
    var counts: [String: Int] = [:]
    for (_, entries) in recentMoodDays(myEntries, today: today) {
        for entry in entries where !entry.mood.isEmpty {
            counts[entry.mood, default: 0] += 1
        }
    }
    return counts
        .sorted { $0.value > $1.value }
        .prefix(6)
        .map { MoodTrendRow(mood: $0.key, count: $0.value) }
}

/// The latest entry per person, newest date first — for the hub's
/// "Latest moods" and the mood screen's partner card.
func latestMoodEntry(_ entries: [String: [MoodEntry]]) -> (date: String, entry: MoodEntry)? {
    for date in entries.keys.sorted(by: >) {
        if let last = entries[date]?.last {
            return (date, last)
        }
    }
    return nil
}
