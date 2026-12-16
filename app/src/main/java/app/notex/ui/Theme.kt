package app.notex.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import app.notex.notes.NoteMarkup

val LocalNoteTextSizeSp = compositionLocalOf { NoteMarkup.NOTE_TEXT_SIZE_DEFAULT }

private val LinkLight = Color(0xFF0B6BCB)
private val LinkDark = Color(0xFF7EC2FF)

@Composable
internal fun noteLinkColor(): Color =
    if (MaterialTheme.colorScheme.background.luminance() < 0.4f) LinkDark else LinkLight

enum class ThemeMode(val key: String, val label: String) {
    System("system", "Как в системе"),
    Light("light", "Светлая"),
    Dark("dark", "Тёмная");

    companion object {
        fun from(raw: String?) = entries.firstOrNull { it.key == raw } ?: System
    }
}

// FontFamily.Default follows the system sans.
private val Sans = FontFamily.Default

private val Ink = Color(0xFF111113)
private val Muted = Color(0xFF8C8C8C)
private val Paper = Color(0xFFF3F3F4)
private val Card = Color(0xFFFFFFFF)
private val Line = Color(0xFFE6E6E8)
private val Chip = Color(0xFFEFEFF1)

private val InkDark = Color(0xFFF4F4F5)
private val MutedDark = Color(0xFF8E8E93)
private val PaperDark = Color.Black
private val CardDark = Color(0xFF1A1A1C)
private val LineDark = Color(0xFF2C2C30)

private val LightColors = lightColorScheme(
    primary = Ink,
    onPrimary = Color.White,
    primaryContainer = Ink,
    onPrimaryContainer = Color.White,
    background = Paper,
    onBackground = Ink,
    surface = Card,
    onSurface = Ink,
    surfaceVariant = Chip,
    onSurfaceVariant = Muted,
    outline = Line,
)

private val DarkColors = darkColorScheme(
    primary = InkDark,
    onPrimary = Color(0xFF111113),
    primaryContainer = InkDark,
    onPrimaryContainer = Color(0xFF111113),
    background = PaperDark,
    onBackground = InkDark,
    surface = CardDark,
    onSurface = InkDark,
    surfaceVariant = Color(0xFF2A2A2E),
    onSurfaceVariant = MutedDark,
    outline = LineDark,
)

private val NoteXTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 32.sp,
        lineHeight = 40.sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 20.sp,
        lineHeight = 28.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
)

@Composable
fun NoteXTheme(mode: ThemeMode = ThemeMode.System, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val view = LocalView.current
    SideEffect {
        val window = (view.context as Activity).window
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = NoteXTypography,
        content = content,
    )
}
