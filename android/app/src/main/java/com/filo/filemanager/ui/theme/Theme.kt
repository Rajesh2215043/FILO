package com.filo.filemanager.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.graphics.ColorUtils
import androidx.core.view.WindowCompat
import com.filo.filemanager.BackgroundStyle
import com.filo.filemanager.CardSurfaceStyle
import com.filo.filemanager.DarkSurfaceStyle
import com.filo.filemanager.LightSurfaceStyle
import com.filo.filemanager.ListDensity
import com.filo.filemanager.ui.expressive.AmoledExpressiveColorScheme
import com.filo.filemanager.ui.expressive.CrispLightExpressiveColorScheme
import com.filo.filemanager.ui.expressive.DarkExpressiveColorScheme
import com.filo.filemanager.ui.expressive.ExpressiveColorScheme
import com.filo.filemanager.ui.expressive.ExpressiveTokens
import com.filo.filemanager.ui.expressive.LightExpressiveColorScheme
import com.filo.filemanager.ui.expressive.LocalBackgroundStyle
import com.filo.filemanager.ui.expressive.LocalCornerRoundness
import com.filo.filemanager.ui.expressive.LocalExpressiveColors
import com.filo.filemanager.ui.expressive.LocalIconShapeType
import com.filo.filemanager.ui.expressive.LocalListDensity
import com.filo.filemanager.ui.expressive.LocalReducedMotion
import com.filo.filemanager.ui.expressive.LocalShowFileExtensions
import com.filo.filemanager.ui.expressive.LocalShowNavLabels
import com.filo.filemanager.ui.expressive.MonochromeAmoledExpressiveColorScheme
import com.filo.filemanager.ui.expressive.MonochromeLightExpressiveColorScheme
import com.filo.filemanager.ui.expressive.computeReducedMotion

// Fixed light palette
val LightBackground = Color(0xFFFCF8FA)
val LightSurface = Color(0xFFF3EEF2)
val LightBorder = Color(0xFF231D20).copy(alpha = 0.09f)
val LightTextPrimary = Color(0xFF231D20)
val LightTextSecondary = Color(0xFF6B6066)

// Orion Dusk dark palette
val DarkBackground = Color(0xFF191517)
val DarkSurface = Color(0xFF231E20)
val DarkSurface2 = Color(0xFF2B2527)
val DarkBorder = Color(0xFFFFFFFF).copy(alpha = 0.08f)
val DarkTextPrimary = Color(0xFFF3ECEB)
val DarkTextSecondary = Color(0xFFB5A9A7)

val AmberPrimary = Color(0xFFB85A2C)
val AmberPrimaryContainer = Color(0xFFF3E3D2)
val AmberOnPrimary = Color(0xFFFFF5EE)

// Folder category tints
val FolderGreen = Color(0xFF3B6D11) to Color(0xFFEAF3DE)
val FolderBlue = Color(0xFF185FA5) to Color(0xFFE6F1FB)
val FolderTeal = Color(0xFF0F6E56) to Color(0xFFE1F5EE)
val FolderCoral = Color(0xFF993C1D) to Color(0xFFFAECE7)
val FolderPink = Color(0xFF993556) to Color(0xFFFBEAF0)
val FolderViolet = Color(0xFF6B4BA3) to Color(0xFFEFE6FB)

fun hsl(h: Float, s: Float, l: Float): Color {
    val wrappedHue = ((h % 360f) + 360f) % 360f
    return Color(ColorUtils.HSLToColor(floatArrayOf(wrappedHue, s / 100f, l / 100f)))
}

/**
 * Orion Store Dusk treatment for dynamic dark color schemes: gently lifts dark
 * surfaces toward onSurface so Dusk stays a refined warm charcoal-slate rather than flat black.
 */
private fun ColorScheme.asOrionDusk(): ColorScheme {
    fun lift(c: Color, k: Float) = lerp(c, onSurface, k)
    return copy(
        background = lift(surface, 0.06f),
        surface = lift(surface, 0.06f),
        surfaceDim = lift(surface, 0.06f),
        surfaceContainerLowest = lift(surfaceContainerLowest, 0.04f),
        surfaceContainerLow = lift(surfaceContainerLow, 0.07f),
        surfaceContainer = lift(surfaceContainer, 0.08f),
        surfaceContainerHigh = lift(surfaceContainerHigh, 0.09f),
        surfaceContainerHighest = lift(surfaceContainerHighest, 0.10f),
        surfaceVariant = lift(surfaceVariant, 0.10f),
        surfaceBright = lift(surfaceBright, 0.10f)
    )
}

