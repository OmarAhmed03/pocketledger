package com.pocketledger.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketledger.data.Adhkar
import com.pocketledger.data.Cities
import com.pocketledger.data.Digits
import com.pocketledger.data.Fasting
import com.pocketledger.data.Hijri
import com.pocketledger.data.LifeData
import com.pocketledger.data.Prayer
import com.pocketledger.data.PrayerStatus
import com.pocketledger.data.PrayerTimes
import com.pocketledger.data.Quran
import com.pocketledger.data.Repository
import java.time.LocalDate
import java.time.LocalDateTime

enum class WorshipDest { MAIN, QURAN, TASBEEH, SETTINGS }

@Composable
fun WorshipSection(
    repo: Repository, lang: String, dest: WorshipDest, onDest: (WorshipDest) -> Unit,
    fixedNow: LocalDateTime? = null,
) {
    BackHandler(enabled = dest != WorshipDest.MAIN) { onDest(WorshipDest.MAIN) }
    val back = { onDest(WorshipDest.MAIN) }
    val now by rememberNow(fixedNow)
    when (dest) {
        WorshipDest.MAIN -> WorshipMain(repo, lang, now, onDest)
        WorshipDest.QURAN -> QuranScreen(repo, lang, now.toLocalDate(), back)
        WorshipDest.TASBEEH -> TasbeehScreen(lang, back)
        WorshipDest.SETTINGS -> WorshipSettingsScreen(repo, lang, now.toLocalDate(), back)
    }
}

// ---------------------------------------------------------------------------
// Main
// ---------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorshipMain(repo: Repository, lang: String, now: LocalDateTime, onDest: (WorshipDest) -> Unit) {
    val data by repo.data.collectAsState()
    val life = data.life
    val today = now.toLocalDate()
    val nowMinute = now.hour * 60 + now.minute
    var daysBack by rememberSaveable { mutableIntStateOf(0) }
    val date = today.minusDays(daysBack.toLong())
    val epochDay = date.toEpochDay()
    val log = life.day(epochDay)
    val times = remember(life.cityKey, life.prayerAdjust, date) { PrayerTimes.forDay(life, date) }
    // Opens on the last prayer that came in and is not logged yet.
    var open by rememberSaveable(daysBack) {
        mutableStateOf(Prayer.all.lastOrNull { (daysBack > 0 || times.getValue(it) <= nowMinute) && it !in log.prayers })
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(Tokens.spaceL)) {
        item(key = "header") {
            LifeHeader(loc(lang, "Worship", "العبادات"),
                "${longDate(date, lang)} · ${Hijri.of(date, life.hijriOffset).label(lang)}", lang) {
                OutlinedIconButton(onClick = { onDest(WorshipDest.SETTINGS) }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.Settings, contentDescription = loc(lang, "Prayer time settings", "إعدادات المواقيت"))
                }
            }
            if (daysBack > 0) TextButton(onClick = { daysBack = 0 }) { Text(loc(lang, "Back to today", "ارجع للنهاردة")) }
            Spacer(Modifier.height(Tokens.spaceS))
        }
        item(key = "prayers") {
            GroupCard {
                Prayer.all.forEach { key ->
                    val minute = times.getValue(key)
                    val passed = daysBack > 0 || minute <= nowMinute
                    PrayerRow(
                        Prayer.name(key, date, lang), Digits.time(minute, lang), log.prayers[key], passed,
                        wait = if (!passed && Prayer.all.firstOrNull { times.getValue(it) > nowMinute } == key)
                            Digits.until(minute - nowMinute, lang) else null,
                        open = open == key, lang = lang, onToggle = { open = if (open == key) null else key },
                        onPick = { s -> repo.updateLife { it.withPrayer(epochDay, key, s) }; if (s != null) open = null },
                    )
                }
            }
        }
        if (daysBack == 0) {
            item(key = "daily") {
                SectionHeader(loc(lang, "Wird and adhkar", "الورد والأذكار"))
                GroupCard {
                    WirdRow(life, lang) { onDest(WorshipDest.QURAN) }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    AdhkarRows(repo, life, epochDay, lang)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    LifeRow(Icons.Filled.TouchApp, prayTone(), loc(lang, "Tasbeeh after prayer", "تسبيح بعد الصلاة"),
                        loc(lang, "33 · 33 · 34", "٣٣ · ٣٣ · ٣٤"), onClick = { onDest(WorshipDest.TASBEEH) }, chevron = true)
                }
            }
            item(key = "fasting") { FastingCard(repo, life, today, lang) }
        }
        item(key = "week") {
            SectionHeader(loc(lang, "Last 7 days", "آخر ٧ أيام"))
            AppCard(Modifier.fillMaxWidth()) {
                WeekGrid(life, today, daysBack, lang) { daysBack = it }
                Spacer(Modifier.height(Tokens.spaceM))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Tokens.spaceL)) {
                    Legend(PrayerStatus.JAMAA, PrayerStatus.name(PrayerStatus.JAMAA, lang))
                    Legend(PrayerStatus.ON_TIME, PrayerStatus.name(PrayerStatus.ON_TIME, lang))
                    Legend(PrayerStatus.LATE, loc(lang, "Late or made up", "متأخرة أو قضاء"))
                }
                Spacer(Modifier.height(Tokens.spaceS))
                Text(loc(lang, "Tap a day to log or fix it.", "دوس على يوم عشان تسجّله أو تعدّله."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(Tokens.spaceL))
        }
    }
}

