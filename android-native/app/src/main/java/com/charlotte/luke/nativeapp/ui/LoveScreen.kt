package com.charlotte.luke.nativeapp.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.ResolvedPhoto
import com.charlotte.luke.nativeapp.logic.LOVE_HEART_PHRASES
import com.charlotte.luke.nativeapp.logic.nextLovePhrase
import com.charlotte.luke.nativeapp.logic.perthToday
import com.charlotte.luke.nativeapp.logic.shuffleReelPhotos
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.launch

/**
 * Our love (love.html): a quiet room — one photo, one heart. The heart
 * beats when tapped and cycles its line ("Us, always" → "Our love 🤍"
 * → "I love you"); below it, the time together since 26 October 2026,
 * 5:46 pm. "One more thing…" opens the memory reel: gallery photos in
 * a fresh random order, fully shown (never cropped), "Another one →"
 * for the next.
 */
@Composable
fun LoveScreen(repository: CharlotteRepository, user: String) {
    var photos by remember { mutableStateOf<List<ResolvedPhoto>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var showReel by remember { mutableStateOf(false) }
    var reel by remember { mutableStateOf<List<ResolvedPhoto>>(emptyList()) }
    var reelIndex by remember { mutableStateOf(0) }
    var phraseIndex by remember { mutableStateOf(0) }
    var beat by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        scope.launch {
            repository.resolveGalleryPhotos()
                .onSuccess { photos = it }
            loading = false
        }
    }

    val heartScale by animateFloatAsState(if (beat) 1.12f else 1f, label = "heart-beat")
    val daysTogether = ChronoUnit.DAYS.between(LocalDate.of(2026, 10, 26), perthToday())

    fun openReel() {
        if (reel.isEmpty()) reel = shuffleReelPhotos(photos)
        reelIndex = 0
        showReel = true
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0f to Color(0xFF16324A),
                    1f to Color(0xFF0D2C44),
                )
            )
            .padding(horizontal = 22.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                "Charlotte & Luke",
                color = Color(0xFFECD7A0),
                fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 18.sp,
            )
        }
        if (!showReel) {
            item {
                Text(
                    "I love you",
                    color = Color.White,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
                    fontSize = 44.sp,
                    lineHeight = 50.sp,
                    textAlign = TextAlign.Center,
                )
            }
            item {
                Text("A little celebration of us.", color = Color(0xFFE0EEF7), fontSize = 16.sp, textAlign = TextAlign.Center)
            }
            item {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "🤍",
                        fontSize = 150.sp,
                        modifier = Modifier
                            .scale(heartScale)
                            .clickable {
                                beat = true
                                phraseIndex = nextLovePhrase(phraseIndex)
                                scope.launch {
                                    kotlinx.coroutines.delay(350)
                                    beat = false
                                }
                            },
                    )
                    Text(
                        LOVE_HEART_PHRASES[phraseIndex],
                        color = Color.White,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
                        fontStyle = FontStyle.Italic,
                        fontSize = 22.sp,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text("Tap the heart", color = Color(0xB3FFFFFF), fontSize = 14.sp)
                }
            }
            item {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "$daysTogether days together",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                    )
                    Text("Since 26 October 2026 · 5:46 pm", color = Color(0xB3FFFFFF), fontSize = 14.sp)
                    Text("Signed in as $user", color = Color(0xB3FFFFFF), fontSize = 13.sp)
                }
            }
            item {
                Button(
                    onClick = { openReel() },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = SiteNavyHeading),
                    shape = RoundedCornerShape(999.dp),
                ) { Text("One more thing…", fontWeight = FontWeight.Bold) }
            }
            if (loading) {
                item { CircularProgressIndicator(color = Color.White) }
            }
        } else {
            item {
                Text(
                    "A few more of us",
                    color = Color.White,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
                    fontSize = 34.sp,
                    textAlign = TextAlign.Center,
                )
            }
            item {
                Text("Pulled from our gallery of favorite moments.", color = Color(0xFFE0EEF7), fontSize = 15.sp, textAlign = TextAlign.Center)
            }
            if (reel.isEmpty()) {
                item {
                    Text(
                        "No photos in the gallery yet. Add a few and they'll show up here.",
                        color = Color(0xFFE0EEF7),
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                val photo = reel[reelIndex]
                item {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AsyncImage(
                            model = photo.fullUrl,
                            contentDescription = "A photo of us, added by ${photo.photo.uploadedByName}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(4f / 3f)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color(0xFF0F2538)),
                        )
                        Text(
                            "${reelIndex + 1} / ${reel.size}",
                            color = Color(0xB3FFFFFF),
                            fontSize = 13.sp,
                        )
                        Text("A little more us.", color = Color(0xFFE0EEF7))
                        if (photo.photo.uploadedByName.isNotBlank()) {
                            Text("Added by ${photo.photo.uploadedByName}", color = Color(0xB3FFFFFF), fontSize = 13.sp)
                        }
                    }
                }
                item {
                    Button(
                        onClick = {
                            if (reel.size < 2) return@Button
                            val current = reel[reelIndex]
                            val next = reelIndex + 1
                            if (next >= reel.size) {
                                reel = shuffleReelPhotos(reel, avoidFirst = current)
                                reelIndex = 0
                            } else {
                                reelIndex = next
                            }
                        },
                        enabled = reel.size > 1,
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = SiteNavyHeading),
                        shape = RoundedCornerShape(999.dp),
                    ) { Text("Another one →", fontWeight = FontWeight.Bold) }
                }
            }
            item {
                TextButton(onClick = { showReel = false }) {
                    Text("Back to the heart", color = Color.White)
                }
            }
        }
        item { Spacer(Modifier.height(20.dp)) }
    }
}
