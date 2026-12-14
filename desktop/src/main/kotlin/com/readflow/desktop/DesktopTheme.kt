package com.readflow.desktop

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import com.huangder.lumibooks.domain.model.DEFAULT_APP_ACCENT_HEX
import com.huangder.lumibooks.domain.model.appAccentContentArgb
import com.huangder.lumibooks.domain.model.deriveDarkAppAccentArgb
import com.huangder.lumibooks.domain.model.parseAppAccentArgb

@Immutable
data class ReadFlowDesktopPalette(
    val isDark: Boolean,
    val windowBg: Color,
    val cardBg: Color,
    val bgGray: Color,
    val divider: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accent: Color,
    val onAccent: Color,
    val destructive: Color
)

@Immutable
data class DesktopReadingTheme(
    val id: String,
    val label: String,
    val background: Color,
    val textColor: Color,
    val backgroundHex: String,
    val textHex: String
)

val DesktopAccentPresets = listOf(
    "#E85D5D" to "Lumi 珊瑚红",
    "#007AFF" to "海天蓝",
    "#34A853" to "森野绿",
    "#9B59B6" to "静谧紫",
    "#E67E22" to "琥珀橙",
    "#3F51B5" to "靛蓝墨"
)

val DesktopReadingThemes = listOf(
    DesktopReadingTheme("paper_white", "纸白", Color(0xFFFDFCF8), Color(0xFF1F1F24), "#FDFCF8", "#1F1F24"),
    DesktopReadingTheme("sepia", "羊皮纸", Color(0xFFF4ECD8), Color(0xFF433422), "#F4ECD8", "#433422"),
    DesktopReadingTheme("green_eye", "护眼青", Color(0xFFE7F2E4), Color(0xFF213626), "#E7F2E4", "#213626"),
    DesktopReadingTheme("dark_gray", "夜间灰", Color(0xFF1E1E22), Color(0xFFD6D6DC), "#1E1E22", "#D6D6DC"),
    DesktopReadingTheme("amoled_black", "纯黑", Color(0xFF000000), Color(0xFFC8C8CE), "#000000", "#C8C8CE")
)

fun buildReadFlowPalette(darkTheme: Boolean, accentHex: String): ReadFlowDesktopPalette {
    val lightAccentArgb = parseAppAccentArgb(accentHex)
    val resolvedAccentArgb = if (darkTheme) deriveDarkAppAccentArgb(lightAccentArgb) else lightAccentArgb
    val onAccentArgb = appAccentContentArgb(resolvedAccentArgb)
    return if (darkTheme) {
        ReadFlowDesktopPalette(
            isDark = true,
            windowBg = Color(0xFF000000),
            cardBg = Color(0xFF1C1C1E),
            bgGray = Color(0xFF2C2C2E),
            divider = Color(0xFF38383A),
            textPrimary = Color(0xFFFFFFFF),
            textSecondary = Color(0xFF98989D),
            accent = Color(resolvedAccentArgb),
            onAccent = Color(onAccentArgb),
            destructive = Color(0xFFFF6961)
        )
    } else {
        ReadFlowDesktopPalette(
            isDark = false,
            windowBg = Color(0xFFFBFBFC),
            cardBg = Color(0xFFFFFFFF),
            bgGray = Color(0xFFF2F2F7),
            divider = Color(0xFFE5E5EA),
            textPrimary = Color(0xFF000000),
            textSecondary = Color(0xFF6E6E73),
            accent = Color(resolvedAccentArgb),
            onAccent = Color(onAccentArgb),
            destructive = Color(0xFFD92D3A)
        )
    }
}

private val DefaultLightPalette = buildReadFlowPalette(false, DEFAULT_APP_ACCENT_HEX)

val LocalReadFlowPalette = compositionLocalOf { DefaultLightPalette }

@Composable
fun ReadFlowDesktopTheme(
    darkTheme: Boolean,
    accentHex: String = DEFAULT_APP_ACCENT_HEX,
    content: @Composable () -> Unit
) {
    val palette = buildReadFlowPalette(darkTheme, accentHex)
    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            background = palette.windowBg,
            onBackground = palette.textPrimary,
            surface = palette.cardBg,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.bgGray,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.divider,
            error = palette.destructive
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            background = palette.windowBg,
            onBackground = palette.textPrimary,
            surface = palette.cardBg,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.bgGray,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.divider,
            error = palette.destructive
        )
    }

    CompositionLocalProvider(LocalReadFlowPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography(),
            content = content
        )
    }
}
