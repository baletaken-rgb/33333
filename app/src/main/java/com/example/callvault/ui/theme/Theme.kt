package com.example.callvault.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.example.callvault.domain.model.ThemeMode

// ---- Palette (from the design brief) ----
private val Cyan = Color(0xFF00E5FF); private val Teal = Color(0xFF00B8D4)
private val Indigo = Color(0xFF536DFE); private val IndigoDeep = Color(0xFF3D5AFE)
private val Obsidian = Color(0xFF0B0E14); private val Graphite = Color(0xFF131822); private val Elevated = Color(0xFF1B2230)
private val Border = Color(0xFF243044)
private val TextPrimary = Color(0xFFE6EDF7); private val TextSecondary = Color(0xFF9AA7BC)

val TechDarkColors = darkColorScheme(
    primary = Cyan, onPrimary = Color(0xFF00363D),
    primaryContainer = Color(0xFF004F58), onPrimaryContainer = Color(0xFF9CF0FF),
    secondary = Indigo, onSecondary = Color.White,
    secondaryContainer = Color(0xFF252F6B), onSecondaryContainer = Color(0xFFDDE1FF),
    tertiary = Teal, onTertiary = Color(0xFF00363D),
    background = Obsidian, onBackground = TextPrimary,
    surface = Graphite, onSurface = TextPrimary, surfaceVariant = Elevated, onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = Obsidian, surfaceContainerLow = Graphite, surfaceContainer = Graphite,
    surfaceContainerHigh = Elevated, surfaceContainerHighest = Color(0xFF232C3D),
    outline = Color(0xFF3A4963), outlineVariant = Border,
    error = Color(0xFFFF4D5E), onError = Obsidian,
)

val TechLightColors = lightColorScheme(
    primary = Color(0xFF006875), onPrimary = Color.White,
    primaryContainer = Color(0xFFB8F1FF), onPrimaryContainer = Color(0xFF001F25),
    secondary = IndigoDeep, onSecondary = Color.White,
    secondaryContainer = Color(0xFFDDE1FF), onSecondaryContainer = Color(0xFF00105C),
    tertiary = Color(0xFF00677A), onTertiary = Color.White,
    background = Color(0xFFF4F7FB), onBackground = Color(0xFF0F1722),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF0F1722),
    surfaceVariant = Color(0xFFE9EEF6), onSurfaceVariant = Color(0xFF4A576B),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF8FAFD), surfaceContainer = Color(0xFFF1F4F9),
    surfaceContainerHigh = Color(0xFFE9EEF6), surfaceContainerHighest = Color(0xFFE1E7F0),
    outline = Color(0xFF7A879C), outlineVariant = Color(0xFFD5DDEA),
    error = Color(0xFFC62840), onError = Color.White,
)

/** Semantic colours stay fixed even when Dynamic Color is on, so status always reads the same. */
@Immutable
data class SemanticColors(val recording: Color, val ready: Color, val warning: Color)
val LocalSemanticColors = staticCompositionLocalOf { SemanticColors(Color.Unspecified, Color.Unspecified, Color.Unspecified) }
private val SemanticDark = SemanticColors(Color(0xFFFF4D5E), Color(0xFF2EE6A6), Color(0xFFFFB84D))
private val SemanticLight = SemanticColors(Color(0xFFC62840), Color(0xFF00794F), Color(0xFF8A5300))

// ---- Typography: system sans (Google Sans on Pixel) with tabular numerals for anything numeric ----
private const val TNUM = "tnum"
private val Sans = FontFamily.SansSerif
private val Base = Typography()
val AppTypography = Typography(
    displayLarge = Base.displayLarge.copy(fontFamily = Sans),
    headlineLarge = Base.headlineLarge.copy(fontFamily = Sans, fontWeight = FontWeight.SemiBold),
    headlineMedium = Base.headlineMedium.copy(fontFamily = Sans, fontWeight = FontWeight.SemiBold),
    titleLarge = Base.titleLarge.copy(fontFamily = Sans, fontWeight = FontWeight.SemiBold),
    titleMedium = Base.titleMedium.copy(fontFamily = Sans, fontWeight = FontWeight.Medium),
    titleSmall = Base.titleSmall.copy(fontFamily = Sans),
    bodyLarge = Base.bodyLarge.copy(fontFamily = Sans),
    bodyMedium = Base.bodyMedium.copy(fontFamily = Sans),
    bodySmall = Base.bodySmall.copy(fontFamily = Sans),
    labelLarge = Base.labelLarge.copy(fontFamily = Sans),
    labelMedium = Base.labelMedium.copy(fontFamily = Sans),
    labelSmall = Base.labelSmall.copy(fontFamily = Sans),
)
object NumericStyles {
    val timerLarge = TextStyle(fontFamily = Sans, fontSize = 60.sp, fontWeight = FontWeight.Light, letterSpacing = (-1).sp, fontFeatureSettings = TNUM)
    val timerMedium = TextStyle(fontFamily = Sans, fontSize = 18.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = TNUM)
    val body = TextStyle(fontFamily = Sans, fontSize = 14.sp, fontFeatureSettings = TNUM)
    val label = TextStyle(fontFamily = Sans, fontSize = 12.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = TNUM)
}

// ---- Shapes: large rounded cards, pills for actions ----
val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(28.dp),
)
val CardShape = RoundedCornerShape(20.dp)
val PillShape = RoundedCornerShape(percent = 50)

@Composable
fun CallVaultTheme(mode: ThemeMode, dynamicColor: Boolean, content: @Composable () -> Unit) {
    val dark = when (mode) { ThemeMode.TECH_DARK -> true; ThemeMode.LIGHT -> false; ThemeMode.SYSTEM -> isSystemInDarkTheme() }
    val ctx = LocalContext.current
    val scheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> TechDarkColors
        else -> TechLightColors
    }
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        val window = (view.context as Activity).window
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark
        }
    }
    CompositionLocalProvider(LocalSemanticColors provides if (dark) SemanticDark else SemanticLight) {
        MaterialTheme(colorScheme = scheme, typography = AppTypography, shapes = AppShapes, content = content)
    }
}
