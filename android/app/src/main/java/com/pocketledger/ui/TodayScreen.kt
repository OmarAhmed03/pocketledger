package com.pocketledger.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketledger.data.Adhkar
import com.pocketledger.data.AppData
import com.pocketledger.data.Cities
import com.pocketledger.data.DayEntry
import com.pocketledger.data.DayPlan
import com.pocketledger.data.Digits
import com.pocketledger.data.Hijri
import com.pocketledger.data.LifeData
import com.pocketledger.data.PlanItem
import com.pocketledger.data.Prayer
import com.pocketledger.data.PrayerStatus
import com.pocketledger.data.PrayerTimes
import com.pocketledger.data.Reports
import com.pocketledger.data.Repository
import com.pocketledger.data.Usage
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * The day in one place: prayers are the anchors, and adhkar, wird, tasks and
 * study sessions sit between them.
 */
@Composable
fun TodayScreen(
    repo: Repository, lang: String,
    onOpenWorship: () -> Unit, onOpenQuran: () -> Unit, onOpenMoney: () -> Unit,
    onAddItem: () -> Unit, onEditItem: (PlanItem) -> Unit,
    fixedNow: LocalDateTime? = null,
) {
    val data by repo.data.collectAsState()
    val now by rememberNow(fixedNow)
    val life = data.life
    val today = now.toLocalDate()
    val day = today.toEpochDay()
    val nowMinute = now.hour * 60 + now.minute
    val view = remember(life, now) { DayPlan.build(life, now) }
    var openPrayer by rememberSaveable { mutableStateOf<String?>(null) }

    val list = rememberLazyListState()
    Box(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize(), state = list) {
        item(key = "hero") {
            PrayerHero(life, now, lang, animate = fixedNow == null, fromDawn = true, sheet = true, onClick = onOpenWorship) {
                Text(longDate(today, lang), style = MaterialTheme.typography.bodyMedium)
                Text("${Hijri.of(today, life.hijriOffset).label(lang)} · ${Cities.of(life.cityKey).name(lang)}",
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
        item(key = "live") {
            Column(Modifier.padding(horizontal = Tokens.spaceL)) {
                life.activeFocus?.let { RunningFocusCard(repo, it, lang, Modifier.padding(top = Tokens.spaceXs)) }
                AlertsOffer(repo, life, lang)
            }
        }
        item(key = "title") {
            Row(Modifier.fillMaxWidth().padding(horizontal = Tokens.spaceL, vertical = Tokens.spaceS),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                Text(loc(lang, "Your day", "خط اليوم"), style = MaterialTheme.typography.titleLarge)
                Text(loc(lang, "${view.done} of ${view.total} done",
                    "خلصت ${Digits.of(view.done, "ar")} من ${Digits.of(view.total, "ar")}"),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DayRing(view.done, view.total)
            }
        }
        item(key = "timeline") {
            Column(Modifier.padding(horizontal = Tokens.spaceL)) {
                view.timeline.forEach { e ->
                    when (e) {
                        is DayEntry.PrayerEntry -> PrayerAnchor(
                            e, today, lang, passed = e.minute <= nowMinute, open = openPrayer == e.prayer,
                            onToggle = { openPrayer = if (openPrayer == e.prayer) null else e.prayer },
                            onPick = { s -> repo.updateLife { it.withPrayer(day, e.prayer, s) }; openPrayer = null },
                        )
                        is DayEntry.NowEntry -> RailRow(Digits.time(e.minute, lang, marker = false),
                            timeColor = gymTone().strong, node = {
                                Box(Modifier.size(13.dp).clip(CircleShape).background(gymTone().strong))
                            }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(loc(lang, "Now", "دلوقتي"), style = MaterialTheme.typography.labelLarge,
                                    color = gymTone().strong, modifier = Modifier.padding(top = 6.dp, bottom = 6.dp, end = 8.dp))
                                Box(Modifier.weight(1f).height(2.dp).clip(CircleShape).background(gymTone().strong))
                            }
                        }
                        is DayEntry.AdhkarEntry -> RailRow {
                            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(Tokens.radiusL)).background(prayTone().container)
                                .padding(horizontal = Tokens.spaceXs, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                CheckSquare(e.done, Adhkar.name(e.key, lang), prayTone().strong) {
                                    repo.updateLife { it.withAdhkar(day, e.key, !e.done) }
                                }
                                Text(Adhkar.name(e.key, lang), style = MaterialTheme.typography.bodyLarge,
                                    textDecoration = if (e.done) TextDecoration.LineThrough else null,
                                    color = if (e.done) MaterialTheme.colorScheme.onSurfaceVariant
                                    else MaterialTheme.colorScheme.onSurface)
                            }
                        }
                        is DayEntry.WirdEntry -> RailRow { WirdCard(life, e, lang, onOpenQuran) }
                        is DayEntry.ItemEntry -> RailRow(Digits.time(e.minute, lang, marker = false)) {
                            GroupCard(Modifier.padding(vertical = 3.dp), planTone(e.item.kind).container) {
                                PlanRow(e.item, lang, planSubtitle(e.item, lang, withDate = false, today = today),
                                    onToggle = { repo.updateLife { it.withItemDone(e.item.id, !e.item.done) } },
                                    onOpen = { onEditItem(e.item) })
                            }
                        }
                    }
                }
            }
        }
        item(key = "anytime") {
            Column(Modifier.padding(horizontal = Tokens.spaceL)) {
            if (view.anytime.isNotEmpty()) {
                SectionHeader(loc(lang, "Any time today", "في أي وقت النهاردة"))
                GroupCard {
                    view.anytime.forEachIndexed { i, item ->
                        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        val late = item.epochDay != null && item.epochDay < day
                        PlanRow(item, lang,
                            if (late) loc(lang, "Left from ", "فاضلة من ") + planSubtitle(item, lang, true, today)
                            else planSubtitle(item, lang, false, today),
                            late = late,
                            onToggle = { repo.updateLife { it.withItemDone(item.id, !item.done) } },
                            onOpen = { onEditItem(item) })
                    }
                }
            }
            Spacer(Modifier.height(Tokens.spaceM))
            OutlinedButton(onClick = onAddItem, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(Tokens.spaceS))
                Text(loc(lang, "Add to your day", "ضيف حاجة ليومك"))
            }
            }
        }
        item(key = "money") {
            Spacer(Modifier.height(Tokens.spaceM))
            MoneyStrip(data, lang, Modifier.padding(horizontal = Tokens.spaceL), onOpenMoney)
            Spacer(Modifier.height(Tokens.spaceL))
        }
    }
    StatusBarCover(list)
    }
}

