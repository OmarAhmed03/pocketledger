package com.pocketledger.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import kotlinx.coroutines.launch
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Color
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
        WorshipDest.MAIN -> WorshipMain(repo, lang, now, animate = fixedNow == null, onDest)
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
private fun WorshipMain(repo: Repository, lang: String, now: LocalDateTime, animate: Boolean, onDest: (WorshipDest) -> Unit) {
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

    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize(), state = list) {
        item(key = "sky") {
            PrayerHero(life, now, lang, animate, action = {
                IconButton(onClick = { onDest(WorshipDest.SETTINGS) }, modifier = Modifier.size(48.dp).clip(CircleShape).background(Color(0x33000000))) {
                    Icon(Icons.Filled.Settings, contentDescription = loc(lang, "Prayer time settings", "إعدادات المواقيت"))
                }
            }, below = {
                Column(Modifier.padding(horizontal = Tokens.spaceM).padding(bottom = Tokens.spaceL), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (daysBack > 0) Row(Modifier.fillMaxWidth().padding(start = Tokens.spaceS), verticalAlignment = Alignment.CenterVertically) {
                        Text(longDate(date, lang), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = { daysBack = 0 }, colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFFFE09A))) {
                            Text(loc(lang, "Back to today", "ارجع للنهاردة")) }
                    }
                    val flicker = rememberFlicker()
                    CappedTextScale(1.15f) {
                        Row(Modifier.fillMaxWidth()) {
                            Prayer.all.forEachIndexed { i, key ->
                                val minute = times.getValue(key)
                                val passed = daysBack > 0 || minute <= nowMinute
                                val status = log.prayers[key]
                                PrayerLamp(Prayer.name(key, date, lang), Digits.time(minute, lang, marker = false),
                                    status?.let { PrayerStatus.name(it, lang) } ?: if (passed) loc(lang, "Log it", "سجّلها") else null,
                                    status, passed, open == key, swingAll = log.prayers.size == Prayer.all.size, index = i, flicker = flicker,
                                    onClick = { open = if (open == key) null else key }, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                    val shown = open?.takeIf { daysBack > 0 || times.getValue(it) <= nowMinute }
                    AnimatedVisibility(shown != null) {
                        PrayerStatusPicker(shown?.let { log.prayers[it] }, lang, onDark = true, modifier = Modifier.padding(top = Tokens.spaceM), onPick = { s ->
                            shown?.let { key -> repo.updateLife { it.withPrayer(epochDay, key, s) } }
                            if (s != null) open = null
                        })
                    }
                    val n = log.prayers.size
                    Text(if (n == Prayer.all.size) loc(lang, "All five logged. May Allah accept them.", "الخمس صلوات اتسجّلوا. تقبّل الله")
                        else loc(lang, "$n of 5 logged", "سجّلت ${Digits.of(n, "ar")} من ٥"),
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = Tokens.spaceS))
                }
            }) {
                Text(loc(lang, "Worship", "العبادات"), style = MaterialTheme.typography.bodyMedium)
                Text("${longDate(today, lang)} · ${Hijri.of(today, life.hijriOffset).label(lang)}", style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (daysBack == 0) {
            item(key = "daily") {
                Column(Modifier.padding(horizontal = Tokens.spaceL).padding(top = Tokens.spaceL)) {
                    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Tokens.spaceM)) {
                        WirdTile(life, epochDay, lang, Modifier.weight(1f).fillMaxHeight()) { onDest(WorshipDest.QURAN) }
                        TasbeehTile(lang, Modifier.weight(1f).fillMaxHeight()) { onDest(WorshipDest.TASBEEH) }
                    }
                    SectionHeader(loc(lang, "Adhkar", "الأذكار"))
                    AdhkarRows(repo, life, epochDay, lang)
                }
            }
            item(key = "fasting") { Column(Modifier.padding(horizontal = Tokens.spaceL)) { FastingCard(repo, life, today, lang) } }
        }
        item(key = "week") {
            Column(Modifier.padding(horizontal = Tokens.spaceL)) {
                SectionHeader(loc(lang, "Last 7 days", "آخر ٧ أيام"))
                WeekGrid(life, today, daysBack, lang) { back -> daysBack = back; scope.launch { list.animateScrollToItem(0) } }
                Spacer(Modifier.height(Tokens.spaceM))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Tokens.spaceL)) {
                    Legend(PrayerStatus.JAMAA, PrayerStatus.name(PrayerStatus.JAMAA, lang))
                    Legend(PrayerStatus.ON_TIME, PrayerStatus.name(PrayerStatus.ON_TIME, lang))
                    Legend(PrayerStatus.LATE, loc(lang, "Late or made up", "متأخرة أو قضاء"))
                }
                Spacer(Modifier.height(Tokens.spaceS))
                Text(loc(lang, "Tap a day to log or fix it.", "دوس على يوم عشان تسجّله أو تعدّله."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(Tokens.spaceL))
            }
        }
    }
    StatusBarCover(list)
    }
}

