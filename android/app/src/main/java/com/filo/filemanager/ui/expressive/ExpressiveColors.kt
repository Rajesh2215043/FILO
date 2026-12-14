package com.filo.filemanager.ui.expressive

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Orion-inspired expressive design tokens.
 * Warm Dusk charcoal surfaces by default in Dark mode, pure black in AMOLED,
 * crisp off-white in Light mode, with semantic pastel accents.
 */
@Immutable
object ExpressiveTokens {
    // ── Orion Dusk Dark palette (soft warm charcoal-slate surfaces) ──
    val DarkBg = Color(0xFF191517)
    val DarkContainer = Color(0xFF231E20)
    val DarkCard = Color(0xFF2B2527)
    val DarkInsetCard = Color(0xFF332C2F)
    val DarkAccent = Color(0xFFEAE0DF)
    val DarkInk = Color(0xFF211A1A)
    val DarkSand = Color(0xFFF6D391)
    val DarkText = Color(0xFFF3ECEB)
    val DarkMuted = Color(0xFFB5A9A7)
    val DarkLine = Color(0xFFFFFFFF)
    val DarkLineAlpha = 0.08f
    val DarkShadow = Color(0x47000000)
    val DarkGlow = Color(0xFF4B3D3B)

    // ── AMOLED palette (pure black surface variant layered on dark mode) ──
    val AmoledBg = Color(0xFF000000)
    val AmoledContainer = Color(0xFF0D0C0D)
    val AmoledCard = Color(0xFF151315)
    val AmoledInsetCard = Color(0xFF1D1A1D)
    val AmoledLine = Color(0xFFFFFFFF)
    val AmoledLineAlpha = 0.09f
    val AmoledShadow = Color(0x99000000)
    val AmoledGlow = Color(0xFF4B3D3B).copy(alpha = 0.45f)

    // ── Light palette (clean warm alabaster & tonal slate containers) ──
    val LightBg = Color(0xFFFCF8FA)
    val LightContainer = Color(0xFFF3EEF2)
    val LightCard = Color(0xFFEBE4E9)
    val LightInsetCard = Color(0xFFE2DAE0)
    val LightAccent = Color(0xFFB85A2C)
    val LightInk = Color(0xFFFFF8F5)
    val LightSand = Color(0xFF7C5518)
    val LightText = Color(0xFF231D20)
    val LightMuted = Color(0xFF6B6066)
    val LightLine = Color(0xFF231D20)
    val LightLineAlpha = 0.08f
    val LightShadow = Color(0xFF3E2D24).copy(alpha = 0.14f)
    val LightGlow = Color(0xFFEAD4C3)

    // ── Semantic Orion accents (for Bento cards, Storage Hero banners, Categories) ──
    val OrionBlue = Color(0xFF2563EB)
    val OrionPurple = Color(0xFF7C3AED)
    val OrionTeal = Color(0xFF0D9488)
    val OrionAmber = Color(0xFFD97706)
    val OrionGreen = Color(0xFF10B981)
    val OrionRose = Color(0xFFE11D48)
    val OrionSky = Color(0xFF0284C7)
    val OrionIndigo = Color(0xFF4F46E5)
    val OrionCaution = Color(0xFFF59E0B)

    // ── Category pastels ──
    val PastelRose = Color(0xFFF5A9C3)
    val PastelCoral = Color(0xFFFF9F88)
    val PastelLilac = Color(0xFFCDB4F6)
    val PastelTeal = Color(0xFF7FD9C8)
    val PastelSage = Color(0xFFB6DB9C)
    val PastelSky = Color(0xFF9FCBF5)
    val PastelSand = Color(0xFFF6D391)
    val PastelViolet = Color(0xFFB892F2)
    val PastelPeach = Color(0xFFF8B8A8)

    var isMonochrome: Boolean = false
    var isMonochromeDark: Boolean = true

    val OnPastel: Color
        get() = if (isMonochrome) (if (isMonochromeDark) Color.White else Color.Black) else Color(0xFF2B1815)

