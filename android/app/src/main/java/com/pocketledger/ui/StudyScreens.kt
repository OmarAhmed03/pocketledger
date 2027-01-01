package com.pocketledger.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pocketledger.data.*
import java.time.LocalDate

private const val SKILLS = "skills"
private const val FILE = "file"
private const val PLAN = "ai-plan"

@Composable
internal fun StudySection(repo: Repository, lang: String, today: LocalDate, onBack: () -> Unit,
                          onAddSession: (String?) -> Unit, onEditItem: (PlanItem) -> Unit, onChat: (String) -> Unit) {
    // null = overview, SKILLS, FILE, PLAN, or a course id
    val hub = AiHub.get(LocalContext.current)
    var dest by rememberSaveable { mutableStateOf<String?>(null) }
    val data by repo.data.collectAsState()
    BackHandler(enabled = dest != null) { dest = null }
    val course = data.life.liveCourses.firstOrNull { it.id == dest }
    when {
        dest == SKILLS -> SkillsScreen(repo, data.life, lang, today) { dest = null }
        dest == FILE -> StudyFileScreen(hub, repo, data.life, lang, today, onBack = { dest = null }, onPlan = { dest = PLAN }, onLinks = { onChat("links") })
        dest == PLAN -> AiPlanScreen(hub, repo, data.life, lang, today, onBack = { dest = null }, onLinks = { onChat("links") })
        course != null -> CourseScreen(repo, course, data.life, lang, onBack = { dest = null }, onAddSession = { onAddSession(course.id) })
        else -> StudyMain(repo, data.life, lang, today, onBack, onAddSession, onEditItem, onOpen = { dest = it }, onChat = { courseId ->
            // Carry on with the last study chat of this course, or start one.
            onChat(hub.studyChat(courseId)) }, chatName = hub.studyProvider().label)
    }
}

