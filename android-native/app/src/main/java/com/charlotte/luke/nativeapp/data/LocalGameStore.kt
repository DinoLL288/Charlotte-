package com.charlotte.luke.nativeapp.data

import android.content.Context
import com.charlotte.luke.nativeapp.logic.AskTheHeartRecentEntry
import com.charlotte.luke.nativeapp.logic.ShelfEntry
import com.charlotte.luke.nativeapp.logic.getPlushieById
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

@Serializable
data class OurWordSavedState(
    val date: String = "",
    val guesses: List<String> = emptyList(),
    val status: String = "playing", // playing | won | lost
)

@Serializable
data class OurWordSavedStreak(
    val current: Int = 0,
    val best: Int = 0,
    val lastWonDate: String? = null,
)

@Serializable
data class SavedBallSticker(
    val id: String = "",
    val x: Float = 0.5f,
    val y: Float = 0.35f,
)

/**
 * Device-local game state, mirroring the website's localStorage keys.
 * Nothing here is shared — the site keeps all of these per device too:
 * - advent-2026-opened: opened Advent doors (assets/js/advent.js)
 * - open-when-opened:<user>: opened letters with ISO dates
 *   (assets/js/open-when-letters.js)
 * - charlotte-secrets-v1: found whispers/stars/riddle (secrets.js)
 * - charlotte-journey-v1: solved Grand Journey stops (journey.js)
 * - would-you-rather-awarded-<date>: match-token award flags
 *   (would-you-rather.js)
 */
class LocalGameStore(context: Context) {
    private val prefs = context.getSharedPreferences("charlotte_games", Context.MODE_PRIVATE)

    fun loadAdventOpened(): List<Int> {
        val raw = prefs.getString(ADVENT_KEY, null) ?: return emptyList()
        return runCatching { siteJson.decodeFromString(ListSerializer(Int.serializer()), raw) }
            .getOrDefault(emptyList())
    }

    fun saveAdventOpened(days: List<Int>) {
        prefs.edit().putString(ADVENT_KEY, siteJson.encodeToString(ListSerializer(Int.serializer()), days)).apply()
    }

    fun loadOpenWhenOpened(user: String): Map<String, String> {
        val raw = prefs.getString(openWhenKey(user), null) ?: return emptyMap()
        return runCatching {
            siteJson.decodeFromString(MapSerializer(String.serializer(), String.serializer()), raw)
        }.getOrDefault(emptyMap())
    }

    fun saveOpenWhenOpened(user: String, opened: Map<String, String>) {
        prefs.edit().putString(openWhenKey(user), siteJson.encodeToString(MapSerializer(String.serializer(), String.serializer()), opened)).apply()
    }

    fun loadSecretsFound(): Set<String> {
        val raw = prefs.getString(SECRETS_KEY, null) ?: return emptySet()
        return runCatching { siteJson.decodeFromString(ListSerializer(String.serializer()), raw).toSet() }
            .getOrDefault(emptySet())
    }

    fun saveSecretsFound(found: Set<String>) {
        prefs.edit().putString(SECRETS_KEY, siteJson.encodeToString(ListSerializer(String.serializer()), found.toList())).apply()
    }

    fun loadJourneySolved(): Set<String> {
        val raw = prefs.getString(JOURNEY_KEY, null) ?: return emptySet()
        return runCatching { siteJson.decodeFromString(ListSerializer(String.serializer()), raw).toSet() }
            .getOrDefault(emptySet())
    }

    fun saveJourneySolved(solved: Set<String>) {
        prefs.edit().putString(JOURNEY_KEY, siteJson.encodeToString(ListSerializer(String.serializer()), solved.toList())).apply()
    }

    fun isWyrAwarded(dateKey: String): Boolean =
        prefs.getBoolean(WYR_AWARD_PREFIX + dateKey, false)

    fun markWyrAwarded(dateKey: String) {
        prefs.edit().putBoolean(WYR_AWARD_PREFIX + dateKey, true).apply()
    }

    // --- Batch D: games (mirrors the site's localStorage keys) ---

    // Four in a Row disc colours (four-in-a-row.js COLOURS_KEY).
    fun loadFourColours(): Map<String, String> {
        val raw = prefs.getString(FOUR_COLOURS_KEY, null) ?: return emptyMap()
        return runCatching {
            siteJson.decodeFromString(MapSerializer(String.serializer(), String.serializer()), raw)
        }.getOrDefault(emptyMap())
    }

    fun saveFourColours(colours: Map<String, String>) {
        prefs.edit().putString(
            FOUR_COLOURS_KEY,
            siteJson.encodeToString(MapSerializer(String.serializer(), String.serializer()), colours),
        ).apply()
    }

    // Four in a Row win tally (four-in-a-row.js WINS_KEY).
    fun loadFourWins(): Map<String, Int> {
        val raw = prefs.getString(FOUR_WINS_KEY, null) ?: return emptyMap()
        return runCatching {
            siteJson.decodeFromString(MapSerializer(String.serializer(), Int.serializer()), raw)
        }.getOrDefault(emptyMap())
    }

