package org.tunetap.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * TuneTap's own palette: warm ink and paper with one signal colour.
 * Deliberately not dynamic colour — the lime is the app's identity.
 */
@Immutable
data class TuneTapColors(
    val background: Color,
    val surface: Color,
    val surfaceRaised: Color,
    val line: Color,
    val text: Color,
    val textMuted: Color,
    /** Fill colour for the one thing to press. Always paired with [onSignal]. */
    val signal: Color,
    val onSignal: Color,
    /** Signal as a text/stroke colour that stays readable on [background]. */
    val signalInk: Color,
    val alert: Color,
    val isDark: Boolean,
)

private val Dark = TuneTapColors(
    background = Color(0xFF0F0F0D),
    surface = Color(0xFF181815),
    surfaceRaised = Color(0xFF23231F),
    line = Color(0xFF2F2F2A),
    text = Color(0xFFF1EEE4),
    textMuted = Color(0xFF8E8B80),
    signal = Color(0xFFDFFF4F),
    onSignal = Color(0xFF0F0F0D),
    signalInk = Color(0xFFDFFF4F),
    alert = Color(0xFFFF7A59),
    isDark = true,
)

private val Light = TuneTapColors(
    background = Color(0xFFF3F0E6),
    surface = Color(0xFFFBF9F3),
    surfaceRaised = Color(0xFFE9E5D8),
    line = Color(0xFFD9D4C5),
    text = Color(0xFF141411),
    textMuted = Color(0xFF6C695F),
    signal = Color(0xFFDFFF4F),
    onSignal = Color(0xFF141411),
    signalInk = Color(0xFF526000),
    alert = Color(0xFFC2410C),
    isDark = false,
)

private val LocalColors = staticCompositionLocalOf { Dark }

object TuneTap {
    val colors: TuneTapColors
        @Composable @ReadOnlyComposable get() = LocalColors.current
    val type: TuneTapType
        @Composable @ReadOnlyComposable get() = LocalType.current
}

@Composable
fun TuneTapTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val c = if (dark) Dark else Light
    // Material components (sheets, ripples, text selection) read these.
    val scheme = if (dark) {
        darkColorScheme(
            primary = c.signal, onPrimary = c.onSignal,
            background = c.background, onBackground = c.text,
            surface = c.surface, onSurface = c.text,
            surfaceVariant = c.surfaceRaised, onSurfaceVariant = c.textMuted,
            surfaceContainerLow = c.surface, outline = c.line, error = c.alert,
        )
    } else {
        lightColorScheme(
            primary = c.signalInk, onPrimary = c.surface,
            background = c.background, onBackground = c.text,
            surface = c.surface, onSurface = c.text,
            surfaceVariant = c.surfaceRaised, onSurfaceVariant = c.textMuted,
            surfaceContainerLow = c.surface, outline = c.line, error = c.alert,
        )
    }
    CompositionLocalProvider(LocalColors provides c, LocalType provides DefaultType) {
        MaterialTheme(colorScheme = scheme, typography = DefaultType.material, content = content)
    }
}