@Composable
private fun StudyMain(repo: Repository, life: LifeData, lang: String, today: LocalDate, onBack: () -> Unit,
                      onAddSession: (String?) -> Unit, onEditItem: (PlanItem) -> Unit, onOpen: (String) -> Unit,
                      onChat: (String?) -> Unit, chatName: String) {
    var newCourse by remember { mutableStateOf(false) }
    val t0 = today.toEpochDay()
    val sessions = life.livePlan.filter { it.kind == PlanKind.STUDY && !it.done }
        .sortedWith(compareBy({ it.epochDay ?: Long.MAX_VALUE }, { it.minute ?: 1440 }))
    val next = sessions.firstOrNull()
    val fromAi = life.suggestions.mapNotNull { it.resultId }.toSet()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(Tokens.spaceL), verticalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
        item { LifeHeader(loc(lang, "Study", "الدراسة"), lang = lang, onBack = onBack) {
            FilledIconButton(onClick = { newCourse = true }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Filled.Add, contentDescription = loc(lang, "New course", "كورس جديد")) } } }
        item {
            val running = life.activeFocus?.takeIf { it.kind == PlanKind.STUDY }
            if (running != null) RunningFocusCard(repo, running, lang)
            else Surface(shape = RoundedCornerShape(Tokens.radiusL), color = StudyBlue, contentColor = Color.White, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
                    Text(if (next == null) loc(lang, "Nothing planned", "مفيش جلسة متحددة")
                        else planSubtitle(next, lang, withDate = true, today = today).ifBlank { loc(lang, "Next session", "الجلسة الجاية") },
                        style = MaterialTheme.typography.bodyMedium, color = Color(0xFFDCE9F7))
                    Text(next?.title ?: loc(lang, "Start whenever you like", "ابدأ وقت ما تحب"), style = MaterialTheme.typography.headlineSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
                        val min = next?.durationMin ?: 25
                        StartFocusButton(loc(lang, "Start $min min", "ابدأ ${Digits.of(min, "ar")} دقيقة"), onDark = true) {
                            startFocus(repo, PlanKind.STUDY, next?.courseId, next?.title ?: loc(lang, "Study", "مذاكرة"), min) }
                        TextButton(onClick = { onAddSession(null) }, colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) {
                            Text(loc(lang, "Plan one", "حدد جلسة")) }
                    }
                    OutlinedButton(onClick = { onChat(next?.courseId) }, colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x99FFFFFF)), modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(loc(lang, "Study with $chatName", "ذاكر مع $chatName")) }
                }
            }
        }
        item { StudyAiBlock(life, lang, onPlan = { onOpen(PLAN) }, onFile = { onOpen(FILE) }) }
        item { SectionHeader(loc(lang, "Courses", "الكورسات")) }
        if (life.liveCourses.isEmpty()) item {
            GroupCard { EmptyState(Icons.Filled.School, loc(lang, "No courses yet", "لسه مفيش كورسات"),
                loc(lang, "Add one with its number of lectures and check them off.", "ضيف كورس بعدد محاضراته وعلّم على اللي خلص."),
                loc(lang, "Add a course", "ضيف كورس")) { newCourse = true } }
        }
        life.liveCourses.sortedBy { CourseRole.all.indexOf(it.role) }.forEach { c -> item(key = c.id) { CourseCard(c, lang) { onOpen(c.id) } } }
        item {
            val total = life.focusMinutes(PlanKind.STUDY, t0 - 6..t0)
            Row(Modifier.fillMaxWidth().padding(top = Tokens.spaceM), verticalAlignment = Alignment.CenterVertically) {
                Text(loc(lang, "Last 7 days", "آخر ٧ أيام"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(loc(lang, "${minutesText(total, lang)} of ${minutesText(life.studyGoalMin, lang)}",
                    "${minutesText(total, lang)} من ${minutesText(life.studyGoalMin, lang)}"),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item { AppCard(Modifier.fillMaxWidth()) { MinuteBars(life, PlanKind.STUDY, today, lang) } }
        if (sessions.isNotEmpty()) item {
            SectionHeader(loc(lang, "Planned sessions", "جلسات متحددة"))
            GroupCard { sessions.take(8).forEachIndexed { i, s ->
                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                PlanRow(s, lang, planSubtitle(s, lang, true, today) + if (s.id in fromAi) loc(lang, " · from AI", " · من الـ AI") else "", late = (s.epochDay ?: t0) < t0,
                    onToggle = { repo.updateLife { it.withItemDone(s.id, true) } }, onOpen = { onEditItem(s) }) } }
        }
        item { GroupCard(Modifier.padding(top = Tokens.spaceS)) {
            LifeRow(Icons.Filled.Insights, studyTone(), loc(lang, "Skills map", "خريطة المهارات"),
                loc(lang, "Where you are and where you want to be", "إنت فين وعايز توصل لفين"), onClick = { onOpen(SKILLS) }, chevron = true) } }
    }
    if (newCourse) CourseDialog(null, lang, { newCourse = false }, onDelete = null) { c ->
        repo.updateLife { it.withCourse(c) }; newCourse = false; onOpen(c.id) }
}

@Composable
internal fun MinuteBars(life: LifeData, kind: String, today: LocalDate, lang: String) {
    val days = (6 downTo 0).map { today.minusDays(it.toLong()) }.map { it to life.focusMinutes(kind, it.toEpochDay()..it.toEpochDay()) }
    val max = maxOf(30, days.maxOf { it.second })
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        days.forEach { (d, m) ->
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(Digits.of(m, lang), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Box(Modifier.width(24.dp).height((56f * m / max).dp.coerceAtLeast(3.dp)).clip(RoundedCornerShape(6.dp))
                    .background(if (m == 0) MaterialTheme.colorScheme.outline else planTone(kind).strong))
                Spacer(Modifier.height(4.dp))
                Text(dayShort(d, lang), style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (d == today) FontWeight.Bold else FontWeight.Medium)
            }
        }
    }
}

private fun roleName(role: String, lang: String) = when (role) {
    CourseRole.MAIN -> loc(lang, "Main", "أساسي"); CourseRole.SUPPORT -> loc(lang, "Support", "مساعد"); else -> loc(lang, "Track", "مسار") }

@Composable
internal fun TonePill(text: String, tone: SectionTone) = Text(text, style = MaterialTheme.typography.labelMedium, color = tone.content, maxLines = 1,
    modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(tone.container).padding(horizontal = 10.dp, vertical = 4.dp))

@Composable
private fun CourseCard(c: Course, lang: String, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(24.dp), color = studyTone().container,
        contentColor = MaterialTheme.colorScheme.onSurface, modifier = Modifier.fillMaxWidth()) { Column(Modifier.padding(Tokens.spaceL)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(c.title, style = MaterialTheme.typography.titleMedium)
                if (c.subtitle.isNotBlank()) Text(c.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TonePill(roleName(c.role, lang), studyTone().copy(container = MaterialTheme.colorScheme.background))
        }
        if (c.lessons.isNotEmpty()) {
            Spacer(Modifier.height(Tokens.spaceM))
            LectureCells(c)
            Spacer(Modifier.height(Tokens.spaceS))
            val review = c.lessons.count { it.review }
            Text(loc(lang, "${c.doneCount} of ${c.lessons.size} done", "خلصت ${Digits.of(c.doneCount, "ar")} من ${Digits.of(c.lessons.size, "ar")}") +
                if (review > 0) loc(lang, " · $review to review", " · ${Digits.of(review, "ar")} محتاجة مراجعة") else "",
                style = MaterialTheme.typography.bodySmall)
        }
    } }
}

/** A cell for each lecture, in order, so finished and skipped ones show. */
@Composable
private fun LectureCells(c: Course) {
    val done = studyTone().strong; val open = MaterialTheme.colorScheme.background
    // Past 60 the cells get too small to count, so they show the share that is done.
    val cells = if (c.lessons.size <= 60) c.lessons.map { it.done } else List(30) { it < c.doneCount * 30 / c.lessons.size }
    val perRow = minOf(15, cells.size)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        cells.chunked(perRow).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { Box(Modifier.weight(1f).height(18.dp).clip(RoundedCornerShape(6.dp)).background(if (it) done else open)) }
                repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun CourseDialog(existing: Course?, lang: String, onDismiss: () -> Unit, onDelete: (() -> Unit)?, onSave: (Course) -> Unit) {
    var title by rememberSaveable { mutableStateOf(existing?.title ?: "") }
    var sub by rememberSaveable { mutableStateOf(existing?.subtitle ?: "") }
    var goal by rememberSaveable { mutableStateOf(existing?.goal ?: "") }
    var role by rememberSaveable { mutableStateOf(existing?.role ?: CourseRole.MAIN) }
    var count by rememberSaveable { mutableStateOf("") }
    val n = Search.normalize(count).toIntOrNull()?.coerceIn(0, 200) ?: 0
    FormSheet(if (existing == null) loc(lang, "New course", "كورس جديد") else loc(lang, "Edit course", "تعديل الكورس"), lang,
        title.isNotBlank(), onDismiss, onSave = {
            val base = existing ?: Course(title = title)
            onSave(base.copy(title = title.trim(), subtitle = sub.trim(), goal = goal.trim(), role = role,
                lessons = existing?.lessons ?: (1..n).map { Lesson(title = loc(lang, "Lecture $it", "المحاضرة ${Digits.of(it, "ar")}")) }))
        }, onDelete) {
        Field(title, loc(lang, "Name", "الاسم")) { title = it }
        Field(sub, loc(lang, "Short description (optional)", "وصف قصير (اختياري)")) { sub = it }
        SegmentedChoice(CourseRole.all.map { it to roleName(it, lang) }, role, { role = it }, Modifier.fillMaxWidth())
        if (existing == null) OutlinedTextField(count, { count = it.take(3) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            label = { Text(loc(lang, "How many lectures? (optional)", "كام محاضرة؟ (اختياري)")) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        Field(goal, loc(lang, "Why are you taking it? (optional)", "بتاخده ليه؟ (اختياري)"), lines = 2) { goal = it }
    }
}

@Composable
private fun CourseScreen(repo: Repository, course: Course, life: LifeData, lang: String, onBack: () -> Unit, onAddSession: () -> Unit) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Lesson?>(null) }
    fun save(l: Lesson) = repo.updateLife { cur -> cur.courses.firstOrNull { it.id == course.id }?.let { cur.withCourse(it.withLesson(l)) } ?: cur }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(Tokens.spaceL), verticalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
        item { LifeHeader(course.title, course.subtitle, lang, onBack) {
            IconButton(onClick = { editing = true }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Filled.Edit, contentDescription = loc(lang, "Edit course", "تعديل الكورس")) } } }
        item {
            val running = life.activeFocus?.takeIf { it.refId == course.id }
            if (running != null) RunningFocusCard(repo, running, lang)
            else Row(horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
                val title = course.nextLesson?.title ?: course.title
                StartFocusButton(loc(lang, "Start 50 min", "ابدأ ٥٠ دقيقة")) { startFocus(repo, PlanKind.STUDY, course.id, title, 50) }
                OutlinedButton(onClick = onAddSession, modifier = Modifier.heightIn(min = 48.dp)) { Text(loc(lang, "Plan a session", "حدد جلسة")) }
            }
        }
        if (course.goal.isNotBlank()) item { AppCard(Modifier.fillMaxWidth()) {
            Text(loc(lang, "Your goal", "هدفك"), style = MaterialTheme.typography.titleSmall)
            Text(course.goal, style = MaterialTheme.typography.bodyMedium) } }
        item { SectionHeader(loc(lang, "Lectures", "المحاضرات")) }
        item { GroupCard {
            course.lessons.forEachIndexed { i, l ->
                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(Modifier.fillMaxWidth().padding(horizontal = Tokens.spaceXs), verticalAlignment = Alignment.CenterVertically) {
                    CheckSquare(l.done, loc(lang, "Done: ${l.title}", "خلصت: ${l.title}"), studyTone().strong) { save(l.copy(done = !l.done)) }
                    Text(l.title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f)
                        .clickable(role = Role.Button) { open = if (open == l.id) null else l.id }.padding(vertical = 14.dp))
                    if (l.review) TonePill(loc(lang, "Review", "مراجعة"), prayTone())
                    Spacer(Modifier.width(Tokens.spaceS))
                }
                if (open == l.id) LessonDetail(l, lang, onSave = ::save, onRename = { renaming = l })
            }
            TextButton(onClick = {
                val n = course.lessons.size + 1
                save(Lesson(title = loc(lang, "Lecture $n", "المحاضرة ${Digits.of(n, "ar")}")))
            }, modifier = Modifier.padding(horizontal = Tokens.spaceS).heightIn(min = 48.dp)) {
                Icon(Icons.Filled.Add, contentDescription = null); Spacer(Modifier.width(Tokens.spaceS))
                Text(loc(lang, "Add a lecture", "ضيف محاضرة")) }
        } }
    }
    if (editing) CourseDialog(course, lang, { editing = false }, onDelete = {
        editing = false; onBack(); repo.updateLife { it.withCourse(course.copy(deleted = true)) }
    }) { c -> repo.updateLife { it.withCourse(c) }; editing = false }
    renaming?.let { l ->
        var t by remember(l.id) { mutableStateOf(l.title) }
        FormSheet(loc(lang, "Lecture name", "اسم المحاضرة"), lang, t.isNotBlank(), { renaming = null },
            onSave = { save(l.copy(title = t.trim())); renaming = null },
            onDelete = { repo.updateLife { it.withCourse(course.copy(lessons = course.lessons.filter { x -> x.id != l.id })) }; renaming = null }) {
            Field(t, loc(lang, "Name", "الاسم")) { t = it } }
    }
}

