package com.pocketledger.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pocketledger.data.*
import java.time.LocalDate

@Composable
internal fun problemTone(): SectionTone = MaterialTheme.colorScheme.let { SectionTone(it.errorContainer, it.onErrorContainer, it.error) }

/** [openItem] / [openProblem] are hoisted so Today can open a task directly. */
@Composable
internal fun WorkSection(repo: Repository, lang: String, today: LocalDate, openItem: String?, onOpenItem: (String?) -> Unit,
                         onBack: () -> Unit, onAdd: () -> Unit, onEditItem: (PlanItem) -> Unit) {
    val data by repo.data.collectAsState()
    val life = data.life
    var tab by rememberSaveable { mutableStateOf("today") }
    var problemId by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(enabled = problemId != null || openItem != null) { if (problemId != null) problemId = null else onOpenItem(null) }
    val problem = life.liveProblems.firstOrNull { it.id == problemId }
    val item = life.livePlan.firstOrNull { it.id == openItem }
    if (problem != null) return ProblemScreen(repo, problem, lang, today) { problemId = null }
    if (item != null) return TaskScreen(repo, life, item, lang, today, onBack = { onOpenItem(null) }, onEdit = { onEditItem(item) }, onProblem = { problemId = it })
    var newProblem by remember { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(Tokens.spaceL), verticalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
        item { LifeHeader(loc(lang, "Work", "الشغل"), lang = lang, onBack = onBack) {
            FilledIconButton(onClick = { if (tab == "problems") newProblem = true else onAdd() }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Filled.Add, contentDescription = if (tab == "problems") loc(lang, "New problem", "مشكلة جديدة") else loc(lang, "New task", "مهمة جديدة")) } } }
        item { SegmentedChoice(listOf("today" to S.t("today", lang), "week" to S.t("week", lang), "problems" to loc(lang, "Problems", "المشاكل")),
            tab, { tab = it }, Modifier.fillMaxWidth()) }
        life.activeFocus?.takeIf { it.kind == PlanKind.WORK }?.let { f -> item { RunningFocusCard(repo, f, lang) } }
        when (tab) {
            "today" -> item { WorkToday(repo, life, lang, today, onAdd, onOpenItem) { problemId = it } }
            "week" -> item { WorkWeekView(repo, life, lang, today, onOpenItem) }
            else -> item { ProblemList(life, lang) { problemId = it } }
        }
    }
    if (newProblem) ProblemDialog(Problem(title = "", openedDay = today.toEpochDay()), lang, { newProblem = false }, null) { p ->
        repo.updateLife { it.withProblem(p) }; newProblem = false; problemId = p.id }
}

/** The working day as hours, each filling as it is planned. */
@Composable
private fun LoadCard(minutes: Int, capacity: Int, lang: String) {
    Surface(shape = RoundedCornerShape(24.dp), color = WorkPurple, contentColor = Color.White, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp)) {
            Text(loc(lang, "${minutesText(minutes, lang)} planned", "مخطط ${minutesText(minutes, lang)}"), style = MaterialTheme.typography.headlineSmall)
            Text(loc(lang, "of ${minutesText(capacity, lang)}", "من ${minutesText(capacity, lang)}"), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(Tokens.spaceM))
            HourBlocks(minutes, capacity)
        }
    }
}

@Composable
private fun HourBlocks(minutes: Int, capacity: Int) {
    val shown by animateFloatAsState(minutes.toFloat(), tween(700), label = "load")
    val hours = (capacity / 60).coerceAtLeast(1)
    val fill = if (minutes > capacity) Color(0xFFFFD97A) else Color.White
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(Modifier.fillMaxWidth().height(32.dp)) {
        val gap = 5.dp.toPx(); val w = (size.width - gap * (hours - 1)) / hours; val round = CornerRadius(minOf(8.dp.toPx(), w / 3))
        for (i in 0 until hours) {
            val x = if (rtl) size.width - (i + 1) * w - i * gap else i * (w + gap)
            drawRoundRect(Color.White, Offset(x, 0f), Size(w, size.height), round, alpha = 0.18f)
            val part = (shown / 60f - i).coerceIn(0f, 1f)
            if (part > 0f) clipRect(if (rtl) x + w * (1 - part) else x, 0f, if (rtl) x + w else x + w * part, size.height) {
                drawRoundRect(fill, Offset(x, 0f), Size(w, size.height), round)
            }
        }
    }
}

