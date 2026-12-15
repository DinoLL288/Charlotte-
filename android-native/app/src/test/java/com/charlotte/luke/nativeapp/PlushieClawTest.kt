package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.logic.COMMON_PLUSHIES
import com.charlotte.luke.nativeapp.logic.PileItem
import com.charlotte.luke.nativeapp.logic.Plushie
import com.charlotte.luke.nativeapp.logic.ShelfEntry
import com.charlotte.luke.nativeapp.logic.applyCatch
import com.charlotte.luke.nativeapp.logic.clampClaw
import com.charlotte.luke.nativeapp.logic.createPile
import com.charlotte.luke.nativeapp.logic.getPlushieById
import com.charlotte.luke.nativeapp.logic.gripChanceFor
import com.charlotte.luke.nativeapp.logic.pickPlushie
import com.charlotte.luke.nativeapp.logic.plushiesFromShelf
import com.charlotte.luke.nativeapp.logic.randomPlushie
import com.charlotte.luke.nativeapp.logic.shelfTotal
import com.charlotte.luke.nativeapp.logic.shelfUnique
import com.charlotte.luke.nativeapp.logic.shouldHold
import com.charlotte.luke.nativeapp.logic.tokenRewardFor
import com.charlotte.luke.nativeapp.logic.topUpPile
import com.charlotte.luke.nativeapp.logic.updateShelf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.random.Random

class PlushieClawTest {

    private fun seededRandom(seed: Long): () -> Double {
        val rng = Random(seed)
        return { rng.nextDouble() }
    }

    // A random source that returns the given values in order, then 0.5.
    private fun scriptedRandom(vararg values: Double): () -> Double {
        var i = 0
        return {
            if (i < values.size) values[i++] else 0.5
        }
    }

    @Test
    fun catalogueHasTwelvePlushiesTenCommonTwoRare() {
        assertEquals(12, com.charlotte.luke.nativeapp.logic.PLUSHIES.size)
        assertEquals(10, COMMON_PLUSHIES.size)
        assertEquals(listOf("unicorn", "golden-teddy"), com.charlotte.luke.nativeapp.logic.RARE_PLUSHIE_IDS)
        assertTrue(COMMON_PLUSHIES.none { it.rare })
        assertEquals("🧸", getPlushieById("teddy")?.emoji)
        assertEquals("🦄", getPlushieById("unicorn")?.emoji)
        assertEquals("Golden Teddy", getPlushieById("golden-teddy")?.name)
        assertNull(getPlushieById("nope"))
    }

    @Test
    fun gripChanceBandsMatchTheWebsite() {
        assertEquals(1.0, gripChanceFor(0.0), 0.0)
        assertEquals(1.0, gripChanceFor(6.0), 0.0)
        assertEquals(0.75, gripChanceFor(6.01), 0.0)
        assertEquals(0.75, gripChanceFor(12.0), 0.0)
        assertEquals(0.45, gripChanceFor(12.01), 0.0)
        assertEquals(0.45, gripChanceFor(18.0), 0.0)
        assertEquals(0.20, gripChanceFor(18.01), 0.0)
        assertEquals(0.20, gripChanceFor(24.0), 0.0)
        assertEquals(0.0, gripChanceFor(24.01), 0.0)
        assertEquals(0.0, gripChanceFor(100.0), 0.0)
    }

    @Test
    fun shouldHoldRespectsTheChance() {
        assertTrue(shouldHold(3.0))
        assertFalse(shouldHold(30.0))
        // 0.75 band: rolls below the chance hold, above it slip.
        assertTrue(shouldHold(10.0, scriptedRandom(0.74)))
        assertFalse(shouldHold(10.0, scriptedRandom(0.76)))
        // 0.45 band.
        assertTrue(shouldHold(15.0, scriptedRandom(0.44)))
        assertFalse(shouldHold(15.0, scriptedRandom(0.46)))
        // 0.20 band.
        assertTrue(shouldHold(20.0, scriptedRandom(0.19)))
        assertFalse(shouldHold(20.0, scriptedRandom(0.21)))
    }

