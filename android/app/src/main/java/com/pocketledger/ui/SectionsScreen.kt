package com.pocketledger.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.RemoveCircle
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.pocketledger.data.Digits
import com.pocketledger.data.PlanKind
import com.pocketledger.data.Prayer
import com.pocketledger.data.PrayerStatus
import com.pocketledger.data.PrayerTimes
import com.pocketledger.data.QuickPart
import com.pocketledger.data.QuickResult
import com.pocketledger.data.Repository
import com.pocketledger.data.TxType
import com.pocketledger.data.Usage
import java.time.LocalDateTime

/** Every part of the app, for whatever is not on the bottom bar. */
@Composable
internal fun SectionsScreen(
    repo: Repository, lang: String,
    onMoney: () -> Unit, onWorship: () -> Unit, onPlan: (String) -> Unit,
    onReview: () -> Unit, onReports: () -> Unit, onSettings: () -> Unit, fixedNow: LocalDateTime? = null,
) {
    val data by repo.data.collectAsState()
    val now by rememberNow(fixedNow)
    val today = now.toLocalDate().toEpochDay()
    val next = PrayerTimes.next(data.life, now)
    fun openCount(kind: String): String {
        val n = data.life.livePlan.count { it.kind == kind && !it.done && (it.epochDay ?: Long.MAX_VALUE) <= today }
        return if (n == 0) loc(lang, "Nothing left today", "مفيش حاجة فاضلة النهاردة")
        else loc(lang, "$n left today", "فاضل ${Digits.of(n, "ar")} النهاردة")
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(Tokens.spaceL),
        verticalArrangement = Arrangement.spacedBy(Tokens.spaceM)) {
        item { LifeHeader(loc(lang, "Sections", "الأقسام"), lang = lang) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(Tokens.spaceM)) {
                SectionCard(Icons.Filled.AccountBalanceWallet, moneyTone(), loc(lang, "Money", "الفلوس"),
                    loc(lang, "Today ", "النهاردة ") + fmtMoney(Usage.spentOn(data), data.settings.currency, lang),
                    Modifier.weight(1f), onMoney)
                SectionCard(Icons.Filled.NightsStay, prayTone(), loc(lang, "Worship", "العبادات"),
                    "${Prayer.name(next.prayer, next.date, lang)} ${Digits.time(next.minute, lang)}", Modifier.weight(1f), onWorship)
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(Tokens.spaceM)) {
                SectionCard(Icons.Filled.Work, workTone(), planKindName(PlanKind.WORK, lang), openCount(PlanKind.WORK),
                    Modifier.weight(1f)) { onPlan(PlanKind.WORK) }
                SectionCard(Icons.Filled.School, studyTone(), planKindName(PlanKind.STUDY, lang), openCount(PlanKind.STUDY),
                    Modifier.weight(1f)) { onPlan(PlanKind.STUDY) }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(Tokens.spaceM)) {
                SectionCard(Icons.Filled.FitnessCenter, gymTone(), loc(lang, "Gym", "الجيم"),
                    data.life.gym.live.filter { it.finishedAt != null }.maxByOrNull { it.startedAt }?.let {
                        loc(lang, "Last ", "آخر مرة ") + shortDate(java.time.LocalDate.ofEpochDay(it.epochDay), lang) }
                        ?: loc(lang, "Programs and sets", "برامج ومجموعات"), Modifier.weight(1f)) { onPlan("gym") }
                SectionCard(Icons.Filled.DateRange, neutralTone(), loc(lang, "Your week", "أسبوعك"),
                    loc(lang, "Seven days at a glance", "آخر سبع أيام"), Modifier.weight(1f), onReview)
            }
        }
        item {
            GroupCard {
                LifeRow(Icons.Filled.Insights, neutralTone(), loc(lang, "Money reports", "تقارير الفلوس"),
                    onClick = onReports, chevron = true)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                LifeRow(Icons.Filled.Settings, neutralTone(), S.t("settings", lang),
                    loc(lang, "Theme, language, backup, updates", "المظهر واللغة والنسخ الاحتياطي والتحديثات"),
                    onClick = onSettings, chevron = true)
            }
        }
    }
}

@Composable
private fun SectionCard(
    icon: ImageVector, tone: SectionTone, title: String, subtitle: String, modifier: Modifier, onClick: (() -> Unit)?,
) {
    val content: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().heightIn(min = 132.dp).padding(Tokens.spaceL)) {
            ToneIcon(icon, tone)
            Spacer(Modifier.height(Tokens.spaceM))
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    val shape = RoundedCornerShape(Tokens.radiusL)
    val border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    if (onClick != null) Surface(onClick = onClick, shape = shape, border = border,
        color = MaterialTheme.colorScheme.surface, modifier = modifier, content = content)
    else Surface(shape = shape, border = border, color = Color.Transparent, modifier = modifier, content = content)
}

