package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.data.MoodEntry
import com.charlotte.luke.nativeapp.logic.QUEUE_KIND_BATHROOM_STATE
import com.charlotte.luke.nativeapp.logic.QUEUE_KIND_MOOD_DELETE
import com.charlotte.luke.nativeapp.logic.QUEUE_KIND_MOOD_LOG
import com.charlotte.luke.nativeapp.logic.QueuedOp
import com.charlotte.luke.nativeapp.logic.applyBathroomStateToCache
import com.charlotte.luke.nativeapp.logic.applyMoodDeleteToCache
import com.charlotte.luke.nativeapp.logic.applyMoodLogToCache
import com.charlotte.luke.nativeapp.logic.collapseOps
import com.charlotte.luke.nativeapp.logic.enqueueOp
import com.charlotte.luke.nativeapp.logic.WorkerErrorException
import com.charlotte.luke.nativeapp.logic.isNetworkError
import com.charlotte.luke.nativeapp.logic.isPermanentQueueRejection
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

class OfflineQueueTest {

    private fun moodLog(id: String, at: Long, mood: String = "😊") = QueuedOp(
        id = id, kind = QUEUE_KIND_MOOD_LOG, user = "Luke",
        date = "2026-12-04", mood = mood, intensity = 3, note = "",
        entryId = "temp-$id", createdAt = at,
    )

    private fun moodDelete(id: String, entryId: String, at: Long) = QueuedOp(
        id = id, kind = QUEUE_KIND_MOOD_DELETE, user = "Luke",
        date = "2026-12-04", entryId = entryId, createdAt = at,
    )

    private fun bathroomState(id: String, active: Boolean, at: Long, user: String = "Luke") = QueuedOp(
        id = id, kind = QUEUE_KIND_BATHROOM_STATE, user = user,
        active = active, createdAt = at,
    )

    @Test
    fun twoBathroomTapsCollapseToOneFinalState() {
        // Going away then coming back offline sends one "back" op.
        var queue = enqueueOp(emptyList(), bathroomState("op1", true, 100))
        queue = enqueueOp(queue, bathroomState("op2", false, 200))
        assertEquals(1, queue.size)
        assertEquals("op2", queue[0].id)
        assertFalse(queue[0].active)
    }

    @Test
    fun bathroomCollapseKeepsEachPersonSeparate() {
        var queue = enqueueOp(emptyList(), bathroomState("op1", true, 100, "Luke"))
        queue = enqueueOp(queue, bathroomState("op2", true, 200, "Charlotte"))
        queue = enqueueOp(queue, bathroomState("op3", false, 300, "Luke"))
        assertEquals(2, queue.size)
        assertTrue(queue.any { it.user == "Charlotte" && it.active })
        assertTrue(queue.any { it.user == "Luke" && !it.active })
    }

    @Test
    fun deletingAnOfflineLoggedMoodCancelsTheLog() {
        var queue = enqueueOp(emptyList(), moodLog("op1", 100))
        queue = enqueueOp(queue, moodDelete("op2", "temp-op1", 200))
        assertTrue(queue.isEmpty())
    }

    @Test
    fun deletingASyncedEntryQueuesNormally() {
        var queue = enqueueOp(emptyList(), moodDelete("op1", "server-id-9", 100))
        assertEquals(1, queue.size)
        assertEquals(QUEUE_KIND_MOOD_DELETE, queue[0].kind)
    }

    @Test
    fun moodOpsStayInOrder() {
        var queue = enqueueOp(emptyList(), moodLog("op1", 100, "😊"))
        queue = enqueueOp(queue, moodLog("op2", 200, "🥰"))
        assertEquals(listOf("op1", "op2"), queue.map { it.id })
    }

    @Test
    fun collapseOpsDropsStalePairsAndKeepsLatestBathroom() {
        val ops = listOf(
            moodLog("log1", 100),
            moodDelete("del1", "temp-log1", 200),
            moodLog("log2", 300),
            bathroomState("b1", true, 400),
            bathroomState("b2", false, 500),
        )
        val collapsed = collapseOps(ops)
        assertEquals(listOf("log2", "b2"), collapsed.map { it.id })
    }