private fun ColorScheme.asOrionAmoled(): ColorScheme {
    return copy(
        background = Color.Black,
        surface = Color.Black,
        surfaceDim = Color.Black,
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = lerp(Color.Black, surfaceContainerLow, 0.55f),
        surfaceContainer = lerp(Color.Black, surfaceContainer, 0.55f),
        surfaceContainerHigh = lerp(Color.Black, surfaceContainerHigh, 0.55f),
        surfaceContainerHighest = lerp(Color.Black, surfaceContainerHighest, 0.55f)
    )
}

// ── Skyline & Shared Semantic Tokens ───────────────────────────────────────────
object SkylineColors {

    var Background: Color = Color(0xFF191517)
    var Surface: Color = Color(0xFF231E20)
    var Surface2: Color = Color(0xFF2B2527)
    var Border: Color = Color(0xFFFFFFFF).copy(alpha = 0.08f)

    var Amber: Color = Color(0xFFEAE0DF)
    var AmberDim: Color = Color(0xFF3A3032)
    var ContainerSecondary: Color = Color(0xFF2B2527)
    var ContainerTertiary: Color = Color(0xFF332C2F)
    var Dust: Color = Color(0xFFB5A9A7)
    var Sage: Color = Color(0xFF7FD9C8)
    var Rust: Color = Color(0xFFFF9F88)

    var TextPrimary: Color = Color(0xFFF3ECEB)
    var TextPrimary2: Color = Color(0xFFE5DCDA)
    var TextDim: Color = Color(0xFFB5A9A7)
    var TextDim2: Color = Color(0xFF8A7F7D)

    var AccentGreen: Color = Color(0xFF81C784)
    var AccentBlue: Color = Color(0xFF64B5F6)
    var AccentTeal: Color = Color(0xFF4DB6AC)
    var AccentPrimary: Color = Color(0xFFEAE0DF)
    var AccentRed: Color = Color(0xFFE57373)
    var AccentPink: Color = Color(0xFFF06292)
    var AccentViolet: Color = Color(0xFFBA68C8)

