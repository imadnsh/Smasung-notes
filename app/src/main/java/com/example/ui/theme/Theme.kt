package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val SamNotesDarkColors = darkColorScheme(
    primary = CoralPrimary,
    onPrimary = Color.White,
    primaryContainer = CoralContainerDark,
    onPrimaryContainer = CoralSoft,
    secondary = AiIndigo,
    onSecondary = Color.White,
    tertiary = AiRose,
    background = ObsidianBg,
    onBackground = ObsidianTextPrimary,
    surface = ObsidianCard,
    onSurface = ObsidianTextPrimary,
    surfaceVariant = ObsidianCardHigh,
    onSurfaceVariant = ObsidianTextSecondary,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianCard,
    surfaceContainerHigh = ObsidianCardHigh,
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutline.copy(alpha = 0.6f),
    error = BadgeRed,
    onError = Color.White,
    errorContainer = Color(0xFF471B1E),
    onErrorContainer = Color(0xFFFFB4B4)
)

private val SamNotesLightColors = lightColorScheme(
    primary = CoralPrimary,
    onPrimary = Color.White,
    primaryContainer = CoralContainerLight,
    onPrimaryContainer = Color(0xFF7D161A),
    secondary = AiIndigo,
    onSecondary = Color.White,
    tertiary = AiRose,
    background = LightBg,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightCardHigh,
    onSurfaceVariant = LightTextSecondary,
    surfaceContainerLowest = LightSurface,
    surfaceContainerLow = LightBg,
    surfaceContainer = LightCard,
    surfaceContainerHigh = LightCardHigh,
    outline = LightOutline,
    outlineVariant = LightOutline.copy(alpha = 0.7f),
    error = BadgeRed,
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002)
)

private val SamNotesShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun SamNotesTheme(
    darkTheme: Boolean = true,
    isArabic: Boolean = true,
    content: @Composable () -> Unit
) {
    val colors = if (darkTheme) SamNotesDarkColors else SamNotesLightColors
    MaterialTheme(
        colorScheme = colors,
        typography = buildSamNotesTypography(isArabic = isArabic),
        shapes = SamNotesShapes,
        content = content
    )
}
