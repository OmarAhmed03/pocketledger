package com.pocketledger.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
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
            val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
            val times = remember(data.life.cityKey, data.life.prayerAdjust, today) { PrayerTimes.forDay(data.life, now.toLocalDate()) }
            val sky = remember(times, rtl) { Sky(times, rtl) }
            val minute = rememberSkyMinute(sky, now.hour * 60 + now.minute, animate = fixedNow == null)
            SectionCard(loc(lang, "Worship", "العبادات"),
                "${Prayer.name(next.prayer, next.date, lang)} ${Digits.time(next.minute, lang)}", sky.colors(now.hour * 60f + now.minute).top,
                Modifier.fillMaxWidth(), minHeight = 176.dp, onClick = onWorship) {
                SkyScene(sky, Prayer.all.map { times.getValue(it) }, minute, Modifier.matchParentSize(), tile = true)
            }
        }
        item {
            SectionCard(loc(lang, "Chat", "الشات"), loc(lang, "Claude, ChatGPT and Gemini", "Claude وChatGPT وGemini"), ChatTeal, Modifier.fillMaxWidth(), minHeight = 124.dp,
                onClick = { onPlan("chats") }) { TileArt { bubbles() } }
        }
        item {
            SectionPair({ m -> SectionCard(loc(lang, "Money", "الفلوس"),
                loc(lang, "Today ", "النهاردة ") + fmtMoney(Usage.spentOn(data), data.settings.currency, lang), Color(0xFF14532D), m, onClick = onMoney) {
                TileArt { coins() } } },
                { m -> SectionCard(loc(lang, "Work", "الشغل"), openCount(PlanKind.WORK), WorkPurple, m, onClick = { onPlan(PlanKind.WORK) }) {
                    TileArt { stack() } } })
        }
        item {
            SectionPair({ m -> SectionCard(loc(lang, "Study", "الدراسة"), openCount(PlanKind.STUDY), StudyBlue, m, onClick = { onPlan(PlanKind.STUDY) }) {
                TileArt { openBook() } } },
                { m -> SectionCard(loc(lang, "Gym", "الجيم"),
                    data.life.gym.live.filter { it.finishedAt != null }.maxByOrNull { it.startedAt }?.let {
                        loc(lang, "Last ", "آخر مرة ") + shortDate(java.time.LocalDate.ofEpochDay(it.epochDay), lang) }
                        ?: loc(lang, "Programs and sets", "برامج ومجموعات"), Color(0xFF9A3412), m, onClick = { onPlan("gym") }) {
                    TileArt { dumbbell() } } })
        }
        item {
            GroupCard {
                LifeRow(Icons.Filled.DateRange, neutralTone(), loc(lang, "Your week", "أسبوعك"),
                    loc(lang, "Seven days at a glance", "آخر سبع أيام"), onClick = onReview, chevron = true)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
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

/** Two tiles of the same height, however the text wraps. */
@Composable
private fun SectionPair(a: @Composable (Modifier) -> Unit, b: @Composable (Modifier) -> Unit) =
    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Tokens.spaceM)) {
        a(Modifier.weight(1f).fillMaxHeight()); b(Modifier.weight(1f).fillMaxHeight())
    }

/** A section in its own colour, with its picture in the far lower corner. */
@Composable
private fun SectionCard(
    title: String, subtitle: String, color: Color, modifier: Modifier, minHeight: Dp = 164.dp, onClick: () -> Unit,
    art: @Composable BoxScope.() -> Unit,
) = Surface(onClick = onClick, shape = RoundedCornerShape(26.dp), color = color, contentColor = Color.White, modifier = modifier) {
    Box {
        art()
        Column(Modifier.fillMaxWidth().heightIn(min = minHeight).padding(Tokens.spaceL)) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Drawn for a right-to-left page on a 170 x 164 field and mirrored for a left-to-right one. */
@Composable
private fun BoxScope.TileArt(draw: DrawScope.() -> Unit) {
    val mirror = LocalLayoutDirection.current == LayoutDirection.Ltr
    Canvas(Modifier.matchParentSize()) {
        translate(0f, size.height - 164.dp.toPx()) {
            scale(if (mirror) -1f else 1f, 1f, Offset(size.width / 2, 0f)) {
                scale(1.dp.toPx(), Offset.Zero) { draw() }
            }
        }
    }
}

private fun DrawScope.block(color: Long, x: Float, y: Float, w: Float, h: Float, r: Float) =
    drawRoundRect(Color(color), Offset(x, y), Size(w, h), CornerRadius(r))

private fun DrawScope.bubbles() {
    block(0xFF1F8085, 10f, 76f, 92f, 42f, 20f); block(0xFFB5E3E4, 42f, 110f, 104f, 42f, 20f)
    for (i in 0..2) drawCircle(Color(0xFF0C5A5E), 4.5f, Offset(78f + i * 16f, 131f))
}

private fun DrawScope.coins() {
    drawCircle(Color(0xFF2F7A4C), 44f, Offset(38f, 132f)); drawCircle(Color(0xFFA9DCB9), 30f, Offset(38f, 132f), style = Stroke(3f))
    drawCircle(Color(0xFFA9DCB9), 30f, Offset(92f, 152f)); drawCircle(Color(0xFF14532D), 19f, Offset(92f, 152f), style = Stroke(3f))
}

private fun DrawScope.stack() {
    block(0xFFD3C4FB, -8f, 92f, 58f, 22f, 8f); block(0xFF8F74DC, -8f, 118f, 84f, 22f, 8f); block(0xFF6B4FC0, -8f, 144f, 118f, 30f, 8f)
}

private val leftPage = PathParser().parsePathString("M0 104q26-10 48 4v58q-22-14-48-4z").toPath()
private val rightPage = PathParser().parsePathString("M96 104q-26-10-48 4v58q22-14 48-4z").toPath()
private fun DrawScope.openBook() = rotate(-8f, Offset(50f, 130f)) {
    drawPath(leftPage, Color(0xFFDBEAFB)); drawPath(rightPage, Color(0xFFA5CBF3))
}

private fun DrawScope.dumbbell() = rotate(-18f, Offset(54f, 130f)) {
    block(0xFFFBD0BA, 6f, 125f, 100f, 9f, 4f)
    block(0xFFF08A5D, 8f, 102f, 15f, 55f, 6f); block(0xFFFBD0BA, 26f, 110f, 11f, 39f, 5f)
    block(0xFFF08A5D, 88f, 102f, 15f, 55f, 6f); block(0xFFFBD0BA, 74f, 110f, 11f, 39f, 5f)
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
    Surface(onClick = onClick, shape = RoundedCornerShape(Tokens.radiusL), color = tone.container,
        contentColor = MaterialTheme.colorScheme.onSurface, modifier = modifier.height(96.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            ToneIcon(icon, tone, 36.dp)
            Spacer(Modifier.height(6.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}