    fun categoryPastel(category: String): Color {
        if (isMonochrome) {
            return if (isMonochromeDark) Color(0xFF222222) else Color(0xFFE4E4E4)
        }
        return when (category.lowercase()) {
            "images", "image" -> PastelCoral
            "videos", "video" -> PastelRose
            "audio", "music" -> PastelViolet
            "docs", "doc", "documents" -> PastelSky
            "apps", "apk" -> PastelSage
            "downloads", "download" -> PastelTeal
            "archives", "archive", "zip", "rar", "7z" -> PastelLilac
            "large", "big" -> PastelSand
            "folder" -> PastelPeach
            else -> PastelPeach
        }
    }

    fun categorySemantic(category: String): Color {
        if (isMonochrome) {
            return if (isMonochromeDark) Color(0xFF888888) else Color(0xFF555555)
        }
        return when (category.lowercase()) {
            "images", "image" -> Color(0xFFEA6A47)
            "videos", "video" -> Color(0xFFDB4B7D)
            "audio", "music" -> Color(0xFF8B5CF6)
            "docs", "doc", "documents" -> Color(0xFF2E7FE8)
            "apps", "apk" -> Color(0xFF2FA36B)
            "downloads", "download" -> Color(0xFF149E93)
            "archives", "archive", "zip", "rar", "7z" -> Color(0xFF7D63D9)
            "large", "big" -> Color(0xFFD9822B)
            "folder" -> Color(0xFF637A9F)
            else -> Color(0xFF64748B)
        }
    }
}

typealias ExpressiveColors = ExpressiveTokens

@Immutable
data class ExpressiveColorScheme(
    val bg: Color,
    val container: Color,
    val card: Color,
    val insetCard: Color,
    val accent: Color,
    val ink: Color,
    val sand: Color,
    val text: Color,
    val muted: Color,
    val line: Color,
    val lineAlpha: Float,
    val shadow: Color = Color(0x47000000),
    val glow: Color = Color(0xFF4B3D3B),
    val isAmoled: Boolean = false,
    val isDark: Boolean = true,
    val surfaceLowest: Color = bg,
    val surfaceLow: Color = container,
    val surfaceHigh: Color = card,
    val surfaceHighest: Color = insetCard
) {
    val card2: Color get() = insetCard
}

val DarkExpressiveColorScheme = ExpressiveColorScheme(
    bg = ExpressiveTokens.DarkBg,
    container = ExpressiveTokens.DarkContainer,
    card = ExpressiveTokens.DarkCard,
    insetCard = ExpressiveTokens.DarkInsetCard,
    accent = ExpressiveTokens.DarkAccent,
    ink = ExpressiveTokens.DarkInk,
    sand = ExpressiveTokens.DarkSand,
    text = ExpressiveTokens.DarkText,
    muted = ExpressiveTokens.DarkMuted,
    line = ExpressiveTokens.DarkLine,
    lineAlpha = ExpressiveTokens.DarkLineAlpha,
    shadow = ExpressiveTokens.DarkShadow,
    glow = ExpressiveTokens.DarkGlow,
    isAmoled = false,
    isDark = true,
    surfaceLowest = Color(0xFF131011),
    surfaceLow = ExpressiveTokens.DarkContainer,
    surfaceHigh = ExpressiveTokens.DarkCard,
    surfaceHighest = ExpressiveTokens.DarkInsetCard
)

val AmoledExpressiveColorScheme = ExpressiveColorScheme(
    bg = ExpressiveTokens.AmoledBg,
    container = ExpressiveTokens.AmoledContainer,
    card = ExpressiveTokens.AmoledCard,
    insetCard = ExpressiveTokens.AmoledInsetCard,
    accent = ExpressiveTokens.DarkAccent,
    ink = ExpressiveTokens.DarkInk,
    sand = ExpressiveTokens.DarkSand,
    text = ExpressiveTokens.DarkText,
    muted = ExpressiveTokens.DarkMuted,
    line = ExpressiveTokens.AmoledLine,
    lineAlpha = ExpressiveTokens.AmoledLineAlpha,
    shadow = ExpressiveTokens.AmoledShadow,
    glow = ExpressiveTokens.AmoledGlow,
    isAmoled = true,
    isDark = true,
    surfaceLowest = Color.Black,
    surfaceLow = ExpressiveTokens.AmoledContainer,
    surfaceHigh = ExpressiveTokens.AmoledCard,
    surfaceHighest = ExpressiveTokens.AmoledInsetCard
)

