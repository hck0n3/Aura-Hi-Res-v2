

package iad1tya.echo.music.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import iad1tya.echo.music.R

/** App-wide typeface (Google Sans Flex) — clean, modern, premium. Replaces the system default. */
val AppFontFamily = FontFamily(Font(R.font.google_sans_flex))

/**
 * Row 1024 (owner 2026-12-09, «la misma tipografía» as BitChord, new design only): Inter, a variable font (SIL OFL 1.1,
 * THIRD-PARTY-NOTICES.md) standing in for BitChord's SF Pro Display, which is Apple's and is not copied. BitChord draws
 * every weight one cut lighter than it asks (W500 draws Regular, W600 Medium, W700 Semibold, W800 Bold); the same shift
 * is made here once, on the `wght` axis, so a FontWeight names the step in the scale, not the cut it draws. Every
 * weight is declared, so nothing is ever synthesised. `opsz` 14 is Inter's text cut, 32 its display cut.
 */
private fun auraInterFamily(opticalSize: Float) = FontFamily(
    listOf(100 to 100, 200 to 200, 300 to 300, 400 to 400, 500 to 400, 600 to 500, 700 to 600, 800 to 700, 900 to 800)
        .map { (asked, drawn) ->
            Font(
                R.font.inter_variable,
                weight = FontWeight(asked),
                variationSettings = FontVariation.Settings(
                    FontVariation.weight(drawn),
                    FontVariation.Setting("opsz", opticalSize),
                ),
            )
        },
)

/** Inter's text cut, for everything under 20 sp. */
val AuraInterText = auraInterFamily(14f)

/** Inter's display cut, for 20 sp and up. */
val AuraInterDisplay = auraInterFamily(32f)





val AppTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 57.sp,
        lineHeight = 64.sp,
        letterSpacing = (-0.25).sp
    ),
    displayMedium = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 45.sp,
        lineHeight = 52.sp,
        letterSpacing = 0.sp
    ),
    displaySmall = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 36.sp,
        lineHeight = 44.sp,
        letterSpacing = 0.sp
    ),
    headlineLarge = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 32.sp,
        lineHeight = 40.sp,
        letterSpacing = 0.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 28.sp,
        lineHeight = 36.sp,
        letterSpacing = 0.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 24.sp,
        lineHeight = 32.sp,
        letterSpacing = 0.sp
    ),
    titleLarge = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Normal, 
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.sp
    ),
    titleMedium = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.15.sp
    ),
    titleSmall = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.5.sp 
    ),
    bodyMedium = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.25.sp
    ),
    bodySmall = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp
    ),
    labelLarge = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp
    ),
    labelMedium = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp
    ),
    labelSmall = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp
    )
)

/**
 * Row 1024: the Material type scale of the new design — BitChord's (its Theme.kt): sizes, weights and letter spacing of
 * the nine styles it sets, line height left to the font as it does. The six it leaves to Material keep [AppTypography]'s
 * values in Inter. Applied by [echomusicTheme] only while the new design is on outside TV / car.
 */
val AuraInterTypography = Typography(
    displayLarge = TextStyle(fontFamily = AuraInterDisplay, fontWeight = FontWeight.W800, fontSize = 34.sp, letterSpacing = (-0.5).sp),
    displayMedium = AppTypography.displayMedium.copy(fontFamily = AuraInterDisplay),
    displaySmall = AppTypography.displaySmall.copy(fontFamily = AuraInterDisplay),
    headlineLarge = TextStyle(fontFamily = AuraInterDisplay, fontWeight = FontWeight.W800, fontSize = 30.sp, letterSpacing = (-0.4).sp),
    headlineMedium = TextStyle(fontFamily = AuraInterDisplay, fontWeight = FontWeight.W700, fontSize = 22.sp, letterSpacing = (-0.25).sp),
    headlineSmall = AppTypography.headlineSmall.copy(fontFamily = AuraInterDisplay),
    titleLarge = TextStyle(fontFamily = AuraInterDisplay, fontWeight = FontWeight.W700, fontSize = 20.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontFamily = AuraInterText, fontWeight = FontWeight.W600, fontSize = 16.sp, letterSpacing = 0.05.sp),
    titleSmall = AppTypography.titleSmall.copy(fontFamily = AuraInterText),
    bodyLarge = TextStyle(fontFamily = AuraInterText, fontWeight = FontWeight.W400, fontSize = 16.sp, letterSpacing = 0.2.sp),
    bodyMedium = TextStyle(fontFamily = AuraInterText, fontWeight = FontWeight.W400, fontSize = 14.sp, letterSpacing = 0.3.sp),
    bodySmall = AppTypography.bodySmall.copy(fontFamily = AuraInterText),
    labelLarge = AppTypography.labelLarge.copy(fontFamily = AuraInterText),
    labelMedium = TextStyle(fontFamily = AuraInterText, fontWeight = FontWeight.W600, fontSize = 12.sp, letterSpacing = 0.25.sp),
    labelSmall = TextStyle(fontFamily = AuraInterText, fontWeight = FontWeight.W600, fontSize = 11.sp, letterSpacing = 0.3.sp),
)
