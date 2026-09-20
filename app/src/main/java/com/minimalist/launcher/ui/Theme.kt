package com.minimalist.launcher.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.LocalTextStyle
import com.minimalist.launcher.R

val AmoledBlack = Color(0xFF000000)
val AmoledWhite = Color(0xFFFFFFFF)
val AmoledWhiteHigh = Color(0xFFFFFFFF)
val AmoledWhiteBalanced = Color(0xFFCCCCCC)
val AmoledWhiteCalm = Color(0xFFAAAAAA)

val AmoledMuted = Color(0xFF8A8A8A)
val AmoledDim = Color(0xFF9A9A9A)
val Hairline = Color(0xFF1E1E1E)
val DialogSurface = Color(0xFF0F0F0F)
val MonoFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

data class ContrastPalette(
    val primary: Color,
    val secondary: Color,
    val tertiary: Color
)

val LocalContrastPalette = androidx.compose.runtime.compositionLocalOf {
    ContrastPalette(AmoledWhiteHigh, AmoledMuted, AmoledDim)
}

@Composable
fun contrastColors(): ContrastPalette = LocalContrastPalette.current

val AppFontFamily = FontFamily(
    Font(R.font.inter_light, FontWeight.Thin),
    Font(R.font.inter_light, FontWeight.Light),
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_medium, FontWeight.SemiBold),
    Font(R.font.inter_medium, FontWeight.Bold),
    Font(R.font.inter_medium, FontWeight.ExtraBold),
    Font(R.font.inter_medium, FontWeight.Black)
)

@Composable
fun LauncherTheme(
    contrastLevel: Int = 0,
    content: @Composable () -> Unit
) {
    val primaryText = when (contrastLevel) {
        1 -> AmoledWhiteBalanced
        2 -> AmoledWhiteCalm
        else -> AmoledWhiteHigh
    }
    // Secondary stays >= 4.5:1 on black for body text in all modes.
    // Tertiary is 0xFF9A9A9A minimum so 11-13sp meta labels still pass AA.
    val secondaryText = when (contrastLevel) {
        1 -> Color(0xFFB3B3B3)
        2 -> Color(0xFF9A9A9A)
        else -> Color(0xFFD4D4D4)
    }
    val tertiaryText = AmoledDim
    val palette = ContrastPalette(primaryText, secondaryText, tertiaryText)
    val base = Typography()
    val appTypography = Typography(
        displayLarge = base.displayLarge.copy(fontFamily = AppFontFamily),
        displayMedium = base.displayMedium.copy(fontFamily = AppFontFamily),
        displaySmall = base.displaySmall.copy(fontFamily = AppFontFamily),
        headlineLarge = base.headlineLarge.copy(fontFamily = AppFontFamily),
        headlineMedium = base.headlineMedium.copy(fontFamily = AppFontFamily),
        headlineSmall = base.headlineSmall.copy(fontFamily = AppFontFamily),
        titleLarge = base.titleLarge.copy(fontFamily = AppFontFamily),
        titleMedium = base.titleMedium.copy(fontFamily = AppFontFamily),
        titleSmall = base.titleSmall.copy(fontFamily = AppFontFamily),
        bodyLarge = base.bodyLarge.copy(fontFamily = AppFontFamily),
        bodyMedium = base.bodyMedium.copy(fontFamily = AppFontFamily),
        bodySmall = base.bodySmall.copy(fontFamily = AppFontFamily),
        labelLarge = base.labelLarge.copy(fontFamily = AppFontFamily),
        labelMedium = base.labelMedium.copy(fontFamily = AppFontFamily),
        labelSmall = base.labelSmall.copy(fontFamily = AppFontFamily)
    )
    MaterialTheme(
        colorScheme = darkColorScheme(
            background = AmoledBlack,
            surface = AmoledBlack,
            onBackground = primaryText,
            onSurface = primaryText,
            primary = primaryText,
            surfaceVariant = Color(0xFF111111),
            surfaceContainer = Color(0xFF0A0A0A),
            surfaceContainerHigh = Color(0xFF111111),
            surfaceContainerHighest = Color(0xFF141414),
            outline = Hairline,
            outlineVariant = Hairline,
            onSurfaceVariant = secondaryText,
            secondaryContainer = Color(0xFF1A1A1A)
        ),
        typography = appTypography,
        content = {
            CompositionLocalProvider(
                LocalTextStyle provides LocalTextStyle.current.copy(fontFamily = AppFontFamily),
                LocalContrastPalette provides palette,
                content = content
            )
        }
    )
}