val LightExpressiveColorScheme = ExpressiveColorScheme(
    bg = ExpressiveTokens.LightBg,
    container = ExpressiveTokens.LightContainer,
    card = ExpressiveTokens.LightCard,
    insetCard = ExpressiveTokens.LightInsetCard,
    accent = ExpressiveTokens.LightAccent,
    ink = ExpressiveTokens.LightInk,
    sand = ExpressiveTokens.LightSand,
    text = ExpressiveTokens.LightText,
    muted = ExpressiveTokens.LightMuted,
    line = ExpressiveTokens.LightLine,
    lineAlpha = ExpressiveTokens.LightLineAlpha,
    shadow = ExpressiveTokens.LightShadow,
    glow = ExpressiveTokens.LightGlow,
    isAmoled = false,
    isDark = false,
    surfaceLowest = Color.White,
    surfaceLow = Color(0xFFF6F2F5),
    surfaceHigh = ExpressiveTokens.LightCard,
    surfaceHighest = ExpressiveTokens.LightInsetCard
)

val CrispLightExpressiveColorScheme = ExpressiveColorScheme(
    bg = Color(0xFFFFFFFF),
    container = Color(0xFFF4F5F8),
    card = Color(0xFFEAECEF),
    insetCard = Color(0xFFDFE2E7),
    accent = ExpressiveTokens.LightAccent,
    ink = Color(0xFFFFFFFF),
    sand = ExpressiveTokens.LightSand,
    text = Color(0xFF1A1B1E),
    muted = Color(0xFF5C616B),
    line = Color(0xFF1A1B1E),
    lineAlpha = 0.08f,
    shadow = Color(0x1E000000),
    glow = Color(0xFFE7ECF6),
    isAmoled = false,
    isDark = false,
    surfaceLowest = Color(0xFFFFFFFF),
    surfaceLow = Color(0xFFF7F8FA),
    surfaceHigh = Color(0xFFEAECEF),
    surfaceHighest = Color(0xFFDFE2E7)
)

val MonochromeAmoledExpressiveColorScheme = ExpressiveColorScheme(
    bg = Color(0xFF000000),
    container = Color(0xFF0A0A0A),
    card = Color(0xFF141414),
    insetCard = Color(0xFF1D1D1D),
    accent = Color(0xFFFFFFFF),
    ink = Color(0xFF000000),
    sand = Color(0xFFE0E0E0),
    text = Color(0xFFFFFFFF),
    muted = Color(0xFF8E8E8E),
    line = Color(0xFFFFFFFF),
    lineAlpha = 0.12f,
    shadow = Color(0x99000000),
    glow = Color.Transparent,
    isAmoled = true,
    isDark = true,
    surfaceLowest = Color.Black,
    surfaceLow = Color(0xFF0A0A0A),
    surfaceHigh = Color(0xFF141414),
    surfaceHighest = Color(0xFF1E1E1E)
)

val MonochromeLightExpressiveColorScheme = ExpressiveColorScheme(
    bg = Color(0xFFFFFFFF),
    container = Color(0xFFF5F5F5),
    card = Color(0xFFECECEC),
    insetCard = Color(0xFFE2E2E2),
    accent = Color(0xFF000000),
    ink = Color(0xFFFFFFFF),
    sand = Color(0xFF333333),
    text = Color(0xFF000000),
    muted = Color(0xFF666666),
    line = Color(0xFF000000),
    lineAlpha = 0.12f,
    shadow = Color(0x1F000000),
    glow = Color.Transparent,
    isAmoled = false,
    isDark = false,
    surfaceLowest = Color.White,
    surfaceLow = Color(0xFFF7F7F7),
    surfaceHigh = Color(0xFFECECEC),
    surfaceHighest = Color(0xFFE2E2E2)
)

val LocalExpressiveColors = staticCompositionLocalOf { DarkExpressiveColorScheme }

object ExpressiveTheme {
    val colors: ExpressiveColorScheme
        @Composable get() = LocalExpressiveColors.current
}

/** Corner radius scaling factor from slider (0..1) */
fun cornerScale(cornerRoundness: Float): Float {
    return 0.15f + (cornerRoundness.coerceIn(0f, 1f)) * 0.85f
}
