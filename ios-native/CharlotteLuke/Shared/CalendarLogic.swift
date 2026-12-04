import Foundation

// Calendar logic — port of calendar.html, logic/MonthGrid.kt and
// logic/Week.kt in the Android app, and data/CalendarSync.kt for the
// device-calendar copy. All dates are Perth days, like the website.

struct MonthCell: Identifiable {
    let date: Date
    let inMonth: Bool
    var id: String { perthDateKey(date) }
}

/// Rows of 7 cells (Sunday first) covering `year`/`month`, matching
/// calendar.html: the days before the 1st are the previous month's
/// days (muted pad cells), exactly like the website.
func monthGrid(year: Int, month: Int) -> [[MonthCell]] {
    let calendar = perthCalendar()
    let components = DateComponents(year: year, month: month, day: 1)
    guard let first = calendar.date(from: components) else { return [] }
    let leading = calendar.component(.weekday, from: first) - 1 // Sunday = 0
    guard let daysInMonth = calendar.range(of: .day, in: .month, for: first)?.count else { return [] }
    let rows = (leading + daysInMonth + 6) / 7
    var cursor = calendar.date(byAdding: .day, value: -leading, to: first)!
    var grid: [[MonthCell]] = []
    for _ in 0..<rows {
        var week: [MonthCell] = []
        for _ in 0..<7 {
            let cellMonth = calendar.component(.month, from: cursor)
            week.append(MonthCell(date: cursor, inMonth: cellMonth == month))
            cursor = calendar.date(byAdding: .day, value: 1, to: cursor)!
        }
        grid.append(week)
    }
    return grid
}

/// "3:00 PM – 4:00 PM", a start time on its own, the free-text details,
/// or "All day" — the same order as the website's formatEventTime.
func formatEventTime(_ event: CalendarEvent) -> String {
    if let start = parseSiteTime(event.startTime) {
        let formatted = clockString(hour: start.hour, minute: start.minute)
        if let end = parseSiteTime(event.endTime) {
            return "\(formatted) – \(clockString(hour: end.hour, minute: end.minute))"
        }
        return formatted
    }
    if !event.time.isEmpty { return event.time }
    return "All day"
}

private func clockString(hour: Int, minute: Int) -> String {
    var components = DateComponents()
    components.hour = hour
    components.minute = minute
    guard let date = perthCalendar().date(from: components) else { return "" }
    let formatter = DateFormatter()
    formatter.calendar = perthCalendar()
    formatter.timeZone = perthTimeZone
    formatter.locale = Locale(identifier: "en_AU")
    formatter.amSymbol = "AM"
    formatter.pmSymbol = "PM"
    formatter.dateFormat = "h:mm a"
    return formatter.string(from: date)
}

/// Only real stored events drag — yearly specials and quiet days never
/// appear as draggable rows, and neither do events without a server id.
func dragMoveAllowed(_ event: CalendarEvent) -> Bool {
    event.id != nil && !event.specialDate && !event.quietDay
}

/// "YYYY-MM-DD" and a real calendar date, like the server's isValidDate.
func isValidDateKey(_ value: String) -> Bool {
    guard let date = dateFromKey(value) else { return false }
    return perthDateKey(date) == value
}

// MARK: - Device-calendar copy (data/CalendarSync.kt)

/// One event as it will be written to the device calendar.
struct DeviceSyncItem: Equatable {
    /// Stable key: the site event id, "special:<id>", or "quiet:<id>".
    var key: String
    var title: String
    var description: String
    var start: Date
    var end: Date
    var allDay: Bool
    /// e.g. "FREQ=YEARLY" for birthdays/anniversary, nil otherwise.
    var rrule: String? = nil
}

struct DeviceEventTimes {
    var start: Date
    var end: Date
    var allDay: Bool
}

/// "HH:MM" (1- or 2-digit hour) or nil.
func parseSiteTime(_ value: String) -> (hour: Int, minute: Int)? {
    let trimmed = value.trimmingCharacters(in: .whitespaces)
    let parts = trimmed.split(separator: ":")
    guard parts.count == 2,
          let hour = Int(parts[0]), let minute = Int(parts[1]),
          (0...23).contains(hour), (0...59).contains(minute) else { return nil }
    return (hour, minute)
}

