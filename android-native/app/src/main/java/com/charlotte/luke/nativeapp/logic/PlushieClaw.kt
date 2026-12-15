package com.charlotte.luke.nativeapp.logic

import kotlinx.serialization.Serializable
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.random.Random

// Plushie claw — port of the pure helpers in assets/js/plushie-claw.js
// (no game API; catches earn tokens through the question-room
// playful-award route, like every other game). Free plays, no timer.

// The 12 plushies: 10 common + unicorn and golden-teddy (rare).
@Serializable
data class Plushie(val id: String, val name: String, val emoji: String, val rare: Boolean)

val PLUSHIES: List<Plushie> = listOf(
    Plushie("teddy", "Teddy", "\uD83E\uDDF8", false),
    Plushie("bunny", "Bunny", "\uD83D\uDC30", false),
    Plushie("frog", "Frog", "\uD83D\uDC38", false),
    Plushie("panda", "Panda", "\uD83D\uDC3C", false),
    Plushie("cat", "Cat", "\uD83D\uDC31", false),
    Plushie("fox", "Fox", "\uD83E\uDD8A", false),
    Plushie("penguin", "Penguin", "\uD83D\uDC27", false),
    Plushie("koala", "Koala", "\uD83D\uDC28", false),
    Plushie("duck", "Duck", "\uD83E\uDD86", false),
    Plushie("dino", "Dino", "\uD83E\uDD95", false),
    Plushie("unicorn", "Unicorn", "\uD83E\uDD84", true),
    Plushie("golden-teddy", "Golden Teddy", "\uD83E\uDDF8", true),
)

val COMMON_PLUSHIES: List<Plushie> = PLUSHIES.filter { !it.rare }
val RARE_PLUSHIE_IDS: List<String> = PLUSHIES.filter { it.rare }.map { it.id }
val PLUSHIE_IDS: List<String> = PLUSHIES.map { it.id }

const val RARE_TOKEN_REWARD = 5
const val TOKEN_REWARD = 1
const val IDLE_MS = 12_000L
const val MAX_PLUSHIES_ON_PILE = 8
const val MIN_PLUSHIES_ON_PILE = 5
const val CLAW_Y = 62.0
const val CLAW_STEP = 6.0
const val CLAW_MIN_X = 4.0
const val CLAW_MAX_X = 96.0
const val REFILL_MESSAGE = "Fresh pile!"
const val MISS_MESSAGE = "So close — it slipped away!"
const val HINT_MESSAGE = "Hold ◀ or ▶ to move the claw — or tap the glass — then hit DROP!"
const val EMPTY_SHELF_MESSAGE = "No plushies yet — win one and it will live here!"

private const val MIN_GAP = 13.0
private const val MAX_SPOT_TRIES = 300

/** One plushie sitting on the pile, at percentages of the machine. */
@Serializable
data class PileItem(val id: String, val plushieId: String, val x: Double, val y: Double)

/** One shelf entry: a plushie id and how many of it have been caught. */
@Serializable
data class ShelfEntry(val id: String, val count: Int)

/** A shelf entry expanded with the catalogue entry. */
data class ShelfPlushie(val id: String, val name: String, val emoji: String, val rare: Boolean, val count: Int)

/** What pickPlushie found: the pile item, its plushie, distance and grip chance. */
data class PickResult(val item: PileItem, val plushie: Plushie, val distance: Double, val chance: Double)

/** What a catch does to the shelf, and the tokens it earns. */
data class CatchResult(val shelf: List<ShelfEntry>, val reward: Int)

fun getPlushieById(id: String): Plushie? = PLUSHIES.find { it.id == id }

/**
 * A random plushie: 3% unicorn, then 3% golden-teddy, else a uniform
 * common one. The random source is injectable so tests can drive it.
 */
fun randomPlushie(random: () -> Double = { Random.nextDouble() }): Plushie {
    if (random() < 0.03) return getPlushieById("unicorn")!!
    if (random() < 0.03) return getPlushieById("golden-teddy")!!
    return COMMON_PLUSHIES[floor(random() * COMMON_PLUSHIES.size).toInt()]
}

fun tokenRewardFor(plushie: Plushie): Int = if (plushie.rare) RARE_TOKEN_REWARD else TOKEN_REWARD

fun gripChanceFor(distance: Double): Double {
    if (distance <= 6) return 1.0
    if (distance <= 12) return 0.75
    if (distance <= 18) return 0.45
    if (distance <= 24) return 0.20
    return 0.0
}

