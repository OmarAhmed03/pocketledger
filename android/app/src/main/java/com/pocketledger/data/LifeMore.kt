package com.pocketledger.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID
import kotlin.math.roundToInt

/* Study, work, gym and focus time. Same rules as Life.kt: plain Kotlin, tested on the JVM. */

private fun newId() = UUID.randomUUID().toString()
private fun nowMs() = System.currentTimeMillis()

data class Step(val id: String = newId(), val text: String, val done: Boolean = false)

// ---- Study ----

data class Lesson(
    val id: String = newId(), val title: String,
    val done: Boolean = false, val review: Boolean = false, // review = watched, but not clear yet
    val steps: List<Step> = emptyList(), val question: String = "",
)

object CourseRole { const val MAIN = "main"; const val SUPPORT = "support"; const val TRACK = "track"
    val all = listOf(MAIN, SUPPORT, TRACK) }

data class Course(
    val id: String = newId(), val title: String, val subtitle: String = "", val role: String = CourseRole.MAIN,
    val goal: String = "", val lessons: List<Lesson> = emptyList(),
    val updatedAt: Long = nowMs(), val deleted: Boolean = false,
) {
    val doneCount: Int get() = lessons.count { it.done }
    val nextLesson: Lesson? get() = lessons.firstOrNull { !it.done }
    fun withLesson(l: Lesson): Course =
        copy(lessons = if (lessons.any { it.id == l.id }) lessons.map { if (it.id == l.id) l else it } else lessons + l)
}

/** Levels 1..5. A level only moves together with the evidence for it. */
data class Skill(
    val id: String = newId(), val name: String, val current: Int = 1, val target: Int = 3,
    val evidence: String = "", val reviewedDay: Long = 0, val deleted: Boolean = false,
) { val gap: Int get() = (target - current).coerceAtLeast(0) }

// ---- Work ----

data class Attempt(val id: String = newId(), val text: String, val helped: Boolean = false, val epochDay: Long = 0)

data class Problem(
    val id: String = newId(), val title: String, val detail: String = "", val itemId: String? = null,
    val attempts: List<Attempt> = emptyList(), val cause: String = "", val fix: String = "",
    val openedDay: Long = 0, val closedAt: Long? = null, val updatedAt: Long = nowMs(), val deleted: Boolean = false,
) {
    val open: Boolean get() = closedAt == null
    fun matches(query: String): Boolean {
        val words = Search.normalize(query).split(' ').filter { it.isNotBlank() }
        val text = Search.normalize((listOf(title, detail, cause, fix) + attempts.map { it.text }).joinToString(" "))
        return words.all { it in text }
    }
}

object Search {
    /** Lower case, one spelling per Arabic letter, no diacritics: "الأداة" finds "الاداه". */
    fun normalize(s: String): String = buildString {
        for (c in s.lowercase()) when (c) {
            in '\u064B'..'\u0652', '\u0640' -> Unit
            'أ', 'إ', 'آ', 'ٱ' -> append('ا')
            'ة' -> append('ه'); 'ى' -> append('ي')
            in '٠'..'٩' -> append('0' + (c - '٠'))
            else -> append(if (c.isLetterOrDigit()) c else ' ')
        }
    }.trim()
}

// ---- Focus time (study sessions and work focus) ----

data class FocusLog(
    val id: String = newId(), val epochDay: Long, val minutes: Int, val kind: String,
    val refId: String? = null, // course or plan item
)

/** A running timer. Only its start is stored, so it is right after the app is closed or the phone restarts. */
data class ActiveFocus(val kind: String, val refId: String? = null, val title: String = "",
                       val startedAt: Long, val targetMin: Int) {
    fun elapsedSec(now: Long): Long = ((now - startedAt) / 1000).coerceAtLeast(0)
    fun leftSec(now: Long): Long = (targetMin * 60L - elapsedSec(now)).coerceAtLeast(0)
    /** Never more than the target: a timer forgotten overnight does not log eight hours. */
    fun minutesToLog(now: Long): Int = (elapsedSec(now) / 60).coerceAtMost(targetMin.toLong()).toInt()
}

// ---- Gym ----

data class Exercise(val id: String = newId(), val name: String, val deleted: Boolean = false)
data class Routine(val id: String = newId(), val name: String, val exerciseIds: List<String> = emptyList(), val deleted: Boolean = false)

/** Weight in grams, so 2.5 kg plates add up exactly. */
data class SetEntry(val exerciseId: String, val reps: Int, val grams: Int = 0)