/** What the centre + offers outside the Money section. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddSheet(
    lang: String, onDismiss: () -> Unit, onMoney: (String) -> Unit, onPlan: (String) -> Unit, onWird: () -> Unit,
    parse: (String) -> QuickResult, onSentence: (QuickResult) -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.background) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Tokens.spaceL).padding(bottom = Tokens.spaceXl).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
            Text(S.t("add", lang), style = MaterialTheme.typography.headlineSmall)
            SentenceBox(lang, parse, onSentence)
            Row(horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
                AddTile(Icons.Filled.RemoveCircle, moneyTone(), S.t("expense", lang), Modifier.weight(1f)) { onMoney(TxType.EXPENSE) }
                AddTile(Icons.Filled.AddCircle, moneyTone(), S.t("income", lang), Modifier.weight(1f)) { onMoney(TxType.INCOME) }
                AddTile(Icons.Filled.SwapHoriz, moneyTone(), S.t("transfer", lang), Modifier.weight(1f)) { onMoney(TxType.TRANSFER) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
                AddTile(Icons.Filled.Work, workTone(), loc(lang, "Task", "مهمة"), Modifier.weight(1f)) { onPlan(PlanKind.WORK) }
                AddTile(Icons.Filled.School, studyTone(), loc(lang, "Study", "مذاكرة"), Modifier.weight(1f)) { onPlan(PlanKind.STUDY) }
                AddTile(Icons.Filled.MenuBook, prayTone(), loc(lang, "Wird", "ورد"), Modifier.weight(1f), onWird)
            }
        }
    }
}

/** Type it like you say it; every part is shown before anything is saved. */
@Composable
private fun SentenceBox(lang: String, parse: (String) -> QuickResult, onSave: (QuickResult) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var removed by rememberSaveable { mutableStateOf(setOf<Int>()) }
    val result = remember(text) { parse(text) }
    val today = java.time.LocalDate.now()
    OutlinedTextField(text, { text = it; removed = emptySet() }, modifier = Modifier.fillMaxWidth(), maxLines = 4,
        label = { Text(loc(lang, "Type it like you say it", "اكتبها زي ما بتقولها")) },
        placeholder = { Text(loc(lang, "paid 85 for coffee, remind me to call Ali tomorrow at 10", "دفعت ٨٥ قهوة، وفكرني أكلم علي بكرة الساعة ١٠")) })
    if (text.isBlank()) return
    val kept = result.parts.filterIndexed { i, _ -> i !in removed }
    result.parts.forEachIndexed { i, p -> if (i !in removed) {
        val (tone, icon) = when (p) {
            is QuickPart.Task -> planTone(p.item.kind) to planIcon(p.item.kind)
            is QuickPart.Studied -> studyTone() to Icons.Filled.School
            is QuickPart.Wird -> prayTone() to Icons.Filled.MenuBook
            is QuickPart.Prayed -> prayTone() to Icons.Filled.NightsStay
        }
        val (title, sub) = when (p) {
            is QuickPart.Task -> p.item.title to planSubtitle(p.item, lang, withDate = true, today = today)
            is QuickPart.Studied -> loc(lang, "Studied", "ذاكرت") to minutesText(p.minutes, lang)
            is QuickPart.Wird -> loc(lang, "Quran wird", "ورد القرآن") to Digits.pages(p.pages, lang)
            is QuickPart.Prayed -> Prayer.name(p.prayer, today, lang) to PrayerStatus.name(p.status, lang)
        }
        GroupCard { LifeRow(icon, tone, title, sub) { IconButton(onClick = { removed = removed + i }, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Filled.Close, contentDescription = loc(lang, "Remove: $title", "شيل: $title")) } } }
    } }
    if (result.moneyText.isNotBlank()) GroupCard { LifeRow(Icons.Filled.AccountBalanceWallet, moneyTone(), result.moneyText,
        loc(lang, "Money: you check it on the next screen", "فلوس: هتراجعها في الشاشة الجاية")) }
    Button(onClick = { onSave(result.copy(parts = kept)) }, enabled = kept.isNotEmpty() || result.moneyText.isNotBlank(),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(if (result.moneyText.isNotBlank()) S.t("next", lang) else S.t("save", lang)) }
}

@Composable
private fun AddTile(icon: ImageVector, tone: SectionTone, label: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(Tokens.radiusM), color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = modifier.height(92.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            ToneIcon(icon, tone, 36.dp)
            Spacer(Modifier.height(6.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}