@Composable
private fun PrayerRow(
    name: String, time: String, status: String?, passed: Boolean, wait: String?, open: Boolean, lang: String,
    onToggle: () -> Unit, onPick: (String?) -> Unit,
) {
    Column {
        Row(
            Modifier.fillMaxWidth()
                .then(if (passed) Modifier.clickable(role = Role.Button, onClick = onToggle) else Modifier)
                .heightIn(min = 54.dp).padding(horizontal = Tokens.spaceL),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            when {
                status != null -> StatusPill(status, lang)
                passed -> Text(loc(lang, "Log it", "سجّلها"), style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary)
                wait != null -> Text(wait, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(time, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End, modifier = Modifier.width(74.dp))
        }
        AnimatedVisibility(open && passed) {
            PrayerStatusPicker(status, lang, onPick,
                Modifier.padding(start = Tokens.spaceM, end = Tokens.spaceM, bottom = Tokens.spaceM))
        }
    }
}

@Composable
private fun StatusPill(status: String, lang: String) {
    val (bg, fg) = when (status) {
        PrayerStatus.JAMAA -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.onPrimary
        PrayerStatus.ON_TIME -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        else -> prayTone().let { it.container to it.content }
    }
    Text(PrayerStatus.name(status, lang), style = MaterialTheme.typography.labelMedium, color = fg,
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(bg).padding(horizontal = 10.dp, vertical = 4.dp))
}

@Composable
private fun WirdRow(life: LifeData, lang: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = Tokens.spaceL, vertical = Tokens.spaceM),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ToneIcon(Icons.Filled.MenuBook, prayTone())
        Spacer(Modifier.width(Tokens.spaceM))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row {
                Text(loc(lang, "Quran wird", "ورد القرآن"), style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                Text(loc(lang, "Juz ${Quran.juzOf(life.nextPage)}", "الجزء ${Digits.of(Quran.juzOf(life.nextPage), "ar")}"),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LinearProgressIndicator(progress = { life.khatmaPages / Quran.PAGES.toFloat() },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                color = prayTone().strong, trackColor = MaterialTheme.colorScheme.surfaceVariant)
            Text(loc(lang, "${life.khatmaPages} of ${Quran.PAGES} pages",
                "${Digits.of(life.khatmaPages, "ar")} من ${Digits.pages(Quran.PAGES, "ar")}"),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AdhkarRows(repo: Repository, life: LifeData, epochDay: Long, lang: String) {
    Adhkar.all.forEachIndexed { i, key ->
        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        val done = key in life.day(epochDay).adhkar
        val toggle = { repo.updateLife { it.withAdhkar(epochDay, key, !done) } }
        LifeRow(
            when (key) { Adhkar.MORNING -> Icons.Filled.LightMode; Adhkar.EVENING -> Icons.Filled.DarkMode
                else -> Icons.Filled.Bedtime },
            prayTone(), Adhkar.name(key, lang),
            if (done) loc(lang, "Done", "خلصت") else null, onClick = toggle,
        ) { CheckSquare(done, Adhkar.name(key, lang), prayTone().strong, toggle) }
    }
}

@Composable
private fun FastingCard(repo: Repository, life: LifeData, today: LocalDate, lang: String) {
    val fastingToday = life.day(today.toEpochDay()).fasting
    val tomorrow = today.plusDays(1)
    val reason = Fasting.suggestion(tomorrow, life.hijriOffset)
    val planned = life.day(tomorrow.toEpochDay()).fasting
    if (!fastingToday && reason == null && !planned) return
    Spacer(Modifier.height(Tokens.spaceM))
    AppCard(Modifier.fillMaxWidth()) {
        if (fastingToday) {
            val maghrib = PrayerTimes.forDay(life, today).getValue(Prayer.MAGHRIB)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(loc(lang, "Fasting today", "صايم النهاردة"), style = MaterialTheme.typography.titleSmall)
                    Text(loc(lang, "Maghrib at ${Digits.time(maghrib, "en")}", "المغرب ${Digits.time(maghrib, "ar")}"),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { repo.updateLife { it.withFasting(today.toEpochDay(), false) } }) {
                    Text(loc(lang, "Not today", "مش النهاردة")) }
            }
            if (reason != null || planned) Spacer(Modifier.height(Tokens.spaceM))
        }
        if (reason != null || planned) Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(loc(lang, "Fast tomorrow?", "صيام بكرة؟"), style = MaterialTheme.typography.titleSmall)
                val why = when (reason) {
                    Fasting.Reason.WHITE_DAY -> loc(lang, "White days", "الأيام البيض")
                    Fasting.Reason.MONDAY -> loc(lang, "Monday", "الإثنين")
                    Fasting.Reason.THURSDAY -> loc(lang, "Thursday", "الخميس")
                    null -> longDate(tomorrow, lang)
                }
                Text("$why · ${Hijri.of(tomorrow, life.hijriOffset).label(lang)}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val toggle = { repo.updateLife { it.withFasting(tomorrow.toEpochDay(), !planned) } }
            if (planned) Button(onClick = toggle) { Text(loc(lang, "Planned", "ناوي")) }
            else OutlinedButton(onClick = toggle) { Text(loc(lang, "I intend to", "نويت")) }
        }
    }
}

@Composable
private fun StatusDot(status: String?, size: Int) {
    val m = Modifier.size(size.dp).clip(CircleShape)
    Box(when (status) {
        PrayerStatus.JAMAA -> m.background(MaterialTheme.colorScheme.primary)
        PrayerStatus.ON_TIME -> m.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
        null -> m.background(MaterialTheme.colorScheme.surfaceVariant)
        else -> m.border(2.dp, prayTone().strong, CircleShape)
    })
}

@Composable
private fun Legend(status: String, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        StatusDot(status, 12)
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun WeekGrid(life: LifeData, today: LocalDate, selected: Int, lang: String, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth()) {
        // Prayer names grow with the text size, so their column does too.
        val names = 58.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceIn(1f, 1.5f)
        Column(Modifier.width(names).padding(top = 32.dp)) {
            Prayer.all.forEach { key ->
                Box(Modifier.height(30.dp), contentAlignment = Alignment.CenterStart) {
                    // "Dhuhr" rather than Jumu'ah: the row covers the whole week.
                    Text(Prayer.name(key, LocalDate.of(2026, 1, 4), lang), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                }
            }
        }
        for (back in 6 downTo 0) {
            val d = today.minusDays(back.toLong())
            val log = life.day(d.toEpochDay())
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(Tokens.radiusS))
                    .background(if (back == selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                    .clickable(role = Role.Button) { onSelect(back) }
                    .semantics { contentDescription = "${longDate(d, lang)}: ${Digits.of(log.prayers.size, lang)}/${Digits.of(5, lang)}" },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.height(32.dp), contentAlignment = Alignment.Center) {
                    Text(dayShort(d, lang), style = MaterialTheme.typography.labelMedium, maxLines = 1,
                        fontWeight = if (back == 0) FontWeight.Bold else FontWeight.Medium)
                }
                Prayer.all.forEach { key ->
                    Box(Modifier.height(30.dp), contentAlignment = Alignment.Center) { StatusDot(log.prayers[key], 20) }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Quran
// ---------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuranScreen(repo: Repository, lang: String, today: LocalDate, onBack: () -> Unit) {
    val data by repo.data.collectAsState()
    val life = data.life
    val day = today.toEpochDay()
    val read = life.day(day).wirdPages
    val haptics = LocalHapticFeedback.current
    var askPage by remember { mutableStateOf(false) }
    fun n(v: Int) = Digits.of(v, lang)

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(Tokens.spaceL)) {
        item(key = "header") {
            LifeHeader(loc(lang, "Quran wird", "ورد القرآن"),
                loc(lang, "${Quran.surahOf(life.nextPage, "en")} · Juz ${Quran.juzOf(life.nextPage)}",
                    "سورة ${Quran.surahOf(life.nextPage, "ar")} · الجزء ${n(Quran.juzOf(life.nextPage))}"), lang, onBack)
            Spacer(Modifier.height(Tokens.spaceS))
        }
        item(key = "today") {
            AppCard(Modifier.fillMaxWidth()) {
                Text(loc(lang, "Read today", "قريت النهاردة"), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth().padding(vertical = Tokens.spaceS), verticalAlignment = Alignment.CenterVertically) {
                    StepButton(Icons.Filled.Remove, loc(lang, "One page less", "قلّل صفحة"), read > 0) {
                        repo.updateLife { it.withWird(day, -1) } }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        // The Arabic zero is a dot, which reads as an empty screen at this size.
                        Text(if (read == 0) loc(lang, "Not yet", "لسه") else n(read),
                            fontSize = 40.sp, lineHeight = 52.sp, fontWeight = FontWeight.Bold)
                        Text(loc(lang, "of ${Digits.pages(life.wirdTarget, "en")}", "من ${Digits.pages(life.wirdTarget, "ar")}"),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    StepButton(Icons.Filled.Add, loc(lang, "One more page", "زوّد صفحة"), true) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        repo.updateLife { it.withWird(day, 1) }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(loc(lang, "Next: page ${life.nextPage}", "واقف عند صفحة ${n(life.nextPage)}"),
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = { askPage = true }) { Text(loc(lang, "Change", "غيّر مكاني")) }
                }
            }
        }
        item(key = "khatma") {
            Row(Modifier.fillMaxWidth().padding(top = Tokens.spaceL, bottom = Tokens.spaceS), verticalAlignment = Alignment.CenterVertically) {
                Text(loc(lang, "Khatma", "الختمة"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(loc(lang, "${Digits.pages(Quran.PAGES - life.khatmaPages, "en")} left",
                    "فاضل ${Digits.pages(Quran.PAGES - life.khatmaPages, "ar")}") +
                    if (life.khatmas > 0) loc(lang, " · ${life.khatmas} completed", " · ختمت ${n(life.khatmas)}") else "",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            AppCard(Modifier.fillMaxWidth()) { JuzGrid(life, lang) }
        }
        item(key = "plan") {
            val finish = Quran.finishDate(life, today)
            val ramadan = Hijri.nextRamadan(today, life.hijriOffset)
            SectionHeader(loc(lang, "Pages a day", "كام صفحة في اليوم؟"))
            AppCard(Modifier.fillMaxWidth()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
                    (listOf(2, 5, 10, 20) + life.wirdTarget).distinct().sorted().forEach { t ->
                        FilterChip(life.wirdTarget == t, { repo.updateLife { it.copy(wirdTarget = t) } }, { Text(n(t)) },
                            modifier = Modifier.heightIn(min = 48.dp))
                    }
                }
                Spacer(Modifier.height(Tokens.spaceS))
                Text(loc(lang, "Finishes ", "تختم ") + shortDate(finish, lang) + " " + n(finish.year),
                    style = MaterialTheme.typography.titleMedium)
                if (ramadan.toEpochDay() - day <= 120) {
                    val needed = Quran.pagesPerDayToFinishBefore(life, today, ramadan)
                    if (finish.isBefore(ramadan)) Text(loc(lang, "Before Ramadan, inshallah", "قبل رمضان إن شاء الله"),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else TextButton(onClick = { repo.updateLife { it.copy(wirdTarget = needed) } },
                        contentPadding = PaddingValues(0.dp)) {
                        Text(loc(lang, "Finish before Ramadan: ${Digits.pages(needed, "en")} a day",
                            "عشان تختم قبل رمضان: ${Digits.pages(needed, "ar")} في اليوم"))
                    }
                }
            }
        }
        item(key = "week") {
            SectionHeader(loc(lang, "Last 7 days", "آخر ٧ أيام"))
            AppCard(Modifier.fillMaxWidth()) { WirdBars(life, today, lang) }
            Spacer(Modifier.height(Tokens.spaceL))
        }
    }
    if (askPage) PageDialog(life.nextPage, lang, onDismiss = { askPage = false }) { p ->
        repo.updateLife { it.withNextPage(p) }; askPage = false
    }
}

@Composable
private fun StepButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    OutlinedIconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(56.dp)) {
        Icon(icon, contentDescription = label)
    }
}

@Composable
private fun JuzGrid(life: LifeData, lang: String) {
    val tone = prayTone()
    val onStrong = if (isDarkTheme()) Color(0xFF2E2405) else Color.White
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        for (rowIndex in 0 until 3) Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            for (col in 1..10) {
                val juz = rowIndex * 10 + col
                val last = if (juz == 30) Quran.PAGES else Quran.juzFirstPage(juz + 1) - 1
                val done = life.khatmaPages >= last
                val current = !done && Quran.juzOf(life.nextPage) == juz
                Box(
                    Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(8.dp))
                        .background(if (done) tone.strong else if (current) tone.container else MaterialTheme.colorScheme.surfaceVariant)
                        .then(if (current) Modifier.border(2.dp, tone.strong, RoundedCornerShape(8.dp)) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(Digits.of(juz, lang), style = MaterialTheme.typography.labelMedium,
                        color = if (done) onStrong else if (current) tone.content else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun WirdBars(life: LifeData, today: LocalDate, lang: String) {
    val pages = (6 downTo 0).map { today.minusDays(it.toLong()) }.map { it to life.day(it.toEpochDay()).wirdPages }
    val max = maxOf(life.wirdTarget, pages.maxOf { it.second })
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        pages.forEach { (d, p) ->
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(Digits.of(p, lang), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Box(Modifier.width(24.dp).height((56f * p / max).dp.coerceAtLeast(3.dp)).clip(RoundedCornerShape(6.dp))
                    .background(if (p == 0) MaterialTheme.colorScheme.outline else if (d == today) MaterialTheme.colorScheme.primary
                        else prayTone().strong))
                Spacer(Modifier.height(4.dp))
                Text(dayShort(d, lang), style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (d == today) FontWeight.Bold else FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun PageDialog(current: Int, lang: String, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    var text by remember { mutableStateOf(current.toString()) }
    // Accept Arabic-Indic digits from an Arabic keyboard.
    val page = text.map { if (it in '٠'..'٩') '0' + (it - '٠') else it }.joinToString("").toIntOrNull()?.takeIf { it in 1..Quran.PAGES }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(loc(lang, "Where are you now?", "واقف فين دلوقتي؟")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
                OutlinedTextField(text, { text = it.take(3) }, singleLine = true, isError = page == null,
                    label = { Text(loc(lang, "Next page to read (1 to 604)", "الصفحة الجاية (من ١ لـ ٦٠٤)")) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                Text(page?.let { loc(lang, Quran.surahOf(it, "en"), "سورة ${Quran.surahOf(it, "ar")}") } ?: "",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(loc(lang, "Madinah mushaf pages. This doesn't count as read today.",
                    "صفحات مصحف المدينة. ده مش بيتحسب من ورد النهاردة."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { Button(enabled = page != null, onClick = { page?.let(onSave) }) { Text(S.t("save", lang)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(S.t("cancel", lang)) } },
    )
}

// ---------------------------------------------------------------------------
// Tasbeeh
// ---------------------------------------------------------------------------

private val tasbeehAr = listOf("سبحان الله", "الحمد لله", "الله أكبر")
private val tasbeehEn = listOf("SubhanAllah", "Alhamdulillah", "Allahu Akbar")
private val tasbeehGoal = listOf(33, 33, 34)

@Composable
private fun TasbeehScreen(lang: String, onBack: () -> Unit) {
    // One running count 0..100; the phrase follows from it.
    var total by rememberSaveable { mutableIntStateOf(0) }
    val haptics = LocalHapticFeedback.current
    val step = when { total < 33 -> 0; total < 66 -> 1; else -> 2 }
    val count = total - step * 33
    val goal = tasbeehGoal[step]
    val finished = total >= 100
    val track = MaterialTheme.colorScheme.surfaceVariant
    val fill = MaterialTheme.colorScheme.primary
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(Tokens.spaceL),
        horizontalAlignment = Alignment.CenterHorizontally) {
        item(key = "header") {
            LifeHeader(loc(lang, "After prayer", "بعد الصلاة"), null, lang, onBack) {
                TextButton(onClick = { total = 0 }) { Text(loc(lang, "Start over", "من الأول")) }
            }
        }
        item(key = "counter") {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Tokens.spaceXl),
                modifier = Modifier.fillMaxWidth().padding(vertical = Tokens.spaceL)) {
                Text(if (lang == "ar") tasbeehAr[step] else tasbeehEn[step], fontSize = 30.sp, lineHeight = 42.sp, fontWeight = FontWeight.Bold)
                Surface(
                    onClick = {
                        if (!finished) {
                            total++
                            // A stronger buzz when a phrase is complete, so it works without looking.
                            haptics.performHapticFeedback(if (total == 33 || total == 66 || total == 100)
                                HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove)
                        }
                    },
                    shape = CircleShape, color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.size(260.dp).semantics { contentDescription = loc(lang, "Count", "سبّح") },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Canvas(Modifier.fillMaxSize().padding(8.dp)) {
                            val w = 12.dp.toPx()
                            val box = Size(size.width - w, size.height - w)
                            val at = Offset(w / 2, w / 2)
                            drawArc(track, 0f, 360f, false, at, box, style = Stroke(w))
                            if (count > 0) drawArc(fill, -90f, direction * 360f * count / goal, false, at, box,
                                style = Stroke(w, cap = StrokeCap.Round))
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(Digits.of(count, lang), fontSize = 72.sp, lineHeight = 84.sp, fontWeight = FontWeight.Bold)
                            Text(loc(lang, "of $goal", "من ${Digits.of(goal, "ar")}"), style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Text(if (finished) loc(lang, "Done. May Allah accept it.", "تقبّل الله")
                    else loc(lang, "Tap anywhere in the circle", "اضغط في أي حتة في الدايرة"),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item(key = "steps") {
            GroupCard {
                tasbeehGoal.forEachIndexed { i, g ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = Tokens.spaceL),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(if (lang == "ar") tasbeehAr[i] else tasbeehEn[i], style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (i == step) FontWeight.SemiBold else FontWeight.Normal, modifier = Modifier.weight(1f))
                        val done = (total - i * 33).coerceIn(0, g)
                        Text(loc(lang, "$done of $g", "${Digits.of(done, "ar")} من ${Digits.of(g, "ar")}"),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Settings
// ---------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorshipSettingsScreen(repo: Repository, lang: String, today: LocalDate, onBack: () -> Unit) {
    val data by repo.data.collectAsState()
    val life = data.life
    val times = remember(life.cityKey, life.prayerAdjust, today) { PrayerTimes.forDay(life, today) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(Tokens.spaceL)) {
        item { LifeHeader(loc(lang, "Prayer times", "مواقيت الصلاة"),
            loc(lang, "Egyptian Survey Authority method", "طريقة الهيئة المصرية العامة للمساحة"), lang, onBack) }
        item { AlertSettings(repo, life, today, lang) }
        item {
            SectionHeader(loc(lang, "City", "المدينة"))
            AppCard(Modifier.fillMaxWidth()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
                    Cities.all.forEach { c ->
                        FilterChip(c.key == life.cityKey, { repo.updateLife { it.copy(cityKey = c.key) } }, { Text(c.name(lang)) })
                    }
                }
            }
        }
        item {
            SectionHeader(loc(lang, "Match your mosque", "ظبّطها على جامعك"))
            GroupCard {
                Prayer.all.forEachIndexed { i, key ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    val adj = life.prayerAdjust[key] ?: 0
                    AdjustRow(Prayer.name(key, today, lang), Digits.time(times.getValue(key), lang), adj, -30..30, lang) { v ->
                        repo.updateLife { it.copy(prayerAdjust = if (v == 0) it.prayerAdjust - key else it.prayerAdjust + (key to v)) }
                    }
                }
            }
        }
        item {
            SectionHeader(loc(lang, "Hijri date", "التاريخ الهجري"))
            GroupCard {
                AdjustRow(Hijri.of(today, life.hijriOffset).label(lang), loc(lang, "Days, to follow the moon sighting", "بالأيام، حسب الرؤية"),
                    life.hijriOffset, -2..2, lang) { v -> repo.updateLife { it.copy(hijriOffset = v) } }
            }
            Spacer(Modifier.height(Tokens.spaceL))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlertSettings(repo: Repository, life: LifeData, today: LocalDate, lang: String) {
    var wanted by remember { mutableStateOf<(LifeData) -> LifeData>({ it }) }
    var blocked by remember { mutableStateOf(false) }
    val ask = rememberNotificationGate { ok -> blocked = !ok; if (ok) repo.updateLife { wanted(it).copy(alertsAsked = true) } }
    fun turnOn(change: (LifeData) -> LifeData) { wanted = change; ask() }
    SectionHeader(loc(lang, "Alerts", "التنبيهات"))
    AppCard(Modifier.fillMaxWidth()) {
        Text(loc(lang, "At prayer time", "وقت الصلاة"), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
            Prayer.all.forEach { key ->
                val on = key in life.notifyPrayers
                FilterChip(on, { if (on) repo.updateLife { it.copy(notifyPrayers = it.notifyPrayers - key) }
                    else turnOn { it.copy(notifyPrayers = it.notifyPrayers + key) } }, { Text(Prayer.name(key, today, lang)) })
            }
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(life.notifyPlan, role = Role.Switch,
            onValueChange = { v -> if (v) turnOn { it.copy(notifyPlan = true) } else repo.updateLife { it.copy(notifyPlan = false) } }),
            verticalAlignment = Alignment.CenterVertically) {
            Text(loc(lang, "10 minutes before tasks and sessions", "قبل المهام والجلسات بعشر دقايق"), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            androidx.compose.material3.Switch(life.notifyPlan, onCheckedChange = null)
        }
        if (blocked) Text(loc(lang, "Notifications are off for this app. Allow them in Android settings.", "الإشعارات مقفولة للتطبيق. افتحها من إعدادات أندرويد."),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        Text(loc(lang, "If alerts come late, take this app off battery saving.", "لو التنبيه بيتأخر، شيل التطبيق من توفير البطارية."),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AdjustRow(title: String, subtitle: String, value: Int, range: IntRange, lang: String, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = Tokens.spaceL, vertical = Tokens.spaceS), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OutlinedIconButton(onClick = { onChange(value - 1) }, enabled = value > range.first, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Filled.Remove, contentDescription = loc(lang, "Less: $title", "قلّل: $title")) }
        Text((if (value > 0) "+" else if (value < 0) "−" else "") + Digits.of(kotlin.math.abs(value), lang),
            style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.width(48.dp))
        OutlinedIconButton(onClick = { onChange(value + 1) }, enabled = value < range.last, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Filled.Add, contentDescription = loc(lang, "More: $title", "زوّد: $title")) }
    }
}