data class Workout(
    val id: String = newId(), val epochDay: Long, val routineId: String? = null, val name: String = "",
    val sets: List<SetEntry> = emptyList(), val startedAt: Long = nowMs(), val finishedAt: Long? = null,
    val deleted: Boolean = false,
) { val volumeGrams: Long get() = sets.sumOf { it.reps.toLong() * it.grams } }

data class GymData(
    val exercises: List<Exercise> = emptyList(), val routines: List<Routine> = emptyList(),
    val workouts: List<Workout> = emptyList(),
) {
    val live: List<Workout> get() = workouts.filter { !it.deleted }
    val active: Workout? get() = live.firstOrNull { it.finishedAt == null }
    fun exercise(id: String): Exercise? = exercises.firstOrNull { it.id == id }

    /** Sets of the last finished workout that had this exercise. */
    fun lastSets(exerciseId: String): List<SetEntry> = live.filter { it.finishedAt != null }
        .sortedByDescending { it.startedAt }.firstNotNullOfOrNull { w ->
            w.sets.filter { it.exerciseId == exerciseId }.takeIf { it.isNotEmpty() } } ?: emptyList()

    /** Heaviest set so far, most reps first at equal weight; [before] leaves out one workout. */
    fun best(exerciseId: String, before: String? = null): SetEntry? = live.filter { it.id != before }
        .flatMap { it.sets }.filter { it.exerciseId == exerciseId }.maxWithOrNull(compareBy({ it.grams }, { it.reps }))

    fun isRecord(w: Workout, s: SetEntry): Boolean {
        val old = best(s.exerciseId, before = w.id) ?: return false
        return s.grams > old.grams || (s.grams == old.grams && s.reps > old.reps)
    }

    fun withWorkout(w: Workout) = copy(workouts = if (workouts.any { it.id == w.id })
        workouts.map { if (it.id == w.id) w else it } else workouts + w)
    fun withRoutine(r: Routine) = copy(routines = if (routines.any { it.id == r.id })
        routines.map { if (it.id == r.id) r else it } else routines + r)

    /** Reuses an exercise with the same name. */
    fun withExerciseNamed(name: String): Pair<GymData, String> {
        val clean = name.trim()
        exercises.firstOrNull { !it.deleted && Search.normalize(it.name) == Search.normalize(clean) }?.let { return this to it.id }
        val e = Exercise(name = clean)
        return copy(exercises = exercises + e) to e.id
    }
}

object Kg {
    fun format(grams: Int, lang: String): String {
        val s = if (grams % 1000 == 0) "${grams / 1000}" else
            (grams / 1000.0).toBigDecimal().stripTrailingZeros().toPlainString().replace('.', if (lang == "ar") '٫' else '.')
        return Digits.localize(s, lang)
    }
    fun parse(text: String): Int? {
        val t = text.trim().map { if (it in '٠'..'٩') '0' + (it - '٠') else if (it == '٫' || it == ',') '.' else it }.joinToString("")
        if (t.isEmpty()) return 0
        return t.toDoubleOrNull()?.takeIf { it in 0.0..1000.0 }?.let { (it * 1000).roundToInt() }
    }
}

// ---- Work week ----

data class DayLoad(val date: LocalDate, val items: List<PlanItem>, val minutes: Int, val capacity: Int) {
    val over: Int get() = (minutes - capacity).coerceAtLeast(0)
}

object WorkWeek {
    const val DEFAULT_ITEM_MIN = 30
    /** Sunday to Thursday of the week around [today]; from Friday on, the coming week. */
    fun days(today: LocalDate): List<LocalDate> {
        val fromSunday = today.dayOfWeek.value % 7 // Sunday 0 .. Saturday 6
        val sunday = if (fromSunday >= 5) today.plusDays((7 - fromSunday).toLong()) else today.minusDays(fromSunday.toLong())
        return (0L..4L).map { sunday.plusDays(it) }
    }

    fun load(life: LifeData, today: LocalDate): List<DayLoad> = days(today).map { d ->
        val items = life.livePlan.filter { it.kind == PlanKind.WORK && it.epochDay == d.toEpochDay() }
            .sortedWith(compareBy({ it.done }, { it.minute ?: 1440 }))
        DayLoad(d, items, items.sumOf { it.durationMin ?: DEFAULT_ITEM_MIN }, life.workHours * 60)
    }

    data class Move(val item: PlanItem, val from: LocalDate, val to: LocalDate)

