package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.data.CouponItem
import com.charlotte.luke.nativeapp.logic.COUPON_EMOJI_OPTIONS
import com.charlotte.luke.nativeapp.logic.MAX_COUPON_NOTE
import com.charlotte.luke.nativeapp.logic.MAX_COUPON_TITLE
import com.charlotte.luke.nativeapp.logic.couponCanRedeem
import com.charlotte.luke.nativeapp.logic.couponCanRemove
import com.charlotte.luke.nativeapp.logic.couponCountActive
import com.charlotte.luke.nativeapp.logic.couponCountRedeemed
import com.charlotte.luke.nativeapp.logic.couponGivenLabel
import com.charlotte.luke.nativeapp.logic.couponRedeemedLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoveCouponsTest {

    private fun coupon(
        from: String,
        redeemedBy: String = "",
        createdAt: String = "2026-12-23T20:00:00.000Z",
        redeemedAt: String = "",
    ) = CouponItem(
        id = "c1", title = "Pick the movie tonight", note = "", emoji = "🎬",
        from = from, createdAt = createdAt, redeemedBy = redeemedBy, redeemedAt = redeemedAt,
    )

    @Test
    fun redeemOnlyByTheOtherPersonWhileUnused() {
        assertTrue(couponCanRedeem(coupon(from = "Charlotte"), "Luke"))
        assertTrue(couponCanRedeem(coupon(from = "Luke"), "Charlotte"))
        // The giver cannot cash in their own coupon.
        assertFalse(couponCanRedeem(coupon(from = "Luke"), "Luke"))
        // A cashed-in coupon cannot be cashed in again.
        assertFalse(couponCanRedeem(coupon(from = "Charlotte", redeemedBy = "Luke"), "Luke"))
        assertFalse(couponCanRedeem(coupon(from = ""), "Luke"))
        assertFalse(couponCanRedeem(null, "Luke"))
    }

    @Test
    fun removeOnlyByTheGiverWhileUnused() {
        assertTrue(couponCanRemove(coupon(from = "Luke"), "Luke"))
        assertFalse(couponCanRemove(coupon(from = "Luke"), "Charlotte"))
        assertFalse(couponCanRemove(coupon(from = "Charlotte"), "Luke"))
        // A cashed-in coupon cannot be taken back.
        assertFalse(couponCanRemove(coupon(from = "Luke", redeemedBy = "Charlotte"), "Luke"))
        assertFalse(couponCanRemove(coupon(from = ""), "Luke"))
        assertFalse(couponCanRemove(null, "Luke"))
    }

    @Test
    fun countsSplitActiveAndRedeemed() {
        val coupons = listOf(
            coupon(from = "Luke"),
            coupon(from = "Charlotte"),
            coupon(from = "Luke", redeemedBy = "Charlotte"),
        )
        assertEquals(2, couponCountActive(coupons))
        assertEquals(1, couponCountRedeemed(coupons))
        assertEquals(0, couponCountActive(emptyList()))
        assertEquals(0, couponCountRedeemed(emptyList()))
        assertEquals(0, couponCountActive(null))
        assertEquals(0, couponCountRedeemed(null))
    }

    @Test
    fun labelsUsePerthDates() {
        // 20:00 UTC on 23 Dec is 04:00 on 24 Dec in Perth.
        assertEquals("From Luke · 24 Dec 2026", couponGivenLabel(coupon(from = "Luke")))
        assertEquals(
            "Redeemed by Charlotte · 24 Dec 2026",
            couponRedeemedLabel(
                coupon(from = "Luke", redeemedBy = "Charlotte", redeemedAt = "2026-12-23T20:00:00.000Z"),
            ),
        )
    }

    @Test
    fun labelsWithoutDatesStillRead() {
        assertEquals("From Luke", couponGivenLabel(coupon(from = "Luke", createdAt = "")))
        assertEquals(
            "Redeemed by Charlotte",
            couponRedeemedLabel(coupon(from = "Luke", redeemedBy = "Charlotte", redeemedAt = "")),
        )
    }

    @Test
    fun emojiPickerHasTheTenSiteOptions() {
        assertEquals(10, COUPON_EMOJI_OPTIONS.size)
        assertEquals("🎟️" to "Ticket", COUPON_EMOJI_OPTIONS.first())
        assertEquals("💆" to "Relax", COUPON_EMOJI_OPTIONS.last())
        assertTrue(COUPON_EMOJI_OPTIONS.any { it.first == "🤗" && it.second == "Hug" })
    }

    @Test
    fun limitsMatchTheSite() {
        assertEquals(80, MAX_COUPON_TITLE)
        assertEquals(200, MAX_COUPON_NOTE)
    }
}
