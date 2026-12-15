package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.data.NotificationItem
import com.charlotte.luke.nativeapp.logic.friendlyAgo
import com.charlotte.luke.nativeapp.logic.kindIcon
import com.charlotte.luke.nativeapp.logic.newNotifications
import com.charlotte.luke.nativeapp.logic.notificationRoute
import com.charlotte.luke.nativeapp.logic.notificationSummary
import com.charlotte.luke.nativeapp.logic.sortNotifications
import com.charlotte.luke.nativeapp.logic.unreadBadgeText
import com.charlotte.luke.nativeapp.logic.unreadCount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationsTest {

    private fun item(id: String, to: String, read: Boolean, at: String, kind: String = "general") =
        NotificationItem(id = id, kind = kind, from = "Luke", to = to, title = "Hi $id", body = "Body $id", createdAt = at, read = read)

    @Test
    fun unreadCountCountsOnlyMyUnread() {
        val items = listOf(
            item("1", "Charlotte", false, "2026-12-15T00:00:00Z"),
            item("2", "Charlotte", true, "2026-12-15T00:01:00Z"),
            item("3", "Luke", false, "2026-12-15T00:02:00Z"),
        )
        assertEquals(1, unreadCount(items, "Charlotte"))
        assertEquals(1, unreadCount(items, "Luke"))
        assertEquals(0, unreadCount(emptyList(), "Charlotte"))
    }

    @Test
    fun sortNotificationsIsNewestFirstAndDoesNotMutate() {
        val items = listOf(
            item("old", "Charlotte", false, "2026-12-13T00:00:00Z"),
            item("new", "Charlotte", false, "2026-12-15T00:00:00Z"),
            item("mid", "Charlotte", false, "2026-12-14T00:00:00Z"),
        )
        val sorted = sortNotifications(items)
        assertEquals(listOf("new", "mid", "old"), sorted.map { it.id })
        assertEquals("old", items.first().id)
    }

    @Test
    fun newNotificationsOnlyFlagsUnreadArrivals() {
        val prev = listOf(item("1", "Charlotte", false, "2026-12-15T00:00:00Z"))
        val next = listOf(
            item("1", "Charlotte", false, "2026-12-15T00:00:00Z"),
            item("2", "Charlotte", false, "2026-12-15T01:00:00Z"),
            item("3", "Charlotte", true, "2026-12-15T02:00:00Z"),
        )
        assertEquals(listOf("2"), newNotifications(prev, next).map { it.id })
        assertTrue(newNotifications(next, next).isEmpty())
    }

    @Test
    fun kindIconMatchesTheSite() {
        assertEquals("🤗", kindIcon("hug"))
        assertEquals("⭐", kindIcon("wish"))
        assertEquals("📅", kindIcon("event"))
        assertEquals("💌", kindIcon("message"))
        assertEquals("🔔", kindIcon("general"))
        assertEquals("🔔", kindIcon("something-new"))
    }

    @Test
    fun notificationSummaryFallsBackToBell() {
        val summary = notificationSummary(item("1", "Charlotte", false, "2026-12-15T00:00:00Z", kind = "hug"))
        assertEquals("🤗", summary.icon)
        assertEquals("Hi 1", summary.title)
        assertEquals("Body 1", summary.body)
        val empty = notificationSummary(null)
        assertEquals("🔔", empty.icon)
        assertEquals("", empty.title)
    }

    @Test
    fun friendlyAgoMatchesTheSite() {
        val now = java.time.Instant.parse("2026-12-15T12:00:00Z").toEpochMilli()
        assertEquals("just now", friendlyAgo("2026-12-15T11:59:30Z", now))
        assertEquals("a minute ago", friendlyAgo("2026-12-15T11:59:00Z", now))
        assertEquals("5 minutes ago", friendlyAgo("2026-12-15T11:55:00Z", now))
        assertEquals("an hour ago", friendlyAgo("2026-12-15T11:00:00Z", now))
        assertEquals("3 hours ago", friendlyAgo("2026-12-15T09:00:00Z", now))
        assertEquals("yesterday", friendlyAgo("2026-12-14T12:00:00Z", now))
        assertEquals("4 days ago", friendlyAgo("2026-12-11T12:00:00Z", now))
        assertEquals("", friendlyAgo("not-a-date", now))
        assertEquals("", friendlyAgo("", now))
    }

    @Test
    fun unreadBadgeCapsAt99Plus() {
        assertEquals("0", unreadBadgeText(0))
        assertEquals("7", unreadBadgeText(7))
        assertEquals("99", unreadBadgeText(99))
        assertEquals("99+", unreadBadgeText(100))
        assertEquals("99+", unreadBadgeText(250))
    }

    @Test
    fun notificationRouteMapsLinksToRoutes() {
        assertEquals("hugs", notificationRoute("hugs.html"))
        assertEquals("hugs", notificationRoute("/hugs"))
        assertEquals("wishes", notificationRoute("wishes.html"))
        assertEquals("calendar", notificationRoute("calendar.html"))
        assertEquals("calendar", notificationRoute("/calendar"))
        // Website page names that differ from the app route.
        assertEquals("bucket", notificationRoute("bucket-list.html"))
        assertEquals("spinner", notificationRoute("date-spinner.html"))
        assertEquals("wyr", notificationRoute("would-you-rather.html"))
        assertEquals("hub", notificationRoute("index.html"))
        assertEquals("games", notificationRoute("more-games.html"))
        // No screen for these: they land on the hub.
        assertEquals("hub", notificationRoute(""))
        assertEquals("hub", notificationRoute("tiktok.html"))
        assertEquals("hub", notificationRoute("our-life.html"))
        assertEquals("hub", notificationRoute("love-wordle.html"))
        assertEquals("hub", notificationRoute("some-page-that-does-not-exist.html"))
        // Full URL and query strings still resolve.
        assertEquals("hugs", notificationRoute("https://charlotte-3ts.pages.dev/hugs.html"))
        assertEquals("wishes", notificationRoute("wishes.html?from=bell"))
    }
}
