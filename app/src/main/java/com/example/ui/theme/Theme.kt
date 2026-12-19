package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val LightHomestayColors = lightColorScheme(
    primary = ForestPrimary,
    onPrimary = OnForestPrimary,
    primaryContainer = SagePrimaryContainer,
    onPrimaryContainer = OnSagePrimaryContainer,
    secondary = MossSecondary,
    onSecondary = OnMossSecondary,
    secondaryContainer = FernSecondaryContainer,
    onSecondaryContainer = OnFernSecondaryContainer,
    tertiary = TerracottaTertiary,
    onTertiary = OnTerracottaTertiary,
    tertiaryContainer = WarmSandContainer,
    onTertiaryContainer = OnWarmSandContainer,
    background = BotanicalBackground,
    onBackground = PineOnSurface,
    surface = CardSurface,
    onSurface = PineOnSurface,
    surfaceVariant = SoftSurfaceVariant,
    onSurfaceVariant = EucalyptusOnSurfaceVariant,
    surfaceContainerLowest = CardSurface,
    surfaceContainerLow = ColorCompat.SurfaceLow,
    surfaceContainer = SoftSurfaceVariant,
    surfaceContainerHigh = ColorCompat.SurfaceHigh,
    surfaceContainerHighest = ColorCompat.SurfaceHighest,
    outline = LeafOutline,
    outlineVariant = SubtleOutlineVariant,
    error = ErrorRed,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight
)

private object ColorCompat {
    val SurfaceLow = androidx.compose.ui.graphics.Color(0xFFF8FAF6)
    val SurfaceHigh = androidx.compose.ui.graphics.Color(0xFFE3EBE2)
    val SurfaceHighest = androidx.compose.ui.graphics.Color(0xFFDCE5DA)
}

private val DarkHomestayColors = darkColorScheme(
    primary = DarkForestPrimary,
    onPrimary = DarkOnForestPrimary,
    primaryContainer = DarkSageContainer,
    onPrimaryContainer = DarkOnSageContainer,
    secondary = MossSecondary,
    onSecondary = OnMossSecondary,
    secondaryContainer = DarkSageContainer,
    onSecondaryContainer = DarkOnSageContainer,
    tertiary = TerracottaTertiary,
    onTertiary = OnTerracottaTertiary,
    tertiaryContainer = OnWarmSandContainer,
    onTertiaryContainer = WarmSandContainer,
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = DarkOutline,
    outlineVariant = DarkSurfaceVariant
)

val HomestayShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun HomestayTheme(
    darkTheme: Boolean = false,
    useMarathiTypography: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkHomestayColors else LightHomestayColors
    MaterialTheme(
        colorScheme = colorScheme,
        typography = buildAppTypography(useDevanagariPrimary = useMarathiTypography),
        shapes = HomestayShapes,
        content = content
    )
}
