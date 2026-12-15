package com.charlotte.luke.nativeapp.logic

import com.charlotte.luke.nativeapp.data.TwoTruthsGuessed
import com.charlotte.luke.nativeapp.data.TwoTruthsSet
import com.charlotte.luke.nativeapp.data.TwoTruthsState
import java.time.Instant
import kotlin.random.Random

// Two truths & a lie — port of the pure helpers in
// assets/js/two-truths.js and the matching worker helpers in
// question-room-worker/index.js (twoTruths*). The shared game lives
// in the question room, like Four in a Row and Our Word: the page
// fetches the live view and stays connected over a WebSocket, so a
// new set or guess shows up without a reload. Until the room is
// updated with the live game (the Worker deploy is still pending on
// Luke's side), the app falls back to a per-device game — write a
// set, hand the phone over, and the other person guesses on the same
// device — using the same normalize/validate/apply logic as the
// worker, so demo play matches live play.

const val TWO_TRUTHS_MAX_STATEMENT_LENGTH = 140
const val TWO_TRUTHS_CORRECT_GUESS_TOKENS = 3
const val TWO_TRUTHS_MAX_GUESSES = 50

/** The other person, or null when the user is not Luke or Charlotte. */
fun twoTruthsOtherUser(user: String): String? = when (user) {
    "Luke" -> "Charlotte"
    "Charlotte" -> "Luke"
    else -> null
}

fun normalizeTwoTruthsPerson(value: String?): String =
    if (value == "Luke" || value == "Charlotte") value else "Unknown"

fun defaultTwoTruthsState(): TwoTruthsState = TwoTruthsState(
    sets = mapOf("Luke" to null, "Charlotte" to null),
    guesses = emptyList(),
    score = mapOf("Luke" to 0, "Charlotte" to 0),
)

private fun isValidTwoTruthsOrder(order: List<Int>): Boolean =
    order.size == 3 && order.sorted() == listOf(0, 1, 2)

// A stored set may be missing fields (older shape, or a hand-edited
// file); fill the gaps so the screen never breaks. A set that fails
// validation is dropped, never trusted.
fun normalizeTwoTruthsSet(raw: TwoTruthsSet?): TwoTruthsSet? {
    if (raw == null) return null
    if (raw.statements.size != 3) return null
    val statements = raw.statements.map { it.trim() }
    if (statements.any { it.isEmpty() || it.length > TWO_TRUTHS_MAX_STATEMENT_LENGTH }) return null
    if (statements.map { it.lowercase() }.toSet().size != 3) return null
    // lie may be null when the API stripped it for the guesser — the
    // set is still playable, the answer is just hidden.
    val lie = raw.lie
    if (lie != null && lie !in 0..2) return null
    if (!isValidTwoTruthsOrder(raw.order)) return null
    val guessed = raw.guessed?.let { g ->
        val by = normalizeTwoTruthsPerson(g.by)
        if (by == "Unknown" || g.pick !in 0..2) null
        else TwoTruthsGuessed(by = by, pick = g.pick, correct = g.correct, at = g.at)
    }
    return TwoTruthsSet(
        statements = statements,
        lie = lie,
        order = raw.order.toList(),
        at = raw.at,
        guessed = guessed,
    )
}

fun normalizeTwoTruthsState(raw: TwoTruthsState?): TwoTruthsState {
    val state = defaultTwoTruthsState()
    if (raw == null) return state
    val sets = mapOf(
        "Luke" to normalizeTwoTruthsSet(raw.sets["Luke"]),
        "Charlotte" to normalizeTwoTruthsSet(raw.sets["Charlotte"]),
    )
    val guesses = raw.guesses
        .filter { g ->
            normalizeTwoTruthsPerson(g.by) != "Unknown" &&
                normalizeTwoTruthsPerson(g.about) != "Unknown" &&
                g.pick in 0..2
        }
        .map { g ->
            TwoTruthsGuessed(
                by = normalizeTwoTruthsPerson(g.by),
                about = normalizeTwoTruthsPerson(g.about),
                pick = g.pick,
                correct = g.correct,
                at = g.at,
            )
        }
        .takeLast(TWO_TRUTHS_MAX_GUESSES)
    val score = mapOf(
        "Luke" to (raw.score["Luke"] ?: 0).coerceAtLeast(0),
        "Charlotte" to (raw.score["Charlotte"] ?: 0).coerceAtLeast(0),
    )
    return TwoTruthsState(sets = sets, guesses = guesses, score = score, online = raw.online)
}

// Check three statements before they are saved.
data class TwoTruthsValidation(
    val ok: Boolean,
    val statements: List<String> = emptyList(),
    val error: String? = null,
)

fun validateTwoTruthsStatements(statements: List<String>): TwoTruthsValidation {
    if (statements.size != 3) {
        return TwoTruthsValidation(false, error = "Write three things about yourself.")
    }
    val clean = statements.map { it.trim() }
    if (clean.any { it.isEmpty() }) {
        return TwoTruthsValidation(false, error = "Fill in all three — two truths and one lie.")
    }
    if (clean.any { it.length > TWO_TRUTHS_MAX_STATEMENT_LENGTH }) {
        return TwoTruthsValidation(false, error = "Keep each one under 140 characters.")
    }
    if (clean.map { it.lowercase() }.toSet().size != 3) {
        return TwoTruthsValidation(false, error = "Make all three different from each other.")
    }
    return TwoTruthsValidation(true, statements = clean)
}

