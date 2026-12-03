package com.charlotte.luke.nativeapp.logic

// Secrets page — port of assets/js/secrets.js (pure helpers).
// Stage 1: finding whispers. Stage 2: solving the riddle.
// Stage 3: catching the starlight. Complete: every whisper + every star.
//
// On the website the whispers and glimmers are faint shimmering spots
// placed over a picture; natively they are tiles in a grid instead —
// same three whispers, same riddle lines, same five glimmers, same
// stages. Progress is saved on this device and mirrored to the server
// best-effort via the question-room 'discover' action, so it stays
// shared between both phones when online.

val SECRETS_WHISPERS = listOf("w1", "w2", "w3")
val SECRETS_STARS = listOf("1", "2", "3", "4", "5")

val SECRETS_RIDDLE_LINES = mapOf(
    "w1" to "I have no voice, yet I keep every “I love you” ever whispered here.",
    "w2" to "I grow each time you look back.",
    "w3" to "You cannot hold me, but you carry me everywhere.",
)

val SECRETS_RIDDLE_ANSWERS = listOf("memory", "memories")

fun normalizeSecretsGuess(value: String): String =
    value.trim().lowercase().filter { it in 'a'..'z' }

fun isSecretsRiddleAnswer(guess: String): Boolean {
    val normalized = normalizeSecretsGuess(guess)
    return normalized.isNotEmpty() && SECRETS_RIDDLE_ANSWERS.any { normalizeSecretsGuess(it) == normalized }
}

data class SecretsProgress(
    val whispers: Int,
    val stars: Int,
    val riddleSolved: Boolean,
    val stage: Int,
    val complete: Boolean,
)

// Stage 1: finding whispers. Stage 2: solving the riddle.
// Stage 3: catching the starlight. Complete: every whisper + every star.
fun secretsProgress(found: Set<String>): SecretsProgress {
    val whispers = SECRETS_WHISPERS.count { found.contains(it) }
    val stars = SECRETS_STARS.count { found.contains(it) }
    val riddleSolved = found.contains("riddle")
    val stage = if (whispers < 3) 1 else if (!riddleSolved) 2 else 3
    return SecretsProgress(
        whispers = whispers,
        stars = stars,
        riddleSolved = riddleSolved,
        stage = stage,
        complete = whispers >= 3 && stars >= 5,
    )
}

fun secretsStageLabel(progress: SecretsProgress): String {
    if (progress.complete) return "All secrets found! 🎉"
    if (progress.stage == 1) return "Stage 1 of 3 · Find the three hidden whispers"
    if (progress.stage == 2) return "Stage 2 of 3 · Solve the riddle"
    return "Stage 3 of 3 · Catch the five glimmers of starlight"
}

// Adds ids to the found set (deduped); returns the new set.
fun secretsMergeFound(found: Set<String>, ids: List<String>): Set<String> {
    val next = found.toMutableSet()
    for (id in ids) {
        if (id.isNotEmpty()) next.add(id)
    }
    return next
}
