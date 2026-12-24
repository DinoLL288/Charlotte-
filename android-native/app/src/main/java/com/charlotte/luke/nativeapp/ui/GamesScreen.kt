package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading

/**
 * Games (games.html + the Play section of the site). The site
 * groups its games under Play / Games; each row opens a full
 * native screen. Our Word lives here too — the site links it from
 * the hub under Us, but it is a game all the same.
 */
@Composable
fun GamesScreen(onNavigate: (String) -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Games", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text("Play together, on one phone — and earn a few love tokens along the way.", color = SiteMuted)
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SiteSectionTitle("Play")
                Box(Modifier.clickable { onNavigate("four-in-a-row") }) {
                    SiteRowCard(
                        title = "Four in a Row",
                        subtitle = "Drop discs, first to four wins — pick your own disc colours",
                        icon = "🔴",
                    )
                }
                Box(Modifier.clickable { onNavigate("bubble-pop") }) {
                    SiteRowCard(
                        title = "Bubble Pop",
                        subtitle = "Pop the bubbles as they rise — 60 seconds, combos pay off",
                        icon = "🫧",
                    )
                }
                Box(Modifier.clickable { onNavigate("color-tap") }) {
                    SiteRowCard(
                        title = "Color Tap",
                        subtitle = "Tap the button matching the WORD, not the ink — 30 seconds",
                        icon = "🎨",
                    )
                }
                Box(Modifier.clickable { onNavigate("save-the-heart") }) {
                    SiteRowCard(
                        title = "Save the heart",
                        subtitle = "Guess the love word one letter at a time — six wrong guesses and the heart breaks",
                        icon = "💌",
                    )
                }
                Box(Modifier.clickable { onNavigate("ask-the-heart") }) {
                    SiteRowCard(
                        title = "Ask the heart",
                        subtitle = "Think of a yes-or-no question — tap the heart and let it answer",
                        icon = "🔮",
                    )
                }
                Box(Modifier.clickable { onNavigate("plushie-claw") }) {
                    SiteRowCard(
                        title = "Plushie claw",
                        subtitle = "Move the claw, drop it, and try to grab a plushie for your shelf",
                        icon = "🧸",
                    )
                }
                Box(Modifier.clickable { onNavigate("two-truths") }) {
                    SiteRowCard(
                        title = "Two truths & a lie",
                        subtitle = "Two true things and one fib — spot the lie in their three",
                        icon = "🤥",
                    )
                }
                Box(Modifier.clickable { onNavigate("ball-course") }) {
                    SiteRowCard(
                        title = "Ball course",
                        subtitle = "Build a course from stickers, then drop balls and watch them bounce",
                        icon = "🎢",
                    )
                }
                Box(Modifier.clickable { onNavigate("memory-match") }) {
                    SiteRowCard(
                        title = "Memory Match",
                        subtitle = "Find all six pairs — a match is a token, a full board is five more",
                        icon = "🃏",
                    )
                }
                Box(Modifier.clickable { onNavigate("our-word") }) {
                    SiteRowCard(
                        title = "Our Word",
                        subtitle = "One shared five-letter word a day — same word for both of you",
                        icon = "💬",
                    )
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SiteSectionTitle("More games")
                Box(Modifier.clickable { onNavigate("date-bingo") }) {
                    SiteRowCard(
                        title = "Date bingo",
                        subtitle = "Tick off 25 cute dates — finish a line for 5 tokens",
                        icon = "🎱",
                    )
                }
                Box(Modifier.clickable { onNavigate("photo-hunt") }) {
                    SiteRowCard(
                        title = "Photo hunt",
                        subtitle = "Twelve little photo missions — snap each one, then tap it",
                        icon = "📸",
                    )
                }
                Box(Modifier.clickable { onNavigate("love-coupons") }) {
                    SiteRowCard(
                        title = "Love coupons",
                        subtitle = "A book of promises — add one for them, cash one in",
                        icon = "🎟️",
                    )
                }
            }
        }
    }
}