    @Test
    fun randomPlushieRareBranches() {
        // First roll under 3% → unicorn.
        assertEquals("unicorn", randomPlushie(scriptedRandom(0.0)).id)
        assertEquals("unicorn", randomPlushie(scriptedRandom(0.029)).id)
        // First roll over, second under 3% → golden-teddy.
        assertEquals("golden-teddy", randomPlushie(scriptedRandom(0.5, 0.0)).id)
        assertEquals("golden-teddy", randomPlushie(scriptedRandom(0.03, 0.029)).id)
        // Both rolls over → a common plushie; 0.0 picks the first common.
        val common = randomPlushie(scriptedRandom(0.5, 0.5, 0.0))
        assertFalse(common.rare)
        assertEquals("teddy", common.id)
        // 0.99 picks the last common.
        assertEquals("dino", randomPlushie(scriptedRandom(0.5, 0.5, 0.99)).id)
    }

    @Test
    fun randomPlushieDistributionShape() {
        val random = seededRandom(42)
        val counts = mutableMapOf<String, Int>()
        repeat(10_000) {
            val id = randomPlushie(random).id
            counts[id] = (counts[id] ?: 0) + 1
        }
        val unicorn = (counts["unicorn"] ?: 0) / 10_000.0
        val golden = (counts["golden-teddy"] ?: 0) / 10_000.0
        // Each rare is ~3% (the golden-teddy roll only happens when the
        // unicorn roll misses, so ~2.9%); allow generous sampling room.
        assertTrue("unicorn share $unicorn", unicorn in 0.02..0.045)
        assertTrue("golden-teddy share $golden", golden in 0.02..0.045)
        // Commons share the remaining ~94%.
        val commons = counts.filterKeys { it != "unicorn" && it != "golden-teddy" }.values.sum()
        assertTrue("commons $commons", commons in 9_200..9_600)
        // Every common plushie shows up.
        assertEquals(10, counts.filterKeys { it != "unicorn" && it != "golden-teddy" }.size)
    }

    @Test
    fun tokenRewardIsFiveForRareOneForCommon() {
        assertEquals(5, tokenRewardFor(getPlushieById("unicorn")!!))
        assertEquals(5, tokenRewardFor(getPlushieById("golden-teddy")!!))
        assertEquals(1, tokenRewardFor(getPlushieById("teddy")!!))
        assertEquals(1, tokenRewardFor(getPlushieById("dino")!!))
    }

    @Test
    fun createPileHasFiveToEightNonOverlappingItemsInBounds() {
        repeat(20) { seed ->
            val pile = createPile(seededRandom(seed.toLong()))
            assertTrue("pile size ${pile.size}", pile.size in 5..8)
            for (item in pile) {
                assertTrue("x ${item.x}", item.x in 6.0..86.0)
                assertTrue("y ${item.y}", item.y in 36.0..88.0)
                assertNotNull(getPlushieById(item.plushieId))
            }
            for (i in pile.indices) {
                for (j in i + 1 until pile.size) {
                    val gap = hypot(pile[i].x - pile[j].x, pile[i].y - pile[j].y)
                    assertTrue("items $i and $j only $gap apart", gap > 13.0)
                }
            }
            assertEquals(pile.size, pile.map { it.id }.toSet().size)
        }
    }