@Composable
private fun WirdTile(life: LifeData, epochDay: Long, lang: String, modifier: Modifier, onClick: () -> Unit) {
    val tone = prayTone(); val read = life.day(epochDay).wirdPages
    val part by animateFloatAsState((read / life.wirdTarget.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f), tween(600), label = "wird")
    Surface(onClick = onClick, shape = RoundedCornerShape(24.dp), color = tone.container, contentColor = tone.content, modifier = modifier) {
        Column(Modifier.padding(Tokens.spaceL)) {
            Icon(Icons.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(28.dp))
            Spacer(Modifier.height(Tokens.spaceS))
            Text(loc(lang, "Quran wird", "ورد القرآن"), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(loc(lang, "$read of ${Digits.pages(life.wirdTarget, "en")}",
                "${Digits.of(read, "ar")} من ${Digits.pages(life.wirdTarget, "ar")}"), style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(Tokens.spaceS))
            LinearProgressIndicator(progress = { part }, modifier = Modifier.fillMaxWidth().height(9.dp).clip(CircleShape),
                color = lampGold(), trackColor = tone.content.copy(alpha = 0.14f), gapSize = 0.dp, drawStopIndicator = {})
        }
    }
}

private val TasbeehNight = Color(0xFF0B2A26)

@Composable
private fun TasbeehTile(lang: String, modifier: Modifier, onClick: () -> Unit) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Surface(onClick = onClick, shape = RoundedCornerShape(24.dp), color = TasbeehNight, contentColor = Color.White, modifier = modifier) {
        Column(Modifier.drawBehind {
            // A few beads of the string, cropped by the far corner.
            val r = 50.dp.toPx(); val at = Offset(if (rtl) 8.dp.toPx() else size.width - 8.dp.toPx(), size.height + 8.dp.toPx())
            for (i in 0 until 16) { val a = i * kotlin.math.PI / 8
                drawCircle(BeadGold, 7.dp.toPx(), at + Offset((r * kotlin.math.cos(a)).toFloat(), (r * kotlin.math.sin(a)).toFloat())) }
        }.padding(Tokens.spaceL)) {
            Icon(Icons.Filled.TouchApp, contentDescription = null, modifier = Modifier.size(28.dp))
            Spacer(Modifier.height(Tokens.spaceS))
            Text(loc(lang, "Tasbeeh after prayer", "تسبيح بعد الصلاة"), style = MaterialTheme.typography.titleMedium)
            // Room for the beads.
            Spacer(Modifier.height(46.dp))
        }
    }
}

@Composable
private fun AdhkarRows(repo: Repository, life: LifeData, epochDay: Long, lang: String) {
    Column(verticalArrangement = Arrangement.spacedBy(Tokens.spaceXs)) {
        Adhkar.all.forEach { key ->
            val done = key in life.day(epochDay).adhkar
            val toggle = { repo.updateLife { it.withAdhkar(epochDay, key, !done) } }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(Tokens.radiusL)).background(prayTone().container)
                .clickable(role = Role.Button, onClick = toggle).heightIn(min = 56.dp).padding(start = Tokens.spaceXs, end = Tokens.spaceL),
                verticalAlignment = Alignment.CenterVertically) {
                CheckSquare(done, Adhkar.name(key, lang), prayTone().strong, toggle)
                Column(Modifier.weight(1f)) {
                    Text(Adhkar.name(key, lang), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    if (done) Text(loc(lang, "Done", "خلصت"), style = MaterialTheme.typography.bodySmall, color = prayTone().content)
                }
                Icon(when (key) { Adhkar.MORNING -> Icons.Filled.LightMode; Adhkar.EVENING -> Icons.Filled.DarkMode
                    else -> Icons.Filled.Bedtime }, contentDescription = null, tint = prayTone().content, modifier = Modifier.size(22.dp))
            }
        }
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
    val gold = lampGold(); val empty = MaterialTheme.colorScheme.surfaceVariant
    Canvas(Modifier.size(size.dp)) {
        val r = this.size.minDimension / 2
        when (status) {
            // In group has a halo, on time is plain, late is a ring: told apart by shape, not colour.
            PrayerStatus.JAMAA -> { drawCircle(gold, r, alpha = 0.32f); drawCircle(gold, r * 0.72f) }
            PrayerStatus.ON_TIME -> drawCircle(gold, r * 0.72f)
            null -> drawCircle(empty, r * 0.72f)
            else -> drawCircle(gold, r * 0.62f, style = Stroke(r * 0.24f))
        }
    }
}

