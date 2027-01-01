package com.pocketledger.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pocketledger.data.*
import java.time.LocalDate

@Composable
internal fun gymTone(): SectionTone = if (isDarkTheme()) SectionTone(Color(0xFF47291A), Color(0xFFF3C3A6), Color(0xFFF0A67C))
    else SectionTone(Color(0xFFF6E3D6), Color(0xFF8F3F12), Color(0xFFA3480B))

private fun setText(s: SetEntry, lang: String): String =
    if (s.grams == 0) loc(lang, "${s.reps} reps", "${Digits.of(s.reps, "ar")} عدة")
    else loc(lang, "${Kg.format(s.grams, "en")} kg × ${s.reps}", "${Kg.format(s.grams, "ar")} كجم × ${Digits.of(s.reps, "ar")}")

@Composable
internal fun GymSection(repo: Repository, lang: String, today: LocalDate, onBack: () -> Unit) {
    val data by repo.data.collectAsState()
    val gym = data.life.gym
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    val workout = gym.live.firstOrNull { it.id == opened }
    BackHandler(enabled = workout != null) { opened = null }
    fun change(f: (GymData) -> GymData) = repo.updateLife { it.copy(gym = f(it.gym)) }
    if (workout != null) return WorkoutScreen(gym, workout, lang, ::change) { opened = null }
    var editing by remember { mutableStateOf<Routine?>(null) }
    fun start(r: Routine?) {
        val w = Workout(epochDay = today.toEpochDay(), routineId = r?.id, name = r?.name ?: loc(lang, "Workout", "تمرين"))
        change { it.withWorkout(w) }; opened = w.id
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(Tokens.spaceL), verticalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
        item { LifeHeader(loc(lang, "Gym", "الجيم"), lang = lang, onBack = onBack) {
            FilledIconButton(onClick = { editing = Routine(name = "") }, modifier = Modifier.size(48.dp)) { Icon(Icons.Filled.Add, contentDescription = loc(lang, "New program", "برنامج جديد")) } } }
        val active = gym.active
        item { if (active != null) Button(onClick = { opened = active.id }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(loc(lang, "Continue ${active.name}", "كمّل ${active.name}")) }
            else OutlinedButton(onClick = { start(null) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(loc(lang, "Start an empty workout", "ابدأ تمرين فاضي")) } }
        item { SectionHeader(loc(lang, "Programs", "البرامج")) }
        val routines = gym.routines.filter { !it.deleted }
        if (routines.isEmpty()) item { GroupCard { EmptyState(Icons.Filled.FitnessCenter, loc(lang, "No programs yet", "لسه مفيش برامج"),
            loc(lang, "Make one, like Push day, with its exercises.", "اعمل برنامج زي «يوم الصدر» بتمارينه."), loc(lang, "New program", "برنامج جديد")) { editing = Routine(name = "") } } }
        routines.forEach { r -> item(key = r.id) { AppCard(Modifier.fillMaxWidth()) { Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(r.name, style = MaterialTheme.typography.titleMedium)
                Text(r.exerciseIds.mapNotNull { gym.exercise(it)?.name }.joinToString("، ".takeIf { lang == "ar" } ?: ", "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            IconButton(onClick = { editing = r }, modifier = Modifier.size(48.dp)) { Icon(Icons.Filled.Edit, contentDescription = loc(lang, "Edit ${r.name}", "تعديل ${r.name}")) }
            Button(onClick = { start(r) }, enabled = active == null, modifier = Modifier.heightIn(min = 48.dp)) { Text(loc(lang, "Start", "ابدأ")) } } } } }
        val past = gym.live.filter { it.finishedAt != null }.sortedByDescending { it.startedAt }.take(20)
        if (past.isNotEmpty()) item { SectionHeader(loc(lang, "Past workouts", "التمارين اللي فاتت")); GroupCard { past.forEachIndexed { i, w ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            LifeRow(Icons.Filled.FitnessCenter, gymTone(), w.name, "${longDate(LocalDate.ofEpochDay(w.epochDay), lang)} · " +
                loc(lang, "${w.sets.size} sets · ${Kg.format((w.volumeGrams / 1000 * 1000).toInt(), "en")} kg", "${Digits.of(w.sets.size, "ar")} مجموعة · ${Kg.format((w.volumeGrams / 1000 * 1000).toInt(), "ar")} كجم"),
                onClick = { opened = w.id }, chevron = true) } } }
    }
    editing?.let { r ->
        var name by remember(r.id) { mutableStateOf(r.name) }
        var list by remember(r.id) { mutableStateOf(r.exerciseIds.mapNotNull { gym.exercise(it)?.name }.joinToString("\n")) }
        FormSheet(if (r.name.isEmpty()) loc(lang, "New program", "برنامج جديد") else loc(lang, "Edit program", "تعديل البرنامج"), lang, name.isNotBlank(), { editing = null },
            onSave = {
                change { g -> var cur = g; val ids = list.lines().map { it.trim() }.filter { it.isNotEmpty() }.distinct().map { n -> cur.withExerciseNamed(n).let { (x, id) -> cur = x; id } }
                    cur.withRoutine(r.copy(name = name.trim(), exerciseIds = ids)) }; editing = null },
            onDelete = if (r.name.isEmpty()) null else ({ change { it.withRoutine(r.copy(deleted = true)) }; editing = null })) {
            Field(name, loc(lang, "Program name", "اسم البرنامج")) { name = it }
            Field(list, loc(lang, "Exercises, one per line", "التمارين، كل تمرين في سطر"), lines = 5) { list = it } }
    }
}

@Composable
private fun WorkoutScreen(gym: GymData, w: Workout, lang: String, change: ((GymData) -> GymData) -> Unit, onBack: () -> Unit) {
    var extra by rememberSaveable { mutableStateOf("") }
    var added by rememberSaveable { mutableStateOf(listOf<String>()) }
    val planned = gym.routines.firstOrNull { it.id == w.routineId }?.exerciseIds ?: emptyList()
    val ids = (planned + w.sets.map { it.exerciseId } + added).distinct().filter { gym.exercise(it) != null }
    fun save(n: Workout) = change { it.withWorkout(n) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(Tokens.spaceL), verticalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
        item { LifeHeader(w.name, longDate(LocalDate.ofEpochDay(w.epochDay), lang), lang, onBack) }
        ids.forEach { id -> item(key = id) { ExerciseCard(gym, w, id, lang, onAdd = { save(w.copy(sets = w.sets + it)) },
            onRemove = { i -> save(w.copy(sets = w.sets.filterIndexed { k, _ -> k != i })) }) } }
        item { AppCard(Modifier.fillMaxWidth()) { InlineAdd(extra, loc(lang, "Add an exercise", "ضيف تمرين"), lang, { extra = it }) {
            val (g, id) = gym.withExerciseNamed(extra); change { cur -> if (cur.exercise(id) != null) cur else cur.copy(exercises = cur.exercises + g.exercise(id)!!) }; added = added + id; extra = "" } } }
        item { if (w.finishedAt == null) Button(onClick = { if (w.sets.isEmpty()) save(w.copy(deleted = true)) else save(w.copy(finishedAt = System.currentTimeMillis())); onBack() },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(if (w.sets.isEmpty()) loc(lang, "Discard", "إلغاء التمرين") else loc(lang, "Finish workout", "خلصت التمرين")) }
            else TextButton(onClick = { save(w.copy(deleted = true)); onBack() }, modifier = Modifier.heightIn(min = 48.dp)) { Text(loc(lang, "Delete workout", "حذف التمرين"), color = MaterialTheme.colorScheme.error) } }
    }
}

@Composable
private fun ExerciseCard(gym: GymData, w: Workout, id: String, lang: String, onAdd: (SetEntry) -> Unit, onRemove: (Int) -> Unit) {
    val last = gym.lastSets(id)
    val mine = w.sets.withIndex().filter { it.value.exerciseId == id }
    // Starts from what was lifted last time, so most sets are one tap.
    val seed = mine.lastOrNull()?.value ?: last.firstOrNull()
    var kg by rememberSaveable(id) { mutableStateOf(seed?.takeIf { it.grams > 0 }?.let { Kg.format(it.grams, "en") } ?: "") }
    var reps by rememberSaveable(id) { mutableStateOf(seed?.reps?.toString() ?: "") }
    val g = Kg.parse(kg); val r = Search.normalize(reps).toIntOrNull()?.takeIf { it in 1..500 }
    AppCard(Modifier.fillMaxWidth()) {
        Text(gym.exercise(id)?.name ?: "", style = MaterialTheme.typography.titleMedium)
        if (last.isNotEmpty()) Text(loc(lang, "Last time: ", "المرة اللي فاتت: ") + last.joinToString(" · ") { setText(it, lang) }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        mine.forEachIndexed { n, (index, s) -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${Digits.of(n + 1, lang)}.  ${setText(s, lang)}", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            if (gym.isRecord(w, s)) TonePill(loc(lang, "Record", "رقم جديد"), gymTone())
            IconButton(onClick = { onRemove(index) }, modifier = Modifier.size(48.dp)) { Icon(Icons.Filled.Close, contentDescription = loc(lang, "Remove set ${n + 1}", "شيل المجموعة ${n + 1}"), modifier = Modifier.size(18.dp)) } } }
        Row(Modifier.padding(top = Tokens.spaceS), horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(kg, { kg = it.take(6) }, label = { Text(loc(lang, "kg", "كجم")) }, singleLine = true, isError = g == null, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            OutlinedTextField(reps, { reps = it.take(3) }, label = { Text(loc(lang, "Reps", "عدات")) }, singleLine = true, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            Button(onClick = { onAdd(SetEntry(id, r!!, g!!)) }, enabled = g != null && r != null, modifier = Modifier.heightIn(min = 52.dp)) { Text(loc(lang, "Add set", "ضيف")) } }
    }
}
