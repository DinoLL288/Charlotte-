package com.charlotte.luke.nativeapp.logic

import com.charlotte.luke.nativeapp.data.NotificationItem

// Site-wide notifications — port of the pure helpers in
// assets/js/notifications.js. The bell (ui/NotificationBell.kt) owns the
// polling and the panel; this file only decides what to show.

/** How many unread notifications one person has. */
fun unreadCount(items: List<NotificationItem>, user: String): Int =
    items.count { it.to == user && !it.read }

/** Newest first. Returns a new list, never mutates. */
fun sortNotifications(items: List<NotificationItem>): List<NotificationItem> =
    items.sortedByDescending { it.createdAt }

/**
 * Unread notifications in `next` that were not in `previous` (by id).
 * Used to toast only about arrivals, never about old unread items.
 */
fun newNotifications(
    previous: List<NotificationItem>,
    next: List<NotificationItem>,
): List<NotificationItem> {
    val seen = previous.map { it.id }.toSet()
    return next.filter { !it.read && it.id !in seen }
}

private val KIND_ICONS = mapOf(
    "hug" to "🤗",
    "wish" to "⭐",
    "event" to "📅",
    "message" to "💌",
    "general" to "🔔",
)

fun kindIcon(kind: String): String = KIND_ICONS[kind] ?: "🔔"

data class NotificationSummary(val icon: String, val title: String, val body: String)

/** What the bell and the toast show for one notification. */
fun notificationSummary(item: NotificationItem?): NotificationSummary {
    if (item == null) return NotificationSummary("🔔", "", "")
    return NotificationSummary(kindIcon(item.kind), item.title, item.body)
}

/**
 * Friendly "how long ago": just now, minutes, hours, yesterday, days.
 * Same helper the hugs screen reuses — do not duplicate it there.
 */
fun friendlyAgo(iso: String, nowEpochMs: Long = System.currentTimeMillis()): String {
    val time = runCatching { java.time.Instant.parse(iso) }.getOrNull() ?: return ""
    val seconds = maxOf(0L, (nowEpochMs - time.toEpochMilli()) / 1000)
    if (seconds < 60) return "just now"
    val minutes = seconds / 60
    if (minutes < 60) return if (minutes == 1L) "a minute ago" else "$minutes minutes ago"
    val hours = minutes / 60
    if (hours < 24) return if (hours == 1L) "an hour ago" else "$hours hours ago"
    val days = hours / 24
    if (days == 1L) return "yesterday"
    return "$days days ago"
}

/** Badge text for the bell: the count, capped at 99+. */
fun unreadBadgeText(unread: Int): String = if (unread > 99) "99+" else unread.toString()

/**
 * Every route in MainActivity's NavHost. Keep this in step with the
 * NavHost when a screen is added or renamed — notificationRoute
 * below uses it to decide whether a website page has an app screen.
 */
val APP_ROUTES = setOf(
    "hub", "calendar", "mood", "plant", "gallery",
    "advent", "wyr", "secrets", "open-when", "vault", "messages",
    "apart", "bathroom", "question-night",
    "games", "four-in-a-row", "bubble-pop", "color-tap", "ball-course",
    "memory-match", "our-word", "save-the-heart", "ask-the-heart",
    "plushie-claw", "two-truths", "whiteboard",
    "spinner", "love", "hugs", "wishes", "sweet-dreams", "love-store", "discoveries",
    "videos", "video-upload", "stickers", "achievements", "stats",
    "roster-scan", "date-bingo", "photo-hunt", "love-coupons",
    "about", "rules", "privacy", "terms", "watch", "journal",
    "wishlist", "bucket", "milestones", "timeline", "story", "profile",
)

/**
 * Website page names whose slug differs from the app route: the
 * site's index is the hub, and a few pages were renamed on the app
 * side. Everything else is checked against APP_ROUTES directly.
 */
private val NOTIFICATION_ROUTE_ALIASES = mapOf(
    "index" to "hub",
    "bucket-list" to "bucket",
    "date-spinner" to "spinner",
    "would-you-rather" to "wyr",
    "more-games" to "games",
    "play" to "games",
)

/**
 * Which app route a notification link opens. The site's links are
 * page files ("hugs.html", "wishes.html", "/calendar.html"); the
 * slug is checked against the app's real routes, and anything
 * without a screen — a retired page, the login page, a page the app
 * folds into the hub — lands on the hub.
 */
fun notificationRoute(link: String): String {
    val slug = link.substringAfterLast("/")
        .substringBefore("?")
        .substringBefore("#")
        .removeSuffix(".html")
    return NOTIFICATION_ROUTE_ALIASES[slug] ?: if (slug in APP_ROUTES) slug else "hub"
}