@Composable
private fun Legend(status: String, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        StatusDot(status, 18)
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
                    Box(Modifier.height(30.dp), contentAlignment = Alignment.Center) { StatusDot(log.prayers[key], 28) }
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

    val list = rememberLazyListState()
    Box(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize(), state = list) {
        item(key = "mushaf") {
            CompositionLocalProvider(LocalContentColor provides Color.White) {
                Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xFF0F4A3A), Color(0xFF0B352B))))
                    .statusBarsPadding().padding(horizontal = Tokens.spaceL).padding(top = Tokens.spaceS, bottom = Tokens.spaceM),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    DarkHeader(loc(lang, "Quran wird", "ورد القرآن"),
                        loc(lang, "${Quran.surahOf(life.nextPage, "en")} · Juz ${Quran.juzOf(life.nextPage)}",
                            "سورة ${Quran.surahOf(life.nextPage, "ar")} · الجزء ${n(Quran.juzOf(life.nextPage))}"), lang, onBack)
                    Mushaf(life.nextPage, read >= life.wirdTarget, lang, Modifier.padding(vertical = Tokens.spaceM))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(loc(lang, "$read of ${Digits.pages(life.wirdTarget, "en")}", "${n(read)} من ${Digits.pages(life.wirdTarget, "ar")}"),
                                style = MaterialTheme.typography.titleLarge)
                            Text(if (read >= life.wirdTarget) loc(lang, "Today's wird is done", "خلصت ورد النهاردة") else loc(lang, "Read today", "قريت النهاردة"),
                                style = MaterialTheme.typography.bodySmall, color = Color(0xFFD6E9DF))
                        }
                        IconButton(onClick = { repo.updateLife { it.withWird(day, -1) } }, enabled = read > 0,
                            modifier = Modifier.size(48.dp).clip(CircleShape).background(Color(0x24FFFFFF))) {
                            Icon(Icons.Filled.Remove, contentDescription = loc(lang, "One page less", "قلّل صفحة")) }
                        Spacer(Modifier.width(Tokens.spaceS))
                        Button(onClick = { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); repo.updateLife { it.withWird(day, 1) } },
                            colors = ButtonDefaults.buttonColors(containerColor = BeadGold, contentColor = OnGold),
                            contentPadding = PaddingValues(horizontal = 16.dp), modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(loc(lang, "Read a page", "قريت صفحة")) }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(loc(lang, "Next: page ${life.nextPage}", "واقف عند صفحة ${n(life.nextPage)}"),
                            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = { askPage = true }, colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFFFE09A))) {
                            Text(loc(lang, "Change", "غيّر مكاني")) }
                    }
                }
            }
        }
        item(key = "khatma") {
            Column(Modifier.padding(horizontal = Tokens.spaceL)) {
            Row(Modifier.fillMaxWidth().padding(top = Tokens.spaceL, bottom = Tokens.spaceS), verticalAlignment = Alignment.CenterVertically) {
                Text(loc(lang, "Khatma", "الختمة"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(loc(lang, "${Digits.pages(Quran.PAGES - life.khatmaPages, "en")} left",
                    "فاضل ${Digits.pages(Quran.PAGES - life.khatmaPages, "ar")}") +
                    if (life.khatmas > 0) loc(lang, " · ${life.khatmas} completed", " · ختمت ${n(life.khatmas)}") else "",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            JuzGrid(life, lang)
            }
        }
        item(key = "plan") {
            val finish = Quran.finishDate(life, today)
            val ramadan = Hijri.nextRamadan(today, life.hijriOffset)
            Column(Modifier.padding(horizontal = Tokens.spaceL)) {
                SectionHeader(loc(lang, "Pages a day", "كام صفحة في اليوم؟"))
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
            Column(Modifier.padding(horizontal = Tokens.spaceL)) {
                SectionHeader(loc(lang, "Last 7 days", "آخر ٧ أيام"))
                WirdBars(life, today, lang)
                Spacer(Modifier.height(Tokens.spaceL))
            }
        }
    }
    StatusBarCover(list)
    }
    if (askPage) PageDialog(life.nextPage, lang, onDismiss = { askPage = false }) { p ->
        repo.updateLife { it.withNextPage(p) }; askPage = false
    }
}

/** Title row over a dark picture. */
@Composable
private fun DarkHeader(title: String, subtitle: String?, lang: String, onBack: () -> Unit, action: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = S.t("back", lang)) }
        Spacer(Modifier.width(Tokens.spaceXs))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Color(0xFFD6E9DF))
        }
        action()
    }
}

