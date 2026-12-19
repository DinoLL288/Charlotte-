package com.charlotte.luke.nativeapp.logic

import com.charlotte.luke.nativeapp.data.BathroomResponse
import com.charlotte.luke.nativeapp.data.BathroomStatus
import com.charlotte.luke.nativeapp.data.MoodEntry
import java.io.IOException
import kotlinx.serialization.Serializable
import retrofit2.HttpException

// Offline outbox for bathroom + mood only (nothing else queues in
// this round). One op per write the user made while offline, stored
// in order; the flush replays them against the same /api/question-room
// POSTs the online screens use, then refetches — the server is the
// source of truth.

const val QUEUE_KIND_MOOD_LOG = "mood-log"
const val QUEUE_KIND_MOOD_DELETE = "mood-delete"
const val QUEUE_KIND_BATHROOM_STATE = "bathroom-state"

/**
 * One queued write. A mood log carries a client-made [entryId] (a
 * UUID): the server assigns the real id on save, so the entry the
 * screen shows while offline is keyed by this temp id, and a delete
 * of it before sync cancels the log instead of posting a delete for
 * an id the server never saw. A bathroom op stores the DESIRED state
 * [active], not a toggle, so two taps offline collapse to one final
 * state instead of flipping twice.
 */
@Serializable
data class QueuedOp(
    val id: String = "",
    val kind: String = "",
    val user: String = "",
    val date: String = "",
    val mood: String = "",
    val intensity: Int = 3,
    val note: String = "",
    val entryId: String = "",
    val active: Boolean = false,
    val createdAt: Long = 0L,
)

/**
 * True for a failure that means "no connection right now" — an
 * IOException, which is what OkHttp/Retrofit throw when the network
 * is down. An HTTP error (retrofit2.HttpException) or a validation
 * error is NOT a network error: the server answered, so the op is
 * dropped instead of queued, or it fails loudly.
 */
fun isNetworkError(e: Throwable): Boolean = e is IOException

/**
 * A definite rejection from the worker: the server answered with an
 * error reply (bad request, unknown action, ...), so retrying the op
 * will never help. Distinct from a plain IllegalStateException on
 * purpose — OkHttp/Retrofit can throw those for temporary reasons
 * too, and a temporary failure must keep the op queued, not drop it.
 */
class WorkerErrorException(message: String) : Exception(message)

/**
 * True when a failed queue op must be dropped instead of kept for
 * the next flush: the server answered with a definite rejection —
 * HTTP 400/422 — or the worker answered with an error reply, which
 * the post* helpers surface as a [WorkerErrorException]. Anything
 * else (no connection, a 5xx, a timeout, a malformed reply, a plain
 * IllegalStateException) is temporary: the op stays queued and the
 * flush stops there.
 */
fun isPermanentQueueRejection(e: Throwable): Boolean = when (e) {
    is HttpException -> e.code() == 400 || e.code() == 422
    is WorkerErrorException -> true
    else -> false
}

/**
 * Add an op to the queue, collapsing where the result is the same:
 * - a bathroom-state op for a user replaces the earlier one for
 *   that user (only the latest desired state is ever sent);
 * - a mood-delete for an entry that only exists as a queued mood-log
 *   cancels that log instead — net effect is nothing to send.
 */
fun enqueueOp(ops: List<QueuedOp>, op: QueuedOp): List<QueuedOp> {
    if (op.kind == QUEUE_KIND_BATHROOM_STATE) {
        val replaced = ops.map { existing ->
            if (existing.kind == QUEUE_KIND_BATHROOM_STATE && existing.user == op.user) op else existing
        }
        return if (replaced.any { it.kind == QUEUE_KIND_BATHROOM_STATE && it.user == op.user }) replaced
        else ops + op
    }
    if (op.kind == QUEUE_KIND_MOOD_DELETE) {
        val logIndex = ops.indexOfFirst { it.kind == QUEUE_KIND_MOOD_LOG && it.entryId == op.entryId }
        if (logIndex >= 0) return ops.filterIndexed { index, _ -> index != logIndex }
    }
    return ops + op
}

/**
 * Flush-time safety net over [enqueueOp]'s collapsing, for queues
 * stored before collapsing existed: keep only the latest
 * bathroom-state op per user, and drop any mood-delete whose target
 * is a queued mood-log (dropping the log too). Order is otherwise
 * preserved.
 */
fun collapseOps(ops: List<QueuedOp>): List<QueuedOp> {
    val loggedIds = ops.filter { it.kind == QUEUE_KIND_MOOD_LOG }.map { it.entryId }.toSet()
    val deletedIds = ops.filter { it.kind == QUEUE_KIND_MOOD_DELETE }.map { it.entryId }.toSet()
    val latestBathroom = ops.filter { it.kind == QUEUE_KIND_BATHROOM_STATE }
        .groupBy { it.user }
        .mapValues { (_, sameUser) -> sameUser.maxByOrNull { it.createdAt } }
        .values.toSet()
    return ops.filter { op ->
        when (op.kind) {
            QUEUE_KIND_MOOD_LOG -> op.entryId !in deletedIds
            QUEUE_KIND_MOOD_DELETE -> op.entryId !in loggedIds
            QUEUE_KIND_BATHROOM_STATE -> op in latestBathroom
            else -> true
        }
    }
}

/** Optimistic mood entry for a queued log, keyed by its temp id. */
fun applyMoodLogToCache(
    entries: Map<String, Map<String, List<MoodEntry>>>,
    op: QueuedOp,
    nowIso: String,
): Map<String, Map<String, List<MoodEntry>>> {
    val userDays = entries[op.user].orEmpty().toMutableMap()
    val day = userDays[op.date].orEmpty() + MoodEntry(
        mood = op.mood,
        intensity = op.intensity,
        note = op.note,
        time = nowIso,
        id = op.entryId,
    )
    userDays[op.date] = day
    return entries + (op.user to userDays)
}

/** Remove an entry from the cached mood map; empty days go away, like the server does. */
fun applyMoodDeleteToCache(
    entries: Map<String, Map<String, List<MoodEntry>>>,
    user: String,
    date: String,
    entryId: String,
): Map<String, Map<String, List<MoodEntry>>> {
    val userDays = entries[user].orEmpty().toMutableMap()
    val day = userDays[date].orEmpty().filter { it.id != entryId }
    if (day.isEmpty()) userDays.remove(date) else userDays[date] = day
    if (userDays.isEmpty()) return entries - user
    return entries + (user to userDays)
}

/**
 * Optimistic bathroom status for a queued desired state, mirroring
 * the worker: going away sets startedAt, coming back clears it and
 * sets returnedAt. Events and stats are left alone — the refetch
 * after sync fills those in from the server.
 */
fun applyBathroomStateToCache(
    data: BathroomResponse?,
    user: String,
    active: Boolean,
    nowIso: String,
): BathroomResponse {
    val base = data ?: BathroomResponse()
    val status = base.status.toMutableMap()
    status[user] = if (active) {
        BathroomStatus(active = true, startedAt = nowIso, returnedAt = null)
    } else {
        BathroomStatus(active = false, startedAt = null, returnedAt = nowIso)
    }
    return base.copy(status = status)
}