@Composable
private fun LoadBar(minutes: Int, capacity: Int) = LinearProgressIndicator(progress = { (minutes / capacity.toFloat()).coerceIn(0f, 1f) },
    color = if (minutes > capacity) warningColor() else workTone().strong, trackColor = MaterialTheme.colorScheme.surfaceVariant,
    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)))

@Composable
private fun WorkToday(repo: Repository, life: LifeData, lang: String, today: LocalDate, onAdd: () -> Unit, onOpen: (String) -> Unit, onProblem: (String) -> Unit) {
    val t0 = today.toEpochDay()
    val all = life.livePlan.filter { it.kind == PlanKind.WORK }
    val todays = all.filter { it.waitingOn.isBlank() || it.done }.filter { it.epochDay == t0 || (it.epochDay != null && it.epochDay < t0 && !it.done) }
        .sortedWith(compareBy({ it.done }, { it.epochDay }, { it.minute ?: 1440 }))
    val waiting = all.filter { it.waitingOn.isNotBlank() && !it.done }
    val problems = life.liveProblems.filter { it.open }
    Column(verticalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
        LoadCard(todays.filter { it.epochDay == t0 }.sumOf { it.durationMin ?: WorkWeek.DEFAULT_ITEM_MIN }, life.workHours * 60, lang)
        SectionHeader(loc(lang, "Today's tasks", "مهام النهاردة"))
        GroupCard(color = workTone().container) {
            if (todays.isEmpty()) EmptyState(Icons.Filled.Work, loc(lang, "Nothing for today", "مفيش مهام النهاردة"),
                loc(lang, "Add a task and it shows up in your day too.", "ضيف مهمة وهتظهر في يومك كمان."), loc(lang, "New task", "مهمة جديدة"), onAdd)
            todays.forEachIndexed { i, t ->
                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                TaskRow(repo, t, lang, today, onOpen)
            }
        }
        if (waiting.isNotEmpty() || problems.isNotEmpty()) {
            SectionHeader(loc(lang, "Stuck", "واقفة"))
            GroupCard {
                problems.forEach { p -> LifeRow(Icons.Filled.ReportProblem, problemTone(), p.title,
                    loc(lang, "Open problem · ${p.attempts.size} tried", "مشكلة مفتوحة · جربت ${Digits.of(p.attempts.size, "ar")}"), onClick = { onProblem(p.id) }, chevron = true) }
                waiting.forEach { w -> LifeRow(Icons.Filled.HourglassEmpty, neutralTone(), w.title,
                    loc(lang, "Waiting on ${w.waitingOn}", "مستني ${w.waitingOn}"), onClick = { onOpen(w.id) }, chevron = true) }
            }
        }
    }
}

@Composable
private fun TaskRow(repo: Repository, t: PlanItem, lang: String, today: LocalDate, onOpen: (String) -> Unit) {
    val late = !t.done && t.epochDay != null && t.epochDay < today.toEpochDay()
    val steps = if (t.steps.isEmpty()) null else "${Digits.of(t.steps.count { it.done }, lang)}/${Digits.of(t.steps.size, lang)}"
    PlanRow(t, lang, listOfNotNull(t.ticket.ifBlank { null }, planSubtitle(t, lang, withDate = late || t.minute != null, today = today).ifBlank { null }, steps).joinToString(" · "),
        late = late, onToggle = { repo.updateLife { it.withItemDone(t.id, !t.done) } }, onOpen = { onOpen(t.id) })
}