@Composable
private fun LessonDetail(l: Lesson, lang: String, onSave: (Lesson) -> Unit, onRename: () -> Unit) {
    var step by rememberSaveable(l.id) { mutableStateOf("") }
    var question by rememberSaveable(l.id) { mutableStateOf(l.question) }
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(Tokens.spaceM), verticalArrangement = Arrangement.spacedBy(Tokens.spaceXs)) {
        StepList(l.steps, lang, studyTone().strong, onChange = { onSave(l.copy(steps = it)) })
        InlineAdd(step, loc(lang, "Add a step", "ضيف خطوة"), lang, { step = it }) { onSave(l.copy(steps = l.steps + Step(text = step.trim()))); step = "" }
        InlineAdd(question, loc(lang, "Open question", "سؤال مفتوح"), lang, { question = it }, saveLabel = loc(lang, "Save", "حفظ"),
            enabled = question.trim() != l.question) { onSave(l.copy(question = question.trim())) }
        Row(horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(l.review, { onSave(l.copy(review = !l.review)) }, { Text(loc(lang, "Needs review", "محتاجة مراجعة")) }, modifier = Modifier.heightIn(min = 48.dp))
            TextButton(onClick = onRename, modifier = Modifier.heightIn(min = 48.dp)) { Text(loc(lang, "Rename", "تغيير الاسم")) }
        }
    }
}

