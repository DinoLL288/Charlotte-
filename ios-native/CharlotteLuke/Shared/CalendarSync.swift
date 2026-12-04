import Foundation
import EventKit

// Device-calendar sync — the iOS/macOS port of data/CalendarSync.kt
// in the Android app.
//
// What the website actually does (calendar.html "Sync our calendar" +
// functions/api/calendar-sync.js + functions/api/calendar-feed.ics.js):
// there is NO Google Calendar API sync and NO Apple Calendar API sync.
// POST /api/calendar-sync returns a private, tokenised .ics feed URL.
// The native equivalent, in the same one-way site→device direction:
// a device calendar ("Us · Charlotte & Luke") written through
// EventKit, so the events show up in whatever calendar app is already
// in use. Same coverage as the feed: stored events + quiet days +
// yearly specials. Toggling sync off deletes the copied events again.
// The private .ics feed link is the route for Google/Apple cloud
// subscription, and the screen offers it next to the device copy.

let deviceCalendarName = "Us · Charlotte & Luke"
let deviceCalendarAccount = "Charlotte & Luke"

enum CalendarSyncError: LocalizedError {
    case noCalendar
    case denied
    case saveFailed(String)

    var errorDescription: String? {
        switch self {
        case .noCalendar: return "Could not create the device calendar."
        case .denied: return "Calendar access is denied — turn it on in Settings to copy our events to this device."
        case .saveFailed(let message): return message
        }
    }
}

/// The on-device side: a dedicated local calendar, with a site-key →
/// device event-identifier map in UserDefaults so a later sync updates
/// in place instead of duplicating, and deletes events that left the
/// site. A local calendar is deliberate: it needs no account
/// credential, shows up in the device's calendar app straight away,
/// and never pushes our shared events into a personal account.
@MainActor
final class DeviceCalendarSync: ObservableObject {
    @Published var isEnabled: Bool {
        didSet { userDefaults.set(isEnabled, forKey: enabledKey) }
    }
    @Published var status: String? = nil

    private let store = EKEventStore()
    private let userDefaults = UserDefaults.standard
    private let enabledKey = "charlotte_calendar_sync_enabled"
    private let rowsKey = "charlotte_calendar_sync_rows"

    init() {
        isEnabled = userDefaults.bool(forKey: enabledKey)
    }

    var authorizationStatus: EKAuthorizationStatus {
        EKEventStore.authorizationStatus(for: .event)
    }

    /// Ask for calendar access. Returns true when granted. On iOS 17 /
    /// macOS 14 this asks for full access; a denial is reported plainly
    /// by the screen instead of pretending sync worked.
    func requestAccess() async -> Bool {
        do {
            return try await store.requestFullAccessToEvents()
        } catch {
            return false
        }
    }

    private var storedRowIds: [String: String] {
        get { userDefaults.dictionary(forKey: rowsKey) as? [String: String] ?? [:] }
        set { userDefaults.set(newValue, forKey: rowsKey) }
    }

    /// Find our calendar, or create it. Nil when EventKit refuses.
    func findOrCreateCalendar() -> EKCalendar? {
        if let existing = store.calendars(for: .event).first(where: { $0.title == deviceCalendarName }) {
            return existing
        }
        let calendar = EKCalendar(for: .event, eventStore: store)
        calendar.title = deviceCalendarName
        calendar.cgColor = CGColor(red: 0x2A / 255, green: 0x78 / 255, blue: 0xA8 / 255, alpha: 1)
        calendar.source = store.defaultCalendarForNewEvents?.source
            ?? store.sources.first { $0.sourceType == .local }
            ?? store.sources.first
        guard calendar.source != nil else { return nil }
        do {
            try store.saveCalendar(calendar, commit: true)
            return calendar
        } catch {
            return nil
        }
    }

    /// Upsert [items] into our device calendar and delete rows whose
    /// site key is gone. Returns counts; throws on failure so the
    /// caller can report it instead of pretending sync worked.
    func sync(items: [DeviceSyncItem]) throws -> (added: Int, updated: Int, removed: Int) {
        guard let calendar = findOrCreateCalendar() else {
            throw CalendarSyncError.noCalendar
        }
        var rows = storedRowIds
        var added = 0
        var updated = 0
        let seen = Set(items.map { $0.key })
        for item in items {
            if let identifier = rows[item.key],
               let event = store.event(withIdentifier: identifier) {
                apply(item, to: event, calendar: calendar)
                try store.save(event, span: .thisEvent, commit: false)
                updated += 1
            } else {
                let event = EKEvent(eventStore: store)
                event.calendar = calendar
                apply(item, to: event, calendar: calendar)
                try store.save(event, span: .thisEvent, commit: false)
                if let identifier = event.eventIdentifier {
                    rows[item.key] = identifier
                }
                added += 1
            }
        }
        var removed = 0
        for (key, identifier) in rows where !seen.contains(key) {
            if let event = store.event(withIdentifier: identifier) {
                try store.remove(event, span: .thisEvent, commit: false)
                removed += 1
            }
            rows.removeValue(forKey: key)
        }
        try store.commit()
        storedRowIds = rows
        return (added, updated, removed)
    }

    private func apply(_ item: DeviceSyncItem, to event: EKEvent, calendar: EKCalendar) {
        event.calendar = calendar
        event.title = item.title
        event.startDate = item.start
        event.endDate = item.end
        event.isAllDay = item.allDay
        event.notes = item.description.isEmpty ? nil : item.description
        if item.rrule == "FREQ=YEARLY" {
            event.recurrenceRules = [EKRecurrenceRule(recurrenceWith: .yearly, interval: 1, end: nil)]
        } else {
            event.recurrenceRules = nil
        }
    }

    /// Delete every copied event and forget the map. Used when sync is
    /// switched off.
    func removeAllCopiedEvents() throws {
        var rows = storedRowIds
        for (_, identifier) in rows {
            if let event = store.event(withIdentifier: identifier) {
                try store.remove(event, span: .thisEvent, commit: false)
            }
        }
        try store.commit()
        rows.removeAll()
        storedRowIds = rows
    }
}