/** How much of the day is done, as a ring; the words beside it give the numbers. */
@Composable
private fun DayRing(done: Int, total: Int) {
    val part by animateFloatAsState(if (total == 0) 0f else done / total.toFloat(), tween(700), label = "day")
    val track = MaterialTheme.colorScheme.surfaceVariant; val gold = lampGold()
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    Canvas(Modifier.size(50.dp)) {
        val w = 7.dp.toPx(); val at = Offset(w / 2, w / 2); val box = Size(size.width - w, size.height - w)
        drawArc(track, 0f, 360f, false, at, box, style = Stroke(w))
        if (part > 0f) drawArc(gold, -90f, direction * 360f * part, false, at, box, style = Stroke(w, cap = StrokeCap.Round))
    }
}

/**
 * The sky at this moment with the next prayer over it, up behind the status bar.
 * [sheet] rounds the page below into it; [below] continues the city downwards.
 */
@Composable
internal fun PrayerHero(
    life: LifeData, now: LocalDateTime, lang: String, animate: Boolean, fromDawn: Boolean = false, sheet: Boolean = false,
    onClick: (() -> Unit)? = null, action: (@Composable () -> Unit)? = null, below: (@Composable () -> Unit)? = null,
    header: @Composable () -> Unit,
) {
    val next = remember(life, now) { PrayerTimes.next(life, now) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val times = remember(life.cityKey, life.prayerAdjust, now.toLocalDate()) { PrayerTimes.forDay(life, now.toLocalDate()) }
    val sky = remember(times, rtl) { Sky(times, rtl) }
    val minute = rememberSkyMinute(sky, now.hour * 60 + now.minute, animate, fromDawn)
    val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val dim = skyDim()
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        // The wall under the skyline takes the city's colour, so the two read as one building.
        Column(Modifier.fillMaxWidth().drawBehind { drawRect(sky.colors(minute.value).near); drawRect(dim) }) {
            Box(Modifier.fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)) {
                SkyScene(sky, Prayer.all.map { times.getValue(it) }, minute, Modifier.matchParentSize())
                Column(Modifier.fillMaxWidth().heightIn(min = 312.dp + status).padding(top = status + 14.dp, start = 20.dp, end = 20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { header() }
                        action?.invoke()
                    }
                    Spacer(Modifier.height(Tokens.spaceXs))
                    Text(loc(lang, "Next prayer ", "الصلاة الجاية ") + Digits.until(next.inMinutes, lang),
                        style = MaterialTheme.typography.bodyLarge)
                    Text("${Prayer.name(next.prayer, next.date, lang)} ${Digits.time(next.minute, lang, marker = false)}",
                        style = MaterialTheme.typography.displaySmall)
                }
                if (sheet) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(24.dp)
                    .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).background(MaterialTheme.colorScheme.background))
            }
            below?.invoke()
        }
    }
}

