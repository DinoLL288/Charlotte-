package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.logic.AchievementStats
import com.charlotte.luke.nativeapp.logic.achievementDaysTogether
import com.charlotte.luke.nativeapp.logic.splitAchievements
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import com.charlotte.luke.nativeapp.ui.theme.SiteSectionGold
import kotlinx.coroutines.launch

/**
 * Achievements (achievements.html): every milestone we reach together,
 * remembered forever. The top row is the live counts (notes, photos,
 * discoveries, tokens); below it, earned badges and locked badges with
 * a progress bar — the same eighteen badges and thresholds as the site,
 * checked against the same live sources.
 */
@Composable
fun AchievementsScreen(repository: CharlotteRepository, user: String) {
    var stats by remember { mutableStateOf(AchievementStats(days = achievementDaysTogether())) }
    var loading by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()

    fun load() {
        loading = true
        scope.launch {
            var next = AchievementStats(days = achievementDaysTogether())
            repository.notes().onSuccess { next = next.copy(notes = it.notes.size) }
            repository.galleryMeta().onSuccess { next = next.copy(photos = it.photos.size) }
            repository.playfulState().onSuccess {
                next = next.copy(tokens = it.tokens[user] ?: 0, games = it.finds.size)
            }
            repository.bathroom().onSuccess { next = next.copy(checkins = it.events.size) }
            repository.vaultBlob().onSuccess { next = next.copy(hasVault = it != null) }
            repository.journal().onSuccess { next = next.copy(journal = it.size) }
            repository.moodEntries(user).onSuccess { moods ->
                next = next.copy(moods = moods[user]?.keys?.size ?: 0)
            }
            stats = next
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    val (earned, locked) = splitAchievements(stats)

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Badge collection", fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text("Every milestone we reach together, remembered forever.", color = SiteMuted, fontSize = 15.sp, lineHeight = 22.sp)
        }

        if (loading) {
            item { CircularProgressIndicator(color = SiteBlue) }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(
                    "${stats.notes}" to "Notes",
                    "${stats.photos}" to "Photos",
                    "${stats.games}" to "Discoveries",
                    "${stats.tokens}" to "Tokens",
                ).forEach { (num, label) ->
                    SiteCard(modifier = Modifier.weight(1f)) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(num, fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, fontSize = 24.sp, color = SiteNavyHeading)
                            Text(label, color = SiteMuted, fontSize = 12.sp, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }

        item {
            Text("Earned badges (${earned.size})", fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, fontSize = 22.sp, color = SiteNavyHeading)
        }
        if (earned.isEmpty()) {
            item { Text("No badges earned yet. Start exploring!", color = SiteMuted) }
        } else {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    earned.chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { badge ->
                                BadgeTile(badge, badge.check(stats), modifier = Modifier.weight(1f))
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }

        item {
            Text("Locked badges (${locked.size})", fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, fontSize = 22.sp, color = SiteNavyHeading)
        }
        if (locked.isEmpty()) {
            item { Text("All badges unlocked! 🎉", color = SiteMuted) }
        } else {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    locked.chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { badge ->
                                BadgeTile(badge, badge.check(stats), modifier = Modifier.weight(1f))
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(20.dp)) }
    }
}

@Composable
private fun BadgeTile(
    badge: com.charlotte.luke.nativeapp.logic.AchievementBadge,
    check: com.charlotte.luke.nativeapp.logic.AchievementCheck,
    modifier: Modifier = Modifier,
) {
    SiteCard(modifier = modifier.alpha(if (check.unlocked) 1f else 0.45f)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(badge.icon, fontSize = 32.sp)
            Text(badge.name, fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 13.sp, textAlign = TextAlign.Center)
            Text(badge.desc, color = SiteMuted, fontSize = 11.sp, lineHeight = 15.sp, textAlign = TextAlign.Center)
            if (!check.unlocked && check.total > 1) {
                LinearProgressIndicator(
                    progress = { check.progress.toFloat() / check.total.toFloat() },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(999.dp)),
                    color = SiteSectionGold,
                    trackColor = Color(0xFFE4EDF2),
                )
                Text("${check.progress}/${check.total}", color = SiteMuted, fontSize = 11.sp)
            }
        }
    }
}
