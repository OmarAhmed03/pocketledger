package com.pocketledger.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.pocketledger.data.*
import java.time.LocalDate

internal fun waitingText(n: Int, lang: String): String = if (lang != "ar") when (n) {
    0 -> "Nothing waiting"; 1 -> "1 suggestion waiting for you"; else -> "$n suggestions waiting for you"
} else when (n) {
    0 -> "مفيش اقتراحات مستنية"; 1 -> "اقتراح مستني رأيك"; 2 -> "اقتراحين مستنيين رأيك"; else -> "${Digits.of(n, "ar")} اقتراحات مستنية رأيك"
}

/** The two doors into the AI part of Study. */
@Composable
internal fun StudyAiBlock(life: LifeData, lang: String, onPlan: () -> Unit, onFile: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
        SectionHeader(loc(lang, "Study with AI", "مذاكرة بالـ AI"))
        GroupCard(color = prayTone().container) { LifeRow(Icons.Filled.AutoAwesome, prayTone().copy(container = MaterialTheme.colorScheme.background),
            loc(lang, "AI plan", "خطة الـ AI"), waitingText(life.waitingSuggestions.size, lang), onClick = onPlan, chevron = true) }
        GroupCard(color = studyTone().container) { LifeRow(Icons.Filled.Description, studyTone().copy(container = MaterialTheme.colorScheme.background),
            loc(lang, "Study file", "ملف المذاكرة"), loc(lang, "Every study chat in one place", "كل شاتات المذاكرة في مكان واحد"), onClick = onFile, chevron = true) }
    }
}

@Composable
internal fun StudyFileScreen(hub: AiHub, repo: Repository, life: LifeData, lang: String, today: LocalDate, onBack: () -> Unit, onPlan: () -> Unit, onLinks: () -> Unit) {
    val ctx = LocalContext.current
    var editing by remember { mutableStateOf<StudyNote?>(null) }
    var copied by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { hub.noteAll() }
    val notes = life.liveNotes.sortedWith(compareByDescending<StudyNote> { it.epochDay }.thenByDescending { it.updatedAt })
    val courses = life.liveCourses.associateBy { it.id }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(Tokens.spaceL), verticalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
        item { LifeHeader(loc(lang, "Study file", "ملف المذاكرة"), lang = lang, onBack = onBack) {
            IconButton(onClick = onLinks, modifier = Modifier.size(48.dp)) { Icon(Icons.Filled.Tune, contentDescription = loc(lang, "Links and keys", "الربط والمفاتيح")) }
            FilledIconButton(onClick = { editing = StudyNote(title = "", summary = "", epochDay = today.toEpochDay()) }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Filled.Add, contentDescription = loc(lang, "New note", "ملحوظة جديدة")) } } }
        item { Surface(shape = RoundedCornerShape(Tokens.radiusL), color = StudyBlue, contentColor = Color.White, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
                val here = notes.count { it.chatId != null }; val app = notes.count { it.source == NoteSource.CLAUDE_APP }
                Row(Modifier.fillMaxWidth()) { listOf(here to loc(lang, "from chats here", "من الشات هنا"), app to loc(lang, "from the Claude app", "من تطبيق Claude"),
                    notes.size - here - app to loc(lang, "shared or typed", "مشاركة أو كتابة")).forEach { (n, l) ->
                    Column(Modifier.weight(1f)) { Text(Digits.of(n, lang), style = MaterialTheme.typography.headlineSmall); Text(l, style = MaterialTheme.typography.bodySmall) } } }
                Text(loc(lang, "The assistant reads it before it answers a study chat and before it makes a plan.", "الـ AI بيقراه قبل ما يرد عليك في شات مذاكرة وقبل ما يعمل الخطة."),
                    style = MaterialTheme.typography.bodySmall)
                Button(onClick = onPlan, colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = StudyBlue), modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(loc(lang, "Make a plan from it", "اعمل خطة منه")) }
            } } }
        item { Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
            val m = Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp)
            OutlinedButton(onClick = { ctx.copyText(StudyFile.markdown(life, lang)); copied = "file" }, modifier = m) {
                Text(if (copied == "file") loc(lang, "Copied", "اتنسخ") else loc(lang, "Copy the file", "انسخ الملف")) }
            OutlinedButton(onClick = { ctx.copyText(StudyFile.forOtherAssistant(life, lang)); copied = "gpt" }, modifier = m) {
                Text(if (copied == "gpt") loc(lang, "Copied", "اتنسخ") else loc(lang, "Copy for ChatGPT", "انسخ لـ ChatGPT")) } } }
        item { SectionHeader(loc(lang, "What it says", "اللي مكتوب فيه")) }
        if (notes.isEmpty()) item { GroupCard { EmptyState(Icons.Filled.Description, loc(lang, "Nothing yet", "لسه فاضي"),
            loc(lang, "Study in a chat marked Study, or share a summary from another app.", "ذاكر في شات عليه «مذاكرة»، أو اعمل مشاركة لملخص من تطبيق تاني.")) } }
        items(notes, key = { it.id }) { n -> GroupCard { Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { editing = n }.padding(horizontal = Tokens.spaceL, vertical = Tokens.spaceM),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val body = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content)
            Text(listOfNotNull(courses[n.courseId]?.title, NoteSource.name(n.source, lang), shortDate(LocalDate.ofEpochDay(n.epochDay), lang)).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(n.title, style = MaterialTheme.typography.titleMedium)
            Text(n.summary, style = body, maxLines = 8)
            n.unclear.forEach { Text(loc(lang, "Still unclear: ", "لسه مش واضح: ") + it, style = body, color = prayTone().strong) }
        } } }
    }
    editing?.let { n -> NoteDialog(n, life, lang, { editing = null }, onDelete = if (n.title.isEmpty()) null else ({ repo.updateLife { it.withNote(n.copy(deleted = true)) }; editing = null })) { s ->
        repo.updateLife { it.withNote(s) }; editing = null } }
}