// A shuffled display order, so the lie is never in the same spot.
fun randomTwoTruthsOrder(random: () -> Double = { Random.nextDouble() }): List<Int> {
    val order = mutableListOf(0, 1, 2)
    for (i in order.size - 1 downTo 1) {
        val j = (random() * (i + 1)).toInt()
        val tmp = order[i]
        order[i] = order[j]
        order[j] = tmp
    }
    return order
}

// The statements as the guesser sees them: in display order.
fun displayTwoTruthsStatements(set: TwoTruthsSet?): List<String> {
    if (set == null) return emptyList()
    return set.order.map { set.statements[it] }
}

// You can only write a new set when you have none waiting to be
// guessed — one puzzle at a time, so nothing gets lost.
fun canWriteTwoTruthsSet(state: TwoTruthsState?, user: String): Boolean {
    val person = normalizeTwoTruthsPerson(user)
    if (person == "Unknown") return false
    val mine = normalizeTwoTruthsState(state).sets[person]
    return mine == null || mine.guessed != null
}

// The other person's set is ready to guess when it exists and has
// not been guessed yet.
fun canGuessTwoTruths(state: TwoTruthsState?, user: String): Boolean {
    val person = normalizeTwoTruthsPerson(user)
    if (person == "Unknown") return false
    val other = twoTruthsOtherUser(person) ?: return false
    val set = normalizeTwoTruthsState(state).sets[other]
    return set != null && set.guessed == null
}

/** What saving a set does: the new state, or a plain-word reason. */
data class TwoTruthsSetResult(
    val ok: Boolean,
    val state: TwoTruthsState? = null,
    val error: String? = null,
)

// Demo-mode (per-device) set, mirroring the worker's
// twoTruthsApplySet so the preview plays exactly like the shared
// game. `lie` is the statement index (0, 1 or 2), not the display
// position.
fun applyLocalTwoTruthsSet(
    state: TwoTruthsState?,
    user: String,
    statements: List<String>,
    lie: Int?,
    at: String = Instant.now().toString(),
    random: () -> Double = { Random.nextDouble() },
): TwoTruthsSetResult {
    val person = normalizeTwoTruthsPerson(user)
    if (person == "Unknown") {
        return TwoTruthsSetResult(false, error = "Sign in as Luke or Charlotte first.")
    }
    val checked = validateTwoTruthsStatements(statements)
    if (!checked.ok) return TwoTruthsSetResult(false, error = checked.error)
    if (lie == null || lie !in 0..2) {
        return TwoTruthsSetResult(false, error = "Pick which one is the lie.")
    }
    val next = normalizeTwoTruthsState(state)
    if (!canWriteTwoTruthsSet(next, person)) {
        return TwoTruthsSetResult(
            false,
            error = "${twoTruthsOtherUser(person)} hasn't guessed your last one yet.",
        )
    }
    val sets = next.sets.toMutableMap()
    sets[person] = TwoTruthsSet(
        statements = checked.statements,
        lie = lie,
        order = randomTwoTruthsOrder(random),
        at = at,
        guessed = null,
    )
    return TwoTruthsSetResult(true, state = next.copy(sets = sets))
}

/** What guessing does: the new state, whether it was right, and the lie. */
data class TwoTruthsGuessResult(
    val ok: Boolean,
    val state: TwoTruthsState? = null,
    val correct: Boolean = false,
    val lieStatement: String? = null,
    val error: String? = null,
)

// Demo-mode (per-device) guess, mirroring the worker's
// twoTruthsApplyGuess. `pick` is the display position tapped
// (0, 1 or 2). No tokens in demo mode — the site says so in the
// status text, and the live screen awards them instead.
fun applyLocalTwoTruthsGuess(
    state: TwoTruthsState?,
    user: String,
    pick: Int,
    at: String = Instant.now().toString(),
): TwoTruthsGuessResult {
    val person = normalizeTwoTruthsPerson(user)
    if (person == "Unknown") {
        return TwoTruthsGuessResult(false, error = "Sign in as Luke or Charlotte first.")
    }
    if (pick !in 0..2) {
        return TwoTruthsGuessResult(false, error = "Tap one of the three to guess.")
    }
    val next = normalizeTwoTruthsState(state)
    val other = twoTruthsOtherUser(person)
        ?: return TwoTruthsGuessResult(false, error = "Sign in as Luke or Charlotte first.")
    val set = next.sets[other]
        ?: return TwoTruthsGuessResult(false, error = "$other hasn't written one yet — nudge them!")
    if (set.guessed != null) {
        return TwoTruthsGuessResult(false, error = "You already guessed this one.")
    }
    // A set with no lie is a live state the room hid from the
    // guesser — it cannot be checked offline, and guessing it
    // would burn the round showing "The lie was: null".
    if (set.lie == null) {
        return TwoTruthsGuessResult(false, error = "Can't check this one offline.")
    }
    val lie = set.lie
    val correct = set.order[pick] == lie
    val lieStatement = set.statements[lie]
    val guessed = TwoTruthsGuessed(by = person, pick = pick, correct = correct, at = at)
    val sets = next.sets.toMutableMap()
    sets[other] = set.copy(guessed = guessed)
    val guesses = (next.guesses + TwoTruthsGuessed(by = person, about = other, pick = pick, correct = correct, at = at))
        .takeLast(TWO_TRUTHS_MAX_GUESSES)
    val score = next.score.toMutableMap()
    if (correct) score[person] = (score[person] ?: 0) + 1
    val newState = next.copy(sets = sets, guesses = guesses, score = score)
    return TwoTruthsGuessResult(true, state = newState, correct = correct, lieStatement = lieStatement)
}
