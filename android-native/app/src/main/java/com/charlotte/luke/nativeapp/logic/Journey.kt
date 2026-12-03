package com.charlotte.luke.nativeapp.logic

// The Grand Journey — port of assets/js/journey.js (pure logic).
// Five key words hide on five pages (Hub, Games, Our Story, Calendar,
// Milestones). Solve each page's riddle, collect the word, and the five
// words spell the final message on the Secrets page.
//
// The website shows one clue at a time as a little gold key on each of
// those pages. The native app has no floating key on other screens, so
// the Secrets screen carries all five clues in one place instead —
// same riddles, same answers, same words, same final message.

data class JourneyStop(
    val id: String,
    val page: String,
    val pageName: String,
    val title: String,
    val riddle: String,
    val hints: List<String>,
    val answers: List<String>,
    val word: String,
    val next: String,
)

val JOURNEY_STOPS: List<JourneyStop> = listOf(
    JourneyStop(
        id = "journey-1",
        page = "index.html",
        pageName = "Hub",
        title = "Clue 1 of 5 · The Hub",
        riddle = "I tick once a second and count the days since two became \"us\". " +
            "This trail spells a sentence — and it starts with the person I count those days for. One word: who?",
        hints = listOf(
            "The sentence starts with the person this whole site is about — well, one of the two of you.",
            "One word, three letters, starts with Y.",
        ),
        answers = listOf("you"),
        word = "YOU",
        next = "Next clue: where we play games.",
    ),
    JourneyStop(
        id = "journey-2",
        page = "games.html",
        pageName = "Games",
        title = "Clue 2 of 5 · Games",
        riddle = "Four in a row, a whiteboard full of sums, a ball course built from stickers — " +
            "___ you glad we play together?",
        hints = listOf(
            "Say the sentence out loud — the missing word turns it into a question.",
            "Three letters, starts with A.",
        ),
        answers = listOf("are"),
        word = "ARE",
        next = "Next clue: where our story lives.",
    ),
    JourneyStop(
        id = "journey-3",
        page = "story.html",
        pageName = "Our Story",
        title = "Clue 3 of 5 · Our Story",
        riddle = "Every chapter here belongs to two people — and to one heart. " +
            "Whose heart is it? The one writing this trail.",
        hints = listOf(
            "A little word that means 'belonging to me'.",
            "Two letters, starts with M.",
        ),
        answers = listOf("my"),
        word = "MY",
        next = "Next clue: where our plans and dates live.",
    ),
    JourneyStop(
        id = "journey-4",
        page = "calendar.html",
        pageName = "Calendar",
        title = "Clue 4 of 5 · Calendar",
        riddle = "Shifts and quiet days, plans and dates — of everything on this calendar, " +
            "which word describes the one I would pick first, every single time?",
        hints = listOf(
            "It's the word for the thing you'd choose above all the others.",
            "Nine letters, starts with F — spelled the Australian way, like the rest of the site.",
        ),
        answers = listOf("favourite", "favorite"),
        word = "FAVOURITE",
        next = "Last clue: where our big numbers live.",
    ),
    JourneyStop(
        id = "journey-5",
        page = "milestones.html",
        pageName = "Milestones",
        title = "Clue 5 of 5 · Milestones",
        riddle = "Days together, streaks and firsts — the best one is still ahead of us. " +
            "What do you call a big, exciting trip into the unknown?",
        hints = listOf(
            "It starts with A and ends with E.",
            "Nine letters — think treasure maps and uncharted places.",
        ),
        answers = listOf("adventure"),
        word = "ADVENTURE",
        next = "That's the last key word — head back to the Secrets page to see what they spell.",
    ),
)

val JOURNEY_REWARD_ID = "journey"

val JOURNEY_FINAL_MESSAGE: String = JOURNEY_STOPS.joinToString(" ") { it.word }

fun normalizeJourneyAnswer(value: String): String =
    value.trim().lowercase().filter { it in 'a'..'z' }

fun isJourneyCorrectAnswer(stop: JourneyStop, guess: String): Boolean {
    val normalized = normalizeJourneyAnswer(guess)
    if (normalized.isEmpty()) return false
    return stop.answers.any { normalizeJourneyAnswer(it) == normalized }
}

fun journeySolvedCount(solved: Set<String>): Int =
    JOURNEY_STOPS.count { solved.contains(it.id) }

fun isJourneyComplete(solved: Set<String>): Boolean =
    JOURNEY_STOPS.all { solved.contains(it.id) }

// Key words in trail order; null where the word hasn't been found yet.
fun journeyCollectedWords(solved: Set<String>): List<String?> =
    JOURNEY_STOPS.map { if (solved.contains(it.id)) it.word else null }

fun journeyNextUnsolvedStop(solved: Set<String>): JourneyStop? =
    JOURNEY_STOPS.firstOrNull { !solved.contains(it.id) }