/** Writes or corrects one note, including one shared from another app. */
@Composable
internal fun NoteDialog(n: StudyNote, life: LifeData, lang: String, onDismiss: () -> Unit, onDelete: (() -> Unit)?, onSave: (StudyNote) -> Unit) {
    var title by rememberSaveable(n.id) { mutableStateOf(n.title) }
    var summary by rememberSaveable(n.id) { mutableStateOf(n.summary) }
    var unclear by rememberSaveable(n.id) { mutableStateOf(n.unclear.joinToString("\n")) }
    var course by rememberSaveable(n.id) { mutableStateOf(n.courseId) }
    FormSheet(loc(lang, "In the study file", "في ملف المذاكرة"), lang, title.isNotBlank() && summary.isNotBlank(), onDismiss, onDelete = onDelete, onSave = {
        onSave(n.copy(title = title.trim(), summary = summary.trim(), unclear = unclear.lines().map { it.trim() }.filter { it.isNotEmpty() }, courseId = course)) }) {
        Field(title, loc(lang, "Topic", "الموضوع")) { title = it }
        OutlinedTextField(summary, { summary = it }, label = { Text(loc(lang, "What you covered", "غطيت إيه")) }, minLines = 3, maxLines = 8, modifier = Modifier.fillMaxWidth())
        Field(unclear, loc(lang, "Still unclear, one per line", "لسه مش واضح، كل حاجة في سطر"), lines = 2) { unclear = it }
        if (life.liveCourses.isNotEmpty()) @OptIn(ExperimentalLayoutApi::class) FlowRow(horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
            life.liveCourses.forEach { c -> FilterChip(course == c.id, { course = if (course == c.id) null else c.id }, { Text(c.title) }, modifier = Modifier.heightIn(min = 48.dp)) } }
    }
}