    fun saveFourWins(wins: Map<String, Int>) {
        prefs.edit().putString(
            FOUR_WINS_KEY,
            siteJson.encodeToString(MapSerializer(String.serializer(), Int.serializer()), wins),
        ).apply()
    }

    // Color Tap best score on this device (color-tap.html 'color-tap-best').
    fun loadColorTapBest(): Int = prefs.getInt(COLOR_TAP_BEST_KEY, 0)

    fun saveColorTapBest(best: Int) {
        prefs.edit().putInt(COLOR_TAP_BEST_KEY, best).apply()
    }

    // Our Word daily state + streak (our-word.js STATE_KEY / STREAK_KEY).
    fun loadOurWordState(dateKey: String): OurWordSavedState? {
        val raw = prefs.getString(OUR_WORD_STATE_KEY, null) ?: return null
        return runCatching { siteJson.decodeFromString(OurWordSavedState.serializer(), raw) }
            .getOrNull()?.takeIf { it.date == dateKey }
    }

    fun saveOurWordState(state: OurWordSavedState) {
        prefs.edit().putString(
            OUR_WORD_STATE_KEY,
            siteJson.encodeToString(OurWordSavedState.serializer(), state),
        ).apply()
    }

    fun loadOurWordStreak(): OurWordSavedStreak {
        val raw = prefs.getString(OUR_WORD_STREAK_KEY, null) ?: return OurWordSavedStreak()
        return runCatching { siteJson.decodeFromString(OurWordSavedStreak.serializer(), raw) }
            .getOrDefault(OurWordSavedStreak())
    }

    fun saveOurWordStreak(streak: OurWordSavedStreak) {
        prefs.edit().putString(
            OUR_WORD_STREAK_KEY,
            siteJson.encodeToString(OurWordSavedStreak.serializer(), streak),
        ).apply()
    }

    // Ball course, per user (ball-course.js 'charlotte-ball-course-<user>').
    // Stored as fractions of the board (0–1), not pixels, so the course
    // survives any screen width.
    fun loadBallCourse(user: String): List<SavedBallSticker> {
        val raw = prefs.getString(ballCourseKey(user), null) ?: return emptyList()
        return runCatching {
            siteJson.decodeFromString(ListSerializer(SavedBallSticker.serializer()), raw)
        }.getOrDefault(emptyList())
    }

    fun saveBallCourse(user: String, stickers: List<SavedBallSticker>) {
        prefs.edit().putString(
            ballCourseKey(user),
            siteJson.encodeToString(ListSerializer(SavedBallSticker.serializer()), stickers),
        ).apply()
    }

    // Save the heart stats (hangman.js 'hangman-wins', 'hangman-streak'
    // and 'hangman-best-streak' localStorage keys, on this device only —
    // the site keeps them per device too, not shared).
    fun loadHangmanWins(): Int = prefs.getInt(HANGMAN_WINS_KEY, 0)

    // Hugs last-seen (hugs.js 'our-hugs-last-seen'): the ISO timestamp
    // of when this device last opened the hugs screen. Waiting hugs are
    // computed against the PREVIOUS value before it is overwritten.
    fun loadHugsLastSeen(): String? = prefs.getString(HUGS_LAST_SEEN_KEY, null)

    fun saveHugsLastSeen(iso: String) {
        prefs.edit().putString(HUGS_LAST_SEEN_KEY, iso).apply()
    }

    fun saveHangmanWins(wins: Int) {
        prefs.edit().putInt(HANGMAN_WINS_KEY, wins).apply()
    }

    fun loadHangmanStreak(): Int = prefs.getInt(HANGMAN_STREAK_KEY, 0)

    fun saveHangmanStreak(streak: Int) {
        prefs.edit().putInt(HANGMAN_STREAK_KEY, streak).apply()
    }

    fun loadHangmanBestStreak(): Int = prefs.getInt(HANGMAN_BEST_STREAK_KEY, 0)

    fun saveHangmanBestStreak(best: Int) {
        prefs.edit().putInt(HANGMAN_BEST_STREAK_KEY, best).apply()
    }

    // Ask the heart asked count + recent list (ask-the-heart.js
    // 'ask-the-heart-asked' / 'ask-the-heart-recent' localStorage
    // keys, on this device only — the site keeps them per device too).
    fun loadAskTheHeartAsked(): Int = prefs.getInt(ASK_THE_HEART_ASKED_KEY, 0)

    fun saveAskTheHeartAsked(asked: Int) {
        prefs.edit().putInt(ASK_THE_HEART_ASKED_KEY, asked).apply()
    }

    fun loadAskTheHeartRecent(): List<AskTheHeartRecentEntry> {
        val raw = prefs.getString(ASK_THE_HEART_RECENT_KEY, null) ?: return emptyList()
        return runCatching {
            siteJson.decodeFromString(ListSerializer(AskTheHeartRecentEntry.serializer()), raw)
        }.getOrDefault(emptyList())
    }

