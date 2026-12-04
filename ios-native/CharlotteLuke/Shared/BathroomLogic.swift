import Foundation

// Bathroom tracker — port of assets/js/bathroom.js (pure helpers) and the
// Android app's Bathroom.kt. Events are {id, user, action: "start"|
// "return", at, addedLater}. A break pairs a start with the next return;
// a start with no return is still open (return missing). Leaderboard
// counts start events only.

struct BathroomBreak: Equatable {
    let user: String
    let startAt: String?
    let endAt: String?
    let returnMissing: Bool
    let startAddedLater: Bool
    let endAddedLater: Bool
}

/// Pair start/return events into breaks, newest first — same rules as
/// bathroom.js buildBreaks, including the dedupe of added-later events
/// that share an action and a minute.
func buildBathroomBreaks(_ events: [BathroomEventModel]) -> [BathroomBreak] {
    var perUser: [String: [BathroomBreak]] = [:]
    for name in ["Charlotte", "Luke"] {
        var open: BathroomBreak? = nil
        var seen: Set<String> = []
        let mine = events
            .filter { $0.user == name }
            .sorted { ($0.atDate ?? .distantPast) < ($1.atDate ?? .distantPast) }
            .filter { event in
                guard event.addedLater else { return true }
                let minute = Int((event.atDate?.timeIntervalSince1970 ?? 0) / 60)
                let signature = "\(event.action):\(minute)"
                guard !seen.contains(signature) else { return false }
                seen.insert(signature)
                return true
            }
        var list: [BathroomBreak] = []
        for event in mine {
            if event.action == "start" {
                if let current = open, let index = list.firstIndex(of: current) {
                    // The previous break never got a return — like
                    // bathroom.js, it stays in the list as return-missing.
                    list[index] = BathroomBreak(user: name, startAt: current.startAt, endAt: nil,
                                                returnMissing: true, startAddedLater: current.startAddedLater,
                                                endAddedLater: false)
                }
                open = BathroomBreak(user: name, startAt: event.at, endAt: nil,
                                     returnMissing: false, startAddedLater: event.addedLater,
                                     endAddedLater: false)
                list.append(open!)
            } else if event.action == "return" {
                if let current = open, let index = list.firstIndex(of: current) {
                    list[index] = BathroomBreak(user: name, startAt: current.startAt, endAt: event.at,
                                                returnMissing: false, startAddedLater: current.startAddedLater,
                                                endAddedLater: event.addedLater)
                    open = nil
                } else {
                    list.append(BathroomBreak(user: name, startAt: nil, endAt: event.at,
                                              returnMissing: false, startAddedLater: false,
                                              endAddedLater: event.addedLater))
                }
            }
        }
        if let current = open, let index = list.firstIndex(of: current) {
            list[index] = BathroomBreak(user: name, startAt: current.startAt, endAt: nil,
                                        returnMissing: true, startAddedLater: current.startAddedLater,
                                        endAddedLater: false)
        }
        perUser[name] = list
    }
    return ["Charlotte", "Luke"].flatMap { perUser[$0] ?? [] }
        .sorted { ($0.startAtDate ?? $0.endAtDate ?? .distantPast) > ($1.startAtDate ?? $1.endAtDate ?? .distantPast) }
}

/// Leaderboard counts for one period: "day" | "month" | "year" | "all".
func bathroomLeaderboardCounts(
    daily: [String: [String: Int]],
    allTime: [String: Int],
    period: String,
    today: Date = Date()
) -> [String: Int] {
    var counts = ["Charlotte": 0, "Luke": 0]
    if period == "all" {
        for name in counts.keys { counts[name] = allTime[name] ?? 0 }
    } else {
        let todayKey = perthDateKey(today)
        let month = String(todayKey.prefix(7))
        let year = String(todayKey.prefix(4))
        for (day, users) in daily {
            let include = (period == "day" && day == todayKey)
                || (period == "month" && day.hasPrefix(month))
                || (period == "year" && day.hasPrefix(year))
            if include {
                for name in counts.keys { counts[name] = (counts[name] ?? 0) + (users[name] ?? 0) }
            }
        }
    }
    return counts
}

func bathroomLeaderboardLabel(_ period: String) -> String {
    switch period {
    case "day": return "Today"
    case "month": return "This month"
    case "year": return "This year"
    default: return "All time"
    }
}

/// "Today" / "Yesterday" / long date for a history day group.
func bathroomDayLabel(_ dayKey: String, today: Date = Date()) -> String {
    guard let date = dateFromKey(dayKey) else { return dayKey }
    let calendar = perthCalendar()
    if calendar.isDate(date, inSameDayAs: today) { return "Today" }
    if let yesterday = calendar.date(byAdding: .day, value: -1, to: calendar.startOfDay(for: today)),
       calendar.isDate(date, inSameDayAs: yesterday) { return "Yesterday" }
    let formatter = DateFormatter()
    formatter.calendar = calendar
    formatter.timeZone = perthTimeZone
    formatter.locale = Locale(identifier: "en_AU")
    formatter.dateFormat = "EEEE, d MMMM yyyy"
    return formatter.string(from: date)
}

/// Perth date key (YYYY-MM-DD) for an ISO instant, like bathroom.js dateKey.
func bathroomDayKey(_ iso: String) -> String {
    guard let date = isoDate(iso) else { return "" }
    return perthDateKey(date)
}

/// "27 Nov 2026, 10:41 PM" in Perth time, 12-hour with AM/PM — never the
/// device's 24-hour setting, like the website's formatDateTime12h.
func formatPerthDateTime(_ iso: String) -> String {
    guard let date = isoDate(iso) else { return "" }
    let formatter = DateFormatter()
    formatter.calendar = perthCalendar()
    formatter.timeZone = perthTimeZone
    formatter.locale = Locale(identifier: "en_AU")
    formatter.dateFormat = "d MMM yyyy, h:mm a"
    return formatter.string(from: date)
}

/// Short time only, e.g. "10:41 PM".
func formatPerthTime(_ iso: String) -> String {
    guard let date = isoDate(iso) else { return "" }
    let formatter = DateFormatter()
    formatter.calendar = perthCalendar()
    formatter.timeZone = perthTimeZone
    formatter.locale = Locale(identifier: "en_AU")
    formatter.dateFormat = "h:mm a"
    return formatter.string(from: date)
}

func isoDate(_ iso: String) -> Date? {
    ISO8601DateFormatter().date(from: iso)
        ?? ISO8601DateFormatter().date(from: iso.replacingOccurrences(of: "Z", with: "+00:00"))
}

extension BathroomEventModel {
    var atDate: Date? { isoDate(at) }
}

extension BathroomBreak {
    var startAtDate: Date? { startAt.flatMap { isoDate($0) } }
    var endAtDate: Date? { endAt.flatMap { isoDate($0) } }

    /// Grouping key: the Perth day the break started (or ended, when the
    /// start was never logged), like bathroom.js's day groups.
    var dayKey: String {
        if let startAt { return bathroomDayKey(startAt) }
        if let endAt { return bathroomDayKey(endAt) }
        return ""
    }
}
