package com.aetherproxy.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.aetherproxy.app.data.model.ThemeMode
import androidx.compose.foundation.shape.RoundedCornerShape

// Semantic colors used by connection state, latency, and protocol indicators.
val ConnectedGreen = Color(0xFF39D6A0)
val WarningAmber = Color(0xFFFFC15A)
val DangerRed = Color(0xFFFF6B78)
val ElectricIndigo = Color(0xFF918BFF)
val ElectricCyan = Color(0xFF43D9E8)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF9A94FF),
    onPrimary = Color(0xFF17133F),
    primaryContainer = Color(0xFF302B68),
    onPrimaryContainer = Color(0xFFE8E5FF),
    secondary = Color(0xFF55D7E5),
    onSecondary = Color(0xFF062B31),
    secondaryContainer = Color(0xFF123E46),
    onSecondaryContainer = Color(0xFFC5F7FA),
    tertiary = Color(0xFF55D6A4),
    onTertiary = Color(0xFF062E22),
    background = Color(0xFF080D18),
    onBackground = Color(0xFFF4F5FC),
    surface = Color(0xFF111A2A),
    onSurface = Color(0xFFF2F4FC),
    surfaceVariant = Color(0xFF1A263A),
    onSurfaceVariant = Color(0xFFB4BED1),
    outline = Color(0xFF46536B),
    outlineVariant = Color(0xFF2A3850),
    error = DangerRed,
    onError = Color(0xFF390009),
    errorContainer = Color(0xFF5B1822),
    onErrorContainer = Color(0xFFFFDADF)
)

/** OLED mode keeps true black backgrounds while retaining legible elevated surfaces. */
private val AmoledColors = DarkColors.copy(
    background = Color.Black,
    surface = Color(0xFF090B10),
    surfaceVariant = Color(0xFF151923),
    primaryContainer = Color(0xFF242052),
    secondaryContainer = Color(0xFF0C3037),
    outline = Color(0xFF343B49),
    outlineVariant = Color(0xFF202631)
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF5149C9),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE6E3FF),
    onPrimaryContainer = Color(0xFF17104D),
    secondary = Color(0xFF087F91),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFC8F2F5),
    onSecondaryContainer = Color(0xFF002D35),
    tertiary = Color(0xFF087F5B),
    onTertiary = Color.White,
    background = Color(0xFFF4F6FB),
    onBackground = Color(0xFF171B27),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF171B27),
    surfaceVariant = Color(0xFFE9EDF5),
    onSurfaceVariant = Color(0xFF505A6D),
    outline = Color(0xFFB8C1D1),
    outlineVariant = Color(0xFFDCE2EC),
    error = Color(0xFFB32635),
    onError = Color.White,
    errorContainer = Color(0xFFFFDADF),
    onErrorContainer = Color(0xFF41000A)
)

private val AetherTypography = Typography(
    displayLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 56.sp, lineHeight = 64.sp, letterSpacing = (-1.2).sp),
    displayMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 44.sp, lineHeight = 52.sp, letterSpacing = (-0.8).sp),
    displaySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 36.sp, lineHeight = 44.sp, letterSpacing = (-0.6).sp),
    headlineLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 38.sp, letterSpacing = (-0.55).sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 25.sp, lineHeight = 32.sp, letterSpacing = (-0.45).sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.25).sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 26.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 22.sp, letterSpacing = 0.05.sp),
    titleSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 15.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 13.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 12.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.1.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 16.sp, letterSpacing = 0.2.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 10.sp, lineHeight = 14.sp, letterSpacing = 0.25.sp)
)

private val AetherShapes = Shapes(
    extraSmall = RoundedCornerShape(7.dp),
    small = RoundedCornerShape(11.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun AetherTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val dark = when (themeMode) {
        ThemeMode.AMOLED, ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colors = when (themeMode) {
        ThemeMode.AMOLED -> AmoledColors
        ThemeMode.DARK -> DarkColors
        ThemeMode.LIGHT -> LightColors
        ThemeMode.SYSTEM -> if (dark) DarkColors else LightColors
    }
    val view = LocalView.current
    val context = LocalContext.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    MaterialTheme(
        colorScheme = colors,
        typography = AetherTypography,
        shapes = AetherShapes
    ) {
        CompositionLocalProvider(LocalContentColor provides colors.onBackground, content = content)
    }
}
