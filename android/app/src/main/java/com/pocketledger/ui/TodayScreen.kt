package com.pocketledger.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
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

private val HeroGreen = Color(0xFF14532D)
private val HeroSoft = Color(0xFFD9EAD3)
private val HeroTrack = Color(0xFF3F7355)
private val HeroNow = Color(0xFFE3B341)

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

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(Tokens.spaceL)) {
        item(key = "header") {
            LifeHeader(longDate(today, lang),
                "${Hijri.of(today, life.hijriOffset).label(lang)} · ${Cities.of(life.cityKey).name(lang)}", lang)
            Spacer(Modifier.height(Tokens.spaceS))
        }
        item(key = "hero") { NextPrayerHero(life, now, lang, onOpenWorship) }
        item(key = "live") {
            life.activeFocus?.let { RunningFocusCard(repo, it, lang, Modifier.padding(top = Tokens.spaceM)) }
            AlertsOffer(repo, life, lang)
        }
        item(key = "title") {
            Row(Modifier.fillMaxWidth().padding(top = Tokens.spaceL, bottom = Tokens.spaceS),
                verticalAlignment = Alignment.CenterVertically) {
                Text(loc(lang, "Your day", "خط اليوم"), style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f))
                Text(loc(lang, "${view.done} of ${view.total} done",
                    "خلصت ${Digits.of(view.done, "ar")} من ${Digits.of(view.total, "ar")}"),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item(key = "timeline") {
            Column {
                view.timeline.forEach { e ->
                    when (e) {
                        is DayEntry.PrayerEntry -> PrayerAnchor(
                            e, today, lang, passed = e.minute <= nowMinute, open = openPrayer == e.prayer,
                            onToggle = { openPrayer = if (openPrayer == e.prayer) null else e.prayer },
                            onPick = { s -> repo.updateLife { it.withPrayer(day, e.prayer, s) }; openPrayer = null },
                        )
                        is DayEntry.NowEntry -> RailRow(Digits.time(e.minute, lang, marker = false),
                            timeColor = warningColor(), node = {
                                Box(Modifier.size(12.dp).clip(CircleShape).background(HeroNow))
                            }) {
                            Text(loc(lang, "Now", "دلوقتي"), style = MaterialTheme.typography.labelMedium,
                                color = warningColor(), modifier = Modifier.padding(vertical = 6.dp))
                        }
                        is DayEntry.AdhkarEntry -> RailRow {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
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
                            GroupCard(Modifier.padding(vertical = 3.dp)) {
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
        item(key = "money") {
            Spacer(Modifier.height(Tokens.spaceM))
            MoneyStrip(data, lang, onOpenMoney)
            Spacer(Modifier.height(Tokens.spaceL))
        }
    }
}

@Composable
private fun NextPrayerHero(life: LifeData, now: LocalDateTime, lang: String, onClick: () -> Unit) {
    val next = remember(life, now) { PrayerTimes.next(life, now) }
    val nextIndex = if (next.date == now.toLocalDate()) Prayer.all.indexOf(next.prayer) else Prayer.all.size
    Surface(
        onClick = onClick, shape = RoundedCornerShape(Tokens.radiusL), color = HeroGreen, contentColor = Color.White,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp)) {
            Row {
                Text(loc(lang, "Next prayer", "الصلاة الجاية"), style = MaterialTheme.typography.bodyMedium,
                    color = HeroSoft, modifier = Modifier.weight(1f))
                Text(Digits.until(next.inMinutes, lang), style = MaterialTheme.typography.bodyMedium, color = HeroSoft)
            }
            Text("${Prayer.name(next.prayer, next.date, lang)} ${Digits.time(next.minute, lang, marker = false)}",
                style = MaterialTheme.typography.displaySmall)
            Spacer(Modifier.height(Tokens.spaceL))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Prayer.all.forEachIndexed { i, key ->
                    Column(Modifier.weight(1f)) {
                        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                            .background(if (i < nextIndex) Color.White else if (i == nextIndex) HeroNow else HeroTrack))
                        Spacer(Modifier.height(6.dp))
                        Text(Prayer.name(key, now.toLocalDate(), lang), style = MaterialTheme.typography.labelMedium,
                            color = if (i <= nextIndex) Color.White else HeroSoft, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** Time column, rail with an optional node, and content. */
@Composable
private fun RailRow(
    time: String = "", timeColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    node: (@Composable () -> Unit)? = null, content: @Composable () -> Unit,
) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
        Text(time, style = MaterialTheme.typography.bodySmall, color = timeColor, maxLines = 1,
            modifier = Modifier.width(44.dp))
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
        if (logged) Box(Modifier.size(20.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(14.dp))
        } else Box(Modifier.size(18.dp).clip(CircleShape).background(MaterialTheme.colorScheme.background)
            .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape))
    }) {
        Column {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(Tokens.radiusS))
                    .then(if (passed) Modifier.clickable(role = Role.Button, onClick = onToggle) else Modifier)
                    .heightIn(min = 48.dp).padding(horizontal = Tokens.spaceXs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(Prayer.name(e.prayer, date, lang), style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f))
                if (passed) Text(
                    e.status?.let { PrayerStatus.name(it, lang) } ?: loc(lang, "Log it", "سجّلها"),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (logged) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary)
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
    GroupCard(Modifier.padding(vertical = 3.dp)) {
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
private fun MoneyStrip(data: AppData, lang: String, onClick: () -> Unit) {
    val currency = data.settings.currency
    val spent = remember(data) { Usage.spentOn(data) }
    val budget = remember(data) { Reports.budgetStatuses(data).firstOrNull { it.budget.categoryId == null } }
    Surface(
        onClick = onClick, shape = RoundedCornerShape(Tokens.radiusL), color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth(),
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
