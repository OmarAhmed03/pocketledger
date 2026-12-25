package com.pocketledger.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.pocketledger.data.Digits
import com.pocketledger.data.PlanItem
import com.pocketledger.data.PlanKind
import com.pocketledger.data.Repeat
import com.pocketledger.data.Repository
import java.time.LocalDate

/** "8:00 PM · 50 min" style line for a plan item. */
internal fun planSubtitle(item: PlanItem, lang: String, withDate: Boolean, today: LocalDate): String = listOfNotNull(
    if (withDate) item.epochDay?.let { d ->
        when (d - today.toEpochDay()) {
            0L -> S.t("today", lang)
            1L -> loc(lang, "Tomorrow", "بكرة")
            -1L -> S.t("yesterday", lang)
            else -> shortDate(LocalDate.ofEpochDay(d), lang)
        }
    } else null,
    if (withDate) item.minute?.let { Digits.time(it, lang) } else null,
    item.durationMin?.let { loc(lang, "$it min", "${Digits.of(it, "ar")} دقيقة") },
    item.repeat.takeIf { it.isNotBlank() }?.let { repeatName(it, lang) },
).joinToString(" · ")

internal fun repeatName(repeat: String, lang: String): String = when (repeat) {
    Repeat.DAILY -> loc(lang, "Every day", "كل يوم"); Repeat.WORKDAYS -> loc(lang, "Workdays", "أيام الشغل")
    Repeat.WEEKLY -> loc(lang, "Every week", "كل أسبوع"); else -> loc(lang, "Once", "مرة واحدة") }

