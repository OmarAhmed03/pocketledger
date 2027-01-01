package com.pocketledger.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pocketledger.data.PlanKind
import com.pocketledger.data.PrayerStatus
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

/** Two-language text for screens outside the shared string table. */
internal fun loc(lang: String, en: String, ar: String): String = if (lang == "ar") ar else en

/** Accent pair for one section of the app: soft container + readable content, per theme. */
internal data class SectionTone(val container: Color, val content: Color, val strong: Color)

@Composable
internal fun isDarkTheme(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

@Composable
internal fun prayTone(): SectionTone =
    if (isDarkTheme()) SectionTone(Color(0xFF3A2E0E), Color(0xFFF7DE9C), Color(0xFFF2C14E))
    else SectionTone(Color(0xFFFDEEC4), Color(0xFF6B4900), Color(0xFF8A5F00))

@Composable
internal fun studyTone(): SectionTone =
    if (isDarkTheme()) SectionTone(Color(0xFF15304D), Color(0xFFC3DDF8), Color(0xFFA7CDF5))
    else SectionTone(Color(0xFFDBEAFB), Color(0xFF1B5391), Color(0xFF1B5391))

@Composable
internal fun workTone(): SectionTone =
    if (isDarkTheme()) SectionTone(Color(0xFF2D2350), Color(0xFFD9CCFA), Color(0xFFCBB9F7))
    else SectionTone(Color(0xFFE9E2FA), Color(0xFF54359C), Color(0xFF54359C))

@Composable
internal fun moneyTone(): SectionTone = MaterialTheme.colorScheme.let {
    SectionTone(it.primaryContainer, it.onPrimaryContainer, it.primary)
}

@Composable
internal fun neutralTone(): SectionTone = MaterialTheme.colorScheme.let {
    SectionTone(it.surfaceVariant, it.onSurfaceVariant, it.onSurfaceVariant)
}

@Composable
internal fun planTone(kind: String): SectionTone = when (kind) {
    PlanKind.WORK -> workTone(); PlanKind.STUDY -> studyTone(); else -> neutralTone()
}

internal fun planIcon(kind: String): ImageVector = when (kind) {
    PlanKind.WORK -> Icons.Filled.Work
    PlanKind.STUDY -> Icons.Filled.School
    else -> Icons.Filled.CalendarMonth
}

internal fun planKindName(kind: String, lang: String): String = when (kind) {
    PlanKind.WORK -> loc(lang, "Work", "شغل")
    PlanKind.STUDY -> loc(lang, "Study", "دراسة")
    else -> loc(lang, "Other", "غيره")
}

@Composable
internal fun ToneIcon(icon: ImageVector, tone: SectionTone, size: Dp = 40.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(tone.container), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = tone.content, modifier = Modifier.size(size * 0.52f))
    }
}

/** The device clock, refreshed so countdowns and the "now" line stay right. */
@Composable
internal fun rememberNow(fixed: LocalDateTime?): State<LocalDateTime> =
    produceState(initialValue = fixed ?: LocalDateTime.now(), fixed) {
        if (fixed == null) while (true) {
            value = LocalDateTime.now()
            delay(20_000)
        }
    }

internal fun longDate(date: LocalDate, lang: String): String = com.pocketledger.data.Digits.localize(
    date.format(DateTimeFormatter.ofPattern(if (lang == "ar") "EEEE d MMMM" else "EEEE, d MMMM",
        if (lang == "ar") Locale("ar", "EG") else Locale("en", "EG"))), lang)

internal fun shortDate(date: LocalDate, lang: String): String = com.pocketledger.data.Digits.localize(
    date.format(DateTimeFormatter.ofPattern("d MMMM", if (lang == "ar") Locale("ar", "EG") else Locale("en", "EG"))), lang)

/** Three-letter day names that fit a seven-column grid. */
internal fun dayShort(date: LocalDate, lang: String): String = if (lang == "ar")
    listOf("إثن", "ثلا", "أربع", "خمي", "جمع", "سبت", "أحد")[date.dayOfWeek.value - 1]
else listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")[date.dayOfWeek.value - 1]