    /** One flexible task to move off the first overloaded day onto the lightest later day that has room. */
    fun suggestMove(week: List<DayLoad>, today: LocalDate): Move? {
        val heavy = week.firstOrNull { it.over > 0 && !it.date.isBefore(today) } ?: return null
        for (item in heavy.items.filter { !it.done && it.minute == null }.sortedByDescending { it.durationMin ?: DEFAULT_ITEM_MIN }) {
            val need = item.durationMin ?: DEFAULT_ITEM_MIN
            val to = week.filter { it.date.isAfter(heavy.date) && it.minutes + need <= it.capacity }.minByOrNull { it.minutes }
            if (to != null) return Move(item, heavy.date, to.date)
        }
        return null
    }
}

// ---- Weekly review ----

data class WeekReview(
    val from: LocalDate, val to: LocalDate, val prayersLogged: Int, val inGroup: Int, val prayersDue: Int,
    val wirdPages: Int, val studyMin: Int, val workMin: Int, val tasksDone: Int, val workouts: Int,
    val spentCents: Long, val spentBeforeCents: Long,
)

object Review {
    /** The seven days ending on [to]. */
    fun of(data: AppData, to: LocalDate, zone: ZoneId = ZoneId.systemDefault()): WeekReview {
        val from = to.minusDays(6)
        val days = from.toEpochDay()..to.toEpochDay()
        val life = data.life
        val logs = life.days.filter { it.epochDay in days }
        val focus = life.focus.filter { it.epochDay in days }
        fun spent(range: LongRange) = data.transactions
            .filter { !it.deleted && it.type == TxType.EXPENSE && it.dateEpochDay in range }.sumOf { it.reportCents }
        return WeekReview(
            from, to, logs.sumOf { it.prayers.size }, logs.sumOf { l -> l.prayers.count { it.value == PrayerStatus.JAMAA } }, 35,
            logs.sumOf { it.wirdPages },
            focus.filter { it.kind == PlanKind.STUDY }.sumOf { it.minutes }, focus.filter { it.kind == PlanKind.WORK }.sumOf { it.minutes },
            life.livePlan.count { i -> i.doneAt?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDate().toEpochDay() in days } == true },
            life.gym.live.count { it.finishedAt != null && it.epochDay in days },
            spent(days), spent(days.first - 7..days.last - 7),
        )
    }
}

// ---- Alerts ----

sealed interface Alert {
    val at: LocalDateTime
    data class PrayerTime(override val at: LocalDateTime, val prayer: String) : Alert
    data class ItemSoon(override val at: LocalDateTime, val item: PlanItem) : Alert
    data class FocusEnd(override val at: LocalDateTime, val focus: ActiveFocus) : Alert
}

object Alerts {
    const val LEAD_MIN = 10L

    /**
     * Everything due strictly after [after], soonest first. Prayers cover today and tomorrow;
     * tasks have no limit, or one planned for next week would never get its alarm.
     */
    fun upcoming(life: LifeData, after: LocalDateTime, zone: ZoneId = ZoneId.systemDefault()): List<Alert> = buildList {
        for (d in 0L..1L) {
            val date = after.toLocalDate().plusDays(d)
            val times = PrayerTimes.forDay(life, date, zone)
            Prayer.all.filter { it in life.notifyPrayers }.forEach { p ->
                add(Alert.PrayerTime(date.atStartOfDay().plusMinutes(times.getValue(p).toLong()), p))
            }
        }
        if (life.notifyPlan) life.livePlan.filter { !it.done && it.epochDay != null && it.minute != null }.forEach { i ->
            val start = LocalDate.ofEpochDay(i.epochDay!!).atStartOfDay().plusMinutes(i.minute!!.toLong())
            add(Alert.ItemSoon(start.minusMinutes(LEAD_MIN), i))
        }
        life.activeFocus?.let { f ->
            add(Alert.FocusEnd(java.time.Instant.ofEpochMilli(f.startedAt + f.targetMin * 60_000L).atZone(zone).toLocalDateTime(), f))
        }
    }.filter { it.at.isAfter(after) }.sortedBy { it.at }

    /** Alerts that came due in ([from], [to]]; a phone that was off skips anything older than half an hour. */
    fun due(life: LifeData, from: LocalDateTime, to: LocalDateTime, zone: ZoneId = ZoneId.systemDefault()): List<Alert> {
        val start = maxOf(from, to.minusMinutes(30))
        return upcoming(life, start, zone).filter { !it.at.isAfter(to) }
    }
}

// ---------------------------------------------------------------------------
// JSON
// ---------------------------------------------------------------------------

