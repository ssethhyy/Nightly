package com.nightly.app.ui.theme

import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nightly.app.data.AppSettings
import com.nightly.app.data.ThemeMode
import com.nightly.app.domain.SleepStage
import com.nightly.app.ui.components.HapticUtil

private val NightDark = darkColorScheme(
    primary = Color(0xFFC1C1FF),
    onPrimary = Color(0xFF28296F),
    primaryContainer = Color(0xFF3F4187),
    onPrimaryContainer = Color(0xFFE1DFFF),
    inversePrimary = Color(0xFF5759A1),
    secondary = Color(0xFFC6C4DD),
    onSecondary = Color(0xFF2F2F42),
    secondaryContainer = Color(0xFF454559),
    onSecondaryContainer = Color(0xFFE2E0F9),
    tertiary = Color(0xFFF5C361),
    onTertiary = Color(0xFF412D00),
    tertiaryContainer = Color(0xFF5D4200),
    onTertiaryContainer = Color(0xFFFFDEA6),
    background = Color(0xFF121318),
    onBackground = Color(0xFFE3E1E9),
    surface = Color(0xFF121318),
    onSurface = Color(0xFFE3E1E9),
    surfaceVariant = Color(0xFF46464F),
    onSurfaceVariant = Color(0xFFC7C5D0),
    outline = Color(0xFF918F9A),
    outlineVariant = Color(0xFF46464F),
    inverseSurface = Color(0xFFE3E1E9),
    inverseOnSurface = Color(0xFF303036),
    surfaceDim = Color(0xFF121318),
    surfaceBright = Color(0xFF38393F),
    surfaceContainerLowest = Color(0xFF0D0E13),
    surfaceContainerLow = Color(0xFF1B1B21),
    surfaceContainer = Color(0xFF1F1F25),
    surfaceContainerHigh = Color(0xFF292A2F),
    surfaceContainerHighest = Color(0xFF34343A),
)

private val NightLight = lightColorScheme(
    primary = Color(0xFF5759A1),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE1DFFF),
    onPrimaryContainer = Color(0xFF3F4187),
    inversePrimary = Color(0xFFC1C1FF),
    secondary = Color(0xFF5D5C72),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE2E0F9),
    onSecondaryContainer = Color(0xFF454559),
    tertiary = Color(0xFF7B5800),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDEA6),
    onTertiaryContainer = Color(0xFF5D4200),
    background = Color(0xFFFBF8FF),
    onBackground = Color(0xFF1B1B21),
    surface = Color(0xFFFBF8FF),
    onSurface = Color(0xFF1B1B21),
    surfaceVariant = Color(0xFFE4E1EC),
    onSurfaceVariant = Color(0xFF46464F),
    outline = Color(0xFF777680),
    outlineVariant = Color(0xFFC7C5D0),
    inverseSurface = Color(0xFF303036),
    inverseOnSurface = Color(0xFFF2EFF7),
    surfaceDim = Color(0xFFDBD9E0),
    surfaceBright = Color(0xFFFBF8FF),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF5F2FA),
    surfaceContainer = Color(0xFFF0EDF6),
    surfaceContainerHigh = Color(0xFFEAE7F0),
    surfaceContainerHighest = Color(0xFFE4E1E9),
)

private val NightShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

/** Checked for colour-blind separation. Every use is labelled as well, so colour is never the only cue. */
@Immutable
data class StageColors(val awake: Color, val rem: Color, val light: Color, val deep: Color) {
    operator fun get(stage: SleepStage): Color = when (stage) {
        SleepStage.Awake -> awake
        SleepStage.Rem -> rem
        SleepStage.Light -> light
        SleepStage.Deep -> deep
    }
}

private val StageDark = StageColors(Color(0xFFD07A2C), Color(0xFF1F9C86), Color(0xFF7E97F0), Color(0xFF5A4FE0))
private val StageLight = StageColors(Color(0xFFC2611B), Color(0xFF0F8A76), Color(0xFF6F87E8), Color(0xFF3F37B8))

val LocalStageColors = staticCompositionLocalOf { StageDark }
val LocalBlurEnabled = staticCompositionLocalOf { false }
val LocalDarkTheme = staticCompositionLocalOf { true }

private fun ColorScheme.pitchBlack() = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    // Pure black here would make cards vanish, so containers keep a trace of contrast.
    surfaceContainerLow = Color(0xFF0B0B0F),
    surfaceContainer = Color(0xFF111115),
    surfaceContainerHigh = Color(0xFF18181D),
    surfaceContainerHighest = Color(0xFF212127),
)

@Composable
fun NightlyTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dark = when (settings.theme) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Dark -> true
        ThemeMode.Light -> false
    }
    val base = when {
        settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> NightDark
        else -> NightLight
    }
    SideEffect { HapticUtil.enabled = settings.haptics }

    CompositionLocalProvider(
        LocalStageColors provides if (dark) StageDark else StageLight,
        LocalBlurEnabled provides (settings.blur && canBlur(context)),
        LocalDarkTheme provides dark,
    ) {
        MaterialExpressiveTheme(
            colorScheme = if (dark && settings.pitchBlack) base.pitchBlack() else base,
            motionScheme = MotionScheme.expressive(),
            shapes = NightShapes,
            typography = NightlyTypography,
            content = content,
        )
    }
}

/** Blur is off in battery saver, and on Samsung phones up to Android 15 where it draws a grey overlay. */
private fun canBlur(context: Context): Boolean {
    val brokenSamsung = Build.MANUFACTURER.equals("samsung", ignoreCase = true) && Build.VERSION.SDK_INT <= 35
    val saving = context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
    return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !brokenSamsung && !saving
}