/** Title row of a screen, with an optional back button and trailing action. */
@Composable
internal fun LifeHeader(
    title: String, subtitle: String? = null, lang: String,
    onBack: (() -> Unit)? = null, action: @Composable () -> Unit = {},
) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = S.t("back", lang))
            }
            Spacer(Modifier.width(Tokens.spaceXs))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) Text(
                subtitle, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        action()
    }
}

/** Rounded container for a list of rows; a section can give it its own tint. */
@Composable
internal fun GroupCard(modifier: Modifier = Modifier, color: Color = Color.Unspecified, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(Tokens.radiusL), color = color.takeOrElse { MaterialTheme.colorScheme.surface },
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = if (LocalLifeLook.current) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth(),
    ) { Column(Modifier.padding(vertical = Tokens.spaceXs)) { content() } }
}

@Composable
internal fun LifeRow(
    icon: ImageVector, tone: SectionTone, title: String, subtitle: String? = null,
    onClick: (() -> Unit)? = null, chevron: Boolean = false, trailing: @Composable () -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 60.dp).padding(horizontal = Tokens.spaceL, vertical = Tokens.spaceS),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ToneIcon(icon, tone)
        Spacer(Modifier.width(Tokens.spaceM))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (!subtitle.isNullOrBlank()) Text(
                subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing()
        if (chevron) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Square check with a 48dp touch target. Ticking fills it and draws the mark. */
@Composable
internal fun CheckSquare(checked: Boolean, label: String, color: Color, onToggle: () -> Unit) {
    val fill by animateFloatAsState(if (checked) 1f else 0f, spring(0.7f, 500f), label = "check")
    val paper = MaterialTheme.colorScheme.background
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Checkbox, onClick = onToggle)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(26.dp)) {
            val edge = 2.dp.toPx(); val round = CornerRadius(9.dp.toPx())
            val p = fill.coerceIn(0f, 1f)
            drawRoundRect(color, Offset(edge / 2, edge / 2), Size(size.width - edge, size.height - edge), round, style = Stroke(edge))
            if (p > 0f) {
                scale(p) { drawRoundRect(color, cornerRadius = round) }
                val m = ((p - 0.35f) / 0.65f).coerceIn(0f, 1f)
                val a = Offset(size.width * 0.26f, size.height * 0.52f); val b = Offset(size.width * 0.44f, size.height * 0.69f)
                val c = Offset(size.width * 0.75f, size.height * 0.34f)
                if (m > 0f) drawLine(paper, a, a + (b - a) * (m * 2.5f).coerceAtMost(1f), 2.6.dp.toPx(), StrokeCap.Round)
                if (m > 0.4f) drawLine(paper, b, b + (c - b) * ((m - 0.4f) / 0.6f), 2.6.dp.toPx(), StrokeCap.Round)
            }
        }
    }
}

/** The four ways to log a prayer, two to a row so labels fit any width. Tapping the chosen one clears it. */
@Composable
internal fun PrayerStatusPicker(selected: String?, lang: String, onPick: (String?) -> Unit, modifier: Modifier = Modifier,
                                onDark: Boolean = false) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PrayerStatus.all.chunked(2).forEach { pair -> StatusRow(pair, selected, lang, onDark, onPick) }
    }
}

@Composable
private fun StatusRow(keys: List<String>, selected: String?, lang: String, onDark: Boolean, onPick: (String?) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val plain = if (onDark) Color(0x24FFFFFF) else scheme.surface
    val chosen = if (onDark) Color(0xFFFFD97A) else scheme.primary
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        keys.forEach { key ->
            val on = key == selected
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(if (on) chosen else plain)
                    .clickable(role = Role.RadioButton) { onPick(if (on) null else key) },
                contentAlignment = Alignment.Center,
            ) {
                Text(PrayerStatus.name(key, lang), style = MaterialTheme.typography.labelLarge, maxLines = 1,
                    textAlign = TextAlign.Center,
                    color = when { on && onDark -> OnGold; on -> scheme.onPrimary; onDark -> Color.White; else -> scheme.onSurface })
            }
        }
    }
}
