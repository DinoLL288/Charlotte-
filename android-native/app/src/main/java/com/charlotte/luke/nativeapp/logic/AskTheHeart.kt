package com.charlotte.luke.nativeapp.logic

import kotlinx.serialization.Serializable

// Ask the heart — port of the pure logic in assets/js/ask-the-heart.js.
// A Magic 8-ball style fortune teller for yes/no questions. Fully
// client-side on the website, so there is no API here at all: the
// answers, the break-up bias and the recent list all live on device.

@Serializable
data class HeartAnswer(
    val text: String,
    val mood: String, // "yes" | "maybe" | "no"
)

@Serializable
data class AskTheHeartRecentEntry(
    val q: String, // the typed question, "" when the user just thought it
    val a: String, // the answer text
    val mood: String,
)

/** The 24 general answers: 8 yes, 8 maybe, 8 no — copied verbatim. */
val ANSWERS: List<HeartAnswer> = listOf(
    // Yes — the heart is sure.
    HeartAnswer("Yes — a thousand times yes 💕", "yes"),
    HeartAnswer("The heart says yes, no doubt about it", "yes"),
    HeartAnswer("Absolutely. Go for it!", "yes"),
    HeartAnswer("Yes! And the stars agree ⭐", "yes"),
    HeartAnswer("Without a doubt — the heart is sure", "yes"),
    HeartAnswer("Yes, and you already knew that 😉", "yes"),
    HeartAnswer("All signs point to yes", "yes"),
    HeartAnswer("Yes — hold hands and do it", "yes"),
    // Maybe — the heart is still deciding.
    HeartAnswer("Maybe… ask again when the stars are out ✨", "maybe"),
    HeartAnswer("The heart is still thinking — ask again soon", "maybe"),
    HeartAnswer("Could go either way. Flip a coin? 🪙", "maybe"),
    HeartAnswer("Hmm… try asking again after a snack", "maybe"),
    HeartAnswer("Not sure yet — the heart wants a second opinion", "maybe"),
    HeartAnswer("Maybe, but only if you both agree", "maybe"),
    HeartAnswer("The heart says: ask again tomorrow", "maybe"),
    HeartAnswer("Possibly! The future is still deciding", "maybe"),
    // No — the heart has spoken (kindly).
    HeartAnswer("Nope — nice try 😄", "no"),
    HeartAnswer("The heart says no this time", "no"),
    HeartAnswer("Not today, sorry!", "no"),
    HeartAnswer("Hmm, the heart is shaking its head", "no"),
    HeartAnswer("No — but something better is coming", "no"),
    HeartAnswer("The answer is no. The heart has spoken", "no"),
    HeartAnswer("Probably not… but never say never", "no"),
    HeartAnswer("No, and the heart is giggling about it", "no"),
)

/**
 * Reassuring answers, only ever given for relationship-ending
 * questions. They all say no to the ending, in words that work
 * whichever of the two is asking. They are never in the general
 * pool, so they never show up for ordinary questions.
 */
val REASSURING: List<HeartAnswer> = listOf(
    HeartAnswer("No — nobody is going anywhere 💕", "no"),
    HeartAnswer("Not a chance — you two are in this together", "no"),
    HeartAnswer("Nope — your heart is safe", "no"),
    HeartAnswer("No — the heart says you are staying together", "no"),
)

// Phrases that mark a question as being about the relationship
// ending. Matched against a normalized question (lowercase, every
// run of non-letters/digits collapsed to one space), so "break-up",
// "break  up" and "BREAK UP" all match "break up".
// Deliberately narrow: "does she still love me" is not an ending
// question, so it is left to the normal answers.
// The first 20 are verbatim from assets/js/ask-the-heart.js; the
// last 10 were added after a code review (2026-12-15) because the
// website's plain contains() misses the same meaning in a different
// tense or form ("breaking up", "broke up", "cheating on me" …).
// The website still lists 20 — mirror this there when it is next
// touched, or the app and site will answer differently.
val ENDING_PHRASES: List<String> = listOf(
    "break up", "breakup", "break-up", "split up",
    "leave me", "leaving me", "leave you", "going to leave", "gonna leave",
    "dump me", "dumped", "end it", "is it over", "over between",
    "walk away", "give up on", "stop loving", "hate me",
    "cheat on me", "cheat on you",
    "breaking up", "broke up", "splitting up",
    "left me", "leaves me", "leaves you", "leaving you",
    "dumping me", "cheating on me", "cheating on you",
)

/** Normalizes text for ending-question matching. */
private fun normalize(s: String): String =
    s.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

/** True when the typed question is about the relationship ending. */
fun isEndingQuestion(question: String?): Boolean {
    val q = normalize(question ?: "")
    if (q.isEmpty()) return false
    return ENDING_PHRASES.any { phrase -> q.contains(normalize(phrase)) }
}

/**
 * Picks an answer. Pass the text of the previous answer and it will
 * not repeat it straight away (there is always another answer to
 * pick — the index just moves one along, wrapping around).
 *
 * When the typed question is about the relationship ending, the
 * heart is biased: it only answers from the reassuring answers and
 * the ordinary no-answers, so it never says yes to a break-up.
 * Without a typed question (or for any other question) it draws
 * from all 24 answers. `random` is injectable so tests can be
 * deterministic.
 */
fun pickAnswer(
    random: () -> Double = { Math.random() },
    previousText: String? = null,
    question: String? = null,
): HeartAnswer? {
    val pool = if (isEndingQuestion(question)) {
        REASSURING + ANSWERS.filter { it.mood == "no" }
    } else {
        ANSWERS
    }
    if (pool.isEmpty()) return null
    if (pool.size == 1) return pool[0]
    var index = (random() * pool.size).toInt()
    if (previousText != null && pool[index].text == previousText) {
        index = (index + 1) % pool.size
    }
    return pool[index]
}

/** Keeps the recent-answers list to the newest `max` entries. */
fun pushRecent(
    recent: List<AskTheHeartRecentEntry>,
    entry: AskTheHeartRecentEntry,
    max: Int = 3,
): List<AskTheHeartRecentEntry> = (listOf(entry) + recent).take(max)
