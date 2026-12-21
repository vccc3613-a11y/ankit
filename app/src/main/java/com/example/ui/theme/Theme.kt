package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.data.model.ThemeMode

private val LightColorScheme = lightColorScheme(
    primary = TealPrimaryLight,
    onPrimary = TealOnPrimaryLight,
    primaryContainer = TealContainerLight,
    onPrimaryContainer = TealOnContainerLight,
    secondary = AmberSecondaryLight,
    onSecondary = Color.White,
    secondaryContainer = AmberContainerLight,
    onSecondaryContainer = AmberOnContainerLight,
    background = PaperBackground,
    onBackground = InkPrimary,
    surface = PaperSurface,
    onSurface = InkPrimary,
    surfaceVariant = PaperSurfaceVariant,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = PaperSurface,
    surfaceContainerLow = PaperSidebar,
    surfaceContainer = PaperSurfaceVariant,
    surfaceContainerHigh = PaperSurfaceHighest,
    surfaceContainerHighest = PaperSurfaceHighest,
    outline = InkOutline,
    outlineVariant = InkOutlineVariant,
    error = ErrorLight,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight
)

private val DarkColorScheme = darkColorScheme(
    primary = TealPrimaryDark,
    onPrimary = TealOnPrimaryDark,
    primaryContainer = TealContainerDark,
    onPrimaryContainer = TealOnContainerDark,
    secondary = AmberSecondaryDark,
    onSecondary = Color(0xFF281904),
    secondaryContainer = AmberContainerDark,
    onSecondaryContainer = AmberOnContainerDark,
    background = ObsidianBackground,
    onBackground = ChalkPrimary,
    surface = ObsidianSurface,
    onSurface = ChalkPrimary,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = ChalkSecondary,
    surfaceContainerLowest = ObsidianBackground,
    surfaceContainerLow = ObsidianSidebar,
    surfaceContainer = ObsidianSurface,
    surfaceContainerHigh = ObsidianSurfaceVariant,
    surfaceContainerHighest = ObsidianSurfaceHighest,
    outline = ChalkOutline,
    outlineVariant = ChalkOutlineVariant,
    error = ErrorDark,
    errorContainer = ErrorContainerDark,
    onErrorContainer = OnErrorContainerDark
)

@Immutable
data class LoomExtendedColors(
    val sidebarBackground: Color,
    val composerBackground: Color,
    val userBubbleBackground: Color,
    val statusReady: Color,
    val codeBackground: Color,
    val codeHeader: Color,
    val codeInk: Color,
    val isDark: Boolean
)

val LocalLoomColors = staticCompositionLocalOf {
    LoomExtendedColors(
        sidebarBackground = PaperSidebar,
        composerBackground = PaperSurface,
        userBubbleBackground = PaperSurfaceVariant,
        statusReady = StatusReadyGreen,
        codeBackground = CodeDarkBackground,
        codeHeader = CodeDarkHeader,
        codeInk = CodeDarkInk,
        isDark = false
    )
}

val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun LoomChatTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    fontScale: Float = 1f,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = if (isDark) DarkColorScheme else LightColorScheme
    val extendedColors = if (isDark) {
        LoomExtendedColors(
            sidebarBackground = ObsidianSidebar,
            composerBackground = ObsidianSurface,
            userBubbleBackground = ObsidianSurfaceVariant,
            statusReady = StatusReadyGreenDark,
            codeBackground = CodeDarkBackground,
            codeHeader = CodeDarkHeader,
            codeInk = CodeDarkInk,
            isDark = true
        )
    } else {
        LoomExtendedColors(
            sidebarBackground = PaperSidebar,
            composerBackground = PaperSurface,
            userBubbleBackground = PaperSurfaceVariant,
            statusReady = StatusReadyGreen,
            codeBackground = CodeDarkBackground,
            codeHeader = CodeDarkHeader,
            codeInk = CodeDarkInk,
            isDark = false
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !isDark
                    isAppearanceLightNavigationBars = !isDark
                }
            }
        }
    }

    CompositionLocalProvider(LocalLoomColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = buildAppTypography(fontScale),
            shapes = AppShapes,
            content = content
        )
    }
}
