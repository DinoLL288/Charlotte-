package com.charlotte.luke.nativeapp.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.logic.StoryInput
import com.charlotte.luke.nativeapp.logic.buildShareText
import com.charlotte.luke.nativeapp.logic.buildStoryEntries
import com.charlotte.luke.nativeapp.logic.daysTogether
import com.charlotte.luke.nativeapp.logic.formatLongDate
import com.charlotte.luke.nativeapp.logic.groupEntriesByMonth
import com.charlotte.luke.nativeapp.logic.perthToday
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import kotlinx.coroutines.launch

/**
 * Our Story (story.html + assets/js/story.js): a timeline of us built
 * live from real data — timeline moments, calendar plans, one mood
 * marker per month, gallery photos, and fixed milestones (together
 * since 26 Oct 2026, Charlotte's birthday 9 Mar, our anniversary
 * 26 Oct). Nothing is invented: a source with no data simply
 * contributes no entries.
 */
@Composable
fun StoryScreen(repository: CharlotteRepository, user: String) {
    var loading by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf<String?>(null) }
    var entries by remember { mutableStateOf<List<com.charlotte.luke.nativeapp.logic.StoryEntry>>(emptyList()) }
    var shareFeedback by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    fun load() {
        loading = true
        scope.launch {
            val other = if (user == "Charlotte") "Luke" else "Charlotte"
            val timeline = repository.timeline()
            val calendar = repository.calendar()
            val myMoods = repository.moodEntries(user)
            val theirMoods = repository.moodEntries(other)
            val photos = repository.resolveGalleryPhotos()
            val moodsByPerson = mutableMapOf<String, Map<String, List<com.charlotte.luke.nativeapp.data.MoodEntry>>>()
            myMoods.onSuccess { moodsByPerson.putAll(it) }
            theirMoods.onSuccess { moodsByPerson.putAll(it) }
            // Resolve photos to fresh URLs (Google baseUrls expire), the
            // same way the gallery does; B2 photos already carry URLs.
            val galleryPhotos = photos.getOrNull()?.map { resolved ->
                resolved.photo.copy(url = resolved.thumbUrl, fullUrl = resolved.fullUrl)
            } ?: emptyList()
            val built = buildStoryEntries(
                StoryInput(
                    moments = timeline.getOrNull()?.moments ?: emptyList(),
                    calendarEvents = calendar.getOrNull()?.events ?: emptyMap(),
                    moodsByPerson = moodsByPerson,
                    photos = galleryPhotos,
                    now = perthToday(),
                ),
            )
            entries = built
            status = if (built.isEmpty()) "Our story starts here — add a moment in the timeline and it will appear." else null
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    val groups = groupEntriesByMonth(entries)
    val days = daysTogether(now = perthToday())

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Our story", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text(
                "Luke & Charlotte — together since 26 Oct 2026, $days day${if (days == 1L) "" else "s"} and counting 💛",
                color = SiteMuted,
            )
            Text(
                if (entries.isEmpty()) "" else if (entries.size == 1) "1 moment" else "${entries.size} moments",
                color = SiteMuted, fontSize = 13.sp,
            )
        }
        item {
            Button(
                onClick = {
                    val text = buildShareText(perthToday(), entries.size)
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("Our story", text))
                    shareFeedback = "Copied ✓"
                },
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
            ) { Text("📤 Share our story") }
            if (shareFeedback != null) Text(shareFeedback!!, color = SiteMuted)
        }
        if (loading) {
            item { CircularProgressIndicator(color = SiteBlue) }
        } else if (status != null) {
            item {
                SiteCard {
                    SiteCardInner { Text(status!!, color = SiteMuted) }
                }
            }
        } else {
            for (group in groups) {
                item {
                    SiteSectionTitle(group.label)
                }
                items(group.entries, key = { it.id }) { entry ->
                    SiteCard {
                        androidx.compose.foundation.layout.Column {
                            if (entry.photo != null) {
                                AsyncImage(
                                    model = entry.photo,
                                    contentDescription = entry.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)),
                                )
                            }
                            SiteCardInner {
                                androidx.compose.foundation.layout.Row(
                                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(entry.emoji, fontSize = 18.sp)
                                    Text(
                                        formatLongDate(entry.dateKey) +
                                            (if (entry.time != null) " · ${entry.time}" else "") +
                                            " · " + kindLabel(entry.kind),
                                        color = SiteMuted, fontSize = 13.sp,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (entry.comingUp) {
                                        Text("coming up", color = Color(0xFF8A6D2B), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                Text(entry.title, fontFamily = FontFamily.Serif, fontSize = 20.sp, color = SiteNavyHeading)
                                if (entry.body.isNotBlank()) {
                                    Text(entry.body, color = SiteMuted, fontSize = 15.sp, lineHeight = 22.sp)
                                }
                                if (entry.author.isNotBlank()) {
                                    Text(entry.author, color = SiteMuted, fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }
}

private fun kindLabel(kind: String): String = when (kind) {
    "moment" -> "Moment"
    "event" -> "Plan"
    "mood" -> "Mood"
    "photo" -> "Photo"
    "milestone" -> "Milestone"
    else -> ""
}
