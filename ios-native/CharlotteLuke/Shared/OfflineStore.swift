import Foundation

// Durable offline storage for bathroom + mood (plus read-only cached
// copies of the calendar and gallery lists), mirroring the Android
// app's OfflineStore (SharedPreferences + JSON). UserDefaults writes
// are atomic per set and survive app restarts, which is all the
// outbox needs: a list of queued writes plus the last-known mood
// entries and bathroom state, so both screens still show something
// with no connection.
//
// Android only caches mood + bathroom. This app also keeps the last
// loaded calendar events and gallery list, so those two screens can
// show their saved copy offline too (read-only — writes there still
// need a connection, and the screens say so).
final class OfflineStore {
    static let shared = OfflineStore()

    private let defaults: UserDefaults
    private let encoder = JSONEncoder()
    private let decoder = JSONDecoder()

    init(userDefaults: UserDefaults = .standard) {
        self.defaults = userDefaults
    }

    // MARK: - Queue

    func loadQueue() -> [QueuedOp] {
        guard let data = defaults.data(forKey: Self.queueKey) else { return [] }
        return (try? decoder.decode([QueuedOp].self, from: data)) ?? []
    }

    func saveQueue(_ ops: [QueuedOp]) {
        guard let data = try? encoder.encode(ops) else { return }
        defaults.set(data, forKey: Self.queueKey)
    }

    // MARK: - Cached reads

    func loadCachedMood() -> [String: [String: [MoodEntry]]]? {
        guard let data = defaults.data(forKey: Self.cachedMoodKey) else { return nil }
        return try? decoder.decode([String: [String: [MoodEntry]]].self, from: data)
    }

    func saveCachedMood(_ entries: [String: [String: [MoodEntry]]]) {
        guard let data = try? encoder.encode(entries) else { return }
        defaults.set(data, forKey: Self.cachedMoodKey)
    }

    func loadCachedBathroom() -> BathroomResponse? {
        guard let data = defaults.data(forKey: Self.cachedBathroomKey) else { return nil }
        return try? decoder.decode(BathroomResponse.self, from: data)
    }

    func saveCachedBathroom(_ data: BathroomResponse) {
        guard let encoded = try? encoder.encode(data) else { return }
        defaults.set(encoded, forKey: Self.cachedBathroomKey)
    }

    func loadCachedCalendar() -> CalendarResponse? {
        guard let data = defaults.data(forKey: Self.cachedCalendarKey) else { return nil }
        return try? decoder.decode(CalendarResponse.self, from: data)
    }

    func saveCachedCalendar(_ data: CalendarResponse) {
        guard let encoded = try? encoder.encode(data) else { return }
        defaults.set(encoded, forKey: Self.cachedCalendarKey)
    }

    func loadCachedGallery() -> GalleryResponse? {
        guard let data = defaults.data(forKey: Self.cachedGalleryKey) else { return nil }
        return try? decoder.decode(GalleryResponse.self, from: data)
    }

    func saveCachedGallery(_ data: GalleryResponse) {
        guard let encoded = try? encoder.encode(data) else { return }
        defaults.set(encoded, forKey: Self.cachedGalleryKey)
    }

    static let queueKey = "charlotte-offline-queue-v1"
    static let cachedMoodKey = "charlotte-cached-mood-v1"
    static let cachedBathroomKey = "charlotte-cached-bathroom-v1"
    static let cachedCalendarKey = "charlotte-cached-calendar-v1"
    static let cachedGalleryKey = "charlotte-cached-gallery-v1"
}
