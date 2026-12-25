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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.pocketledger.data.Digits
import com.pocketledger.data.PlanKind
import com.pocketledger.data.Prayer
import com.pocketledger.data.PrayerTimes
import com.pocketledger.data.Repository
import com.pocketledger.data.TxType
import com.pocketledger.data.Usage
import java.time.LocalDateTime

/** Every part of the app, for whatever is not on the bottom bar. */
@Composable
internal fun SectionsScreen(
    repo: Repository, lang: String,
    onMoney: () -> Unit, onWorship: () -> Unit, onPlan: (String) -> Unit,
    onReports: () -> Unit, onSettings: () -> Unit, fixedNow: LocalDateTime? = null,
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
                SectionCard(Icons.Filled.FitnessCenter, neutralTone(), loc(lang, "Gym", "الجيم"),
                    loc(lang, "Coming later", "بعدين"), Modifier.weight(1f), null)
                Spacer(Modifier.weight(1f))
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
internal fun AddSheet(lang: String, onDismiss: () -> Unit, onMoney: (String) -> Unit, onPlan: (String) -> Unit, onWird: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.background) {
        Column(Modifier.padding(horizontal = Tokens.spaceL).padding(bottom = Tokens.spaceXl).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
            Text(S.t("add", lang), style = MaterialTheme.typography.headlineSmall)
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
