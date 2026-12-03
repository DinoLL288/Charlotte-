package com.charlotte.luke.nativeapp.logic

// The Love store (love-store.html): spend love tokens on little
// promises you can do from school or on your nightly call. When you
// buy one, your partner has to do it — and it lands on the calendar.
// Items, costs and descriptions are the site's own list, verbatim.

data class LoveStoreItem(
    val id: String,
    val title: String,
    val cost: Int,
    val desc: String,
)

val LOVE_STORE_ITEMS: List<LoveStoreItem> = listOf(
    LoveStoreItem("wakeupcall", "Wake-up call", 5, "They call to wake you up."),
    LoveStoreItem("goodnightcall", "Goodnight call", 5, "They stay on the phone until you sleep."),
    LoveStoreItem("hug", "Hug at school", 6, "A real hug next time you see each other."),
    LoveStoreItem("holdhands", "Hold hands", 6, "Hold hands while walking at school."),
    LoveStoreItem("walk", "Walk together", 7, "Walk together between classes."),
    LoveStoreItem("lunch", "Sit together at lunch", 8, "Sit together for the whole lunch."),
    LoveStoreItem("fullday", "Full day together", 15, "Hang out together for the whole school day."),
    LoveStoreItem("compliment", "Compliment of the day", 5, "One genuine compliment, no take-backs."),
    LoveStoreItem("voice", "Voice note", 4, "A short voice note just for you."),
    LoveStoreItem("song", "Song of the day", 4, "They send a song that reminds them of you."),
)

fun findLoveStoreItem(id: String): LoveStoreItem? =
    LOVE_STORE_ITEMS.find { it.id == id }

/**
 * The store hides morning/goodnight kiss promises from the pending
 * list (love-store.html filters them out: they live on the kiss
 * calendar entries, not here). Same regex as the site:
 * /(^|\b)(morning|goodnight)\s*kiss(\b|$)/i on the item title.
 */
private val KISS_TASK_PATTERN =
    Regex("""(^|\b)(morning|goodnight)\s*kiss(\b|$)""", RegexOption.IGNORE_CASE)

fun isHiddenKissTask(itemTitle: String): Boolean =
    KISS_TASK_PATTERN.containsMatchIn(itemTitle)

/** The other person: buying a promise means they owe it. */
fun lovePromiseAssignee(buyer: String): String =
    if (buyer == "Charlotte") "Luke" else "Charlotte"

/** Calendar title the site writes when a promise is bought. */
fun lovePromiseCalendarTitle(itemTitle: String, other: String): String =
    "Love promise: $itemTitle (for $other)"
