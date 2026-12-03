package com.charlotte.luke.nativeapp.logic

/**
 * Port of assets/js/wishlist.js price helpers: "$25", "25", "25.50",
 * "$1,299.99" all become a number. A bad price is ignored (null)
 * rather than an error, so a typo never blocks adding an item.
 */
fun parseWishlistPrice(input: String): Double? {
    val raw = input.trim()
    if (raw.isEmpty()) return null
    val cleaned = raw.replace(Regex("^\\$+"), "").replace(Regex("[,\\s]"), "")
    if (!Regex("^\\d+(\\.\\d{1,2})?$").matches(cleaned)) return null
    val value = cleaned.toDoubleOrNull() ?: return null
    if (!value.isFinite() || value < 0) return null
    return Math.round(value * 100) / 100.0
}

/** Format a stored price for display: 25 -> "$25", 25.5 -> "$25.50". */
fun formatWishlistPrice(value: Double?): String? {
    if (value == null || !value.isFinite()) return null
    return if (value % 1.0 == 0.0) "\$${value.toInt()}" else "\$${"%.2f".format(value)}"
}

/** How many of the list are bought, for the "2 of 8 bought" count. */
fun boughtCount(items: List<Boolean>): Pair<Int, Int> =
    items.count { it } to items.size
