package com.charlotte.luke.nativeapp.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Pays out the tokens a finished bingo line earned. One award call
 * pays at most 50 tokens; anything over that stays queued for the
 * next flush instead of being dropped.
 *
 * The queue lives here — one instance per process, held by the
 * Application — not in the screen, so leaving the screen or
 * rotating the phone mid-award can't drop a payment for a line the
 * server already claimed. Only one flush runs per user at a time,
 * and each chunk comes off the queue BEFORE its award call, so two
 * flushes can never pay the same tokens twice. A failed award puts
 * its chunk straight back on the queue, and the next load, refresh
 * or tick retries it.
 *
 * A process death still loses the queue: the line stays claimed on
 * the server, so the tokens are owed but never paid. Nothing in
 * the app survives a process death today.
 */
class BingoPayout(
    private val award: suspend (user: String, amount: Int) -> Result<Int>,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    companion object {
        /** One award call pays at most this many tokens. */
        const val MAX_AWARD = 50
    }

    private val lock = Any()
    private val pendingByUser = mutableMapOf<String, Int>()
    private val flushMutexByUser = mutableMapOf<String, Mutex>()

    /**
     * Queue [amount] tokens for [user] and pay them out in the
     * background. [onBalance] runs with the new balance after each
     * award lands, so the screen can show it.
     */
    fun queue(user: String, amount: Int, onBalance: (Int) -> Unit): Job {
        if (amount > 0 && user.isNotBlank()) {
            synchronized(lock) {
                pendingByUser[user] = (pendingByUser[user] ?: 0) + amount
            }
        }
        return flush(user, onBalance)
    }

    /**
     * Pay out whatever is queued for [user]. Returns the Job so a
     * caller can wait for the payment before reading the balance
     * fresh — the balance read after a flush must never land before
     * the payment it follows.
     */
    fun flush(user: String, onBalance: (Int) -> Unit): Job {
        val mutex = synchronized(lock) { flushMutexByUser.getOrPut(user) { Mutex() } }
        return scope.launch {
            mutex.withLock {
                while (true) {
                    val pay = synchronized(lock) {
                        val owed = pendingByUser[user] ?: 0
                        val chunk = minOf(owed, MAX_AWARD)
                        if (chunk > 0) pendingByUser[user] = owed - chunk
                        chunk
                    }
                    if (pay <= 0) break
                    val result = award(user, pay)
                    if (result.isFailure) {
                        synchronized(lock) {
                            pendingByUser[user] = (pendingByUser[user] ?: 0) + pay
                        }
                        break
                    }
                    onBalance(result.getOrThrow())
                }
            }
        }
    }

    /** How many tokens are still owed to [user]. */
    fun pendingFor(user: String): Int = synchronized(lock) { pendingByUser[user] ?: 0 }
}
