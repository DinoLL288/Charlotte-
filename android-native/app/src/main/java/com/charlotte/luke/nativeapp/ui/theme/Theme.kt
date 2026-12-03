package com.charlotte.luke.nativeapp.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Site palette (from site-theme.css / index styles)
val SiteNavy = Color(0xFF0D2C44)
val SiteNavyHeading = Color(0xFF123A58)
val SiteBlue = Color(0xFF2A78A8)
val SiteGold = Color(0xFFFFC94D)
val SiteCream = Color(0xFFFFF8E7)
val SiteSectionGold = Color(0xFF8A6D2B)
val SiteMuted = Color(0xFF4A7291)
val SiteCardBg = Color(0xFFFFFFFF)
val SiteWash = Color(0xFFEAF4FB)

private val DisplaySerif = FontFamily.Serif

private val AppTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = DisplaySerif,
        fontWeight = FontWeight.Normal,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.5).sp,
        color = SiteNavyHeading,
    ),
    headlineMedium = TextStyle(
        fontFamily = DisplaySerif,
        fontWeight = FontWeight.Normal,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        color = SiteNavyHeading,
    ),
    headlineSmall = TextStyle(
        fontFamily = DisplaySerif,
        fontWeight = FontWeight.Normal,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        color = SiteNavyHeading,
    ),
    titleLarge = TextStyle(
        fontFamily = DisplaySerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        color = SiteNavyHeading,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        color = SiteSectionGold,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = SiteNavyHeading,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        color = SiteNavyHeading,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = SiteMuted,
    ),
)

private val LightColors = lightColorScheme(
    primary = SiteNavy,
    onPrimary = Color.White,
    secondary = SiteBlue,
    onSecondary = Color.White,
    tertiary = SiteGold,
    background = SiteCream,
    onBackground = SiteNavyHeading,
    surface = SiteCardBg,
    onSurface = SiteNavyHeading,
)

private val DarkColors = darkColorScheme(
    primary = SiteGold,
    onPrimary = SiteNavy,
    secondary = SiteBlue,
    tertiary = SiteGold,
    background = SiteNavy,
    onBackground = Color.White,
    surface = Color(0xFF143A56),
    onSurface = Color.White,
)

@Composable
fun CharlotteLukeTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = AppTypography,
        content = content,
    )
}