@Composable
private fun WorkWeekView(repo: Repository, life: LifeData, lang: String, today: LocalDate, onOpen: (String) -> Unit) {
    val week = WorkWeek.load(life, today)
    val move = WorkWeek.suggestMove(week, today)
    val undated = life.livePlan.filter { it.kind == PlanKind.WORK && it.epochDay == null && !it.done }
    Column(verticalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
        if (move != null) AppCard(Modifier.fillMaxWidth()) {
            Text(loc(lang, "${dayShort(move.from, lang)} is too full", "يوم ${longDate(move.from, lang)} زحمة"), style = MaterialTheme.typography.titleSmall)
            Text(loc(lang, "Move \"${move.item.title}\" to ${longDate(move.to, lang)}?", "ننقل «${move.item.title}» لـ${longDate(move.to, lang)}؟"), style = MaterialTheme.typography.bodyMedium)
            Button(onClick = { repo.updateLife { it.withItem(move.item.copy(epochDay = move.to.toEpochDay())) } },
                modifier = Modifier.padding(top = Tokens.spaceS).heightIn(min = 48.dp)) { Text(loc(lang, "Move it", "انقلها")) }
        }
        week.forEach { d ->
            GroupCard {
                Column(Modifier.padding(horizontal = Tokens.spaceL, vertical = Tokens.spaceS)) {
                    Row { Text(longDate(d.date, lang), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f),
                        color = if (d.date == today) workTone().strong else MaterialTheme.colorScheme.onSurface)
                        Text(minutesText(d.minutes, lang), style = MaterialTheme.typography.bodySmall,
                            color = if (d.over > 0) warningColor() else MaterialTheme.colorScheme.onSurfaceVariant) }
                    Spacer(Modifier.height(6.dp)); LoadBar(d.minutes, d.capacity)
                }
                d.items.forEach { TaskRow(repo, it, lang, today, onOpen) }
            }
        }
        if (undated.isNotEmpty()) { SectionHeader(loc(lang, "No date", "من غير معاد")); GroupCard { undated.forEach { TaskRow(repo, it, lang, today, onOpen) } } }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = Tokens.spaceS)) {
            Text(loc(lang, "Work hours a day", "ساعات الشغل في اليوم"), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Stepper(life.workHours, 1..16, loc(lang, "work hours", "ساعات الشغل"), lang) { h -> repo.updateLife { it.copy(workHours = h) } }
        }
    }
}

// ---------------------------------------------------------------------------
// One task
// ---------------------------------------------------------------------------

