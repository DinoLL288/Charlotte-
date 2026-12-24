package com.charlotte.luke.nativeapp.logic

import com.charlotte.luke.nativeapp.data.CouponItem

// Love coupons — port of the pure helpers in assets/js/love-coupons.js.
// A book of promises: either person can add a coupon for the other,
// only the other person can cash one in, and only the giver can
// take it back while it is still unused. Cashed-in ones stay as a
// memory.

const val MAX_COUPON_TITLE = 80
const val MAX_COUPON_NOTE = 200

/** The 10 emoji the book offers, with what each one means. */
val COUPON_EMOJI_OPTIONS = listOf(
    "🎟️" to "Ticket",
    "🎬" to "Movie",
    "🥞" to "Breakfast",
    "🤗" to "Hug",
    "🎵" to "Song",
    "🍽️" to "Dinner",
    "🕯️" to "Cosy night",
    "🍿" to "Snacks",
    "🎮" to "Game night",
    "💆" to "Relax",
)

// Can this person cash this coupon in? Only the other person can —
// the giver cannot cash in their own coupon — and only while it is
// still unused.
fun couponCanRedeem(coupon: CouponItem?, user: String): Boolean {
    if (coupon == null || coupon.from.isBlank() || coupon.from == user) return false
    return coupon.redeemedBy.isBlank()
}

// Can this person take this coupon back? Only the giver can, and
// only while it is still unused.
fun couponCanRemove(coupon: CouponItem?, user: String): Boolean {
    if (coupon == null || coupon.from.isBlank() || coupon.from != user) return false
    return coupon.redeemedBy.isBlank()
}

// How many coupons are still waiting to be cashed in.
fun couponCountActive(coupons: List<CouponItem>?): Int {
    if (coupons == null) return 0
    return coupons.count { it.redeemedBy.isBlank() }
}

// How many coupons have been cashed in.
fun couponCountRedeemed(coupons: List<CouponItem>?): Int {
    if (coupons == null) return 0
    return coupons.count { it.redeemedBy.isNotBlank() }
}

// "From Luke · 24 Dec 2026" for a coupon in the book.
fun couponGivenLabel(coupon: CouponItem): String {
    val whenText = formatShortDate(coupon.createdAt)
    return if (whenText.isBlank()) "From ${coupon.from}" else "From ${coupon.from} · $whenText"
}

// "Redeemed by Charlotte · 24 Dec 2026" for a cashed-in coupon.
fun couponRedeemedLabel(coupon: CouponItem): String {
    val whenText = formatShortDate(coupon.redeemedAt)
    return if (whenText.isBlank()) "Redeemed by ${coupon.redeemedBy}" else "Redeemed by ${coupon.redeemedBy} · $whenText"
}
