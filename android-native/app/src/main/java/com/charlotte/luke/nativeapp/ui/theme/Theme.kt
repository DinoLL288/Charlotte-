package com.charlotte.luke.nativeapp.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// The site's navy + gold, so the app feels like the website.
private val Navy = Color(0xFF0D2C44)
private val NavyLight = Color(0xFF2A78A8)
private val Gold = Color(0xFFFFC94D)
private val Cream = Color(0xFFFFF8E7)

private val LightColors = lightColorScheme(
    primary = Navy,
    onPrimary = Color.White,
    secondary = NavyLight,
    onSecondary = Color.White,
    tertiary = Gold,
    background = Cream,
    onBackground = Navy,
    surface = Color.White,
    onSurface = Navy,
)

private val DarkColors = darkColorScheme(
    primary = Gold,
    onPrimary = Navy,
    secondary = NavyLight,
    tertiary = Gold,
    background = Navy,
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
        content = content,
    )
}
