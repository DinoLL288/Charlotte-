package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.data.GalleryPhoto
import com.charlotte.luke.nativeapp.data.Note
import com.charlotte.luke.nativeapp.data.TikTokPlan
import com.charlotte.luke.nativeapp.logic.AchievementStats
import com.charlotte.luke.nativeapp.logic.LOVE_HEART_PHRASES
import com.charlotte.luke.nativeapp.logic.LOVE_STORE_ITEMS
import com.charlotte.luke.nativeapp.logic.achievementDaysTogether
import com.charlotte.luke.nativeapp.logic.buildHeatmapCells
import com.charlotte.luke.nativeapp.logic.displayTikTokUrl
import com.charlotte.luke.nativeapp.logic.findLoveStoreItem
import com.charlotte.luke.nativeapp.logic.formatPlanDate
import com.charlotte.luke.nativeapp.logic.formatPlanTime
import com.charlotte.luke.nativeapp.logic.groupTikTokPlans
import com.charlotte.luke.nativeapp.logic.heatmapLevel
import com.charlotte.luke.nativeapp.logic.isHiddenKissTask
import com.charlotte.luke.nativeapp.logic.lovePromiseAssignee
import com.charlotte.luke.nativeapp.logic.lovePromiseCalendarTitle
import com.charlotte.luke.nativeapp.logic.nextLovePhrase
import com.charlotte.luke.nativeapp.logic.recentNoteMilestones
import com.charlotte.luke.nativeapp.logic.shuffleReelPhotos
import com.charlotte.luke.nativeapp.logic.splitAchievements
import com.charlotte.luke.nativeapp.logic.stickerDataUrlFits
import com.charlotte.luke.nativeapp.logic.stickerDownscaleSize
import com.charlotte.luke.nativeapp.logic.stickerNameFor
import com.charlotte.luke.nativeapp.logic.stickerSizeStepForAttempt
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchETest {

    // ---- Love page (love.html) ----

    @Test
    fun lovePhrasesCycle() {
        assertEquals(4, LOVE_HEART_PHRASES.size)
        assertEquals("Us, always", LOVE_HEART_PHRASES[0])
        assertEquals("Our love 🤍", LOVE_HEART_PHRASES[1])
        assertEquals(1, nextLovePhrase(0))
        assertEquals(0, nextLovePhrase(3))
    }

    @Test
    fun reelShuffleKeepsEveryPhotoAndNeverRepeatsFirst() {
        val photos = listOf("a", "b", "c", "d", "e")
        repeat(20) {
            val shuffled = shuffleReelPhotos(photos, avoidFirst = "c")
            assertEquals(photos.toSet(), shuffled.toSet())
            assertNotEquals("c", shuffled[0])
        }
    }

    // ---- Love store (love-store.html) ----

    @Test
    fun loveStoreHasTenItemsWithSitePrices() {
        assertEquals(10, LOVE_STORE_ITEMS.size)
        assertEquals(5, findLoveStoreItem("wakeupcall")?.cost)
        assertEquals(15, findLoveStoreItem("fullday")?.cost)
        assertEquals(4, findLoveStoreItem("voice")?.cost)
        assertEquals("Hold hands", findLoveStoreItem("holdhands")?.title)
    }

    @Test
    fun kissTasksAreHiddenFromPendingPromises() {
        assertTrue(isHiddenKissTask("Morning kiss"))
        assertTrue(isHiddenKissTask("goodnight kiss"))
        assertTrue(isHiddenKissTask("Goodnight Kiss"))
        assertFalse(isHiddenKissTask("Hug at school"))
        assertFalse(isHiddenKissTask("Kiss and tell"))
    }

    @Test
    fun lovePromiseAssigneeAndCalendarTitle() {
        assertEquals("Luke", lovePromiseAssignee("Charlotte"))
        assertEquals("Charlotte", lovePromiseAssignee("Luke"))
        assertEquals(
            "Love promise: Hug at school (for Charlotte)",
            lovePromiseCalendarTitle("Hug at school", "Charlotte"),
        )
    }

    // ---- TikTok plans (tiktok.html) ----

    @Test
    fun tiktokPlansGroupLikeTheSite() {
        val today = LocalDate.of(2026, 12, 3)
        val plans = listOf(
            TikTokPlan(id = "1", date = "2026-12-05", time = "18:00"),
            TikTokPlan(id = "2", date = "2026-12-04", time = "09:00"),
            TikTokPlan(id = "3", date = ""),
            TikTokPlan(id = "4", date = "2026-12-01"),
        )
        val groups = groupTikTokPlans(plans, today)
        assertEquals(listOf("Upcoming", "Not planned yet", "Past"), groups.map { it.title })
        assertEquals(listOf("2", "1"), groups[0].plans.map { it.id })
        assertEquals(listOf("3"), groups[1].plans.map { it.id })
        assertEquals(listOf("4"), groups[2].plans.map { it.id })
    }

    @Test
    fun tiktokUrlDisplayTruncatesLikeTheSite() {
        assertEquals("tiktok.com/@us/video/123", displayTikTokUrl("https://www.tiktok.com/@us/video/123"))
        val long = "https://www.tiktok.com/@charlotteandluke/video/12345678901234567890"
        assertEquals(48, displayTikTokUrl(long).length)
        assertTrue(displayTikTokUrl(long).endsWith("..."))
    }

    @Test
    fun planDateAndTimeFormat12Hour() {
        assertEquals("Fri, 4 Dec", formatPlanDate("2026-12-04"))
        assertEquals("6:30 PM", formatPlanTime("18:30"))
        assertEquals("9:05 AM", formatPlanTime("09:05"))
        assertEquals("", formatPlanTime(""))
    }

    // ---- Stickers (stickers.html + photo-stickers.js) ----

    @Test
    fun stickerDownscaleKeepsAspectAndNeverUpscales() {
        assertEquals(512 to 384, stickerDownscaleSize(1024, 768, 512))
        assertEquals(100 to 200, stickerDownscaleSize(100, 200, 512))
        assertEquals(192 to 192, stickerDownscaleSize(400, 400, 192))
        assertEquals(1 to 1, stickerDownscaleSize(0, 0, 512))
    }

    @Test
    fun stickerSizeLadderAndLimit() {
        assertEquals(512, stickerSizeStepForAttempt(0))
        assertEquals(384, stickerSizeStepForAttempt(1))
        assertEquals(256, stickerSizeStepForAttempt(2))
        assertEquals(192, stickerSizeStepForAttempt(3))
        assertEquals(null, stickerSizeStepForAttempt(4))
        assertTrue(stickerDataUrlFits("data:image/webp;base64,abc"))
        assertFalse(stickerDataUrlFits("x".repeat(350_001)))
    }

    @Test
    fun stickerNameUsesAlbumLabelAndDate() {
        val photo = GalleryPhoto(album = "General", name = "pic.jpg", uploadedAt = "2026-11-30T10:00:00Z")
        assertEquals("Our memories · 30 Nov 2026", stickerNameFor(photo))
        val old = GalleryPhoto(album = "Old Photos", name = "1763000000000-old.jpg", uploadedAt = "")
        assertTrue(stickerNameFor(old).startsWith("Older photos · "))
        val bare = GalleryPhoto(album = "", name = "", uploadedAt = "")
        assertEquals("Photo", stickerNameFor(bare))
    }

    // ---- Achievements (achievements.html) ----

    @Test
    fun achievementThresholdsMatchTheSite() {
        val stats = AchievementStats(notes = 10, photos = 5, games = 5, tokens = 60, checkins = 1, hasVault = true, days = 40, journal = 1, moods = 7)
        val (earned, locked) = splitAchievements(stats)
        val earnedIds = earned.map { it.id }.toSet()
        assertTrue(earnedIds.contains("first-note"))
        assertTrue(earnedIds.contains("note-10"))
        assertFalse(earnedIds.contains("note-50"))
        assertTrue(earnedIds.contains("first-photo"))
        assertFalse(earnedIds.contains("photo-10"))
        assertTrue(earnedIds.contains("game-5"))
        assertFalse(earnedIds.contains("game-25"))
        assertTrue(earnedIds.contains("token-50"))
        assertFalse(earnedIds.contains("token-200"))
        assertTrue(earnedIds.contains("safe-created"))
        assertTrue(earnedIds.contains("days-30"))
        assertFalse(earnedIds.contains("days-100"))
        assertTrue(earnedIds.contains("mood-7"))
        assertEquals(18, earned.size + locked.size)
    }

    @Test
    fun achievementDaysTogether() {
        assertEquals(38, achievementDaysTogether(LocalDate.of(2026, 12, 3)))
    }

    // ---- Stats (stats.html) ----

    @Test
    fun heatmapLevelsAreQuartiles() {
        assertEquals(0, heatmapLevel(0, 4))
        assertEquals(1, heatmapLevel(1, 4))
        assertEquals(2, heatmapLevel(2, 4))
        assertEquals(3, heatmapLevel(3, 4))
        assertEquals(4, heatmapLevel(4, 4))
        assertEquals(2, heatmapLevel(1, 2))
    }

    @Test
    fun heatmapCellsPadToTheRightWeekday() {
        // December 2026: the 1st is a Tuesday, so two blank cells first.
        val cells = buildHeatmapCells(2026, 12, listOf("2026-12-05T10:00:00Z", "2026-12-05T12:00:00Z", "2026-12-10T09:00:00Z"))
        assertEquals(2 + 31, cells.size)
        assertEquals(0, cells[0].day)
        assertEquals(0, cells[1].day)
        assertEquals(1, cells[2].day)
        val day5 = cells.first { it.day == 5 }
        val day10 = cells.first { it.day == 10 }
        assertEquals(2, day5.count)
        assertEquals(4, day5.level)
        assertEquals(1, day10.count)
        assertEquals(2, day10.level)
    }

    @Test
    fun recentNoteMilestonesTakeLastThreeNewestFirst() {
        val notes = (1..5).map { n ->
            Note(id = "$n", title = "Note $n", body = "Body $n", date = "2026-11-0${n}T10:00:00Z", author = "Luke")
        }
        val milestones = recentNoteMilestones(notes)
        assertEquals(3, milestones.size)
        assertEquals("Note: \"Note 5\"", milestones[0].text)
        assertEquals("5 Nov", milestones[0].date)
        assertEquals("Note: \"Note 3\"", milestones[2].text)
    }
}
