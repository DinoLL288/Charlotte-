package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.ui.BingoPayout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BingoPayoutTest {

    private fun payout(award: suspend (user: String, amount: Int) -> Result<Int>) =
        BingoPayout(award = award, scope = CoroutineScope(Dispatchers.Unconfined))

    @Test
    fun queuedTwicePaysEachAmountOnce() = runBlocking {
        val paid = mutableListOf<Int>()
        var balance = 100
        val payout = payout { _, amount ->
            paid.add(amount)
            balance += amount
            Result.success(balance)
        }
        val seen = mutableListOf<Int>()
        withTimeout(5_000) {
            payout.queue("Luke", 5) { seen.add(it) }.join()
            payout.queue("Luke", 5) { seen.add(it) }.join()
        }
        assertEquals(listOf(5, 5), paid)
        assertEquals(110, balance)
        assertEquals(listOf(105, 110), seen)
        assertEquals(0, payout.pendingFor("Luke"))
    }

    @Test
    fun failedAwardKeepsTokensQueuedForRetry() = runBlocking {
        var attempts = 0
        val payout = payout { _, _ ->
            attempts++
            if (attempts == 1) {
                Result.failure(IllegalStateException("no connection"))
            } else {
                Result.success(105)
            }
        }
        val seen = mutableListOf<Int>()
        withTimeout(5_000) {
            payout.queue("Luke", 5) { seen.add(it) }.join()
        }
        assertEquals(1, attempts)
        assertEquals(5, payout.pendingFor("Luke"))
        assertTrue(seen.isEmpty())
        withTimeout(5_000) {
            payout.flush("Luke") { seen.add(it) }.join()
        }
        assertEquals(2, attempts)
        assertEquals(0, payout.pendingFor("Luke"))
        assertEquals(listOf(105), seen)
    }

    @Test
    fun largeQueuePaysInFifties() = runBlocking {
        val paid = mutableListOf<Int>()
        val payout = payout { _, amount ->
            paid.add(amount)
            Result.success(1000)
        }
        withTimeout(5_000) {
            payout.queue("Luke", 120) {}.join()
        }
        assertEquals(listOf(50, 50, 20), paid)
        assertEquals(0, payout.pendingFor("Luke"))
    }

    @Test
    fun queuesArePerUser() = runBlocking {
        val paid = mutableListOf<Pair<String, Int>>()
        val payout = payout { user, amount ->
            paid.add(user to amount)
            Result.success(0)
        }
        withTimeout(5_000) {
            payout.queue("Luke", 5) {}.join()
            payout.queue("Charlotte", 10) {}.join()
        }
        assertEquals(listOf("Luke" to 5, "Charlotte" to 10), paid)
        assertEquals(0, payout.pendingFor("Luke"))
        assertEquals(0, payout.pendingFor("Charlotte"))
    }
}