    fun updateColors(
        isDark: Boolean,
        dynamicColor: Boolean,
        customHue: Float,
        lightnessOffset: Float,
        invertText: Boolean,
        context: android.content.Context,
        isAmoled: Boolean = false,
        isMonochrome: Boolean = false,
        isCrispLight: Boolean = false
    ) {
        if (isMonochrome) {
            if (isDark) {
                Background = Color(0xFF000000)
                Surface2 = Color(0xFF141414)
                Surface = Color(0xFF0A0A0A)
                Border = Color(0xFFFFFFFF).copy(alpha = 0.14f)
                Amber = Color(0xFFFFFFFF)
                AmberDim = Color(0xFF242424)
                ContainerSecondary = Color(0xFF121212)
                ContainerTertiary = Color(0xFF1D1D1D)
                Dust = Color(0xFFD4D4D4)
                Sage = Color(0xFFE8E8E8)
                Rust = Color(0xFFA8A8A8)
                AccentGreen = Color(0xFFFFFFFF)
                AccentBlue = Color(0xFFE0E0E0)
                AccentTeal = Color(0xFFCCCCCC)
                AccentPrimary = Color(0xFFFFFFFF)
                AccentRed = Color(0xFFB8B8B8)
                AccentPink = Color(0xFFD8D8D8)
                AccentViolet = Color(0xFFE8E8E8)
                TextPrimary = if (invertText) Color.Black else Color(0xFFFFFFFF)
                TextPrimary2 = if (invertText) Color(0xFF222222) else Color(0xFFE0E0E0)
                TextDim = if (invertText) Color(0xFF444444) else Color(0xFF8E8E8E)
                TextDim2 = if (invertText) Color(0xFF666666) else Color(0xFF6E6E6E)
            } else {
                Background = Color(0xFFFFFFFF)
                Surface = Color(0xFFF5F5F5)
                Surface2 = Color(0xFFECECEC)
                Border = Color(0xFF000000).copy(alpha = 0.12f)
                Amber = Color(0xFF000000)
                AmberDim = Color(0xFFE0E0E0)
                ContainerSecondary = Color(0xFFE8E8E8)
                ContainerTertiary = Color(0xFFDCDCDC)
                Dust = Color(0xFF555555)
                Sage = Color(0xFF222222)
                Rust = Color(0xFF666666)
                AccentGreen = Color(0xFF000000)
                AccentBlue = Color(0xFF222222)
                AccentTeal = Color(0xFF444444)
                AccentPrimary = Color(0xFF000000)
                AccentRed = Color(0xFF555555)
                AccentPink = Color(0xFF333333)
                AccentViolet = Color(0xFF111111)
                TextPrimary = if (invertText) Color.White else Color(0xFF000000)
                TextPrimary2 = if (invertText) Color(0xFFEEEEEE) else Color(0xFF111111)
                TextDim = if (invertText) Color(0xFFCCCCCC) else Color(0xFF666666)
                TextDim2 = if (invertText) Color(0xFFAAAAAA) else Color(0xFF888888)
            }
            return
        }

        val isDynamic = dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        val dynamicScheme = if (isDynamic) {
            try {
                if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } catch (_: Exception) {
                null
            }
        } else null

        val effectiveHue = if (dynamicScheme != null) {
            val hsv = FloatArray(3)
            android.graphics.Color.colorToHSV(dynamicScheme.primary.toArgb(), hsv)
            hsv[0]
        } else {
            customHue
        }
        val isCocoa = !isDynamic && kotlin.math.abs(customHue - 14f) < 4f

        if (isDark) {
            if (isCocoa) {
                if (isAmoled) {
                    Background = Color(0xFF000000)
                    Surface = Color(0xFF0D0C0D)
                    Surface2 = Color(0xFF151315)
                    Border = Color(0xFFFFFFFF).copy(alpha = 0.09f)
                } else {
                    Background = ExpressiveTokens.DarkBg
                    Surface = ExpressiveTokens.DarkContainer
                    Surface2 = ExpressiveTokens.DarkCard
                    Border = Color(0xFFFFFFFF).copy(alpha = 0.08f)
                }
                Amber = ExpressiveTokens.DarkAccent
                AmberDim = if (isAmoled) Color(0xFF1D1A1D) else Color(0xFF3D3234)
                ContainerSecondary = if (isAmoled) Color(0xFF151315) else ExpressiveTokens.DarkCard
                ContainerTertiary = if (isAmoled) Color(0xFF1D1A1D) else ExpressiveTokens.DarkInsetCard
                Dust = ExpressiveTokens.DarkMuted
                Sage = Color(0xFF7FD9C8)
                Rust = Color(0xFFFF9F88)
                AccentGreen = Color(0xFFB6DB9C)
                AccentBlue = Color(0xFF9FCBF5)
                AccentTeal = Color(0xFF7FD9C8)
                AccentPrimary = Amber
                AccentRed = Color(0xFFF5A9C3)
                AccentPink = Color(0xFFF5A9C3)
                AccentViolet = Color(0xFFB892F2)
            } else {
                if (isAmoled) {
                    Background = Color(0xFF000000)
                    Surface = Color(0xFF0C0C0E)
                    Surface2 = Color(0xFF161518)
                    Border = hsl(effectiveHue, 16f, 88f).copy(alpha = 0.09f)
                } else {
                    // Orion Dusk refined neutral-tinted charcoal surfaces
                    Background = hsl(effectiveHue, 10f, (10f + lightnessOffset * 0.5f).coerceIn(6f, 18f))
                    Surface = hsl(effectiveHue, 12f, (14f + lightnessOffset * 0.6f).coerceIn(9f, 24f))
                    Surface2 = hsl(effectiveHue, 13f, (18f + lightnessOffset * 0.7f).coerceIn(12f, 30f))
                    Border = hsl(effectiveHue, 18f, 90f).copy(alpha = 0.08f)
                }
                Amber = dynamicScheme?.primary ?: hsl(effectiveHue, 74f, (80f + lightnessOffset * 0.5f).coerceIn(55f, 92f))
                AmberDim = dynamicScheme?.primaryContainer ?: (if (isAmoled) Color(0xFF1C1A1E) else hsl(effectiveHue, 24f, 24f))
                ContainerSecondary = if (isAmoled) Color(0xFF141316) else hsl(effectiveHue, 14f, 20f)
                ContainerTertiary = if (isAmoled) Color(0xFF1D1C20) else hsl(effectiveHue, 14f, 24f)
                Dust = hsl(effectiveHue, 12f, 70f)
                Sage = hsl(effectiveHue + 90f, 45f, 75f)
                Rust = hsl(effectiveHue + 180f, 45f, 75f)
                AccentGreen = hsl(145f, 55f, 72f)
                AccentBlue = hsl(212f, 75f, 74f)
                AccentTeal = hsl(173f, 61f, 72f)
                AccentPrimary = Amber
                AccentRed = hsl(4f, 75f, 74f)
                AccentPink = hsl(339f, 75f, 76f)
                AccentViolet = hsl(263f, 74f, 76f)
            }
        } else {
            if (isCocoa) {
                Background = if (isCrispLight) Color(0xFFFFFFFF) else ExpressiveTokens.LightBg
                Surface = if (isCrispLight) Color(0xFFF4F5F8) else ExpressiveTokens.LightContainer
                Surface2 = if (isCrispLight) Color(0xFFEAECEF) else ExpressiveTokens.LightCard
                Border = (if (isCrispLight) Color(0xFF1A1B1E) else ExpressiveTokens.LightLine).copy(alpha = ExpressiveTokens.LightLineAlpha)
                Amber = ExpressiveTokens.LightAccent
                AmberDim = Color(0xFFF3E2D8)
                ContainerSecondary = if (isCrispLight) Color(0xFFEAECEF) else ExpressiveTokens.LightCard
                ContainerTertiary = if (isCrispLight) Color(0xFFDFE2E7) else ExpressiveTokens.LightInsetCard
                Dust = if (isCrispLight) Color(0xFF5C616B) else ExpressiveTokens.LightMuted
                Sage = Color(0xFF0F6E56)
                Rust = Color(0xFF993C1D)
                AccentGreen = Color(0xFF2E7D32)
                AccentBlue = Color(0xFF1D62C6)
                AccentTeal = Color(0xFF0D7D6D)
                AccentPrimary = Amber
                AccentRed = Color(0xFFC62828)
                AccentPink = Color(0xFFAD1457)
                AccentViolet = Color(0xFF6B4BA3)
            } else {
                Background = dynamicScheme?.background ?: (if (isCrispLight) Color(0xFFFFFFFF) else hsl(effectiveHue, 18f, (98f + lightnessOffset * 0.2f).coerceIn(92f, 99f)))
                Surface = dynamicScheme?.surfaceContainer ?: (if (isCrispLight) Color(0xFFF4F5F8) else hsl(effectiveHue, 16f, (94f + lightnessOffset * 0.4f).coerceIn(84f, 97f)))
                Surface2 = dynamicScheme?.surfaceContainerHigh ?: (if (isCrispLight) Color(0xFFEAECEF) else hsl(effectiveHue, 16f, (90f + lightnessOffset * 0.5f).coerceIn(78f, 94f)))
                Border = hsl(effectiveHue, 18f, 20f).copy(alpha = 0.09f)
                Amber = dynamicScheme?.primary ?: hsl(effectiveHue, 70f, (46f + lightnessOffset * 0.5f).coerceIn(28f, 65f))
                AmberDim = dynamicScheme?.primaryContainer ?: hsl(effectiveHue, 26f, 88f)
                ContainerSecondary = hsl(effectiveHue, 18f, 87f)
                ContainerTertiary = hsl(effectiveHue, 18f, 82f)
                Dust = hsl(effectiveHue, 15f, 40f)
                Sage = hsl(effectiveHue + 90f, 45f, 45f)
                Rust = hsl(effectiveHue + 180f, 45f, 48f)
                AccentGreen = hsl(145f, 55f, 38f)
                AccentBlue = hsl(212f, 75f, 45f)
                AccentTeal = hsl(173f, 61f, 38f)
                AccentPrimary = Amber
                AccentRed = hsl(4f, 70f, 48f)
                AccentPink = hsl(339f, 70f, 48f)
                AccentViolet = hsl(263f, 70f, 48f)
            }
        }

        if (invertText) {
            TextPrimary = if (isDark) Color.Black else Color.White
            TextPrimary2 = if (isDark) Color(0xFF222222) else Color(0xFFEEEEEE)
            TextDim = if (isDark) Color(0xFF444444) else Color(0xFFCCCCCC)
            TextDim2 = if (isDark) Color(0xFF666666) else Color(0xFFAAAAAA)
        } else {
            if (isDark) {
                TextPrimary = dynamicScheme?.onSurface ?: (if (isCocoa) ExpressiveTokens.DarkText else hsl(effectiveHue, 14f, 93f))
                TextPrimary2 = TextPrimary
                TextDim = dynamicScheme?.onSurfaceVariant ?: (if (isCocoa) ExpressiveTokens.DarkMuted else hsl(effectiveHue, 10f, 70f))
                TextDim2 = TextDim
            } else {
                TextPrimary = dynamicScheme?.onSurface ?: (if (isCocoa) ExpressiveTokens.LightText else hsl(effectiveHue, 20f, 14f))
                TextPrimary2 = TextPrimary
                TextDim = dynamicScheme?.onSurfaceVariant ?: (if (isCocoa) ExpressiveTokens.LightMuted else hsl(effectiveHue, 14f, 40f))
                TextDim2 = TextDim
            }
        }
    }
}

