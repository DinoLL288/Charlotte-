package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteCardBg
import com.charlotte.luke.nativeapp.ui.theme.SiteCream
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavy
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import com.charlotte.luke.nativeapp.ui.theme.SiteSectionGold
import com.charlotte.luke.nativeapp.ui.theme.SiteWash

@Composable
fun SiteBackground(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .background(
                Brush.verticalGradient(
                    0f to Color(0xFFC8EDFF),
                    0.35f to SiteCream,
                    1f to SiteCream,
                )
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content,
    )
}

@Composable
fun SiteSectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        modifier = modifier.padding(start = 2.dp, top = 6.dp, bottom = 2.dp),
        color = SiteSectionGold,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.2.sp,
    )
}

@Composable
fun SiteCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = SiteCardBg.copy(alpha = 0.92f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        content = content,
    )
}

@Composable
fun SiteCardInner(content: @Composable ColumnScope.() -> Unit) {
    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

// The hub hero photo from the website (index.html .hub-hero-photo):
// holding-hands-mobile.webp on phones, at 35% from the top under the
// same dark navy wash as the site.
private const val HERO_PHOTO_URL =
    "https://charlotte-3ts.pages.dev/assets/images/holding-hands-mobile.webp"

@Composable
fun SiteHeroHeader(
    user: String,
    togetherText: String,
    countdownLabel: String? = null,
    countdownDetail: String? = null,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp)),
    ) {
        AsyncImage(
            model = HERO_PHOTO_URL,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = BiasAlignment(0f, -0.3f),
            modifier = Modifier.matchParentSize(),
        )
        Box(
            modifier = Modifier.matchParentSize().background(
                Brush.verticalGradient(
                    listOf(
                        Color(0x8C12283A),
                        Color(0x9E12283A),
                        Color(0xD112283A),
                    ),
                ),
            ),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
        Text(
            text = "Charlotte & Luke",
            color = Color(0xFFECD7A0),
            fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 18.sp,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Our little universe",
            color = Color.White,
            fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
            fontSize = 34.sp,
            lineHeight = 40.sp,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Every note, photo, plan and promise — kept in one quiet corner.",
            color = Color(0xFFEAF6FF),
            fontSize = 15.sp,
            lineHeight = 22.sp,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        Spacer(Modifier.height(18.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White.copy(alpha = 0.12f))
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Text(togetherText, color = Color.White, fontWeight = FontWeight.SemiBold)
        }
        if (!countdownLabel.isNullOrBlank()) {
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0x33FFFFFF))
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("NEXT UP", color = Color(0xFFECD7A0), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Text(countdownLabel, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    if (!countdownDetail.isNullOrBlank()) {
                        Text(countdownDetail, color = Color(0xFFDCECF5), fontSize = 12.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("Signed in as $user", color = Color(0xFFD3E7F3), fontSize = 13.sp)
        }
    }
}

@Composable
fun SiteRowCard(
    title: String,
    subtitle: String,
    icon: String? = null,
    accent: Boolean = false,
    trailing: @Composable (() -> Unit)? = null,
) {
    val bg = if (accent) Brush.horizontalGradient(listOf(Color(0xFFFFF7DF), SiteWash)) else Brush.horizontalGradient(listOf(SiteCardBg.copy(alpha = 0.92f), SiteCardBg.copy(alpha = 0.92f)))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) Text(icon, fontSize = 24.sp)
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 16.sp)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, color = SiteMuted, fontSize = 13.sp, lineHeight = 18.sp)
        }
        trailing?.invoke()
    }
}

