package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

enum class AppColorTheme(val label: String, val storageKey: String) {
    GREEN("Zielony", "green"),
    AMBER("Bursztynowy", "amber"),
    WHITE("Biały", "white");

    companion object {
        fun fromKey(key: String?): AppColorTheme =
            entries.firstOrNull { it.storageKey == key } ?: GREEN
    }
}

/** Returns a color exactly [factor] times brighter (clamped to valid RGB range). */
fun brightenColor(color: Color, factor: Float = 1.20f): Color {
    return Color(
        red = (color.red * factor).coerceIn(0f, 1f),
        green = (color.green * factor).coerceIn(0f, 1f),
        blue = (color.blue * factor).coerceIn(0f, 1f),
        alpha = color.alpha
    )
}

@Immutable
data class AuraPalette(
    val theme: AppColorTheme,
    val primary: Color,          // Base app accent (roads, HUD borders, telemetry, icons)
    val routeBright: Color,      // Always strictly 20% brighter than primary for selected route
    val soft: Color,             // Secondary road / subtle highlight tint
    val textPrimary: Color,      // Crisp readable primary text
    val textMuted: Color,        // ~62% alpha text
    val textSubtle: Color,       // ~55% alpha text
    val line: Color,             // ~35% alpha hairline borders
    val borderDim: Color,        // ~25% alpha dim borders
    val dim: Color,              // ~22% alpha tinted backgrounds
    val grid: Color,             // ~13% alpha ground grid / graticule
    val glow: Color,             // ~55% alpha glow
    val noFixDot: Color,         // Muted status dot before fix
    val surfaceSheet: Color,     // Deep tinted sheet surface
    val surfaceElevated: Color,  // Elevated card background
    val obsidian: Color          // Atmospheric horizon / sphere tint
)

val GreenPalette = run {
    val base = Color(0xFF2EC47A) // base ~80% range so +20% route pops clearly without clipping
    AuraPalette(
        theme = AppColorTheme.GREEN,
        primary = base,
        routeBright = brightenColor(base, 1.20f),
        soft = Color(0xFF66DBA0),
        textPrimary = Color(0xFFD8FFE9),
        textMuted = Color(0x9ED8FFE9),
        textSubtle = Color(0x8CD8FFE9),
        line = base.copy(alpha = 0.35f),
        borderDim = base.copy(alpha = 0.25f),
        dim = base.copy(alpha = 0.22f),
        grid = base.copy(alpha = 0.14f),
        glow = base.copy(alpha = 0.55f),
        noFixDot = Color(0xFF3B5E4C),
        surfaceSheet = Color(0xFF06110B),
        surfaceElevated = Color(0xFF0B1C13),
        obsidian = Color(0xFF030A06)
    )
}

val AmberPalette = run {
    val base = Color(0xFFD08314) // classic warm BMW/Saab night amber; +20% = #FA9D18
    AuraPalette(
        theme = AppColorTheme.AMBER,
        primary = base,
        routeBright = brightenColor(base, 1.20f),
        soft = Color(0xFFE0A44D),
        textPrimary = Color(0xFFFFEED2),
        textMuted = Color(0x9EFFEED2),
        textSubtle = Color(0x8CFFEED2),
        line = base.copy(alpha = 0.35f),
        borderDim = base.copy(alpha = 0.25f),
        dim = base.copy(alpha = 0.22f),
        grid = base.copy(alpha = 0.14f),
        glow = base.copy(alpha = 0.55f),
        noFixDot = Color(0xFF5E4728),
        surfaceSheet = Color(0xFF120C04),
        surfaceElevated = Color(0xFF1E1407),
        obsidian = Color(0xFF0B0702)
    )
}

val WhitePalette = run {
    val base = Color(0xFFCCCCCC) // restrained 80% white; +20% = #F5F5F5 pure bright route!
    AuraPalette(
        theme = AppColorTheme.WHITE,
        primary = base,
        routeBright = brightenColor(base, 1.20f),
        soft = Color(0xFFD8D8D8),
        textPrimary = Color(0xFFF0F0F0),
        textMuted = Color(0x9EF0F0F0),
        textSubtle = Color(0x8CF0F0F0),
        line = base.copy(alpha = 0.35f),
        borderDim = base.copy(alpha = 0.25f),
        dim = base.copy(alpha = 0.20f),
        grid = base.copy(alpha = 0.13f),
        glow = base.copy(alpha = 0.52f),
        noFixDot = Color(0xFF4D4D4D),
        surfaceSheet = Color(0xFF0F0F10),
        surfaceElevated = Color(0xFF1A1A1C),
        obsidian = Color(0xFF080809)
    )
}

fun paletteForTheme(theme: AppColorTheme): AuraPalette = when (theme) {
    AppColorTheme.GREEN -> GreenPalette
    AppColorTheme.AMBER -> AmberPalette
    AppColorTheme.WHITE -> WhitePalette
}

val LocalAuraPalette = staticCompositionLocalOf { GreenPalette }

val AuraShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(22.dp)
)

@Composable
fun AuraGpsTheme(
    colorTheme: AppColorTheme = AppColorTheme.GREEN,
    content: @Composable () -> Unit
) {
    val palette = paletteForTheme(colorTheme)
    val colorScheme = darkColorScheme(
        primary = palette.primary,
        onPrimary = AuraVoidBlack,
        primaryContainer = palette.dim,
        onPrimaryContainer = palette.textPrimary,
        secondary = palette.routeBright,
        onSecondary = AuraVoidBlack,
        secondaryContainer = palette.surfaceElevated,
        onSecondaryContainer = palette.textPrimary,
        tertiary = AuraConstellationGlonass,
        onTertiary = AuraVoidBlack,
        background = AuraVoidBlack,
        onBackground = palette.textPrimary,
        surface = palette.surfaceSheet,
        onSurface = palette.textPrimary,
        surfaceVariant = palette.surfaceElevated,
        onSurfaceVariant = palette.textSubtle,
        outline = palette.line,
        outlineVariant = palette.borderDim,
        error = AuraRecRed,
        onError = AuraRecText,
        errorContainer = AuraRecGlow,
        onErrorContainer = AuraRecText
    )

    CompositionLocalProvider(LocalAuraPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AuraTypography,
            shapes = AuraShapes,
            content = content
        )
    }
}
