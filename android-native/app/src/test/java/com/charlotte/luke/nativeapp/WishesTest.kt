package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.data.WishItem
import com.charlotte.luke.nativeapp.logic.StarPosition
import com.charlotte.luke.nativeapp.logic.sortWishes
import com.charlotte.luke.nativeapp.logic.starPosition
import com.charlotte.luke.nativeapp.logic.wishPosition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WishesTest {

    // Expected positions were derived from the website's own algorithm
    // (functions/api/wishes.js starPosition, FNV-1a), computed with
    // JS Math.round semantics — the app must land each star in the
    // exact same spot as the website.
    @Test
    fun starPositionMatchesTheWebsite() {
        assertEquals(StarPosition(78.2, 55.2), starPosition("a"))
        assertEquals(StarPosition(74.8, 53.3), starPosition("b"))
        assertEquals(StarPosition(15.4, 19.7), starPosition("wish-1"))
        assertEquals(StarPosition(11.9, 17.8), starPosition("wish-2"))
        assertEquals(
            StarPosition(4.7, 78.0),
            starPosition("550e8400-e29b-41d4-a716-446655440000"),
        )
        assertEquals(StarPosition(58.6, 78.7), starPosition(""))
    }

    @Test
    fun starPositionStaysInBoundsAndNeverMoves() {
        for (id in listOf("a", "b", "c", "d", "e", "f", "g", "h", "some-uuid-1234")) {
            val first = starPosition(id)
            val second = starPosition(id)
            assertEquals(first, second)
            assertTrue("x out of bounds for $id: ${first.x}", first.x in 4.0..96.0)
            assertTrue("y out of bounds for $id: ${first.y}", first.y in 6.0..88.0)
        }
        val positions = listOf("a", "b", "c", "d", "e", "f", "g", "h").map { starPosition(it) }.toSet()
        assertTrue("every wish landed in the same spot", positions.size > 1)
    }

    @Test
    fun starPositionIsRoundedToOneDecimal() {
        for (id in listOf("a", "wish-1", "550e8400-e29b-41d4-a716-446655440000")) {
            val pos = starPosition(id)
            assertEquals(pos.x, kotlin.math.floor(pos.x * 10.0 + 0.5) / 10.0, 0.0)
            assertEquals(pos.y, kotlin.math.floor(pos.y * 10.0 + 0.5) / 10.0, 0.0)
        }
    }

    @Test
    fun wishPositionPrefersStoredCoordinates() {
        val stored = WishItem(id = "a", x = 12.3, y = 45.6)
        assertEquals(StarPosition(12.3, 45.6), wishPosition(stored))
        // Missing stored coordinates fall back to the hash, per axis.
        val noStored = WishItem(id = "a")
        assertEquals(starPosition("a"), wishPosition(noStored))
        val onlyX = WishItem(id = "a", x = 50.0)
        assertEquals(StarPosition(50.0, starPosition("a").y), wishPosition(onlyX))
    }

    @Test
    fun sortWishesPutsUngrantedFirstThenGrantedMostRecentFirst() {
        val items = listOf(
            WishItem(id = "g1", text = "old granted", granted = true, grantedAt = "2026-11-27T01:00:00.000Z", addedAt = "2026-11-27T00:00:00.000Z"),
            WishItem(id = "u1", text = "first wish", granted = false, addedAt = "2026-11-27T00:00:00.000Z"),
            WishItem(id = "g2", text = "new granted", granted = true, grantedAt = "2026-11-28T01:00:00.000Z", addedAt = "2026-11-27T00:00:00.000Z"),
            WishItem(id = "u2", text = "second wish", granted = false, addedAt = "2026-11-28T00:00:00.000Z"),
        )
        assertEquals(listOf("u1", "u2", "g2", "g1"), sortWishes(items).map { it.id })
        assertEquals("g1", items[0].id)
    }

    @Test
    fun sortWishesFallsBackToAddedAtWhenGrantedAtIsMissing() {
        val items = listOf(
            WishItem(id = "g1", granted = true, grantedAt = null, addedAt = "2026-11-27T00:00:00.000Z"),
            WishItem(id = "g2", granted = true, grantedAt = "2026-11-26T00:00:00.000Z", addedAt = "2026-11-25T00:00:00.000Z"),
        )
        // g1 sorts by its addedAt (27th), g2 by its grantedAt (26th).
        assertEquals(listOf("g1", "g2"), sortWishes(items).map { it.id })
    }

    @Test
    fun sortWishesHandlesEmptyAndAllUngranted() {
        assertTrue(sortWishes(emptyList()).isEmpty())
        val items = listOf(
            WishItem(id = "u2", granted = false, addedAt = "2026-11-28T00:00:00.000Z"),
            WishItem(id = "u1", granted = false, addedAt = "2026-11-27T00:00:00.000Z"),
        )
        assertEquals(listOf("u2", "u1"), sortWishes(items).map { it.id })
    }
}