/** One plan item: check it off, or tap the text to edit. */
@Composable
internal fun PlanRow(
    item: PlanItem, lang: String, subtitle: String, late: Boolean = false,
    onToggle: () -> Unit, onOpen: () -> Unit, modifier: Modifier = Modifier,
) {
    val tone = planTone(item.kind)
    Row(modifier.fillMaxWidth().padding(horizontal = Tokens.spaceXs), verticalAlignment = Alignment.CenterVertically) {
        CheckSquare(item.done,
            loc(lang, if (item.done) "Mark not done: ${item.title}" else "Done: ${item.title}",
                if (item.done) "رجّعها: ${item.title}" else "خلصت: ${item.title}"),
            tone.strong, onToggle)
        Column(
            Modifier.weight(1f).clickable(onClick = onOpen).heightIn(min = 56.dp)
                .padding(vertical = Tokens.spaceS), verticalArrangement = Arrangement.Center,
        ) {
            Text(item.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                textDecoration = if (item.done) TextDecoration.LineThrough else null,
                color = if (item.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
            if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall,
                color = if (late) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        ToneIcon(planIcon(item.kind), tone, 32.dp)
        Spacer(Modifier.width(Tokens.spaceS))
    }
}

/** Create or edit a task, study session or appointment. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun PlanItemDialog(
    initial: PlanItem, isNew: Boolean, lang: String, today: LocalDate = LocalDate.now(),
    onDismiss: () -> Unit, onSave: (PlanItem) -> Unit, onDelete: () -> Unit,
) {
    var title by remember { mutableStateOf(initial.title) }
    var kind by remember { mutableStateOf(initial.kind) }
    var day by remember { mutableStateOf(initial.epochDay) }
    var minute by remember { mutableStateOf(initial.minute) }
    var duration by remember { mutableStateOf(initial.durationMin) }
    var repeat by remember { mutableStateOf(initial.repeat) }
    var ticket by remember { mutableStateOf(initial.ticket) }
    var waiting by remember { mutableStateOf(initial.waitingOn) }
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    val t0 = today.toEpochDay()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (!isNew) loc(lang, "Edit", "تعديل")
                else if (initial.kind == PlanKind.STUDY) loc(lang, "New study session", "جلسة مذاكرة جديدة")
                else loc(lang, "New task", "مهمة جديدة"))
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Tokens.spaceM)) {
                OutlinedTextField(title, { title = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text(loc(lang, "What is it?", "هتعمل إيه؟")) })
                SegmentedChoice(PlanKind.all.map { it to planKindName(it, lang) }, kind, { kind = it }, Modifier.fillMaxWidth())
                Text(loc(lang, "When", "إمتى"), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
                    FilterChip(day == t0, { day = t0 }, { Text(S.t("today", lang)) })
                    FilterChip(day == t0 + 1, { day = t0 + 1 }, { Text(loc(lang, "Tomorrow", "بكرة")) })
                    val other = day?.takeIf { it != t0 && it != t0 + 1 }
                    FilterChip(other != null, { pickDate = true }, {
                        Text(other?.let { shortDate(LocalDate.ofEpochDay(it), lang) } ?: loc(lang, "Pick a day", "يوم تاني"))
                    })
                    FilterChip(day == null, { day = null; minute = null }, { Text(loc(lang, "No date", "من غير معاد")) })
                }
                if (day != null) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
                        FilterChip(minute == null, { minute = null }, { Text(loc(lang, "Any time", "أي وقت")) })
                        FilterChip(minute != null, { pickTime = true }, {
                            Text(minute?.let { Digits.time(it, lang) } ?: loc(lang, "Set a time", "حدد ساعة"))
                        })
                    }
                }
                Text(loc(lang, "How long", "هتاخد قد إيه"), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
                    listOf(30, 50, 60, 90, 120).forEach { m ->
                        FilterChip(duration == m, { duration = if (duration == m) null else m },
                            { Text(loc(lang, "$m min", "${Digits.of(m, "ar")} دقيقة")) })
                    }
                }
                if (day != null) {
                    Text(loc(lang, "Repeat", "تتكرر"), style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
                        (listOf("") + Repeat.all).forEach { r -> FilterChip(repeat == r, { repeat = r }, { Text(repeatName(r, lang)) }) }
                    }
                }
                if (kind == PlanKind.WORK) {
                    OutlinedTextField(ticket, { ticket = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        label = { Text(loc(lang, "Ticket, e.g. a Jira key (optional)", "رقم التيكت، زي Jira (اختياري)")) })
                    OutlinedTextField(waiting, { waiting = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        label = { Text(loc(lang, "Waiting on (optional)", "مستني مين أو إيه (اختياري)")) })
                }
                if (!isNew) TextButton(onClick = onDelete, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(Tokens.spaceS))
                    Text(S.t("delete", lang), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(enabled = title.isNotBlank(), onClick = {
                onSave(initial.copy(title = title.trim(), kind = kind, epochDay = day,
                    minute = if (day == null) null else minute, durationMin = duration,
                    repeat = if (day == null) "" else repeat,
                    ticket = if (kind == PlanKind.WORK) ticket.trim() else "", waitingOn = if (kind == PlanKind.WORK) waiting.trim() else ""))
            }) { Text(S.t("save", lang)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(S.t("cancel", lang)) } },
    )

    if (pickDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = (day ?: t0) * 86_400_000L)
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = { Button(onClick = {
                state.selectedDateMillis?.let { day = it / 86_400_000L }; pickDate = false
            }) { Text(S.t("done", lang)) } },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text(S.t("cancel", lang)) } },
        ) { DatePicker(state) }
    }
    if (pickTime) {
        val start = minute ?: (17 * 60)
        val state = rememberTimePickerState(initialHour = start / 60, initialMinute = start % 60, is24Hour = false)
        AlertDialog(
            onDismissRequest = { pickTime = false },
            confirmButton = { Button(onClick = { minute = state.hour * 60 + state.minute; pickTime = false }) {
                Text(S.t("done", lang)) } },
            dismissButton = { TextButton(onClick = { pickTime = false }) { Text(S.t("cancel", lang)) } },
            text = { TimePicker(state) },
        )
    }
}

/** Everything of one kind, grouped by when it is due. */
@Composable
internal fun PlanListScreen(
    repo: Repository, lang: String, kind: String, today: LocalDate = LocalDate.now(),
    onBack: () -> Unit, onAdd: () -> Unit, onEdit: (PlanItem) -> Unit,
) {
    val data by repo.data.collectAsState()
    val t0 = today.toEpochDay()
    val items = data.life.livePlan.filter { it.kind == kind }
    val open = items.filter { !it.done }.sortedWith(compareBy({ it.epochDay ?: Long.MAX_VALUE }, { it.minute ?: 1440 }))
    val groups = listOf(
        loc(lang, "Overdue", "متأخرة") to open.filter { it.epochDay != null && it.epochDay < t0 },
        S.t("today", lang) to open.filter { it.epochDay == t0 },
        loc(lang, "Coming up", "الجاية") to open.filter { it.epochDay != null && it.epochDay > t0 },
        loc(lang, "No date", "من غير معاد") to open.filter { it.epochDay == null },
        loc(lang, "Done recently", "خلصت قريب") to items.filter { it.done }.sortedByDescending { it.doneAt }.take(10),
    ).filter { it.second.isNotEmpty() }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(Tokens.spaceL)) {
        item {
            LifeHeader(planKindName(kind, lang), lang = lang, onBack = onBack) {
                FilledIconButton(onClick = onAdd, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.Add, contentDescription = loc(lang, "Add", "إضافة"))
                }
            }
        }
        if (groups.isEmpty()) item {
            EmptyState(planIcon(kind),
                if (kind == PlanKind.STUDY) loc(lang, "No study sessions yet", "لسه مفيش جلسات مذاكرة")
                else loc(lang, "No tasks yet", "لسه مفيش مهام"),
                loc(lang, "Add one and it shows up in your day, between the prayers.",
                    "ضيف واحدة وهتظهر في يومك بين الصلوات."),
                loc(lang, "Add", "إضافة"), onAdd)
        }
        groups.forEachIndexed { g, (name, list) ->
            item(key = "group-$g") {
                SectionHeader(name)
                GroupCard {
                    list.forEachIndexed { i, item ->
                        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        PlanRow(item, lang, planSubtitle(item, lang, withDate = true, today = today),
                            late = !item.done && item.epochDay != null && item.epochDay < t0,
                            onToggle = { repo.updateLife { it.withItemDone(item.id, !item.done) } },
                            onOpen = { onEdit(item) })
                    }
                }
            }
        }
    }
}
