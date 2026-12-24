package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.charlotte.luke.nativeapp.data.CalendarEvent
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.MoodEntry
import com.charlotte.luke.nativeapp.data.PlantResponse
import com.charlotte.luke.nativeapp.data.ResolvedPhoto
import com.charlotte.luke.nativeapp.data.TrackersResponse
import com.charlotte.luke.nativeapp.data.DownloadState
import com.charlotte.luke.nativeapp.logic.ReleaseInfo
import com.charlotte.luke.nativeapp.logic.UpdateCheckOutcome
import com.charlotte.luke.nativeapp.logic.decideCalendarLoad
import com.charlotte.luke.nativeapp.logic.describeCountdown
import com.charlotte.luke.nativeapp.logic.findNextUp
import com.charlotte.luke.nativeapp.logic.formatPhotoDayDate
import com.charlotte.luke.nativeapp.logic.formatShortDate
import com.charlotte.luke.nativeapp.logic.shortSha
import com.charlotte.luke.nativeapp.logic.perthNow
import com.charlotte.luke.nativeapp.logic.PERTH
import com.charlotte.luke.nativeapp.logic.perthToday
import com.charlotte.luke.nativeapp.logic.photoDayCaption
import com.charlotte.luke.nativeapp.logic.photoOfTheDayDate
import com.charlotte.luke.nativeapp.logic.pickOnThisDay
import com.charlotte.luke.nativeapp.logic.pickPhotoOfTheDay
import com.charlotte.luke.nativeapp.logic.plantStage
import com.charlotte.luke.nativeapp.logic.watersToNextStage
import com.charlotte.luke.nativeapp.logic.weekDays
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import com.charlotte.luke.nativeapp.ui.theme.SiteSectionGold
import com.charlotte.luke.nativeapp.ui.theme.SiteWash
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun HubScreen(
    repository: CharlotteRepository,
    user: String,
    onSignOut: () -> Unit,
    onNavigate: (String) -> Unit = {},
    updateAvailable: UpdateCheckOutcome.Available? = null,
    releaseAvailable: ReleaseInfo? = null,
    downloadState: DownloadState = DownloadState.Idle,
    onDownloadRelease: (ReleaseInfo) -> Unit = {},
    onInstallRelease: () -> Unit = {},
    onOpenUnknownSources: () -> Unit = {},
) {
    var events by remember { mutableStateOf<Map<String, List<CalendarEvent>>>(emptyMap()) }
    var plant by remember { mutableStateOf<PlantResponse?>(null) }
    var trackers by remember { mutableStateOf<TrackersResponse?>(null) }
    var photos by remember { mutableStateOf<List<ResolvedPhoto>>(emptyList()) }
    var moodData by remember { mutableStateOf<Map<String, Map<String, List<MoodEntry>>>>(emptyMap()) }
    var loading by remember { mutableStateOf(true) }
    var hasLoaded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var staleCalendar by remember { mutableStateOf(false) }
    var now by remember { mutableStateOf(perthNow()) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    fun load() {
        // Only the first load blanks the Hub. Refreshes keep the
        // existing sections on screen, which avoids tearing down and
        // rebuilding the whole lazy list on a low-memory phone.
        loading = !hasLoaded
        error = null
        scope.launch {
            try {
                val cal = repository.calendar()
                val pl = repository.plant()
                val tr = repository.trackers()
                val gal = repository.resolveGalleryPhotos()
                val mo = repository.moodEntries(user)
                // A failed first fetch must not leave the calendar empty:
                // fall back to the last-saved events when there are any.
                val calOutcome = decideCalendarLoad(cal, repository.cachedCalendar())
                if (calOutcome.events.isNotEmpty() || !calOutcome.failed) events = calOutcome.events
                staleCalendar = calOutcome.stale
                pl.onSuccess { plant = it }
                tr.onSuccess { trackers = it }
                gal.onSuccess { photos = it }
                mo.onSuccess { moodData = it }
                if (calOutcome.failed) error = "Could not load the calendar."
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = "Could not load the calendar."
            } finally {
                hasLoaded = true
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) { load() }

    // Tick the countdown like the website does (assets/js/next-up.js);
    // refetch every 10th tick so a plan added elsewhere shows up
    // without a reload.
    LaunchedEffect(Unit) {
        var ticks = 0
        while (true) {
            delay(1_000)
            ticks += 1
            now = perthNow()
            if (ticks % 300 == 0) load()
        }
    }

    val togetherSince = java.time.ZonedDateTime.of(LocalDate.of(2026, 10, 26), java.time.LocalTime.MIDNIGHT, PERTH)
    val togetherText = run {
        var seconds = java.time.Duration.between(togetherSince, now).seconds.coerceAtLeast(0)
        val days = seconds / 86400; seconds %= 86400
        val hours = seconds / 3600; seconds %= 3600
        val minutes = seconds / 60; val secs = seconds % 60
        "${days}d ${hours}h ${minutes}m ${secs}s together \uD83D\uDC9B"
    }
    val nextUp = findNextUp(events, now = now)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "hero") {
            SiteHeroHeader(
                user = user,
                togetherText = togetherText,
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onSignOut) { Text("Sign out", color = SiteMuted) }
            }
        }

        // Release updates (MainActivity): a newer `native-v*` release
        // offers a Download button that fetches the APK and opens the
        // system installer. Otherwise the branch-head check below only
        // ever prompts a pull + rebuild on the PC.
        if (releaseAvailable != null) {
            item(key = "release-update") {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    SiteCard {
                        SiteCardInner {
                            Text("A newer version of the app is ready", fontWeight = FontWeight.Bold, color = SiteNavyHeading)
                            ReleaseDownloadControls(
                                release = releaseAvailable,
                                downloadState = downloadState,
                                onDownload = onDownloadRelease,
                                onInstall = onInstallRelease,
                                onOpenUnknownSources = onOpenUnknownSources,
                            )
                        }
                    }
                }
            }
        } else if (updateAvailable != null) {
            item(key = "branch-update") {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    SiteCard {
                        SiteCardInner {
                            Text("A newer version of the app is ready", fontWeight = FontWeight.Bold, color = SiteNavyHeading)
                            Text(
                                "Built ${formatShortDate(updateAvailable.headDate).takeIf { it.isNotBlank() } ?: shortSha(updateAvailable.headSha)} (${shortSha(updateAvailable.headSha)}). Pull feature/android-native and rebuild in Android Studio (Ctrl+Shift+B).",
                                color = SiteMuted, fontSize = 13.sp,
                            )
                        }
                    }
                }
            }
        }

        if (loading) {
            item(key = "loading") { Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { CircularProgressIndicator(color = SiteBlue) } }
        }
        if (error != null) {
            item(key = "error") {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text(error!!, color = MaterialTheme.colorScheme.error)
                    Button(onClick = ::load, colors = ButtonDefaults.buttonColors(containerColor = SiteBlue)) { Text("Try again") }
                }
            }
        }
        if (staleCalendar) {
            item(key = "stale-calendar") {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text("Showing last saved calendar — couldn't reach the site.", color = SiteMuted)
                }
            }
        }

        if (hasLoaded) {
            item(key = "next-up") {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SiteSectionTitle("Next up together")
                    SiteCard {
                        SiteCardInner {
                            if (nextUp != null) {
                                val words = describeCountdown(nextUp, now)
                                Text("NEXT UP TOGETHER", color = SiteSectionGold, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                                Text(
                                    "${nextUp.icon} ${words.headline}",
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = SiteNavyHeading,
                                    fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
                                )
                                Text(words.detail, color = SiteMuted, fontSize = 15.sp)
                            } else {
                                Text("Nothing planned yet", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontFamily = androidx.compose.ui.text.font.FontFamily.Serif)
                                Text("Add a date on the calendar.", color = SiteMuted)
                            }
                        }
                    }
                }
            }

            item(key = "this-week") {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SiteSectionTitle("This week")
                    SiteCard {
                        SiteCardInner {
                            val days = weekDays(events, now)
                            if (days.isEmpty()) {
                                Text("Nothing on this week.", color = SiteMuted)
                            } else {
                                days.forEach { day ->
                                    Text(day.label, fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 14.sp)
                                    day.items.forEach { item ->
                                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(item.title, color = SiteNavyHeading, modifier = Modifier.weight(1f))
                                            Spacer(Modifier.width(8.dp))
                                            Text(item.time, color = SiteMuted, fontSize = 13.sp)
                                        }
                                    }
                                    Spacer(Modifier.height(6.dp))
                                }
                            }
                        }
                    }
                }
            }

            plant?.let { p ->
                val stage = plantStage(p.totalWaters)
                val toNext = watersToNextStage(p.totalWaters)
                val progress = when {
                    p.totalWaters >= 25 -> 1f
                    p.totalWaters >= 15 -> 15f / 25f
                    p.totalWaters >= 10 -> 10f / 25f
                    p.totalWaters >= 6 -> 6f / 25f
                    p.totalWaters >= 3 -> 3f / 25f
                    p.totalWaters >= 1 -> 1f / 25f
                    else -> 0f
                }
                item(key = "plant") {
                    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SiteSectionTitle("Our plant")
                        SiteCard {
                            SiteCardInner {
                                Text(stage.emoji, fontSize = 40.sp)
                                if (p.name.isNotBlank()) Text(p.name, fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, fontSize = 24.sp, color = SiteNavyHeading)
                                Text(stage.label, fontWeight = FontWeight.Bold, color = SiteNavyHeading)
                                LinearProgressIndicator(
                                    progress = { progress },
                                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)),
                                    color = Color(0xFF7FB069),
                                    trackColor = Color(0xFFDBE8EF),
                                )
                                Text(
                                    toNext?.let { "$it more water to the next stage" } ?: "Fully grown — tall and sunny!",
                                    color = SiteMuted, fontSize = 13.sp
                                )
                                Text("${p.totalWaters} waters so far", color = SiteMuted, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }

            trackers?.let { t ->
                item(key = "latest-moods") {
                    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SiteSectionTitle("Latest moods")
                        SiteCard {
                            SiteCardInner {
                                val moodEntries = t.mood.entries.filter { it.value != null && it.value!!.emoji.isNotBlank() }
                                if (moodEntries.isEmpty()) {
                                    Text("No moods logged yet.", color = SiteMuted)
                                } else {
                                    moodEntries.forEach { (person, mood) ->
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Text(mood!!.emoji, fontSize = 28.sp)
                                            Column {
                                                Text(person, fontWeight = FontWeight.Bold, color = SiteNavyHeading)
                                                Text(mood.label.ifBlank { "Feeling" }, color = SiteMuted, fontSize = 13.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            // Photo of the day (index.html #photoDayCard +
            // assets/js/photo-of-the-day.js): the same deterministic pick
            // from the same date, tapping through to the gallery.
            val todayKey = com.charlotte.luke.nativeapp.logic.perthDateKey(perthToday())
            val photoOfDay = pickPhotoOfTheDay(photos, todayKey)
            item(key = "photo-of-day") {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SiteSectionTitle("Photo of the day")
                    SiteCard {
                        if (photoOfDay == null) {
                            SiteCardInner {
                                Text("📷", fontSize = 40.sp)
                                Text("No photos yet — add one in the gallery", color = SiteMuted)
                            }
                        } else {
                            Column(Modifier.clickable { onNavigate("gallery") }) {
                                AsyncImage(
                                    model = ImageRequest.Builder(context)
                                        .data(photoOfDay.thumbUrl)
                                        .size(1000, 750)
                                        .build(),
                                    contentDescription = photoDayCaption(photoOfDay),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(4f / 3f)
                                        .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)),
                                )
                                SiteCardInner {
                                    Text(photoDayCaption(photoOfDay), fontWeight = FontWeight.Bold, color = SiteNavyHeading)
                                    Text(formatPhotoDayDate(photoOfTheDayDate(photoOfDay)), color = SiteMuted, fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }
            }

            // On this day (assets/js/on-this-day.js): moods and photos
            // from this date in past years, or the most recent memory.
            val onThisDay = pickOnThisDay(moodData, photos, perthToday())
            item(key = "on-this-day") {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SiteSectionTitle("On this day")
                    SiteCard {
                        SiteCardInner {
                            if (onThisDay.kind == "none") {
                                Text("Nothing from past years yet — as we log moods and add photos, they'll show up here.", color = SiteMuted)
                            } else {
                                val heading = if (onThisDay.kind == "same-day") {
                                    onThisDay.heading.replaceFirstChar { it.uppercaseChar() }
                                } else {
                                    "A look back"
                                }
                                Text(heading, fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 16.sp)
                                onThisDay.moods.forEach { mood ->
                                    val whenSuffix = if (onThisDay.kind == "same-day") "" else " · from ${mood.whenText}"
                                    val note = if (mood.note.isNotBlank()) " — “${mood.note}”" else ""
                                    Text(
                                        "${mood.person} felt ${mood.emoji} ${mood.label}$note$whenSuffix",
                                        color = SiteNavyHeading,
                                    )
                                }
                                onThisDay.photo?.let { memoryPhoto ->
                                    Row(
                                        Modifier.fillMaxWidth().padding(top = 6.dp).clickable { onNavigate("gallery") },
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        AsyncImage(
                                            model = ImageRequest.Builder(context)
                                                .data(memoryPhoto.url)
                                                .size(216, 216)
                                                .build(),
                                            contentDescription = memoryPhoto.name.ifBlank { "A photo from our gallery" },
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.size(72.dp).clip(RoundedCornerShape(10.dp)),
                                        )
                                        Column {
                                            Text(memoryPhoto.name.ifBlank { "A photo from our gallery" }, color = SiteNavyHeading)
                                            val meta = buildString {
                                                if (onThisDay.kind != "same-day") append("from ${memoryPhoto.whenText}")
                                                if (memoryPhoto.uploadedBy.isNotBlank()) {
                                                    if (isNotEmpty()) append(" · ")
                                                    append(memoryPhoto.uploadedBy)
                                                }
                                            }
                                            if (meta.isNotEmpty()) Text(meta, color = SiteMuted, fontSize = 13.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Date spinner + Watch together: hub rows like the website's
            // calm rows (index.html), tapping through to full screens.
            item(key = "plans-dates") {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SiteSectionTitle("Plans & dates")
                    Box(Modifier.clickable { onNavigate("spinner") }) {
                        SiteRowCard(
                            title = "Date spinner",
                            subtitle = "Can't decide what to do? Spin the wheel",
                            icon = "🎡",
                        )
                    }
                    Box(Modifier.clickable { onNavigate("watch") }) {
                        SiteRowCard(
                            title = "Watch together",
                            subtitle = "YouTube videos we queue up and watch together",
                            icon = "🎬",
                        )
                    }
                }
            }
            // Batch C: games & secrets (advent.html, would-you-rather.html,
            // secrets.html) — each opens a full native screen.
            item(key = "games-secrets") {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SiteSectionTitle("Games & secrets")
                    Box(Modifier.clickable { onNavigate("advent") }) {
                        SiteRowCard(
                            title = "Advent calendar",
                            subtitle = "One little surprise a day until Christmas",
                            icon = "🎄",
                        )
                    }
                    Box(Modifier.clickable { onNavigate("wyr") }) {
                        SiteRowCard(
                            title = "Would you rather",
                            subtitle = "One shared question a day — do you match?",
                            icon = "🤔",
                        )
                    }
                    Box(Modifier.clickable { onNavigate("secrets") }) {
                        SiteRowCard(
                            title = "Secrets & the Grand Journey",
                            subtitle = "Hidden whispers, a riddle, starlight — and five key words",
                            icon = "🗝️",
                        )
                    }
                    Box(Modifier.clickable { onNavigate("open-when") }) {
                        SiteRowCard(
                            title = "Open when…",
                            subtitle = "Sealed letters for the moments we can't be right there",
                            icon = "💌",
                        )
                    }
                    Box(Modifier.clickable { onNavigate("vault") }) {
                        SiteRowCard(
                            title = "Our little safe",
                            subtitle = "Shared logins, locked with a passphrase only we know",
                            icon = "🔐",
                        )
                    }
                    Box(Modifier.clickable { onNavigate("messages") }) {
                        SiteRowCard(
                            title = "Notes",
                            subtitle = "Our messages — write a note for each other",
                            icon = "✉️",
                        )
                    }
                    Box(Modifier.clickable { onNavigate("apart") }) {
                        SiteRowCard(
                            title = "Quiet days",
                            subtitle = "Some days need a little room",
                            icon = "☾",
                        )
                    }
                    Box(Modifier.clickable { onNavigate("bathroom") }) {
                        SiteRowCard(
                            title = "Bathroom tracker",
                            subtitle = "One tap when we step away, one tap when we’re back",
                            icon = "🚻",
                        )
                    }
                    Box(Modifier.clickable { onNavigate("question-night") }) {
                        SiteRowCard(
                            title = "Question night",
                            subtitle = "Questions for each other, opened when we’re both here",
                            icon = "❓",
                        )
                    }
                    Box(Modifier.clickable { onNavigate("whiteboard") }) {
                        SiteRowCard(
                            title = "Whiteboard",
                            subtitle = "A shared board to draw on together — squared paper for maths",
                            icon = "📝",
                        )
                    }
                }
            }
            // Batch B: the site's Us / Memories / Mood & wins rows
            // (index.html calm sections) — each opens a full native screen.
            item(key = "us-memories") {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SiteSectionTitle("Us & memories")
                    Box(Modifier.clickable { onNavigate("journal") }) {
                        SiteRowCard(
                            title = "Memory journal",
                            subtitle = "A diary of us — every feeling, every moment",
                            icon = "📖",
                        )
                    }
                    Box(Modifier.clickable { onNavigate("wishlist") }) {
                        SiteRowCard(
                            title = "Wishlist",
                            subtitle = "Things we want, or want to buy each other",
                            icon = "🎁",
                        )
                    }
                    Box(Modifier.clickable { onNavigate("bucket") }) {
                        SiteRowCard(
                            title = "Bucket list",
                            subtitle = "Things we want to do together",
                            icon = "🪣",
                        )
                    }
                    Box(Modifier.clickable { onNavigate("milestones") }) {
                        SiteRowCard(
                            title = "Milestones",
                            subtitle = "Our big numbers, counted live",
                            icon = "🎉",
                        )
                    }
                    Box(Modifier.clickable { onNavigate("timeline") }) {
                        SiteRowCard(
                            title = "Timeline",
                            subtitle = "Our hand-written moments, newest first",
                            icon = "🕰️",
                        )
                    }
                    Box(Modifier.clickable { onNavigate("story") }) {
                        SiteRowCard(
                            title = "Our story",
                            subtitle = "Moments, plans, moods and photos — our story so far",
                            icon = "💛",
                        )
                    }
                    Box(Modifier.clickable { onNavigate("profile") }) {
                        SiteRowCard(
                            title = "Profile & settings",
                            subtitle = "Picture, theme, reminders, shared accounts",
                            icon = "⚙️",
                        )
                    }
                }
            }
            // Batch E: love pages, love store, discoveries, videos,
            // stickers, achievements, stats, rules & info pages.
            item(key = "love-little-things") {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SiteSectionTitle("Love & little things")
                    Box(Modifier.clickable { onNavigate("love") }) {
                        SiteRowCard(
                            title = "Our love",
                            subtitle = "The heart & our little memory",
                            icon = "🤍",
                        )
                    }
                    Box(Modifier.clickable { onNavigate("hugs") }) {
                        SiteRowCard(
                            title = "Send a hug",
                            subtitle = "Tap the button and the other person sees a hug waiting for them",
                            icon = "🤗",
                        )
                    }
                    Box(Modifier.clickable { onNavigate("wishes") }) {
                        SiteRowCard(
                            title = "Wish upon a star",
                            subtitle = "Make a wish and watch it twinkle in our sky",
                            icon = "⭐",
                        )
                    }
                    Box(Modifier.clickable { onNavigate("sweet-dreams") }) {
                        SiteRowCard(
                            title = "Sweet dreams",
                            subtitle = "The dreams we had last night",
                            icon = "🌙",
                        )
                    }
                    Box(Modifier.clickable { onNavigate("love-store") }) {
                        SiteRowCard(
                            title = "Love store",
                            subtitle = "Spend love tokens on little promises",
                            icon = "💖",
                        )
                    }
                    Box(Modifier.clickable { onNavigate("discoveries") }) {
                        SiteRowCard(
                            title = "Discoveries",
                            subtitle = "Every little thing we find adds tokens",
                            icon = "✨",
                        )
                    }
                    Box(Modifier.clickable { onNavigate("videos") }) {
                        SiteRowCard(
                            title = "Videos & TikTok plans",
                            subtitle = "Our YouTube shelf and the dances we want to learn",
                            icon = "🎬",
                        )
                    }
                    Box(Modifier.clickable { onNavigate("stickers") }) {
                        SiteRowCard(
                            title = "Stickers",
                            subtitle = "Our collection — earn them, import them, place them anywhere",
                            icon = "🩷",
                        )
                    }
                    Box(Modifier.clickable { onNavigate("achievements") }) {
                        SiteRowCard(
                            title = "Achievements",
                            subtitle = "Badges and milestones",
                            icon = "🏆",
                        )
                    }
                    Box(Modifier.clickable { onNavigate("stats") }) {
                        SiteRowCard(
                            title = "Our stats",
                            subtitle = "Numbers, milestones and activity",
                            icon = "📊",
                        )
                    }
                    Box(Modifier.clickable { onNavigate("rules") }) {
                        SiteRowCard(
                            title = "Rules & boundaries",
                            subtitle = "What we agree on and what we need",
                            icon = "🕊️",
                        )
                    }
                    Box(Modifier.clickable { onNavigate("about") }) {
                        SiteRowCard(
                            title = "About this site",
                            subtitle = "What this little site is, and how it uses Google data",
                            icon = "ℹ️",
                        )
                    }
                    Box(Modifier.clickable { onNavigate("privacy") }) {
                        SiteRowCard(
                            title = "Privacy Policy",
                            subtitle = "How our information is handled",
                            icon = "🔒",
                        )
                    }
                    Box(Modifier.clickable { onNavigate("terms") }) {
                        SiteRowCard(
                            title = "Terms of Service",
                            subtitle = "A few kind ground rules",
                            icon = "💙",
                        )
                    }
                }
            }
            // Games: their own section at the bottom of the hub, so each
            // game opens straight from home instead of going through the
            // Games screen first. One lazy item per game keeps the Hub
            // from composing and measuring all seven cards as one huge
            // block on a low-memory phone.
            item(key = "games-title") {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    SiteSectionTitle("Games")
                }
            }
            item(key = "game-four-in-a-row") {
                Box(Modifier.padding(horizontal = 16.dp).clickable { onNavigate("four-in-a-row") }) {
                    SiteRowCard(
                        title = "Four in a Row",
                        subtitle = "Drop discs, first to four wins — pick your own disc colours",
                        icon = "🔴",
                    )
                }
            }
            item(key = "game-bubble-pop") {
                Box(Modifier.padding(horizontal = 16.dp).clickable { onNavigate("bubble-pop") }) {
                    SiteRowCard(
                        title = "Bubble Pop",
                        subtitle = "Pop the bubbles as they rise — 60 seconds, combos pay off",
                        icon = "🫧",
                    )
                }
            }
            item(key = "game-color-tap") {
                Box(Modifier.padding(horizontal = 16.dp).clickable { onNavigate("color-tap") }) {
                    SiteRowCard(
                        title = "Color Tap",
                        subtitle = "Tap the button matching the WORD, not the ink — 30 seconds",
                        icon = "🎨",
                    )
                }
            }
            item(key = "game-save-the-heart") {
                Box(Modifier.padding(horizontal = 16.dp).clickable { onNavigate("save-the-heart") }) {
                    SiteRowCard(
                        title = "Save the heart",
                        subtitle = "Guess the love word one letter at a time — six wrong guesses and the heart breaks",
                        icon = "💌",
                    )
                }
            }
            item(key = "game-ask-the-heart") {
                Box(Modifier.padding(horizontal = 16.dp).clickable { onNavigate("ask-the-heart") }) {
                    SiteRowCard(
                        title = "Ask the heart",
                        subtitle = "Think of a yes-or-no question — tap the heart and let it answer",
                        icon = "🔮",
                    )
                }
            }
            item(key = "game-plushie-claw") {
                Box(Modifier.padding(horizontal = 16.dp).clickable { onNavigate("plushie-claw") }) {
                    SiteRowCard(
                        title = "Plushie claw",
                        subtitle = "Move the claw, drop it, and try to grab a plushie for your shelf",
                        icon = "🧸",
                    )
                }
            }
            item(key = "game-two-truths") {
                Box(Modifier.padding(horizontal = 16.dp).clickable { onNavigate("two-truths") }) {
                    SiteRowCard(
                        title = "Two truths & a lie",
                        subtitle = "Two true things and one fib — spot the lie in their three",
                        icon = "🤥",
                    )
                }
            }
            item(key = "game-ball-course") {
                Box(Modifier.padding(horizontal = 16.dp).clickable { onNavigate("ball-course") }) {
                    SiteRowCard(
                        title = "Ball course",
                        subtitle = "Build a course from stickers, then drop balls and watch them bounce",
                        icon = "🎢",
                    )
                }
            }
            item(key = "game-memory-match") {
                Box(Modifier.padding(horizontal = 16.dp).clickable { onNavigate("memory-match") }) {
                    SiteRowCard(
                        title = "Memory Match",
                        subtitle = "Find all six pairs — a match is a token, a full board is five more",
                        icon = "🃏",
                    )
                }
            }
            item(key = "game-our-word") {
                Box(Modifier.padding(horizontal = 16.dp).clickable { onNavigate("our-word") }) {
                    SiteRowCard(
                        title = "Our Word",
                        subtitle = "One shared five-letter word a day — same word for both of you",
                        icon = "💬",
                    )
                }
            }
            item(key = "bottom-spacer") { Spacer(Modifier.height(20.dp)) }
        }
    }
}
