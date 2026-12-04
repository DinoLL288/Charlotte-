import Foundation

// Offline outbox for bathroom + mood only (nothing else queues in
// this round), mirroring the Android app (logic/OfflineQueue.kt).
// One op per write the user made while offline, stored in order;
// the flush replays them against the same /api/question-room POSTs
// the online screens use, then refetches — the server is the
// source of truth.

let queueKindMoodLog = "mood-log"
let queueKindMoodDelete = "mood-delete"
let queueKindBathroomState = "bathroom-state"

/// One queued write. A mood log carries a client-made [entryId] (a
/// UUID): the server assigns the real id on save, so the entry the
/// screen shows while offline is keyed by this temp id, and a delete
/// of it before sync cancels the log instead of posting a delete for
/// an id the server never saw. A bathroom op stores the DESIRED state
/// [active], not a toggle, so two taps offline collapse to one final
/// state instead of flipping twice.
struct QueuedOp: Codable, Equatable {
    var id: String = UUID().uuidString
    var kind: String = ""
    var user: String = ""
    var date: String = ""
    var mood: String = ""
    var intensity: Int = 3
    var note: String = ""
    var entryId: String = ""
    var active: Bool = false
    var createdAt: TimeInterval = Date().timeIntervalSince1970
}

/// True for a failure that means "no connection right now" — an
/// ApiError.offline, which is what the client throws when the network
/// is down. An HTTP error (ApiError.server) or a validation error is
/// NOT a network error: the server answered, so the op is dropped
/// instead of queued, or it fails loudly.
func isOfflineError(_ error: Error) -> Bool {
    if let apiError = error as? ApiError {
        if case .offline = apiError { return true }
    }
    if let urlError = error as? URLError {
        switch urlError.code {
        case .notConnectedToInternet, .networkConnectionLost, .timedOut,
             .cannotFindHost, .cannotConnectToHost:
            return true
        default:
            return false
        }
    }
    return false
}

/// Add an op to the queue, collapsing where the result is the same:
/// - a bathroom-state op for a user replaces the earlier one for
///   that user (only the latest desired state is ever sent);
/// - a mood-delete for an entry that only exists as a queued mood-log
///   cancels that log instead — net effect is nothing to send.
func enqueueOp(_ ops: [QueuedOp], _ op: QueuedOp) -> [QueuedOp] {
    if op.kind == queueKindBathroomState {
        var replaced = false
        let mapped = ops.map { existing -> QueuedOp in
            if existing.kind == queueKindBathroomState && existing.user == op.user {
                replaced = true
                return op
            }
            return existing
        }
        return replaced ? mapped : ops + [op]
    }
    if op.kind == queueKindMoodDelete {
        if let index = ops.firstIndex(where: { $0.kind == queueKindMoodLog && $0.entryId == op.entryId }) {
            var copy = ops
            copy.remove(at: index)
            return copy
        }
    }
    return ops + [op]
}

/// Flush-time safety net over [enqueueOp]'s collapsing, for queues
/// stored before collapsing existed: keep only the latest
/// bathroom-state op per user, and drop any mood-delete whose target
/// is a queued mood-log (dropping the log too). Order is otherwise
/// preserved.
func collapseOps(_ ops: [QueuedOp]) -> [QueuedOp] {
    let loggedIds = Set(ops.filter { $0.kind == queueKindMoodLog }.map { $0.entryId })
    let deletedIds = Set(ops.filter { $0.kind == queueKindMoodDelete }.map { $0.entryId })
    var latestBathroom: [String: QueuedOp] = [:]
    for op in ops where op.kind == queueKindBathroomState {
        if let current = latestBathroom[op.user] {
            if op.createdAt >= current.createdAt { latestBathroom[op.user] = op }
        } else {
            latestBathroom[op.user] = op
        }
    }
    let latestBathroomSet = Set(latestBathroom.values.map { $0.id })
    return ops.filter { op in
        switch op.kind {
        case queueKindMoodLog:
            return !deletedIds.contains(op.entryId)
        case queueKindMoodDelete:
            return !loggedIds.contains(op.entryId)
        case queueKindBathroomState:
            return latestBathroomSet.contains(op.id)
        default:
            return true
        }
    }
}

/// Optimistic mood entry for a queued log, keyed by its temp id.
func applyMoodLogToCache(
    _ entries: [String: [String: [MoodEntry]]],
    op: QueuedOp,
    nowIso: String
) -> [String: [String: [MoodEntry]]] {
    var copy = entries
    var userDays = copy[op.user] ?? [:]
    var day = userDays[op.date] ?? []
    day.append(MoodEntry(mood: op.mood, intensity: op.intensity, note: op.note, time: nowIso, id: op.entryId))
    userDays[op.date] = day
    copy[op.user] = userDays
    return copy
}

/// Remove an entry from the cached mood map; empty days go away, like the server does.
func applyMoodDeleteToCache(
    _ entries: [String: [String: [MoodEntry]]],
    user: String,
    date: String,
    entryId: String
) -> [String: [String: [MoodEntry]]] {
    var copy = entries
    var userDays = copy[user] ?? [:]
    let day = (userDays[date] ?? []).filter { $0.id != entryId }
    if day.isEmpty {
        userDays.removeValue(forKey: date)
    } else {
        userDays[date] = day
    }
    if userDays.isEmpty {
        copy.removeValue(forKey: user)
    } else {
        copy[user] = userDays
    }
    return copy
}

/// Optimistic bathroom status for a queued desired state, mirroring
/// the worker: going away sets startedAt, coming back clears it and
/// sets returnedAt. Events and stats are left alone — the refetch
/// after sync fills those in from the server.
func applyBathroomStateToCache(
    _ data: BathroomResponse,
    user: String,
    active: Bool,
    nowIso: String
) -> BathroomResponse {
    var copy = data
    copy.status[user] = active
        ? BathroomStatus(active: true, startedAt: nowIso, returnedAt: nil)
        : BathroomStatus(active: false, startedAt: nil, returnedAt: nowIso)
    return copy
}
