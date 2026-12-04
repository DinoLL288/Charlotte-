import Foundation
import Network
import SwiftUI

// The offline outbox, live: a reconnection watcher plus the flush
// that replays queued mood/bathroom writes, mirroring the Android
// app (OfflineSync + OfflineConnectivity).
//
// NWPathMonitor fires when a path with internet appears — including
// once at registration when the app is already online, so the queue
// also flushes on app launch. It only watches while the app process
// is alive: if the app is fully closed when the connection returns,
// the flush happens on the next open instead (the Mood and Bathroom
// screens flush on load too).
//
// Screens watch `lastFlushAt`: when a flush actually sent something,
// they reload from the server — the server is the source of truth,
// and the refetch also picks up anything the other person did while
// we were offline.
struct OfflineSyncResult: Equatable {
    var synced: Int = 0
    var dropped: Int = 0
    var remaining: Int = 0
}

@MainActor
final class OfflineSync: ObservableObject {
    static let shared = OfflineSync()

    /// Writes waiting in the outbox. Mood and Bathroom show this as
    /// "N changes waiting to sync".
    @Published private(set) var pendingCount = 0
    /// Whether the device currently has a path to the internet.
    @Published private(set) var isOnline = true
    /// Set whenever a flush actually sent at least one op, so screens
    /// know to reload. Nil until the first such flush.
    @Published private(set) var lastFlushAt: Date? = nil

    private let store: OfflineStore
    private let api: ApiClient
    private var monitor: NWPathMonitor?
    private var flushing = false

    init(store: OfflineStore = .shared, api: ApiClient = .shared) {
        self.store = store
        self.api = api
        self.pendingCount = store.loadQueue().count
    }

    func start() {
        guard monitor == nil else { return }
        let monitor = NWPathMonitor()
        monitor.pathUpdateHandler = { [weak self] path in
            Task { @MainActor in
                guard let self else { return }
                let wasOnline = self.isOnline
                self.isOnline = path.status == .satisfied
                if self.isOnline && !wasOnline {
                    _ = await self.flush()
                } else if self.isOnline {
                    // Already online when the watcher started (app
                    // launch): flush anything left from last time.
                    _ = await self.flush()
                }
            }
        }
        monitor.start(queue: DispatchQueue(label: "charlotte-offline-monitor"))
        self.monitor = monitor
    }

    func stop() {
        monitor?.cancel()
        monitor = nil
    }

    /// Queue one write, collapsing where the result is the same
    /// (see OfflineQueue). Callers update their screen optimistically
    /// themselves; this only stores the op.
    func enqueue(_ op: QueuedOp) {
        let ops = enqueueOp(store.loadQueue(), op)
        store.saveQueue(ops)
        pendingCount = ops.count
    }

    /// Flush the bathroom/mood outbox, in order. A network failure
    /// mid-flush stops the flush and keeps the rest for the next
    /// reconnection; a write the server rejects (bad data) is dropped
    /// so one bad op can never block the queue forever.
    func flush() async -> OfflineSyncResult {
        guard !flushing else { return OfflineSyncResult(remaining: pendingCount) }
        flushing = true
        defer { flushing = false }
        let ops = collapseOps(store.loadQueue())
        var synced = 0
        var dropped = 0
        var remaining = ops
        for op in ops {
            do {
                switch op.kind {
                case queueKindMoodLog:
                    _ = try await api.saveMood(user: op.user, date: op.date, mood: op.mood, intensity: op.intensity, note: op.note)
                case queueKindMoodDelete:
                    _ = try await api.deleteMood(user: op.user, date: op.date, id: op.entryId)
                case queueKindBathroomState:
                    _ = try await api.flipBathroom(user: op.user, active: op.active)
                default:
                    break
                }
                synced += 1
                remaining.removeAll { $0.id == op.id }
            } catch {
                if isOfflineError(error) {
                    break
                }
                dropped += 1
                remaining.removeAll { $0.id == op.id }
            }
        }
        store.saveQueue(remaining)
        pendingCount = remaining.count
        if remaining.isEmpty && synced > 0 {
            lastFlushAt = Date()
        }
        return OfflineSyncResult(synced: synced, dropped: dropped, remaining: remaining.count)
    }
}