@Composable
private fun TaskScreen(repo: Repository, life: LifeData, item: PlanItem, lang: String, today: LocalDate,
                       onBack: () -> Unit, onEdit: () -> Unit, onProblem: (String) -> Unit) {
    var step by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable(item.id) { mutableStateOf(item.note) }
    var newProblem by remember { mutableStateOf(false) }
    fun save(i: PlanItem) = repo.updateLife { it.withItem(i) }
    val spent = life.focus.filter { it.refId == item.id }.sumOf { it.minutes }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(Tokens.spaceL), verticalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
        item { LifeHeader(item.title, listOfNotNull(item.ticket.ifBlank { null }, planSubtitle(item, lang, true, today).ifBlank { null }).joinToString(" · "), lang, onBack) {
            IconButton(onClick = onEdit, modifier = Modifier.size(48.dp)) { Icon(Icons.Filled.Edit, contentDescription = loc(lang, "Edit task", "تعديل المهمة")) } } }
        item {
            val running = life.activeFocus?.takeIf { it.refId == item.id }
            if (running != null) RunningFocusCard(repo, running, lang)
            else if (!item.done) Row(horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS), verticalAlignment = Alignment.CenterVertically) {
                StartFocusButton(loc(lang, "Focus 25 min", "ركّز ٢٥ دقيقة")) { startFocus(repo, PlanKind.WORK, item.id, item.title, 25) }
                if (spent > 0) Text(loc(lang, "${minutesText(spent, lang)} so far", "اشتغلت ${minutesText(spent, lang)}"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item { SectionHeader(loc(lang, "Steps", "الخطوات")); AppCard(Modifier.fillMaxWidth()) {
            StepList(item.steps, lang, workTone().strong) { save(item.copy(steps = it)) }
            InlineAdd(step, loc(lang, "Add a step", "ضيف خطوة"), lang, { step = it }) { save(item.copy(steps = item.steps + Step(text = step.trim()))); step = "" } } }
        item { SectionHeader(loc(lang, "Notes", "ملاحظات")); AppCard(Modifier.fillMaxWidth()) {
            InlineAdd(note, loc(lang, "Anything to remember", "أي حاجة تفتكرها"), lang, { note = it }, saveLabel = S.t("save", lang), enabled = note.trim() != item.note) { save(item.copy(note = note.trim())) } } }
        item { SectionHeader(loc(lang, "Problems", "المشاكل")); GroupCard {
            life.liveProblems.filter { it.itemId == item.id }.forEach { p -> LifeRow(if (p.open) Icons.Filled.ReportProblem else Icons.Filled.Check,
                if (p.open) problemTone() else neutralTone(), p.title, if (p.open) loc(lang, "Open", "مفتوحة") else loc(lang, "Solved", "اتحلت"), onClick = { onProblem(p.id) }, chevron = true) }
            TextButton(onClick = { newProblem = true }, modifier = Modifier.padding(horizontal = Tokens.spaceS).heightIn(min = 48.dp)) { Text(loc(lang, "I'm stuck on something", "في حاجة موقفاني")) } } }
        item { Button(onClick = { repo.updateLife { it.withItemDone(item.id, !item.done) }; if (!item.done) onBack() }, modifier = Modifier.fillMaxWidth().padding(top = Tokens.spaceS).heightIn(min = 48.dp)) {
            Text(if (item.done) loc(lang, "Mark not done", "رجّعها") else loc(lang, "Task done", "خلصت المهمة")) } }
    }
    if (newProblem) ProblemDialog(Problem(title = "", itemId = item.id, openedDay = today.toEpochDay()), lang, { newProblem = false }, null) { p ->
        repo.updateLife { it.withProblem(p) }; newProblem = false; onProblem(p.id) }
}

// ---------------------------------------------------------------------------
// Problems
// ---------------------------------------------------------------------------

@Composable
private fun ProblemList(life: LifeData, lang: String, onOpen: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val found = life.liveProblems.filter { query.isBlank() || it.matches(query) }.sortedWith(compareBy({ !it.open }, { -it.updatedAt }))
    Column(verticalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
        if (life.liveProblems.isNotEmpty()) OutlinedTextField(query, { query = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) }, label = { Text(loc(lang, "Search problems and fixes", "دور في المشاكل والحلول")) })
        GroupCard {
            if (found.isEmpty()) EmptyState(Icons.Filled.ReportProblem, if (query.isBlank()) loc(lang, "No problems logged", "مفيش مشاكل متسجلة") else S.t("no_results", lang),
                loc(lang, "Log what you tried, and find the fix again next time.", "سجّل جربت إيه، وهتلاقي الحل لو رجعت."))
            found.forEachIndexed { i, p ->
                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                LifeRow(if (p.open) Icons.Filled.ReportProblem else Icons.Filled.Check, if (p.open) problemTone() else neutralTone(), p.title,
                    if (p.open) loc(lang, "${p.attempts.size} tried", "جربت ${Digits.of(p.attempts.size, "ar")}") else p.fix.ifBlank { loc(lang, "Solved", "اتحلت") }, onClick = { onOpen(p.id) }, chevron = true) }
        }
    }
}

@Composable
private fun ProblemDialog(p: Problem, lang: String, onDismiss: () -> Unit, onDelete: (() -> Unit)?, onSave: (Problem) -> Unit) {
    var title by rememberSaveable { mutableStateOf(p.title) }
    var detail by rememberSaveable { mutableStateOf(p.detail) }
    FormSheet(if (p.title.isEmpty()) loc(lang, "New problem", "مشكلة جديدة") else loc(lang, "Edit problem", "تعديل المشكلة"), lang, title.isNotBlank(), onDismiss,
        { onSave(p.copy(title = title.trim(), detail = detail.trim())) }, onDelete) {
        Field(title, loc(lang, "What's wrong?", "المشكلة إيه؟")) { title = it }
        Field(detail, loc(lang, "Details (optional)", "تفاصيل (اختياري)"), lines = 3) { detail = it } }
}

@Composable
private fun ProblemScreen(repo: Repository, p: Problem, lang: String, today: LocalDate, onBack: () -> Unit) {
    var attempt by rememberSaveable { mutableStateOf("") }
    var closing by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    fun save(n: Problem) = repo.updateLife { it.withProblem(n) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(Tokens.spaceL), verticalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
        item { LifeHeader(p.title, if (p.open) loc(lang, "Open", "مفتوحة") else loc(lang, "Solved", "اتحلت"), lang, onBack) {
            IconButton(onClick = { editing = true }, modifier = Modifier.size(48.dp)) { Icon(Icons.Filled.Edit, contentDescription = loc(lang, "Edit problem", "تعديل المشكلة")) } } }
        if (p.detail.isNotBlank()) item { AppCard(Modifier.fillMaxWidth()) { Text(p.detail, style = MaterialTheme.typography.bodyMedium) } }
        if (!p.open) item { AppCard(Modifier.fillMaxWidth()) {
            Text(loc(lang, "Cause", "السبب"), style = MaterialTheme.typography.titleSmall); Text(p.cause.ifBlank { "—" }, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(Tokens.spaceS))
            Text(loc(lang, "Fix", "الحل"), style = MaterialTheme.typography.titleSmall); Text(p.fix.ifBlank { "—" }, style = MaterialTheme.typography.bodyMedium) } }
        item { SectionHeader(loc(lang, "What you tried", "جربت إيه")); AppCard(Modifier.fillMaxWidth()) {
            p.attempts.forEach { a -> Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { save(p.copy(attempts = p.attempts.map { if (it.id == a.id) it.copy(helped = !it.helped) else it })) }, modifier = Modifier.size(48.dp)) {
                    Icon(if (a.helped) Icons.Filled.Check else Icons.Filled.Close, tint = if (a.helped) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        contentDescription = (if (a.helped) loc(lang, "Helped", "نفعت") else loc(lang, "Didn't help", "منفعتش")) + ": " + a.text) }
                Text(a.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f)) } }
            InlineAdd(attempt, loc(lang, "I tried…", "جربت…"), lang, { attempt = it }) {
                save(p.copy(attempts = p.attempts + Attempt(text = attempt.trim(), epochDay = today.toEpochDay()))); attempt = "" }
            if (p.attempts.isNotEmpty()) Text(loc(lang, "Tap the mark if it helped.", "دوس على العلامة لو نفعت."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
        item { if (p.open) Button(onClick = { closing = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(loc(lang, "Solved it", "اتحلت")) }
            else OutlinedButton(onClick = { save(p.copy(closedAt = null)) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(loc(lang, "It came back", "رجعت تاني")) } }
    }
    if (editing) ProblemDialog(p, lang, { editing = false }, onDelete = { editing = false; onBack(); save(p.copy(deleted = true)) }) { save(it); editing = false }
    if (closing) {
        var cause by rememberSaveable { mutableStateOf(p.cause) }
        var fix by rememberSaveable { mutableStateOf(p.fix) }
        FormSheet(loc(lang, "How was it solved?", "اتحلت إزاي؟"), lang, fix.isNotBlank(), { closing = false },
            { save(p.copy(cause = cause.trim(), fix = fix.trim(), closedAt = System.currentTimeMillis())); closing = false }) {
            Field(cause, loc(lang, "Cause (optional)", "السبب (اختياري)"), lines = 2) { cause = it }
            Field(fix, loc(lang, "Fix", "الحل"), lines = 2) { fix = it } }
    }
}

@Composable
internal fun Stepper(value: Int, range: IntRange, label: String, lang: String, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedIconButton(onClick = { onChange(value - 1) }, enabled = value > range.first, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Filled.Remove, contentDescription = loc(lang, "Less $label", "قلّل $label")) }
        Text(Digits.of(value, lang), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = Tokens.spaceM))
        OutlinedIconButton(onClick = { onChange(value + 1) }, enabled = value < range.last, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Filled.Add, contentDescription = loc(lang, "More $label", "زوّد $label")) }
    }
}