/// Timed when the event has a valid startTime; otherwise all-day.
/// No endTime → 60 minutes (feed rule). End at or before start rolls
/// to the next day (feed rule: endTotal += 24h).
func deviceEventTimes(day: Date, startTime: String, endTime: String) -> DeviceEventTimes {
    let calendar = perthCalendar()
    let dayStart = calendar.startOfDay(for: day)
    guard let start = parseSiteTime(startTime) else {
        let next = calendar.date(byAdding: .day, value: 1, to: dayStart)!
        return DeviceEventTimes(start: dayStart, end: next, allDay: true)
    }
    var components = calendar.dateComponents([.year, .month, .day], from: day)
    components.hour = start.hour
    components.minute = start.minute
    let startDate = calendar.date(from: components)!
    var endDate: Date
    if let end = parseSiteTime(endTime) {
        var endComponents = calendar.dateComponents([.year, .month, .day], from: day)
        endComponents.hour = end.hour
        endComponents.minute = end.minute
        endDate = calendar.date(from: endComponents)!
    } else {
        endDate = calendar.date(byAdding: .minute, value: 60, to: startDate)!
    }
    if endDate <= startDate {
        endDate = calendar.date(byAdding: .day, value: 1, to: endDate)!
    }
    return DeviceEventTimes(start: startDate, end: endDate, allDay: false)
}

/// Title exactly as the feed writes it.
func deviceSyncTitle(_ event: CalendarEvent) -> String {
    if event.kind == "whatsapp-call" {
        return "WhatsApp \(event.callType ?? "") call".trimmingCharacters(in: .whitespaces)
    }
    return event.title.isEmpty ? "Our event" : event.title
}

/// Description exactly as the feed builds it (details · duration · by).
func deviceSyncDescription(_ event: CalendarEvent) -> String {
    var parts: [String] = []
    if !event.time.isEmpty { parts.append(event.time) }
    if event.kind == "whatsapp-call", let minutes = event.durationMinutes {
        parts.append("Duration: \(minutes) minutes")
    }
    if event.kind == "whatsapp-call", let by = event.initiatedBy, !by.isEmpty {
        parts.append("Started by: \(by)")
    }
    return parts.joined(separator: " · ")
}

/// The three yearly specials from assets/js/special-dates.js, as feed items.
func specialSyncItems(year: Int) -> [DeviceSyncItem] {
    [
        ("charlotte-birthday", "🎂 Charlotte’s birthday", "03-09"),
        ("luke-birthday", "🎂 Luke’s birthday", "07-21"),
        ("anniversary", "💛 Our anniversary", "10-26"),
    ].compactMap { (id, title, monthDay) in
        guard let date = dateFromKey("\(year)-\(monthDay)") else { return nil }
        let times = deviceEventTimes(day: date, startTime: "", endTime: "")
        return DeviceSyncItem(
            key: "special:\(id)", title: title, description: "",
            start: times.start, end: times.end, allDay: true, rrule: "FREQ=YEARLY"
        )
    }
}

/// Apart quiet-day ranges, as feed items (one all-day range each).
func quietDaySyncItems(_ entries: [ApartEntry]) -> [DeviceSyncItem] {
    let calendar = perthCalendar()
    return entries.compactMap { entry in
        guard let from = dateFromKey(entry.from), let until = dateFromKey(entry.until),
              until >= from, !entry.id.isEmpty else { return nil }
        let start = calendar.startOfDay(for: from)
        let end = calendar.date(byAdding: .day, value: 1, to: calendar.startOfDay(for: until))!
        return DeviceSyncItem(
            key: "quiet:\(entry.id)",
            title: "🌙 \(entry.author.isEmpty ? "Us" : entry.author) · quiet days",
            description: entry.note,
            start: start, end: end, allDay: true
        )
    }
}

/// Everything the feed publishes, flattened for the device calendar:
/// stored events (keyed by site id; events without an id are skipped —
/// they cannot be tracked for updates), quiet days, yearly specials.
func buildSyncItems(
    events: [String: [CalendarEvent]],
    apartEntries: [ApartEntry],
    year: Int
) -> [DeviceSyncItem] {
    var items: [DeviceSyncItem] = []
    for (dateKey, list) in events {
        guard let date = dateFromKey(dateKey) else { continue }
        for event in list {
            if event.specialDate || event.quietDay { continue } // rendered from specials/apart, not stored
            guard let id = event.id else { continue }
            let times = deviceEventTimes(day: date, startTime: event.startTime, endTime: event.endTime)
            items.append(DeviceSyncItem(
                key: "event:\(id)",
                title: deviceSyncTitle(event),
                description: deviceSyncDescription(event),
                start: times.start, end: times.end, allDay: times.allDay
            ))
        }
    }
    items += quietDaySyncItems(apartEntries)
    items += specialSyncItems(year: year)
    return items
}