/** Time column, rail with an optional node, and content. */
@Composable
private fun RailRow(
    time: String = "", timeColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    node: (@Composable () -> Unit)? = null, content: @Composable () -> Unit,
) {
    // Grows with the text size, so a time like 12:48 always fits on its line.
    val timeWidth = with(LocalDensity.current) { 46.sp.toDp() }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
        Text(time, style = MaterialTheme.typography.bodySmall, color = timeColor, maxLines = 1,
            modifier = Modifier.width(timeWidth))
        Box(Modifier.width(28.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
            Box(Modifier.width(2.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
            node?.invoke()
        }
        Spacer(Modifier.width(Tokens.spaceXs))
        Box(Modifier.weight(1f)) { content() }
    }
}

@Composable
private fun PrayerAnchor(
    e: DayEntry.PrayerEntry, date: LocalDate, lang: String, passed: Boolean, open: Boolean,
    onToggle: () -> Unit, onPick: (String?) -> Unit,
) {
    val logged = e.status != null
    RailRow(Digits.time(e.minute, lang, marker = false), node = {
        if (logged) Box(Modifier.size(28.dp).clip(CircleShape).background(lampGold().copy(alpha = 0.25f)).padding(4.dp).clip(CircleShape).background(lampGold()),
            contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Check, contentDescription = null, tint = OnGold,
                modifier = Modifier.size(14.dp))
        } else Box(Modifier.size(18.dp).clip(CircleShape).background(MaterialTheme.colorScheme.background)
            .border(2.5.dp, lampGold(), CircleShape))
    }) {
        Column {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(Tokens.radiusS))
                    .then(if (passed) Modifier.clickable(role = Role.Button, onClick = onToggle) else Modifier)
                    .heightIn(min = 48.dp).padding(horizontal = Tokens.spaceXs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(Prayer.name(e.prayer, date, lang), style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f))
                if (passed) Text(
                    e.status?.let { PrayerStatus.name(it, lang) } ?: loc(lang, "Log it", "سجّلها"),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (logged) prayTone().content else MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.clip(CircleShape).background(if (logged) prayTone().container else MaterialTheme.colorScheme.primary)
                        .padding(horizontal = if (logged) 12.dp else 16.dp, vertical = if (logged) 4.dp else 6.dp))
            }
            AnimatedVisibility(open && passed) {
                PrayerStatusPicker(e.status, lang, onPick, Modifier.padding(bottom = Tokens.spaceS))
            }
        }
    }
}

@Composable
private fun WirdCard(life: LifeData, e: DayEntry.WirdEntry, lang: String, onClick: () -> Unit) {
    val done = e.pages >= e.target
    GroupCard(Modifier.padding(vertical = 3.dp), prayTone().container) {
        LifeRow(
            Icons.Filled.MenuBook, prayTone(), loc(lang, "Quran wird", "ورد القرآن"),
            if (done) loc(lang, "Done · ${Digits.pages(e.pages, "en")} today", "خلص · ${Digits.pages(e.pages, "ar")} النهاردة")
            else if (e.pages > 0) loc(lang, "${e.pages} of ${e.target} pages",
                "${Digits.of(e.pages, "ar")} من ${Digits.pages(e.target, "ar")}")
            else loc(lang, "${Digits.pages(e.target, "en")}, from page ${life.nextPage}",
                "${Digits.pages(e.target, "ar")}، من صفحة ${Digits.of(life.nextPage, "ar")}"),
            onClick = onClick, chevron = true,
        )
    }
}

@Composable
private fun MoneyStrip(data: AppData, lang: String, modifier: Modifier, onClick: () -> Unit) {
    val currency = data.settings.currency
    val spent = remember(data) { Usage.spentOn(data) }
    val budget = remember(data) { Reports.budgetStatuses(data).firstOrNull { it.budget.categoryId == null } }
    Surface(
        onClick = onClick, shape = RoundedCornerShape(Tokens.radiusL), color = MaterialTheme.colorScheme.surface,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(Tokens.spaceL), verticalAlignment = Alignment.CenterVertically) {
            ToneIcon(Icons.Filled.AccountBalanceWallet, moneyTone())
            Spacer(Modifier.width(Tokens.spaceM))
            Column(Modifier.weight(1f)) {
                Text(loc(lang, "Spent today", "مصاريف النهاردة"), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                MoneyText(spent, currency, lang)
            }
            if (budget != null) Column(horizontalAlignment = Alignment.End) {
                val left = budget.budget.amountCents - budget.spentCents
                Text(if (left >= 0) loc(lang, "Left this month", "فاضل في ميزانية الشهر")
                    else S.t("over_budget", lang), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                MoneyText(kotlin.math.abs(left), currency, lang, color =
                    if (left >= 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error)
            }
        }
    }
}