    fun saveAskTheHeartRecent(recent: List<AskTheHeartRecentEntry>) {
        prefs.edit().putString(
            ASK_THE_HEART_RECENT_KEY,
            siteJson.encodeToString(ListSerializer(AskTheHeartRecentEntry.serializer()), recent),
        ).apply()
    }

    // Plushie claw shelf, per user (plushie-claw.js 'charlotte-plushie-shelf'
    // + 'charlotte-plushie-shelf-version', v1). The site migrates the
    // legacy 'charlotte-plushies' key once; the app never had that key,
    // so there is nothing to migrate. A shelf saved under another
    // version is ignored, like the website's loadShelf.
    fun loadPlushieShelf(user: String): List<ShelfEntry> {
        if (prefs.getString(plushieShelfVersionKey(user), null) != PLUSHIE_SHELF_VERSION) return emptyList()
        val raw = prefs.getString(plushieShelfKey(user), null) ?: return emptyList()
        return runCatching {
            siteJson.decodeFromString(ListSerializer(ShelfEntry.serializer()), raw)
        }.getOrDefault(emptyList())
            .filter { it.count > 0 && getPlushieById(it.id) != null }
    }

    fun savePlushieShelf(user: String, shelf: List<ShelfEntry>) {
        prefs.edit()
            .putString(plushieShelfKey(user), siteJson.encodeToString(ListSerializer(ShelfEntry.serializer()), shelf))
            .putString(plushieShelfVersionKey(user), PLUSHIE_SHELF_VERSION)
            .apply()
    }

    // Two truths & a lie last-known LIVE state (two-truths.js
    // 'two-truths-local-v1'). The screen paints the saved game
    // immediately, then tries the live fetch. The demo game has its
    // own key below — a live state hides the other person's lie, so
    // it must never be the demo game (guessing it offline would
    // burn the round showing "The lie was: null").
    fun loadTwoTruthsState(): TwoTruthsState? {
        val raw = prefs.getString(TWO_TRUTHS_KEY, null) ?: return null
        return runCatching { siteJson.decodeFromString(TwoTruthsState.serializer(), raw) }.getOrNull()
    }

    fun saveTwoTruthsState(state: TwoTruthsState) {
        prefs.edit().putString(
            TWO_TRUTHS_KEY,
            siteJson.encodeToString(TwoTruthsState.serializer(), state),
        ).apply()
    }

    // Demo-mode (per-device) game, kept apart from the live cache
    // above: demo sets always carry their lie, live states hide it
    // from the guesser, and the two must never mix.
    fun loadTwoTruthsDemoState(): TwoTruthsState? {
        val raw = prefs.getString(TWO_TRUTHS_DEMO_KEY, null) ?: return null
        return runCatching { siteJson.decodeFromString(TwoTruthsState.serializer(), raw) }.getOrNull()
    }

    fun saveTwoTruthsDemoState(state: TwoTruthsState) {
        prefs.edit().putString(
            TWO_TRUTHS_DEMO_KEY,
            siteJson.encodeToString(TwoTruthsState.serializer(), state),
        ).apply()
    }

    companion object {
        const val ADVENT_KEY = "advent-2026-opened"
        const val SECRETS_KEY = "charlotte-secrets-v1"
        const val JOURNEY_KEY = "charlotte-journey-v1"
        const val WYR_AWARD_PREFIX = "would-you-rather-awarded-"
        fun openWhenKey(user: String) = "open-when-opened:$user"
        const val FOUR_COLOURS_KEY = "four-in-a-row-colours"
        const val FOUR_WINS_KEY = "four-in-a-row-wins"
        const val COLOR_TAP_BEST_KEY = "color-tap-best"
        const val OUR_WORD_STATE_KEY = "our-word-state"
        const val OUR_WORD_STREAK_KEY = "our-word-streak"
        const val HANGMAN_WINS_KEY = "hangman-wins"
        const val HANGMAN_STREAK_KEY = "hangman-streak"
        const val HANGMAN_BEST_STREAK_KEY = "hangman-best-streak"
        const val HUGS_LAST_SEEN_KEY = "our-hugs-last-seen"
        const val ASK_THE_HEART_ASKED_KEY = "ask-the-heart-asked"
        const val ASK_THE_HEART_RECENT_KEY = "ask-the-heart-recent"
        const val PLUSHIE_SHELF_VERSION = "1"
        const val TWO_TRUTHS_KEY = "two-truths-local-v1"
        const val TWO_TRUTHS_DEMO_KEY = "two-truths-local-demo-v1"
        fun plushieShelfKey(user: String) = "charlotte-plushie-shelf-$user"
        fun plushieShelfVersionKey(user: String) = "charlotte-plushie-shelf-version-$user"
        fun ballCourseKey(user: String) = "charlotte-ball-course-$user"
    }
}
