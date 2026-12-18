package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.data.SocketReconnectPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The live-room retry cap (batch-2 finding 4): a room that never
 * opens — the question-room Worker isn't deployed yet, so the socket
 * upgrade fails immediately — must give up after a few tries and
 * show the demo, not retry forever. A room that opened once is a
 * live session worth keeping on retrying.
 */
class SocketReconnectPolicyTest {

    @Test
    fun givesUpAfterFiveInitialFailures() {
        val policy = SocketReconnectPolicy()
        repeat(5) { assertTrue(policy.onFailed()) }
        assertFalse(policy.onFailed())
        assertFalse(policy.onFailed())
    }

    @Test
    fun keepsRetryingOnceOpened() {
        val policy = SocketReconnectPolicy()
        policy.onOpened()
        repeat(20) { assertTrue(policy.onFailed()) }
    }

    @Test
    fun resetRestoresFiveTries() {
        val policy = SocketReconnectPolicy()
        repeat(6) { policy.onFailed() }
        assertFalse(policy.onFailed())
        policy.reset()
        repeat(5) { assertTrue(policy.onFailed()) }
        assertFalse(policy.onFailed())
    }

    @Test
    fun openedResetsFailureCount() {
        val policy = SocketReconnectPolicy()
        repeat(4) { policy.onFailed() }
        policy.onOpened()
        // A drop after opening is a live session, not an initial
        // failure — the count starts over as "opened" retries.
        repeat(20) { assertTrue(policy.onFailed()) }
    }
}