@Composable
internal fun AiPlanScreen(hub: AiHub, repo: Repository, life: LifeData, lang: String, today: LocalDate, onBack: () -> Unit, onLinks: () -> Unit) {
    val work by hub.plan.collectAsState()
    val ready by hub.ready.collectAsState()
    val waiting = life.waitingSuggestions.sortedWith(compareBy({ it.kind != SuggestionKind.SESSION }, { it.epochDay ?: 0 }, { it.minute ?: 1440 }))
    // What was decided in the last day stays here, so a slip can be taken back.
    val since = remember { System.currentTimeMillis() - 86_400_000 }
    val decided = life.suggestions.filter { (it.decidedAt ?: 0) > since }.sortedByDescending { it.decidedAt }
    fun decide(s: StudySuggestion, yes: Boolean) = repo.updateLife { it.withDecision(s.id, yes, today) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(Tokens.spaceL), verticalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
        item { LifeHeader(loc(lang, "AI plan", "خطة الـ AI"), lang = lang, onBack = onBack) }
        item { Surface(shape = RoundedCornerShape(Tokens.radiusL), color = StudyBlue, contentColor = Color.White, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(Tokens.spaceM)) {
                Text(loc(lang, "Made from your study file and your free time. Nothing joins your main plan until you accept it.",
                    "معمولة من ملف المذاكرة ووقتك الفاضي. مفيش حاجة بتدخل خطتك الأساسية غير لما توافق."), style = MaterialTheme.typography.bodyMedium)
                val white = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = StudyBlue, disabledContainerColor = Color(0x40FFFFFF), disabledContentColor = Color.White)
                if (ready.isEmpty()) Button(onClick = onLinks, colors = white, modifier = Modifier.heightIn(min = 48.dp)) { Text(loc(lang, "Link an assistant first", "اربط AI الأول")) }
                else Button(onClick = { hub.makePlan(today) }, enabled = !work.busy, colors = white, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(when { work.busy -> loc(lang, "Making the plan…", "بيعمل الخطة…"); waiting.any { it.kind == SuggestionKind.SESSION } -> loc(lang, "Make a new one", "اعمل واحدة جديدة")
                        else -> loc(lang, "Make a plan for the week", "اعمل خطة للأسبوع") }) }
                work.error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium) }
            } } }
        item { Row(Modifier.fillMaxWidth().padding(top = Tokens.spaceS), verticalAlignment = Alignment.CenterVertically) {
            Text(waitingText(waiting.size, lang), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            val sessions = waiting.filter { it.kind == SuggestionKind.SESSION }
            if (sessions.size > 1) Button(onClick = { repo.updateLife { l -> sessions.fold(l) { a, s -> a.withDecision(s.id, true, today) } } }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(loc(lang, "Add all sessions", "ضيف كل الجلسات")) }
        } }
        items(waiting, key = { it.id }) { s -> SuggestionCard(s, life, lang) {
            Row(horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
                Button(onClick = { decide(s, true) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(loc(lang, "Add it", "ضيفها")) }
                OutlinedButton(onClick = { decide(s, false) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(loc(lang, "No", "لأ")) } }
        } }
        if (decided.isNotEmpty()) item { SectionHeader(loc(lang, "Already decided", "اللي قررت فيه")) }
        items(decided, key = { it.id }) { s -> SuggestionCard(s, life, lang) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (s.accepted) loc(lang, "Added", "اتضافت") else loc(lang, "Turned down", "اترفضت"), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                if (s.canUndo) OutlinedButton(onClick = { repo.updateLife { it.withDecisionUndone(s.id) } }, modifier = Modifier.heightIn(min = 48.dp)) { Text(loc(lang, "Take it back", "رجّعها")) } }
        } }
    }
}

@Composable
private fun SuggestionCard(s: StudySuggestion, life: LifeData, lang: String, action: @Composable () -> Unit) {
    val tone = when { s.waiting -> prayTone().container; s.accepted -> studyTone().container; else -> MaterialTheme.colorScheme.surface }
    Surface(shape = RoundedCornerShape(Tokens.radiusL), color = tone, contentColor = MaterialTheme.colorScheme.onSurface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Tokens.spaceL), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val course = life.liveCourses.firstOrNull { it.id == s.courseId }?.title
            val head = when (s.kind) {
                SuggestionKind.SESSION -> listOfNotNull(s.epochDay?.let { longDate(LocalDate.ofEpochDay(it), lang) }, s.minute?.let { Digits.time(it, lang) }, s.durationMin?.let { minutesText(it, lang) })
                SuggestionKind.LESSON -> listOfNotNull(if (s.review) loc(lang, "Mark for review", "محتاجة مراجعة") else loc(lang, "Mark as done", "خلصت"), course)
                SuggestionKind.SKILL -> listOf(loc(lang, "Skill level ${s.level} of 5", "مستوى المهارة ${Digits.of(s.level, "ar")} من ٥"))
                SuggestionKind.COURSE -> listOf(loc(lang, "New course, ${s.items.size} lectures", "كورس جديد، ${Digits.of(s.items.size, "ar")} محاضرات"))
                else -> listOfNotNull(loc(lang, "For the study file", "لملف المذاكرة"), course)
            }
            Text((head + NoteSource.name(s.source, lang)).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
            Text(s.title, style = MaterialTheme.typography.titleMedium)
            if (s.text.isNotBlank()) Text(s.text, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content))
            if (s.items.isNotEmpty()) Text(s.items.take(6).joinToString(loc(lang, ", ", "، ")) + if (s.items.size > 6) "…" else "", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(4.dp))
            action()
        }
    }
}