@Composable
internal fun StepList(steps: List<Step>, lang: String, color: Color, onChange: (List<Step>) -> Unit) {
    steps.forEach { s ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            CheckSquare(s.done, loc(lang, "Done: ${s.text}", "خلصت: ${s.text}"), color) { onChange(steps.map { if (it.id == s.id) it.copy(done = !it.done) else it }) }
            Text(s.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
                color = if (s.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
            IconButton(onClick = { onChange(steps.filter { it.id != s.id }) }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Filled.Close, contentDescription = loc(lang, "Remove: ${s.text}", "شيل: ${s.text}"), modifier = Modifier.size(18.dp)) }
        }
    }
}

@Composable
internal fun InlineAdd(value: String, label: String, lang: String, onChange: (String) -> Unit, saveLabel: String = loc(lang, "Add", "إضافة"),
                       enabled: Boolean = value.isNotBlank(), onAdd: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Tokens.spaceXs)) {
        OutlinedTextField(value, onChange, label = { Text(label) }, modifier = Modifier.weight(1f), maxLines = 3)
        TextButton(onClick = onAdd, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp)) { Text(saveLabel) }
    }
}

// ---------------------------------------------------------------------------
// Skills
// ---------------------------------------------------------------------------

@Composable
private fun SkillsScreen(repo: Repository, life: LifeData, lang: String, today: LocalDate, onBack: () -> Unit) {
    var editing by remember { mutableStateOf<Skill?>(null) }
    val skills = life.liveSkills.sortedByDescending { it.gap }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(Tokens.spaceL), verticalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
        item { LifeHeader(loc(lang, "Skills map", "خريطة المهارات"), loc(lang, "Biggest gap first", "أكبر فجوة الأول"), lang, onBack) {
            FilledIconButton(onClick = { editing = Skill(name = "") }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Filled.Add, contentDescription = loc(lang, "New skill", "مهارة جديدة")) } } }
        if (skills.isEmpty()) item { GroupCard { EmptyState(Icons.Filled.Insights, loc(lang, "No skills yet", "لسه مفيش مهارات"),
            loc(lang, "Rate where you are from 1 to 5 and where you want to be.", "قيّم مستواك من ١ لـ ٥ والمستوى اللي عايزه."),
            loc(lang, "Add a skill", "ضيف مهارة")) { editing = Skill(name = "") } } }
        else item { GroupCard { skills.forEachIndexed { i, s ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { editing = s }.padding(Tokens.spaceL), verticalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
                Row { Text(s.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    Text(loc(lang, "${s.current} of ${s.target}", "${Digits.of(s.current, "ar")} من ${Digits.of(s.target, "ar")}"),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                LevelDots(s)
                if (s.evidence.isNotBlank()) Text(s.evidence, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } } } }
    }
    editing?.let { s ->
        var name by remember(s.id) { mutableStateOf(s.name) }
        var cur by remember(s.id) { mutableIntStateOf(s.current) }
        var target by remember(s.id) { mutableIntStateOf(s.target) }
        var evidence by remember(s.id) { mutableStateOf(s.evidence) }
        val raised = s.name.isNotEmpty() && cur > s.current
        FormSheet(if (s.name.isEmpty()) loc(lang, "New skill", "مهارة جديدة") else s.name, lang,
            // Raising a level needs new evidence: a project, a task at work or a finished course.
            canSave = name.isNotBlank() && (!raised || (evidence.isNotBlank() && evidence.trim() != s.evidence)),
            onDismiss = { editing = null },
            onSave = { repo.updateLife { it.withSkill(s.copy(name = name.trim(), current = cur, target = maxOf(cur, target), evidence = evidence.trim(), reviewedDay = today.toEpochDay())) }; editing = null },
            onDelete = if (s.name.isEmpty()) null else ({ repo.updateLife { it.withSkill(s.copy(deleted = true)) }; editing = null })) {
            Field(name, loc(lang, "Skill", "المهارة")) { name = it }
            LevelPicker(loc(lang, "Now", "دلوقتي"), cur, lang) { cur = it }
            LevelPicker(loc(lang, "Goal", "الهدف"), target, lang) { target = it }
            Field(evidence, loc(lang, "Evidence: project, task or course", "الدليل: مشروع أو مهمة أو كورس"), lines = 2) { evidence = it }
            if (raised) Text(loc(lang, "Write what proves the new level to save it.", "اكتب إيه اللي يثبت المستوى الجديد عشان يتحفظ."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun LevelDots(s: Skill) {
    val tone = studyTone()
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { for (i in 1..5) Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(5.dp))
        .then(if (i <= s.current) Modifier.background(tone.strong) else if (i <= s.target) Modifier.border(2.dp, tone.strong, RoundedCornerShape(5.dp))
            else Modifier.background(MaterialTheme.colorScheme.surfaceVariant))) }
}

@Composable
private fun LevelPicker(label: String, value: Int, lang: String, onPick: (Int) -> Unit) {
    Text(label, style = MaterialTheme.typography.labelLarge)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { for (i in 1..5) Box(
        Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(Tokens.radiusS))
            .background(if (i == value) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
            .clickable(role = Role.RadioButton) { onPick(i) }.semantics { contentDescription = "$label $i" }, contentAlignment = Alignment.Center) {
        Text(Digits.of(i, lang), color = if (i == value) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface) } }
}