/** Thirty niches; the one being read fills as its pages are. */
@Composable
private fun JuzGrid(life: LifeData, lang: String) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        for (rowIndex in 0 until 3) Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            for (col in 1..10) {
                val juz = rowIndex * 10 + col
                val first = Quran.juzFirstPage(juz)
                val last = if (juz == 30) Quran.PAGES else Quran.juzFirstPage(juz + 1) - 1
                JuzNiche(juz, ((life.khatmaPages - first + 1) / (last - first + 1).toFloat()).coerceIn(0f, 1f), lang, Modifier.weight(1f))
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
                    .background(if (p == 0) MaterialTheme.colorScheme.outline else if (d == today) MaterialTheme.colorScheme.primary else lampGold()))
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
    val picture = LocalPictureOnTop.current
    LaunchedEffect(Unit) { picture.value = true }
    val tap = {
        if (!finished) {
            total++
            // A stronger buzz when a phrase is complete, so it works without looking.
            haptics.performHapticFeedback(if (total == 33 || total == 66 || total == 100)
                HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove)
        }
    }

    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Column(Modifier.fillMaxSize().background(TasbeehNight).statusBarsPadding().padding(Tokens.spaceS)) {
            DarkHeader(loc(lang, "After prayer", "بعد الصلاة"), null, lang, onBack) {
                TextButton(onClick = { total = 0 }, colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) {
                    Text(loc(lang, "Start over", "من الأول")) }
            }
            // The whole middle of the screen counts, so it can be used without aiming.
            Column(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(26.dp))
                .clickable(role = Role.Button, onClick = tap).semantics { contentDescription = loc(lang, "Count", "سبّح") }
                .padding(Tokens.spaceS),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                AnimatedContent(step, transitionSpec = {
                    (fadeIn(tween(450)) + slideInVertically(tween(450)) { it / 4 }).togetherWith(fadeOut(tween(150)))
                }, label = "phrase") { i ->
                    if (lang == "ar") Text(tasbeehAr[i], fontFamily = Amiri, fontWeight = FontWeight.Bold, fontSize = 38.sp, lineHeight = 64.sp)
                    else Text(tasbeehEn[i], style = MaterialTheme.typography.displaySmall)
                }
                Spacer(Modifier.height(Tokens.spaceM))
                Misbaha(count, goal, total, Modifier.weight(1f, fill = false).widthIn(max = 340.dp).aspectRatio(1f)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        // The Arabic zero is a dot, which reads as an empty ring at this size.
                        CappedTextScale(1.15f) {
                            if (count == 0) Text(if (total == 0) loc(lang, "Start", "ابدأ") else loc(lang, "Go on", "كمّل"), fontSize = 40.sp, lineHeight = 84.sp,
                                style = MaterialTheme.typography.displaySmall)
                            else Text(Digits.of(count, lang), fontSize = 72.sp, lineHeight = 84.sp, style = MaterialTheme.typography.displaySmall)
                        }
                        Text(loc(lang, "of $goal", "من ${Digits.of(goal, "ar")}"), style = MaterialTheme.typography.bodyMedium, color = Color(0xFFD6E9DF))
                    }
                }
                Spacer(Modifier.height(Tokens.spaceM))
                Text(if (finished) loc(lang, "Done. May Allah accept it.", "تقبّل الله")
                    else loc(lang, "Tap anywhere", "اضغط في أي حتة"), style = MaterialTheme.typography.bodyMedium)
            }
            Row(Modifier.fillMaxWidth().padding(Tokens.spaceXs).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
                CappedTextScale(1.15f) {
                    tasbeehGoal.forEachIndexed { i, g ->
                        val on = i == step && !finished; val done = (total - i * 33).coerceIn(0, g)
                        Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(if (on) BeadGold else Color(0x17FFFFFF))
                            .padding(horizontal = Tokens.spaceXs, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            val ink = if (on) OnGold else Color.White
                            Text(if (lang == "ar") tasbeehAr[i] else tasbeehEn[i], style = MaterialTheme.typography.labelLarge, color = ink, textAlign = TextAlign.Center)
                            Text(loc(lang, "$done of $g", "${Digits.of(done, "ar")} من ${Digits.of(g, "ar")}"), style = MaterialTheme.typography.labelMedium, color = ink)
                        }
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
