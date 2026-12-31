package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.domain.ThemeMode

private val DroidDarkColorScheme = darkColorScheme(
    primary = MintPrimaryDark,
    onPrimary = MintOnPrimaryDark,
    primaryContainer = MintContainerDark,
    onPrimaryContainer = MintOnContainerDark,
    secondary = AmberSecondaryDark,
    onSecondary = AmberOnSecondaryDark,
    secondaryContainer = AmberContainerDark,
    onSecondaryContainer = AmberOnContainerDark,
    tertiary = CobaltTertiaryDark,
    onTertiary = CobaltOnTertiaryDark,
    tertiaryContainer = CobaltContainerDark,
    onTertiaryContainer = CobaltOnContainerDark,
    error = CoralErrorDark,
    onError = CoralOnErrorDark,
    errorContainer = CoralContainerDark,
    onErrorContainer = CoralOnContainerDark,
    background = ObsidianBgDark,
    onBackground = ObsidianOnBgDark,
    surface = ObsidianSurfaceDark,
    onSurface = ObsidianOnBgDark,
    surfaceVariant = ObsidianSurfaceHighDark,
    onSurfaceVariant = ObsidianOnSurfaceVarDark,
    surfaceContainerLowest = ObsidianSurfaceLowestDark,
    surfaceContainerLow = ObsidianSurfaceLowDark,
    surfaceContainer = ObsidianSurfaceDark,
    surfaceContainerHigh = ObsidianSurfaceHighDark,
    surfaceContainerHighest = ObsidianSurfaceHighestDark,
    outline = ObsidianOutlineDark,
    outlineVariant = ObsidianOutlineVarDark,
)

private val DroidLightColorScheme = lightColorScheme(
    primary = MintPrimaryLight,
    onPrimary = MintOnPrimaryLight,
    primaryContainer = MintContainerLight,
    onPrimaryContainer = MintOnContainerLight,
    secondary = AmberSecondaryLight,
    onSecondary = AmberOnSecondaryLight,
    secondaryContainer = AmberContainerLight,
    onSecondaryContainer = AmberOnContainerLight,
    tertiary = CobaltTertiaryLight,
    onTertiary = CobaltOnTertiaryLight,
    tertiaryContainer = CobaltContainerLight,
    onTertiaryContainer = CobaltOnContainerLight,
    error = CoralErrorLight,
    onError = CoralOnErrorLight,
    errorContainer = CoralContainerLight,
    onErrorContainer = CoralOnContainerLight,
    background = MistBgLight,
    onBackground = MistOnBgLight,
    surface = MistSurfaceLight,
    onSurface = MistOnBgLight,
    surfaceVariant = MistSurfaceHighLight,
    onSurfaceVariant = MistOnSurfaceVarLight,
    surfaceContainerLowest = MistSurfaceLowestLight,
    surfaceContainerLow = MistSurfaceLowLight,
    surfaceContainer = MistSurfaceLight,
    surfaceContainerHigh = MistSurfaceHighLight,
    surfaceContainerHighest = MistSurfaceHighestLight,
    outline = MistOutlineLight,
    outlineVariant = MistOutlineVarLight,
)

val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun DroidLibreTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val ctx = LocalContext.current
            if (useDark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        }
        useDark -> DroidDarkColorScheme
        else -> DroidLightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = ExpressiveShapes,
        content = content,
    )
}
