package com.pocketledger.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pocketledger.data.*
import java.time.LocalDate

/** Seven days on one screen. Facts only: no scores and no streaks. */
@Composable
internal fun ReviewScreen(repo: Repository, lang: String, today: LocalDate, onBack: () -> Unit) {
    val data by repo.data.collectAsState()
    var weeksBack by rememberSaveable { mutableIntStateOf(0) }
    val to = today.minusDays(weeksBack * 7L)
    val r = remember(data, to) { Review.of(data, to) }
    fun n(v: Int) = Digits.of(v, lang)
    val money = { c: Long -> fmtMoney(c, data.settings.currency, lang) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(Tokens.spaceL), verticalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
        item { LifeHeader(loc(lang, "Your week", "أسبوعك"), lang = lang, onBack = onBack) }
        item { Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { weeksBack++ }, modifier = Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = loc(lang, "Earlier week", "أسبوع أقدم")) }
            Text("${shortDate(r.from, lang)} – ${shortDate(r.to, lang)}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            IconButton(onClick = { weeksBack-- }, enabled = weeksBack > 0, modifier = Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = loc(lang, "Later week", "أسبوع أحدث")) } } }
        item { GroupCard {
            LifeRow(Icons.Filled.NightsStay, prayTone(), loc(lang, "${r.prayersLogged} of ${r.prayersDue} prayers logged", "سجّلت ${n(r.prayersLogged)} من ${n(r.prayersDue)} صلاة"),
                loc(lang, "${r.inGroup} in group", "${n(r.inGroup)} جماعة"))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            LifeRow(Icons.Filled.MenuBook, prayTone(), if (r.wirdPages == 0) loc(lang, "No pages read", "مفيش صفحات") else loc(lang, "${Digits.pages(r.wirdPages, "en")} read", "قريت ${Digits.pages(r.wirdPages, "ar")}"), loc(lang, "Quran", "القرآن"))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            LifeRow(Icons.Filled.School, studyTone(), loc(lang, "${minutesText(r.studyMin, lang)} of study", "${minutesText(r.studyMin, lang)} مذاكرة"), null)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            LifeRow(Icons.Filled.Work, workTone(), loc(lang, "${r.tasksDone} tasks done", "خلصت ${n(r.tasksDone)} مهمة"), loc(lang, "${minutesText(r.workMin, lang)} of focus", "${minutesText(r.workMin, lang)} تركيز"))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            LifeRow(Icons.Filled.FitnessCenter, gymTone(), loc(lang, "${r.workouts} workouts", "${n(r.workouts)} تمرين"), null)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            LifeRow(Icons.Filled.AccountBalanceWallet, moneyTone(), loc(lang, "${money(r.spentCents)} spent", "صرفت ${money(r.spentCents)}"),
                loc(lang, "${money(r.spentBeforeCents)} the week before", "الأسبوع اللي قبله ${money(r.spentBeforeCents)}")) } }
    }
}