    @Test
    fun topUpPileAddsUntilMinAndNeverOverMax() {
        val small = listOf(
            PileItem("0-1", "teddy", 10.0, 40.0),
            PileItem("1-2", "bunny", 40.0, 40.0),
            PileItem("2-3", "frog", 70.0, 40.0),
        )
        val topped = topUpPile(small, seededRandom(7))
        assertEquals(5, topped.size)
        assertTrue(topped.take(3) == small)
        // Already at the minimum: nothing added.
        assertEquals(5, topUpPile(topped, seededRandom(7)).size)
        // A full pile is never topped over the max.
        val full = createPile(seededRandom(3))
        assertTrue(full.size <= 8)
        assertEquals(full.size, topUpPile(full, seededRandom(3), min = 5).size)
        // min above the max is capped at the max.
        assertTrue(topUpPile(small, seededRandom(7), min = 99).size <= 8)
        // New items never overlap the existing ones.
        for (added in topped.drop(3)) {
            for (old in small) {
                assertTrue(hypot(added.x - old.x, added.y - old.y) > 13.0)
            }
        }
    }

    @Test
    fun pickPlushieFindsNearestToTheClaw() {
        val pile = listOf(
            PileItem("0-1", "teddy", 50.0, 62.0),
            PileItem("1-2", "bunny", 80.0, 80.0),
            PileItem("2-3", "frog", 20.0, 40.0),
        )
        val picked = pickPlushie(pile, 52.0)!!
        assertEquals("teddy", picked.plushie.id)
        assertEquals(2.0, picked.distance, 0.001)
        assertEquals(1.0, picked.chance, 0.0)
        // Far away: the nearest is still picked, with a zero chance.
        val far = pickPlushie(pile, 4.0, 88.0)!!
        assertEquals(0.0, far.chance, 0.0)
        assertNull(pickPlushie(emptyList(), 50.0))
    }

    @Test
    fun updateShelfAddsAndCounts() {
        val empty = emptyList<ShelfEntry>()
        val one = updateShelf(empty, "teddy")
        assertEquals(listOf(ShelfEntry("teddy", 1)), one)
        val two = updateShelf(one, "teddy")
        assertEquals(listOf(ShelfEntry("teddy", 2)), two)
        val three = updateShelf(two, "unicorn")
        assertEquals(listOf(ShelfEntry("teddy", 2), ShelfEntry("unicorn", 1)), three)
        // The input list is never mutated.
        assertEquals(listOf(ShelfEntry("teddy", 1)), one)
    }

    @Test
    fun applyCatchUpdatesShelfAndRewardsTokens() {
        val (shelf, reward) = applyCatch(emptyList(), "unicorn")
        assertEquals(listOf(ShelfEntry("unicorn", 1)), shelf)
        assertEquals(5, reward)
        val (shelf2, reward2) = applyCatch(shelf, "teddy")
        assertEquals(listOf(ShelfEntry("unicorn", 1), ShelfEntry("teddy", 1)), shelf2)
        assertEquals(1, reward2)
        val (shelf3, reward3) = applyCatch(shelf2, "unknown-id")
        assertEquals(0, reward3)
        assertEquals(3, shelfTotal(shelf3))
    }

    @Test
    fun plushiesFromShelfExpandsAndSkipsBadEntries() {
        val shelf = listOf(
            ShelfEntry("teddy", 2),
            ShelfEntry("unicorn", 1),
            ShelfEntry("unknown-id", 3),
            ShelfEntry("bunny", 0),
        )
        val expanded = plushiesFromShelf(shelf)
        assertEquals(2, expanded.size)
        assertEquals("Teddy", expanded[0].name)
        assertEquals("🧸", expanded[0].emoji)
        assertEquals(2, expanded[0].count)
        assertFalse(expanded[0].rare)
        assertEquals("Unicorn", expanded[1].name)
        assertTrue(expanded[1].rare)
        assertEquals(6, shelfTotal(shelf))
        assertEquals(4, shelfUnique(shelf))
        assertTrue(plushiesFromShelf(emptyList()).isEmpty())
    }

    @Test
    fun clampClawKeepsTheClawOnTheMachine() {
        assertEquals(4.0, clampClaw(0.0), 0.0)
        assertEquals(4.0, clampClaw(-50.0), 0.0)
        assertEquals(96.0, clampClaw(100.0), 0.0)
        assertEquals(50.0, clampClaw(50.0), 0.0)
    }
}