internal object MoreCodec {
    private fun obj(vararg p: Pair<String, Any?>) = JSONObject().also { o -> p.forEach { (k, v) -> o.put(k, v ?: JSONObject.NULL) } }
    private fun <T> List<T>.arr(f: (T) -> Any): JSONArray = JSONArray().also { a -> forEach { a.put(f(it)) } }
    private fun JSONObject.list(k: String): List<JSONObject> =
        optJSONArray(k)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } } ?: emptyList()
    private fun JSONObject.strings(k: String): List<String> =
        optJSONArray(k)?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList()
    private fun JSONObject.str(k: String): String = if (isNull(k)) "" else optString(k)
    private fun JSONObject.strN(k: String): String? = str(k).ifBlank { null }
    private fun JSONObject.longN(k: String): Long? = if (!has(k) || isNull(k)) null else optLong(k)
    private fun JSONObject.id(): String = str("id").ifBlank { newId() }

    fun steps(l: List<Step>) = l.arr { obj("id" to it.id, "text" to it.text, "done" to it.done) }
    fun stepsOf(o: JSONObject) = o.list("steps").map { Step(it.id(), it.str("text"), it.optBoolean("done")) }

    fun encode(l: LifeData, o: JSONObject) {
        o.put("workHours", l.workHours).put("studyGoalMin", l.studyGoalMin).put("notifyPlan", l.notifyPlan)
        o.put("alertsAsked", l.alertsAsked)
        o.put("notifyPrayers", l.notifyPrayers.toList().arr { it })
        o.put("courses", l.courses.arr { c -> obj("id" to c.id, "title" to c.title, "subtitle" to c.subtitle, "role" to c.role,
            "goal" to c.goal, "updatedAt" to c.updatedAt, "deleted" to c.deleted,
            "lessons" to c.lessons.arr { obj("id" to it.id, "title" to it.title, "done" to it.done, "review" to it.review,
                "question" to it.question, "steps" to steps(it.steps)) }) })
        o.put("skills", l.skills.arr { obj("id" to it.id, "name" to it.name, "current" to it.current, "target" to it.target,
            "evidence" to it.evidence, "reviewedDay" to it.reviewedDay, "deleted" to it.deleted) })
        o.put("problems", l.problems.arr { p -> obj("id" to p.id, "title" to p.title, "detail" to p.detail, "itemId" to p.itemId,
            "cause" to p.cause, "fix" to p.fix, "openedDay" to p.openedDay, "closedAt" to p.closedAt, "updatedAt" to p.updatedAt,
            "deleted" to p.deleted, "attempts" to p.attempts.arr { obj("id" to it.id, "text" to it.text, "helped" to it.helped,
                "epochDay" to it.epochDay) }) })
        o.put("notes", l.notes.arr { n -> obj("id" to n.id, "title" to n.title, "summary" to n.summary, "unclear" to n.unclear.arr { it },
            "courseId" to n.courseId, "source" to n.source, "epochDay" to n.epochDay, "chatId" to n.chatId, "updatedAt" to n.updatedAt, "deleted" to n.deleted) })
        o.put("suggestions", l.suggestions.arr { s -> obj("id" to s.id, "kind" to s.kind, "title" to s.title, "text" to s.text,
            "courseId" to s.courseId, "lessonId" to s.lessonId, "skillId" to s.skillId, "review" to s.review, "level" to s.level,
            "epochDay" to s.epochDay, "minute" to s.minute, "durationMin" to s.durationMin, "items" to s.items.arr { it }, "source" to s.source,
            "createdAt" to s.createdAt, "decidedAt" to s.decidedAt, "accepted" to s.accepted, "resultId" to s.resultId) })
        o.put("focus", l.focus.arr { obj("id" to it.id, "epochDay" to it.epochDay, "minutes" to it.minutes, "kind" to it.kind, "refId" to it.refId) })
        l.activeFocus?.let { o.put("activeFocus", obj("kind" to it.kind, "refId" to it.refId, "title" to it.title,
            "startedAt" to it.startedAt, "targetMin" to it.targetMin)) }
        o.put("gym", obj(
            "exercises" to l.gym.exercises.arr { obj("id" to it.id, "name" to it.name, "deleted" to it.deleted) },
            "routines" to l.gym.routines.arr { r -> obj("id" to r.id, "name" to r.name, "deleted" to r.deleted, "exerciseIds" to r.exerciseIds.arr { it }) },
            "workouts" to l.gym.workouts.arr { w -> obj("id" to w.id, "epochDay" to w.epochDay, "routineId" to w.routineId, "name" to w.name,
                "startedAt" to w.startedAt, "finishedAt" to w.finishedAt, "deleted" to w.deleted,
                "sets" to w.sets.arr { obj("e" to it.exerciseId, "r" to it.reps, "g" to it.grams) }) }))
    }

    fun decode(base: LifeData, o: JSONObject): LifeData = base.copy(
        workHours = o.optInt("workHours", 6).coerceIn(1, 16),
        studyGoalMin = o.optInt("studyGoalMin", 360).coerceIn(30, 6000),
        notifyPlan = o.optBoolean("notifyPlan"), alertsAsked = o.optBoolean("alertsAsked"),
        notifyPrayers = o.strings("notifyPrayers").filter { it in Prayer.all }.toSet(),
        courses = o.list("courses").filter { it.str("title").isNotBlank() }.map { c -> Course(c.id(), c.str("title"), c.str("subtitle"),
            c.str("role").takeIf { it in CourseRole.all } ?: CourseRole.TRACK, c.str("goal"),
            c.list("lessons").map { Lesson(it.id(), it.str("title"), it.optBoolean("done"), it.optBoolean("review"), stepsOf(it), it.str("question")) },
            c.optLong("updatedAt"), c.optBoolean("deleted")) },
        skills = o.list("skills").filter { it.str("name").isNotBlank() }.map { Skill(it.id(), it.str("name"),
            it.optInt("current", 1).coerceIn(1, 5), it.optInt("target", 3).coerceIn(1, 5), it.str("evidence"),
            it.optLong("reviewedDay"), it.optBoolean("deleted")) },
        problems = o.list("problems").filter { it.str("title").isNotBlank() }.map { p -> Problem(p.id(), p.str("title"), p.str("detail"),
            p.strN("itemId"), p.list("attempts").map { Attempt(it.id(), it.str("text"), it.optBoolean("helped"), it.optLong("epochDay")) },
            p.str("cause"), p.str("fix"), p.optLong("openedDay"), p.longN("closedAt"), p.optLong("updatedAt"), p.optBoolean("deleted")) },
        notes = o.list("notes").filter { it.str("title").isNotBlank() }.map { StudyNote(it.id(), it.str("title"), it.str("summary"), it.strings("unclear"),
            it.strN("courseId"), it.str("source").takeIf { s -> s in NoteSource.all } ?: NoteSource.SHARED, it.optLong("epochDay"), it.strN("chatId"),
            it.optLong("updatedAt"), it.optBoolean("deleted")) },
        suggestions = o.list("suggestions").filter { it.str("kind") in SuggestionKind.all && it.str("title").isNotBlank() }.map { StudySuggestion(it.id(), it.str("kind"),
            it.str("title"), it.str("text"), it.strN("courseId"), it.strN("lessonId"), it.strN("skillId"), it.optBoolean("review"), it.optInt("level"),
            it.longN("epochDay"), it.longN("minute")?.toInt()?.coerceIn(0, 1439), it.longN("durationMin")?.toInt(), it.strings("items"),
            it.str("source").takeIf { s -> s in NoteSource.all } ?: NoteSource.CLAUDE_APP, it.optLong("createdAt"), it.longN("decidedAt"),
            it.optBoolean("accepted"), it.strN("resultId")) },
        focus = o.list("focus").map { FocusLog(it.id(), it.optLong("epochDay"), it.optInt("minutes").coerceAtLeast(0), it.str("kind"), it.strN("refId")) },
        activeFocus = o.optJSONObject("activeFocus")?.let { ActiveFocus(it.str("kind"), it.strN("refId"), it.str("title"),
            it.optLong("startedAt"), it.optInt("targetMin", 25).coerceIn(1, 600)) },
        gym = o.optJSONObject("gym")?.let { g -> GymData(
            g.list("exercises").map { Exercise(it.id(), it.str("name"), it.optBoolean("deleted")) },
            g.list("routines").map { Routine(it.id(), it.str("name"), it.strings("exerciseIds"), it.optBoolean("deleted")) },
            g.list("workouts").map { w -> Workout(w.id(), w.optLong("epochDay"), w.strN("routineId"), w.str("name"),
                w.list("sets").map { SetEntry(it.str("e"), it.optInt("r"), it.optInt("g")) }, w.optLong("startedAt"),
                w.longN("finishedAt"), w.optBoolean("deleted")) }) } ?: GymData(),
    )
}