fun fileTypeTone(type: String): Color = when {
    type == "folder" -> SkylineColors.Dust
    type == "audio" -> SkylineColors.Amber
    type in listOf("image", "video") -> SkylineColors.Sage
    type in listOf("apk", "system") -> SkylineColors.AmberDim
    else -> SkylineColors.Dust
}

fun fileTypeCode(type: String): String = when (type) {
    "folder" -> "DIR"
    "image" -> "IMG"
    "video" -> "VID"
    "audio" -> "AUD"
    "pdf" -> "PDF"
    "doc", "docx" -> "DOC"
    "txt", "md" -> "TXT"
    "json" -> "JSON"
    "zip", "rar", "7z" -> "ARC"
    "apk" -> "APK"
    else -> "SYS"
}

@Composable
fun SiftTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    darkSurfaceStyle: DarkSurfaceStyle = DarkSurfaceStyle.STANDARD,
    lightSurfaceStyle: LightSurfaceStyle = LightSurfaceStyle.WARM,
    isMonochrome: Boolean = false,
    dynamicColor: Boolean = true,
    customHue: Float = 262f,
    lightnessOffset: Float = 0f,
    fontStyle: String = "System",
    textDecorations: Set<String> = emptySet(),
    mainTextScale: Float = 1.0f,
    subTextScale: Float = 1.0f,
    invertText: Boolean = false,
    cornerRoundness: Float = 0.5f,
    iconShape: com.filo.filemanager.IconShapeType = com.filo.filemanager.IconShapeType.COOKIE,
    cardSurfaceStyle: CardSurfaceStyle = CardSurfaceStyle.OUTLINED,
    backgroundStyle: BackgroundStyle = BackgroundStyle.FILO_RINGS,
    listDensity: ListDensity = ListDensity.DEFAULT,
    showNavLabels: Boolean = true,
    showFileExtensions: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val isAmoled = darkTheme && darkSurfaceStyle == DarkSurfaceStyle.AMOLED
    val isCrispLight = !darkTheme && lightSurfaceStyle == LightSurfaceStyle.CRISP
    val isDynamic = !isMonochrome && dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val dynamicScheme = remember(isDynamic, darkTheme, isAmoled, isCrispLight, context) {
        if (isDynamic) {
            runCatching {
                val base = if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
                when {
                    darkTheme && isAmoled -> base.asOrionAmoled()
                    darkTheme -> base.asOrionDusk()
                    isCrispLight -> base.copy(
                        background = Color(0xFFFFFFFF),
                        surface = Color(0xFFFFFFFF),
                        surfaceContainerLowest = Color(0xFFFFFFFF),
                        surfaceContainerLow = Color(0xFFF7F8FA),
                        surfaceContainer = Color(0xFFF2F4F7),
                        surfaceContainerHigh = Color(0xFFE8ECF1),
                        surfaceContainerHighest = Color(0xFFDDE2E8)
                    )
                    else -> base
                }
            }.getOrNull()
        } else null
    }

    val effectiveHue = if (dynamicScheme != null) {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(dynamicScheme.primary.toArgb(), hsv)
        hsv[0]
    } else {
        customHue
    }
    val isCocoa = !isDynamic && kotlin.math.abs(customHue - 14f) < 4f

    ExpressiveTokens.isMonochrome = isMonochrome
    ExpressiveTokens.isMonochromeDark = darkTheme

    SkylineColors.updateColors(darkTheme, dynamicColor, customHue, lightnessOffset, invertText, context, isAmoled, isMonochrome, isCrispLight)

    val colorScheme: ColorScheme = when {
        isMonochrome && darkTheme -> darkColorScheme(
            primary = Color(0xFFFFFFFF),
            onPrimary = Color(0xFF000000),
            primaryContainer = Color(0xFF242424),
            onPrimaryContainer = Color(0xFFFFFFFF),
            secondary = Color(0xFFD4D4D4),
            onSecondary = Color(0xFF000000),
            secondaryContainer = Color(0xFF1A1A1A),
            onSecondaryContainer = Color(0xFFFFFFFF),
            tertiary = Color(0xFFE8E8E8),
            onTertiary = Color(0xFF000000),
            tertiaryContainer = Color(0xFF202020),
            onTertiaryContainer = Color(0xFFFFFFFF),
            error = Color(0xFFAAAAAA),
            onError = Color(0xFF000000),
            errorContainer = Color(0xFF2B2B2B),
            onErrorContainer = Color(0xFFFFFFFF),
            background = Color(0xFF000000),
            onBackground = Color(0xFFFFFFFF),
            surface = Color(0xFF000000),
            onSurface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFF1A1A1A),
            onSurfaceVariant = Color(0xFF8E8E8E),
            surfaceContainerLowest = Color(0xFF000000),
            surfaceContainerLow = Color(0xFF0A0A0A),
            surfaceContainer = Color(0xFF121212),
            surfaceContainerHigh = Color(0xFF1C1C1C),
            surfaceContainerHighest = Color(0xFF242424),
            outline = Color(0xFFFFFFFF).copy(alpha = 0.14f),
            outlineVariant = Color(0xFF2C2C2C),
            inverseSurface = Color(0xFFFFFFFF),
            inverseOnSurface = Color(0xFF000000),
            inversePrimary = Color(0xFFB0B0B0),
            scrim = Color(0xCC000000)
        )
        isMonochrome && !darkTheme -> lightColorScheme(
            primary = Color(0xFF000000),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFE8E8E8),
            onPrimaryContainer = Color(0xFF000000),
            secondaryContainer = Color(0xFFE0E0E0),
            onSecondaryContainer = Color(0xFF000000),
            tertiaryContainer = Color(0xFFD8D8D8),
            onTertiaryContainer = Color(0xFF000000),
            background = Color(0xFFFFFFFF),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF000000),
            onSurfaceVariant = Color(0xFF555555),
            outline = Color(0xFF000000).copy(alpha = 0.14f),
            outlineVariant = Color(0xFFD0D0D0),
            surfaceVariant = Color(0xFFECECEC),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFF7F7F7),
            surfaceContainer = Color(0xFFF0F0F0),
            surfaceContainerHigh = Color(0xFFE6E6E6),
            surfaceContainerHighest = Color(0xFFDCDCDC)
        )
        dynamicScheme != null -> {
            if (!invertText) dynamicScheme
            else dynamicScheme.copy(
                onBackground = SkylineColors.TextPrimary,
                onSurface = SkylineColors.TextPrimary,
                onSurfaceVariant = SkylineColors.TextDim
            )
        }
        darkTheme -> {
            val duskBase = if (isAmoled) Color.Black else SkylineColors.Background
            val duskLow = if (isAmoled) Color(0xFF0D0C0D) else SkylineColors.Surface
            val duskDefault = if (isAmoled) Color(0xFF151315) else SkylineColors.Surface2
            val duskHigh = if (isAmoled) Color(0xFF1D1A1D) else SkylineColors.ContainerTertiary
            val duskHighest = if (isAmoled) Color(0xFF252125) else lerp(SkylineColors.ContainerTertiary, Color.White, 0.05f)
            darkColorScheme(
                primary = SkylineColors.Amber,
                onPrimary = Color(0xFF1F1616),
                primaryContainer = SkylineColors.AmberDim,
                onPrimaryContainer = SkylineColors.TextPrimary,
                secondary = SkylineColors.Dust,
                onSecondary = Color(0xFF1F1616),
                secondaryContainer = duskHigh,
                onSecondaryContainer = SkylineColors.TextPrimary,
                tertiary = SkylineColors.Sage,
                onTertiary = Color(0xFF102420),
                tertiaryContainer = Color(0xFF253A36),
                onTertiaryContainer = Color(0xFFCFF6EE),
                error = Color(0xFFF97386),
                onError = Color(0xFF490013),
                errorContainer = Color(0xFF6B1A2A),
                onErrorContainer = Color(0xFFFFB4BE),
                background = duskBase,
                onBackground = SkylineColors.TextPrimary,
                surface = duskBase,
                onSurface = SkylineColors.TextPrimary,
                surfaceVariant = duskHighest,
                onSurfaceVariant = SkylineColors.TextDim,
                surfaceContainerLowest = if (isAmoled) Color.Black else lerp(duskBase, Color.Black, 0.25f),
                surfaceContainerLow = duskLow,
                surfaceContainer = duskDefault,
                surfaceContainerHigh = duskHigh,
                surfaceContainerHighest = duskHighest,
                outline = SkylineColors.Border,
                outlineVariant = lerp(duskHigh, SkylineColors.TextDim, 0.16f),
                inverseSurface = SkylineColors.TextPrimary,
                inverseOnSurface = Color(0xFF1C1718),
                inversePrimary = SkylineColors.AmberDim,
                scrim = Color(0xCC000000)
            )
        }
        else -> {
            val lightBg = SkylineColors.Background
            val lightLow = lerp(lightBg, SkylineColors.Surface, 0.45f)
            val lightDefault = SkylineColors.Surface
            val lightHigh = SkylineColors.Surface2
            val lightHighest = lerp(SkylineColors.Surface2, Color.Black, 0.04f)
            lightColorScheme(
                primary = SkylineColors.Amber,
                onPrimary = Color.White,
                primaryContainer = SkylineColors.AmberDim,
                onPrimaryContainer = SkylineColors.TextPrimary,
                secondary = SkylineColors.Dust,
                onSecondary = Color.White,
                secondaryContainer = lightHigh,
                onSecondaryContainer = SkylineColors.TextPrimary,
                tertiary = SkylineColors.Sage,
                onTertiary = Color.White,
                tertiaryContainer = Color(0xFFD8F3EC),
                onTertiaryContainer = Color(0xFF0A3A30),
                error = Color(0xFFBA1A1A),
                onError = Color.White,
                errorContainer = Color(0xFFFFDAD6),
                onErrorContainer = Color(0xFF410002),
                background = lightBg,
                onBackground = SkylineColors.TextPrimary,
                surface = lightBg,
                onSurface = SkylineColors.TextPrimary,
                onSurfaceVariant = SkylineColors.TextDim,
                outline = SkylineColors.Border,
                outlineVariant = lerp(lightHigh, SkylineColors.TextDim, 0.22f),
                surfaceVariant = lightHighest,
                surfaceContainerLowest = Color.White,
                surfaceContainerLow = lightLow,
                surfaceContainer = lightDefault,
                surfaceContainerHigh = lightHigh,
                surfaceContainerHighest = lightHighest
            )
        }
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            window.statusBarColor = Color.Transparent.toArgb()
            window.navigationBarColor = Color.Transparent.toArgb()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.isNavigationBarContrastEnforced = false
                window.isStatusBarContrastEnforced = false
            }
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
            WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !darkTheme
        }
    }

    val customTypography = remember(fontStyle, textDecorations, mainTextScale, subTextScale) {
        getSkylineTypography(fontStyle, textDecorations, mainTextScale, subTextScale)
    }

    val expressiveColors = remember(
        isMonochrome, darkTheme, isAmoled, isCrispLight, isCocoa, effectiveHue, lightnessOffset, invertText, colorScheme
    ) {
        if (isMonochrome) {
            if (darkTheme) {
                MonochromeAmoledExpressiveColorScheme.copy(
                    text = if (invertText) Color.Black else Color.White,
                    muted = if (invertText) Color(0xFF444444) else Color(0xFF8E8E8E)
                )
            } else {
                MonochromeLightExpressiveColorScheme.copy(
                    text = if (invertText) Color.White else Color.Black,
                    muted = if (invertText) Color(0xFFCCCCCC) else Color(0xFF666666)
                )
            }
        } else if (dynamicScheme != null) {
            val accentCol = if (darkTheme) lerp(dynamicScheme.primary, Color.White, 0.35f) else dynamicScheme.primary
            val inkCol = if (darkTheme) dynamicScheme.onPrimary else dynamicScheme.onPrimary
            ExpressiveColorScheme(
                bg = colorScheme.background,
                container = colorScheme.surfaceContainerLow,
                card = colorScheme.surfaceContainer,
                insetCard = colorScheme.surfaceContainerHigh,
                accent = accentCol,
                ink = inkCol,
                sand = hsl(effectiveHue + 25f, 68f, if (darkTheme) 76f else 36f),
                text = if (invertText) (if (darkTheme) Color.Black else Color.White) else colorScheme.onSurface,
                muted = if (invertText) (if (darkTheme) Color(0xFF444444) else Color(0xFFCCCCCC)) else colorScheme.onSurfaceVariant,
                line = if (darkTheme) Color.White else colorScheme.onSurface,
                lineAlpha = if (darkTheme) 0.08f else 0.09f,
                shadow = Color(0x47000000),
                glow = colorScheme.primary.copy(alpha = 0.25f),
                isAmoled = isAmoled,
                isDark = darkTheme,
                surfaceLowest = colorScheme.surfaceContainerLowest,
                surfaceLow = colorScheme.surfaceContainerLow,
                surfaceHigh = colorScheme.surfaceContainerHigh,
                surfaceHighest = colorScheme.surfaceContainerHighest
            )
        } else if (darkTheme) {
            if (isAmoled) {
                if (isCocoa) {
                    AmoledExpressiveColorScheme.copy(
                        text = if (invertText) Color.Black else ExpressiveTokens.DarkText,
                        muted = if (invertText) Color(0xFF444444) else ExpressiveTokens.DarkMuted
                    )
                } else {
                    AmoledExpressiveColorScheme.copy(
                        accent = hsl(effectiveHue, 74f, (80f + lightnessOffset * 0.5f).coerceIn(55f, 92f)),
                        ink = hsl(effectiveHue, 35f, 14f),
                        sand = hsl(effectiveHue + 25f, 70f, 76f),
                        text = if (invertText) Color.Black else hsl(effectiveHue, 14f, 94f),
                        muted = if (invertText) Color(0xFF444444) else hsl(effectiveHue, 12f, 70f),
                        line = Color.White,
                        lineAlpha = 0.09f,
                        shadow = Color(0x99000000),
                        glow = hsl(effectiveHue, 24f, 34f).copy(alpha = 0.45f)
                    )
                }
            } else if (isCocoa) {
                DarkExpressiveColorScheme.copy(
                    text = if (invertText) Color.Black else ExpressiveTokens.DarkText,
                    muted = if (invertText) Color(0xFF444444) else ExpressiveTokens.DarkMuted
                )
            } else {
                ExpressiveColorScheme(
                    bg = colorScheme.background,
                    container = colorScheme.surfaceContainerLow,
                    card = colorScheme.surfaceContainer,
                    insetCard = colorScheme.surfaceContainerHigh,
                    accent = hsl(effectiveHue, 74f, (80f + lightnessOffset * 0.5f).coerceIn(55f, 92f)),
                    ink = hsl(effectiveHue, 35f, 14f),
                    sand = hsl(effectiveHue + 25f, 70f, 76f),
                    text = if (invertText) Color.Black else colorScheme.onSurface,
                    muted = if (invertText) Color(0xFF444444) else colorScheme.onSurfaceVariant,
                    line = Color.White,
                    lineAlpha = 0.08f,
                    shadow = Color(0x47000000),
                    glow = hsl(effectiveHue, 20f, 32f),
                    isAmoled = false,
                    isDark = true,
                    surfaceLowest = colorScheme.surfaceContainerLowest,
                    surfaceLow = colorScheme.surfaceContainerLow,
                    surfaceHigh = colorScheme.surfaceContainerHigh,
                    surfaceHighest = colorScheme.surfaceContainerHighest
                )
            }
        } else {
            if (isCocoa) {
                val baseLight = if (isCrispLight) CrispLightExpressiveColorScheme else LightExpressiveColorScheme
                baseLight.copy(
                    text = if (invertText) Color.White else baseLight.text,
                    muted = if (invertText) Color(0xFFCCCCCC) else baseLight.muted
                )
            } else {
                ExpressiveColorScheme(
                    bg = colorScheme.background,
                    container = colorScheme.surfaceContainer,
                    card = colorScheme.surfaceContainerHigh,
                    insetCard = colorScheme.surfaceContainerHighest,
                    accent = hsl(effectiveHue, 70f, (46f + lightnessOffset * 0.5f).coerceIn(28f, 66f)),
                    ink = Color.White,
                    sand = hsl(effectiveHue + 25f, 65f, 35f),
                    text = if (invertText) Color.White else colorScheme.onSurface,
                    muted = if (invertText) Color(0xFFCCCCCC) else colorScheme.onSurfaceVariant,
                    line = colorScheme.onSurface,
                    lineAlpha = 0.08f,
                    shadow = hsl(effectiveHue, 30f, 22f).copy(alpha = 0.16f),
                    glow = hsl(effectiveHue, 40f, 80f).copy(alpha = 0.35f),
                    isAmoled = false,
                    isDark = false,
                    surfaceLowest = colorScheme.surfaceContainerLowest,
                    surfaceLow = colorScheme.surfaceContainerLow,
                    surfaceHigh = colorScheme.surfaceContainerHigh,
                    surfaceHighest = colorScheme.surfaceContainerHighest
                )
            }
        }
    }

    val adjustedExpressiveColors = remember(expressiveColors, cardSurfaceStyle) {
        val alpha = when (cardSurfaceStyle) {
            CardSurfaceStyle.OUTLINED -> expressiveColors.lineAlpha
            CardSurfaceStyle.ELEVATED -> (expressiveColors.lineAlpha * 2.1f).coerceAtLeast(0.16f).coerceAtMost(0.28f)
            CardSurfaceStyle.MINIMAL -> 0f
        }
        expressiveColors.copy(lineAlpha = alpha)
    }

    val currentAppFont = remember(fontStyle) { getFontFamilyForStyle(fontStyle) }
    val reducedMotion = remember(context) { computeReducedMotion(context) }

    CompositionLocalProvider(
        LocalExpressiveColors provides adjustedExpressiveColors,
        LocalCornerRoundness provides cornerRoundness,
        LocalIconShapeType provides iconShape,
        LocalAppFont provides currentAppFont,
        LocalReducedMotion provides reducedMotion,
        LocalBackgroundStyle provides backgroundStyle,
        LocalListDensity provides listDensity,
        LocalShowNavLabels provides showNavLabels,
        LocalShowFileExtensions provides showFileExtensions
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = customTypography,
            content = content
        )
    }
}