    @Test
    fun moodLogAppliesOptimisticallyWithTempId() {
        val entries = applyMoodLogToCache(
            emptyMap(), moodLog("op1", 100, "🥰"), "2026-12-04T07:00:00Z",
        )
        val day = entries["Luke"]?.get("2026-12-04").orEmpty()
        assertEquals(1, day.size)
        assertEquals("🥰", day[0].mood)
        assertEquals("temp-op1", day[0].id)
        assertEquals("2026-12-04T07:00:00Z", day[0].time)
    }

    @Test
    fun moodDeleteRemovesFromCacheAndDropsEmptyDays() {
        val entries = mapOf(
            "Luke" to mapOf(
                "2026-12-04" to listOf(
                    MoodEntry(mood = "😊", intensity = 3, note = "", time = "2026-12-04T06:00:00Z", id = "a"),
                    MoodEntry(mood = "🥰", intensity = 5, note = "", time = "2026-12-04T07:00:00Z", id = "b"),
                ),
            ),
        )
        val afterOne = applyMoodDeleteToCache(entries, "Luke", "2026-12-04", "a")
        assertEquals(listOf("b"), afterOne["Luke"]?.get("2026-12-04")?.map { it.id })
        val afterBoth = applyMoodDeleteToCache(afterOne, "Luke", "2026-12-04", "b")
        assertFalse(afterBoth.containsKey("Luke"))
    }

    @Test
    fun bathroomStateAppliesOptimistically() {
        val away = applyBathroomStateToCache(null, "Luke", true, "2026-12-04T07:00:00Z")
        assertTrue(away.status["Luke"]?.active == true)
        assertEquals("2026-12-04T07:00:00Z", away.status["Luke"]?.startedAt)
        val back = applyBathroomStateToCache(away, "Luke", false, "2026-12-04T07:20:00Z")
        assertFalse(back.status["Luke"]?.active == true)
        assertEquals("2026-12-04T07:20:00Z", back.status["Luke"]?.returnedAt)
        assertEquals(null, back.status["Luke"]?.startedAt)
    }

    @Test
    fun networkErrorsAreIoExceptionsOnly() {
        assertTrue(isNetworkError(UnknownHostException("no route")))
        assertTrue(isNetworkError(SocketTimeoutException("timed out")))
        assertTrue(isNetworkError(IOException("broken pipe")))
        assertFalse(isNetworkError(IllegalStateException("server said no")))
        assertFalse(isNetworkError(RuntimeException("boom")))
    }

    private fun httpError(code: Int) =
        HttpException(Response.error<Any>(code, "".toResponseBody(null)))

    @Test
    fun permanentRejectionsAre400s422sAndWorkerErrors() {
        // Definite rejections: the server will never accept these.
        assertTrue(isPermanentQueueRejection(httpError(400)))
        assertTrue(isPermanentQueueRejection(httpError(422)))
        assertTrue(isPermanentQueueRejection(WorkerErrorException("Unknown question-room action")))
    }

    @Test
    fun temporaryFailuresAreNotPermanentRejections() {
        // No connection, a 5xx, a timeout: keep the op for next time.
        assertFalse(isPermanentQueueRejection(IOException("no route")))
        assertFalse(isPermanentQueueRejection(SocketTimeoutException("timed out")))
        assertFalse(isPermanentQueueRejection(httpError(500)))
        assertFalse(isPermanentQueueRejection(httpError(503)))
        assertFalse(isPermanentQueueRejection(httpError(401)))
        assertFalse(isPermanentQueueRejection(RuntimeException("boom")))
        // A plain IllegalStateException can be a temporary OkHttp
        // failure too — only a WorkerErrorException is a definite
        // rejection from the worker.
        assertFalse(isPermanentQueueRejection(IllegalStateException("Choose a valid account")))
    }
}
