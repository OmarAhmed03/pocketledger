package com.pocketledger.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale
import kotlin.math.abs

/**
 * PocketLedger design system.
 * Calm fintech: warm off-white / deep green primary, restrained accent,
 * consistent 4dp spacing scale, 12/16/20 radii, tabular money numbers.
 */
object Tokens {
    val spaceXs = 4.dp; val spaceS = 8.dp; val spaceM = 12.dp
    val spaceL = 16.dp; val spaceXl = 24.dp; val spaceXxl = 32.dp
    val radiusS = 12.dp; val radiusM = 16.dp; val radiusL = 20.dp
    val incomeLight = Color(0xFF1E7A4C); val incomeDark = Color(0xFF4CC38A)
    val dangerLight = Color(0xFFB3261E); val dangerDark = Color(0xFFF2B8B5)
    val warningLight = Color(0xFF9A6700); val warningDark = Color(0xFFE3B341)
}

private val LightColors = lightColorScheme(
    primary = Color(0xFF14532D), onPrimary = Color.White,
    primaryContainer = Color(0xFFD9EAD3), onPrimaryContainer = Color(0xFF0B2E1A),
    secondary = Color(0xFF3F5A4C), onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCE8DF), onSecondaryContainer = Color(0xFF16241C),
    tertiary = Color(0xFF8A6D1F), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF3E5C0), onTertiaryContainer = Color(0xFF2E2405),
    background = Color(0xFFF6F7F5), onBackground = Color(0xFF171B18),
    surface = Color.White, onSurface = Color(0xFF171B18),
    surfaceVariant = Color(0xFFE7EBE7), onSurfaceVariant = Color(0xFF44524A),
    outline = Color(0xFFB9C4BB), outlineVariant = Color(0xFFDCE3DC),
    error = Tokens.dangerLight, onError = Color.White,
    errorContainer = Color(0xFFF9DEDC), onErrorContainer = Color(0xFF410E0B),
)
private val DarkColors = darkColorScheme(
    primary = Color(0xFF7FC8A3), onPrimary = Color(0xFF07301C),
    primaryContainer = Color(0xFF14532D), onPrimaryContainer = Color(0xFFD9EAD3),
    secondary = Color(0xFFA8C3B2), onSecondary = Color(0xFF1C2B22),
    secondaryContainer = Color(0xFF2C3E33), onSecondaryContainer = Color(0xFFDCE8DF),
    tertiary = Color(0xFFD9BC6A), onTertiary = Color(0xFF2E2405),
    tertiaryContainer = Color(0xFF4A3D14), onTertiaryContainer = Color(0xFFF3E5C0),
    background = Color(0xFF101311), onBackground = Color(0xFFE3E8E3),
    surface = Color(0xFF171B18), onSurface = Color(0xFFE3E8E3),
    surfaceVariant = Color(0xFF232924), onSurfaceVariant = Color(0xFFB4C0B6),
    outline = Color(0xFF4A554D), outlineVariant = Color(0xFF2E362F),
    error = Tokens.dangerDark, onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18), onErrorContainer = Color(0xFFF9DEDC),
)

private fun typography() = Typography(
    displaySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 36.sp, lineHeight = 42.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, lineHeight = 25.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 19.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 12.5.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp),
)

val LocalLang = staticCompositionLocalOf { "en" }

@Composable
fun PocketTheme(themeSetting: String, language: String, content: @Composable () -> Unit) {
    val dark = when (themeSetting) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    CompositionLocalProvider(
        LocalLang provides language,
        LocalLayoutDirection provides if (language == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr,
    ) {
        MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, typography = typography(), content = content)
    }
}

@Composable fun incomeColor(): Color =
    if (MaterialTheme.colorScheme.background.luminanceDark()) Tokens.incomeDark else Tokens.incomeLight
@Composable fun warningColor(): Color =
    if (MaterialTheme.colorScheme.background.luminanceDark()) Tokens.warningDark else Tokens.warningLight
private fun Color.luminanceDark(): Boolean = (0.299f * red + 0.587f * green + 0.114f * blue) < 0.5f

fun parseColor(hex: String): Color = try {
    Color(android.graphics.Color.parseColor(hex))
} catch (e: Exception) { Color(0xFF5A6C7D) }

/** Impeccable money formatting: locale-aware, tabular-friendly, sign semantics explicit. */
fun fmtMoney(cents: Long, currency: String = "EGP", lang: String = "en",
             showSign: Boolean = false, compact: Boolean = false): String {
    val locale = if (lang == "ar") Locale("ar", "EG") else Locale("en", "EG")
    val value = cents / 100.0
    if (compact && abs(value) >= 100_000) {
        val sym = runCatching { Currency.getInstance(currency).getSymbol(locale) }.getOrDefault(currency)
        val sign = when { cents < 0 -> "-"; showSign && cents > 0 -> "+"; else -> "" }
        val (scaled, suffix) = when {
            abs(value) >= 1_000_000 -> value / 1_000_000 to "M"
            else -> value / 1_000 to "k"
        }
        return "$sign${fmtNumber(abs(scaled), lang)}$suffix $sym"
    }
    val nf = NumberFormat.getCurrencyInstance(locale)
    runCatching { nf.currency = Currency.getInstance(currency) }
    nf.minimumFractionDigits = if (cents % 100L == 0L) 0 else 2
    nf.maximumFractionDigits = 2
    val formatted = nf.format(abs(value))
    val sign = when { cents < 0 -> "-"; showSign && cents > 0 -> "+"; else -> "" }
    return sign + formatted
}

/** Plain number with thousands separators (no currency), for chart axes. */
fun fmtNumber(value: Double, lang: String = "en"): String {
    val locale = if (lang == "ar") Locale("ar", "EG") else Locale("en", "EG")
    val nf = NumberFormat.getNumberInstance(locale)
    nf.maximumFractionDigits = if (value % 1.0 == 0.0) 0 else 1
    return nf.format(value)
}
