package io.github.romantsisyk.safehar

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Design tokens. One place for colour, type and spacing, so screens never use literal values.
 * Desktop density: 32 dp controls, 28 dp table rows, no 48 dp touch targets.
 */

private val LightScheme = lightColorScheme(
    primary = Color(0xFF3B5BDB), onPrimary = Color.White,
    primaryContainer = Color(0xFFE3E8FF), onPrimaryContainer = Color(0xFF1C2B7A),
    secondary = Color(0xFF4F5B6E), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE6EAF0), onSecondaryContainer = Color(0xFF1F2733),
    error = Color(0xFFD92D20), onError = Color.White,
    errorContainer = Color(0xFFFEE4E2), onErrorContainer = Color(0xFF7A271A),
    background = Color(0xFFF6F7F9), onBackground = Color(0xFF181B20),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF181B20),
    surfaceVariant = Color(0xFFF0F2F5), onSurfaceVariant = Color(0xFF59616E),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF8F9FB),
    surfaceContainer = Color(0xFFF2F4F7), surfaceContainerHigh = Color(0xFFEAEDF1),
    surfaceContainerHighest = Color(0xFFE1E5EA),
    outline = Color(0xFFC4CAD3), outlineVariant = Color(0xFFE2E6EB),
    inverseSurface = Color(0xFF22262C), inverseOnSurface = Color(0xFFF1F3F5),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF94A8FF), onPrimary = Color(0xFF0D1A5C),
    primaryContainer = Color(0xFF26336E), onPrimaryContainer = Color(0xFFDDE3FF),
    secondary = Color(0xFFAEB7C5), onSecondary = Color(0xFF1C222B),
    secondaryContainer = Color(0xFF2B313A), onSecondaryContainer = Color(0xFFDCE1E8),
    error = Color(0xFFFF7A6E), onError = Color(0xFF4A0D07),
    errorContainer = Color(0xFF4C1D18), onErrorContainer = Color(0xFFFFDAD5),
    background = Color(0xFF0F1114), onBackground = Color(0xFFE5E8EC),
    surface = Color(0xFF15171B), onSurface = Color(0xFFE5E8EC),
    surfaceVariant = Color(0xFF20242A), onSurfaceVariant = Color(0xFF9EA6B3),
    surfaceContainerLowest = Color(0xFF0C0E10), surfaceContainerLow = Color(0xFF15171B),
    surfaceContainer = Color(0xFF1A1D22), surfaceContainerHigh = Color(0xFF22262C),
    surfaceContainerHighest = Color(0xFF2A2F36),
    outline = Color(0xFF3D434D), outlineVariant = Color(0xFF2A2F36),
    inverseSurface = Color(0xFFE5E8EC), inverseOnSurface = Color(0xFF181B20),
)

/** Colours Material 3 has no slot for: HTTP status, methods, JSON, masked values. */
@Immutable
data class Semantic(
    val success: Color,
    val warning: Color,
    val redirect: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val record: Color,
    val get: Color,
    val post: Color,
    val put: Color,
    val delete: Color,
    val jsonKey: Color,
    val jsonString: Color,
    val jsonNumber: Color,
    val jsonLiteral: Color,
    val masked: Color,
    val maskedBg: Color,
    val timing: List<Color>,
)

private val LightSemantic = Semantic(
    success = Color(0xFF16803C), warning = Color(0xFFB54708), redirect = Color(0xFF6941C6),
    warningContainer = Color(0xFFFEF0C7), onWarningContainer = Color(0xFF7A2E0E),
    record = Color(0xFFE5372B),
    get = Color(0xFF175CD3), post = Color(0xFF16803C), put = Color(0xFFB54708), delete = Color(0xFFD92D20),
    jsonKey = Color(0xFF7A3FC1), jsonString = Color(0xFF16803C), jsonNumber = Color(0xFF175CD3), jsonLiteral = Color(0xFFC11574),
    masked = Color(0xFF93370D), maskedBg = Color(0x33F79009),
    timing = listOf(Color(0xFF8E9AAF), Color(0xFF7A5AF8), Color(0xFF2E90FA), Color(0xFF12B76A), Color(0xFFF79009)),
)

private val DarkSemantic = Semantic(
    success = Color(0xFF4ADE80), warning = Color(0xFFFDB022), redirect = Color(0xFFB692F6),
    warningContainer = Color(0xFF3D2A0A), onWarningContainer = Color(0xFFFEDF89),
    record = Color(0xFFF04438),
    get = Color(0xFF84ADFF), post = Color(0xFF4ADE80), put = Color(0xFFFDB022), delete = Color(0xFFFF7A6E),
    jsonKey = Color(0xFFC4A5FF), jsonString = Color(0xFF86E0A8), jsonNumber = Color(0xFF84ADFF), jsonLiteral = Color(0xFFF7A1D0),
    masked = Color(0xFFFEC84B), maskedBg = Color(0x33F79009),
    timing = listOf(Color(0xFF8E9AAF), Color(0xFF9B8AFB), Color(0xFF53B1FD), Color(0xFF32D583), Color(0xFFFDB022)),
)

val LocalSemantic = staticCompositionLocalOf { LightSemantic }

private val Sans = FontFamily.Default
val Mono = FontFamily.Monospace

private val AppTypography = Typography(
    headlineSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 30.sp),
    titleLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp),
    titleMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp),
    titleSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 18.sp),
    bodyLarge = TextStyle(fontFamily = Sans, fontSize = 14.sp, lineHeight = 20.sp),
    bodyMedium = TextStyle(fontFamily = Sans, fontSize = 13.sp, lineHeight = 18.sp),
    bodySmall = TextStyle(fontFamily = Sans, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 16.sp),
    labelMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp),
)

object Tokens {
    val control: Dp = 32.dp
    val row: Dp = 28.dp
    val radius: Dp = 8.dp
    val gutter: Dp = 16.dp
    val monoSize = 12.sp
}

@Composable
fun AppTheme(mode: String = "system", textScale: Float = 1f, content: @Composable () -> Unit) {
    val dark = when (mode) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    MaterialTheme(colorScheme = if (dark) DarkScheme else LightScheme, typography = AppTypography) {
        CompositionLocalProvider(
            LocalSemantic provides if (dark) DarkSemantic else LightSemantic,
            LocalMinimumInteractiveComponentSize provides 0.dp, // mouse, not touch
            // Text size setting: scales sp only, so layout sizes stay the same.
            LocalDensity provides Density(LocalDensity.current.density, LocalDensity.current.fontScale * textScale),
            content = content,
        )
    }
}

val semantic: Semantic
    @Composable @ReadOnlyComposable get() = LocalSemantic.current

@Composable
@ReadOnlyComposable
fun statusColor(r: Row): Color = when (r.statusClass) {
    "1xx" -> semantic.get // 101: WebSocket upgrade, not an error
    "2xx" -> semantic.success
    "3xx" -> semantic.redirect
    "4xx" -> semantic.warning
    else -> MaterialTheme.colorScheme.error
}

@Composable
@ReadOnlyComposable
fun methodColor(m: String): Color = when (m.uppercase()) {
    "GET" -> semantic.get
    "POST" -> semantic.post
    "PUT", "PATCH" -> semantic.put
    "DELETE" -> semantic.delete
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}
