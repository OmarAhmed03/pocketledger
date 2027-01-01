package com.pocketledger.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.pocketledger.R

/*
 * The look of everything outside Money: a colour for each section, tinted cards
 * without outlines, and its own lettering. Money keeps PocketTheme as it was.
 */

private val Plex = FontFamily(
    Font(R.font.plex_arabic_regular, FontWeight.Normal),
    Font(R.font.plex_arabic_medium, FontWeight.Medium),
    Font(R.font.plex_arabic_semibold, FontWeight.SemiBold),
)
private val Alexandria = FontFamily(Font(R.font.alexandria_semibold, FontWeight.SemiBold))
internal val Amiri = FontFamily(Font(R.font.amiri_bold, FontWeight.Bold))

private val LifeLight = lightColorScheme(
    primary = Color(0xFF14532D), onPrimary = Color.White,
    primaryContainer = Color(0xFFD5E8DC), onPrimaryContainer = Color(0xFF0B2E1A),
    secondary = Color(0xFF3F5A4C), onSecondary = Color.White,
    secondaryContainer = Color(0xFFD5E8DC), onSecondaryContainer = Color(0xFF14532D),
    tertiary = Color(0xFF7A5300), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFDEEC4), onTertiaryContainer = Color(0xFF3A2900),
    background = Color.White, onBackground = Color(0xFF12211B),
    surface = Color(0xFFF0F5F2), onSurface = Color(0xFF12211B),
    surfaceVariant = Color(0xFFDDE6E0), onSurfaceVariant = Color(0xFF4B5C54),
    surfaceContainerLow = Color(0xFFF0F5F2), surfaceContainer = Color(0xFFF0F5F2),
    surfaceContainerHigh = Color(0xFFF0F5F2), surfaceContainerHighest = Color(0xFFDDE6E0),
    outline = Color(0xFF8A9A91), outlineVariant = Color(0xFFD6E0DA),
    error = Tokens.dangerLight, onError = Color.White,
    errorContainer = Color(0xFFFDE3D6), onErrorContainer = Color(0xFF7C2A0F),
)
private val LifeDark = darkColorScheme(
    primary = Color(0xFF86D3AB), onPrimary = Color(0xFF06301B),
    primaryContainer = Color(0xFF1D4431), onPrimaryContainer = Color(0xFFD5E8DC),
    secondary = Color(0xFFA8C3B2), onSecondary = Color(0xFF1C2B22),
    secondaryContainer = Color(0xFF1D4431), onSecondaryContainer = Color(0xFFBFEBD2),
    tertiary = Color(0xFFF2C14E), onTertiary = Color(0xFF2E2405),
    tertiaryContainer = Color(0xFF3A2E0E), onTertiaryContainer = Color(0xFFFBE6B0),
    background = Color(0xFF0D1513), onBackground = Color(0xFFEAF1EC),
    surface = Color(0xFF16211D), onSurface = Color(0xFFEAF1EC),
    surfaceVariant = Color(0xFF26332E), onSurfaceVariant = Color(0xFFAEBDB4),
    surfaceContainerLow = Color(0xFF16211D), surfaceContainer = Color(0xFF16211D),
    surfaceContainerHigh = Color(0xFF1A2722), surfaceContainerHighest = Color(0xFF26332E),
    outline = Color(0xFF65756C), outlineVariant = Color(0xFF2B3934),
    error = Tokens.dangerDark, onError = Color(0xFF601410),
    errorContainer = Color(0xFF4A2415), onErrorContainer = Color(0xFFF9CDB8),
)

private fun head(size: Int, line: Int) =
    TextStyle(fontFamily = Alexandria, fontWeight = FontWeight.SemiBold, fontSize = size.sp, lineHeight = line.sp)
private fun body(size: Double, line: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = Plex, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp)

private val LifeType = Typography(
    displaySmall = head(33, 44), headlineMedium = head(26, 36), headlineSmall = head(21, 30),
    titleLarge = head(18, 26), titleMedium = head(16, 24), titleSmall = head(14, 21),
    bodyLarge = body(16.0, 25), bodyMedium = body(14.5, 22), bodySmall = body(13.0, 20),
    labelLarge = body(14.5, 21, FontWeight.SemiBold), labelMedium = body(13.0, 19, FontWeight.Medium),
    labelSmall = body(12.0, 17, FontWeight.Medium),
)

/** True inside [LifeTheme]: shared cards drop their outline there. */
internal val LocalLifeLook = staticCompositionLocalOf { false }

/** Use inside PocketTheme; follows its light or dark choice. */
@Composable
internal fun LifeTheme(content: @Composable () -> Unit) {
    val colors = if (isDarkTheme()) LifeDark else LifeLight
    MaterialTheme(colorScheme = colors, typography = LifeType) {
        CompositionLocalProvider(LocalLifeLook provides true, LocalContentColor provides colors.onBackground, content = content)
    }
}

/** The warm light of the lamps, beads and progress marks. */
@Composable internal fun lampGold(): Color = if (isDarkTheme()) Color(0xFFF2C14E) else Color(0xFFE3A518)
internal val OnGold = Color(0xFF2B1D00)
internal val BeadGold = Color(0xFFF2C14E)

/** Keeps short labels in tight, fixed columns readable without breaking words. */
@Composable
internal fun CappedTextScale(max: Float, content: @Composable () -> Unit) {
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(max)), content = content)
}

/** Whether the picture at the top of the current screen still sits behind the status bar. */
internal val LocalPictureOnTop = staticCompositionLocalOf<MutableState<Boolean>> { mutableStateOf(true) }

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

/** White status bar icons over dark pictures and the dark theme, dark ones otherwise. */
@Composable
internal fun StatusBarIcons(light: Boolean) {
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        view.context.activity()?.window?.let { WindowCompat.getInsetsController(it, view).isAppearanceLightStatusBars = !light }
    }
}

/** Once the picture (the first item) has scrolled away, puts the page colour behind the status bar. */
@Composable
internal fun BoxScope.StatusBarCover(list: LazyListState) {
    val covered by remember(list) { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    val top = LocalPictureOnTop.current
    LaunchedEffect(covered) { top.value = !covered }
    if (covered) Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars)
        .background(MaterialTheme.colorScheme.background))
}
