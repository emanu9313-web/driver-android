package com.example.driver.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.lerp

private val NightSurface = lerp(Charcoal, Stone, 0.08f)
private val NightPanel = lerp(Charcoal, Stone, 0.20f)

private val Night = darkColorScheme(
    primary = Ivory, onPrimary = Charcoal, primaryContainer = NightPanel, onPrimaryContainer = MarbleWhite,
    secondary = LightGrey, onSecondary = Charcoal, secondaryContainer = NightPanel, onSecondaryContainer = Ivory,
    tertiary = Stone, onTertiary = Charcoal, tertiaryContainer = NightPanel, onTertiaryContainer = Ivory,
    background = Charcoal, onBackground = MarbleWhite, surface = NightSurface, onSurface = MarbleWhite,
    surfaceVariant = NightPanel, onSurfaceVariant = LightGrey, outline = Stone, outlineVariant = lerp(Charcoal, Stone, 0.50f),
    surfaceContainerLowest = Charcoal, surfaceContainerLow = NightSurface, surfaceContainer = NightSurface,
    surfaceContainerHigh = NightPanel, surfaceContainerHighest = NightPanel, surfaceDim = Charcoal, surfaceBright = NightPanel,
    surfaceTint = Ivory, inverseSurface = Ivory, inverseOnSurface = Charcoal, inversePrimary = Charcoal
)

private val Day = lightColorScheme(
    primary = Charcoal, onPrimary = MarbleWhite, primaryContainer = Ivory, onPrimaryContainer = Charcoal,
    secondary = Charcoal, onSecondary = MarbleWhite, secondaryContainer = LightGrey, onSecondaryContainer = Charcoal,
    tertiary = Charcoal, onTertiary = Ivory, tertiaryContainer = Ivory, onTertiaryContainer = Charcoal,
    background = Ivory, onBackground = Charcoal, surface = MarbleWhite, onSurface = Charcoal,
    surfaceVariant = Ivory, onSurfaceVariant = lerp(Charcoal, Stone, 0.25f), outline = lerp(Charcoal, Stone, 0.55f),
    outlineVariant = LightGrey, surfaceContainerLowest = MarbleWhite, surfaceContainerLow = MarbleWhite,
    surfaceContainer = Ivory, surfaceContainerHigh = Ivory, surfaceContainerHighest = LightGrey,
    surfaceDim = LightGrey, surfaceBright = MarbleWhite, surfaceTint = Charcoal,
    inverseSurface = Charcoal, inverseOnSurface = MarbleWhite, inversePrimary = Ivory
)

@Composable
fun DriverTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (darkTheme) Night else Day, typography = Typography, content = content)
}
