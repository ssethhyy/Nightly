@file:OptIn(ExperimentalTextApi::class)

package com.nightly.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.nightly.app.R

/**
 * Google Sans Flex with the ROND axis at its maximum, everywhere.
 *
 * Each style gets its own cut of the font: `opsz` follows the text size, so small text stays open and
 * large text gets tighter, while weight and width go up with the importance of the text.
 */
private fun flex(size: Float, line: Float, weight: Int, tracking: Float = 0f, width: Float = 100f): TextStyle {
    val family = FontFamily(
        Font(
            resId = R.font.google_sans_flex,
            weight = FontWeight(weight),
            variationSettings = FontVariation.Settings(
                FontVariation.weight(weight),
                FontVariation.width(width),
                FontVariation.Setting("opsz", size),
                FontVariation.Setting("ROND", 100f),
            ),
        ),
    )
    return TextStyle(
        fontFamily = family,
        fontWeight = FontWeight(weight),
        fontSize = size.sp,
        lineHeight = line.sp,
        letterSpacing = tracking.sp,
    )
}

val NightlyTypography = Typography(
    displayLarge = flex(57f, 62f, 600, -0.5f),
    displayMedium = flex(45f, 50f, 600, -0.25f),
    displaySmall = flex(36f, 42f, 600),
    headlineLarge = flex(32f, 38f, 600),
    headlineMedium = flex(28f, 34f, 600),
    headlineSmall = flex(24f, 30f, 600),
    titleLarge = flex(22f, 28f, 550),
    titleMedium = flex(16f, 22f, 600, 0.1f),
    titleSmall = flex(14f, 20f, 600, 0.1f),
    bodyLarge = flex(16f, 24f, 420, 0.15f),
    bodyMedium = flex(14f, 20f, 420, 0.15f),
    bodySmall = flex(12f, 16f, 440, 0.2f),
    labelLarge = flex(14f, 20f, 600, 0.1f),
    labelMedium = flex(12f, 16f, 600, 0.3f),
    labelSmall = flex(11f, 16f, 600, 0.3f),
    displayLargeEmphasized = flex(57f, 62f, 800, -0.5f, 112f),
    displayMediumEmphasized = flex(45f, 50f, 800, -0.25f, 112f),
    displaySmallEmphasized = flex(36f, 42f, 800, 0f, 110f),
    headlineLargeEmphasized = flex(32f, 38f, 750, 0f, 108f),
    headlineMediumEmphasized = flex(28f, 34f, 750, 0f, 106f),
    headlineSmallEmphasized = flex(24f, 30f, 750, 0f, 104f),
    titleLargeEmphasized = flex(22f, 28f, 700),
    titleMediumEmphasized = flex(16f, 22f, 750, 0.1f),
    titleSmallEmphasized = flex(14f, 20f, 750, 0.1f),
    bodyLargeEmphasized = flex(16f, 24f, 600, 0.15f),
    bodyMediumEmphasized = flex(14f, 20f, 600, 0.15f),
    bodySmallEmphasized = flex(12f, 16f, 600, 0.2f),
    labelLargeEmphasized = flex(14f, 20f, 750, 0.1f),
    labelMediumEmphasized = flex(12f, 16f, 750, 0.3f),
    labelSmallEmphasized = flex(11f, 16f, 750, 0.3f),
)

/** The one number that matters most on a page. */
val HeroScoreStyle = flex(88f, 92f, 850, -2f, 116f)