/** Finds the pile item nearest the claw. Null when the pile is empty. */
fun pickPlushie(pile: List<PileItem>, clawX: Double, clawY: Double = CLAW_Y): PickResult? {
    var best: PileItem? = null
    var bestDistance = Double.POSITIVE_INFINITY
    for (item in pile) {
        val distance = hypot(item.x - clawX, item.y - clawY)
        if (distance < bestDistance) {
            bestDistance = distance
            best = item
        }
    }
    val picked = best ?: return null
    val plushie = getPlushieById(picked.plushieId) ?: return null
    return PickResult(picked, plushie, bestDistance, gripChanceFor(bestDistance))
}

/** Rolls against the grip chance for a distance (1.0 always holds, 0.0 never). */
fun shouldHold(distance: Double, random: () -> Double = { Random.nextDouble() }): Boolean {
    val chance = gripChanceFor(distance)
    if (chance <= 0.0) return false
    if (chance >= 1.0) return true
    return random() < chance
}

private fun findSpot(taken: List<PileItem>, random: () -> Double): Pair<Double, Double>? {
    for (guard in 0 until MAX_SPOT_TRIES) {
        val x = 6 + random() * 80
        val y = 36 + random() * 52
        if (taken.all { hypot(it.x - x, it.y - y) > MIN_GAP }) return x to y
    }
    return null
}

private fun makeItem(spot: Pair<Double, Double>, index: Int, random: () -> Double): PileItem {
    return PileItem(
        id = "$index-${floor(random() * 1e9).toLong()}",
        plushieId = randomPlushie(random).id,
        x = spot.first,
        y = spot.second,
    )
}

/** A fresh pile: 5–8 items, each at least 13 apart (hypot distance). */
fun createPile(random: () -> Double = { Random.nextDouble() }): List<PileItem> {
    val count = MIN_PLUSHIES_ON_PILE + floor(random() * 4).toInt()
    val pile = mutableListOf<PileItem>()
    while (pile.size < count) {
        val spot = findSpot(pile, random) ?: break
        pile.add(makeItem(spot, pile.size, random))
    }
    return pile
}

/**
 * Adds new plushies (never overlapping) until the pile has `min`
 * items; never exceeds the maximum.
 */
fun topUpPile(
    pile: List<PileItem>,
    random: () -> Double = { Random.nextDouble() },
    min: Int = MIN_PLUSHIES_ON_PILE,
): List<PileItem> {
    val next = pile.toMutableList()
    val target = minOf(min, MAX_PLUSHIES_ON_PILE)
    while (next.size < target) {
        val spot = findSpot(next, random) ?: break
        next.add(makeItem(spot, next.size, random))
    }
    return next
}

/** Adds one more of a plushie to the shelf (or starts its count at 1). */
fun updateShelf(shelf: List<ShelfEntry>, plushieId: String): List<ShelfEntry> {
    if (shelf.any { it.id == plushieId }) {
        return shelf.map { if (it.id == plushieId) it.copy(count = it.count + 1) else it }
    }
    return shelf + ShelfEntry(plushieId, 1)
}

/** A catch: the shelf gains the plushie, and the reward is its tokens. */
fun applyCatch(shelf: List<ShelfEntry>, plushieId: String): CatchResult {
    val updated = updateShelf(shelf, plushieId)
    val plushie = getPlushieById(plushieId)
    return CatchResult(updated, if (plushie != null) tokenRewardFor(plushie) else 0)
}

/**
 * Shelf entries expanded with catalogue data; unknown ids and
 * non-positive counts are dropped, like the website's plushiesFromShelf.
 */
fun plushiesFromShelf(shelf: List<ShelfEntry>): List<ShelfPlushie> {
    return shelf.mapNotNull { entry ->
        val plushie = getPlushieById(entry.id) ?: return@mapNotNull null
        if (entry.count <= 0) return@mapNotNull null
        ShelfPlushie(entry.id, plushie.name, plushie.emoji, plushie.rare, entry.count)
    }
}

fun shelfTotal(shelf: List<ShelfEntry>): Int = shelf.sumOf { it.count }

fun shelfUnique(shelf: List<ShelfEntry>): Int = shelf.size

/** Claw x, clamped to 4–96. */
fun clampClaw(x: Double): Double = maxOf(CLAW_MIN_X, minOf(CLAW_MAX_X, x))

/** Claw x from a tap/drag position across the machine (0–1 fraction). */
fun clawPositionFromFraction(fraction: Double): Double = clampClaw(fraction * 100.0)
