package com.pocketledger

import com.pocketledger.data.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class LifeMoreTest {
    private val cairo = ZoneId.of("Africa/Cairo")
    private val sunday = LocalDate.of(2026, 12, 27)
    private val day = sunday.toEpochDay()
    private val now = sunday.atTime(13, 32)
    private fun q(s: String) = QuickSentence.parse(s, now, LifeData(), cairo)
    private fun task(s: String) = (q(s).parts.single() as QuickPart.Task).item

    // ---- One sentence ----
    @Test fun mixedArabicSentence() {
        val r = q("دفعت ١٢٠ في الغدا، وفكرني أراجع الـ PR بكرة الساعة ١٠، وذاكرت ساعة")
        assertEquals("دفعت 120 في الغدا", r.moneyText)
        val t = (r.parts[0] as QuickPart.Task).item
        assertEquals("أراجع الـ PR", t.title); assertEquals(day + 1, t.epochDay); assertEquals(600, t.minute)
        assertEquals(QuickPart.Studied(60, day), r.parts[1])
    }
    @Test fun mixedEnglishSentence() {
        val r = q("paid 85 for coffee and remind me to review the PR tomorrow at 10:30 and studied 45 minutes")
        assertEquals("paid 85 for coffee", r.moneyText)
        val t = (r.parts[0] as QuickPart.Task).item
        assertEquals("Review the PR", t.title); assertEquals(630, t.minute); assertEquals(day + 1, t.epochDay)
        assertEquals(QuickPart.Studied(45, day), r.parts[1])
    }
    @Test fun moneyStaysWhole() {
        assertEquals("coffee 85 and taxi 120", q("coffee 85 and taxi 120").moneyText)
        assertEquals("حولت 2000 من الأهلي لتلدا", q("حولت ٢٠٠٠ من الأهلي لتلدا").moneyText)
        assertTrue(q("اشتريت كورس ب ٥٠٠").parts.isEmpty())
        assertEquals("قهوة 85 و مواصلات 120", q("قهوة ٨٥ و مواصلات ١٢٠").moneyText)
    }
    @Test fun clockTimes() {
        assertEquals(15 * 60, task("اجتماع الساعة 3").minute)
        assertEquals(20 * 60 + 30, task("فكرني أكلم أحمد الساعة 8 ونص بالليل").minute)
        assertEquals("أكلم أحمد", task("فكرني أكلم أحمد الساعة 8 ونص بالليل").title)
        assertEquals(10 * 60 + 45, task("meeting tomorrow at 10:45 am").minute)
        assertEquals(9 * 60 + 45, task("اجتماع بكرة الساعة 10 إلا ربع الصبح").minute)
        assertEquals(20 * 60, task("study session 8pm").minute)
    }
    @Test fun pastTimeMeansTomorrow() {
        assertEquals(day + 1, task("فكرني أبعت الإيميل الساعة 9").epochDay)
        assertEquals(day, task("فكرني أبعت الإيميل الساعة 5").epochDay)
    }
    @Test fun afterPrayerAndWeekday() {
        val t = task("هذاكر ساعتين بعد العشاء")
        assertEquals(PlanKind.STUDY, t.kind); assertEquals(120, t.durationMin)
        assertEquals(PrayerTimes.forDay(LifeData(), sunday, cairo).getValue(Prayer.ISHA) + 15, t.minute)
        assertEquals(sunday.plusDays(4).toEpochDay(), task("اجتماع يوم الخميس الساعة 11").epochDay)
        assertEquals(day + 7, task("meeting on Sunday at 11").epochDay)
    }
    @Test fun worshipParts() {
        assertEquals(QuickPart.Wird(5), q("قريت ٥ صفحات").parts.single())
        assertEquals(QuickPart.Wird(2), q("قريت صفحتين").parts.single())
        assertEquals(QuickPart.Prayed(Prayer.ASR, PrayerStatus.JAMAA), q("صليت العصر جماعة").parts.single())
        assertEquals(QuickPart.Prayed(Prayer.FAJR, PrayerStatus.ON_TIME), q("prayed fajr").parts.single())
        assertEquals(2, q("صليت الظهر وقريت ٣ صفحات").parts.size)
    }
    @Test fun neverCrashesOnOddInput() {
        listOf("", " ", "،،،", "و", "الساعة", "الساعة 99", "at 25", "remind me", "فكرني", "5", "ساعة", "قريت 99999999999 صفحة", "((", "a\\b [x")
            .forEach { q(it) }
    }

    // ---- Repeating items ----
    @Test fun repeatingItemsRollForward() {
        val std = PlanItem(id = "a", title = "Stand-up", epochDay = day + 4, minute = 600, repeat = Repeat.WORKDAYS, steps = listOf(Step(text = "s", done = true)))
        val l = LifeData(plan = listOf(std)).withItemDone("a", true, sunday)
        val next = l.livePlan.single { !it.done }
        assertEquals("Thursday to Sunday", day + 7, next.epochDay); assertEquals(600, next.minute); assertFalse(next.steps.single().done)
        assertEquals("marking done twice adds one", 2, l.withItemDone("a", true, sunday).plan.size)
        assertEquals("undo removes the next one", 1, l.withItemDone("a", false, sunday).plan.size)
        // Missed for two weeks: the next one is not in the past.
        assertEquals(sunday, Repeat.next(Repeat.WEEKLY, sunday.minusDays(21), sunday))
        assertEquals(sunday.plusDays(1), Repeat.next(Repeat.DAILY, sunday, sunday)); assertNull(Repeat.next("", sunday, sunday))
    }

    // ---- Work week ----
    private fun work(id: String, d: Long, min: Int, at: Int? = null) =
        PlanItem(id = id, title = id, epochDay = d, durationMin = min, minute = at)
    @Test fun weekRunsSundayToThursday() {
        assertEquals(sunday, WorkWeek.days(sunday).first()); assertEquals(5, WorkWeek.days(sunday).size)
        assertEquals(sunday, WorkWeek.days(sunday.plusDays(4)).first())
        assertEquals(sunday.plusDays(7), WorkWeek.days(sunday.plusDays(5)).first()) // Friday
        assertEquals(sunday, WorkWeek.days(sunday.minusDays(1)).first()) // Saturday
    }
    @Test fun suggestsMovingAFlexibleTask() {
        val life = LifeData().withItem(work("fixed", day + 2, 240, at = 600)).withItem(work("big", day + 2, 120))
            .withItem(work("small", day + 2, 60)).withItem(work("busy", day + 3, 330)).withItem(work("light", day + 4, 60))
        val m = WorkWeek.suggestMove(WorkWeek.load(life, sunday), sunday)!!
        assertEquals("big", m.item.id); assertEquals(sunday.plusDays(4), m.to)
        val after = life.withItem(m.item.copy(epochDay = m.to.toEpochDay()))
        assertNull(WorkWeek.suggestMove(WorkWeek.load(after, sunday), sunday))
    }
    @Test fun noMoveWhenNothingFitsOrNothingIsOver() {
        assertNull(WorkWeek.suggestMove(WorkWeek.load(LifeData().withItem(work("a", day, 60)), sunday), sunday))
        assertNull(WorkWeek.suggestMove(WorkWeek.load(LifeData().withItem(work("a", day + 4, 500)), sunday), sunday))
    }

    // ---- Focus ----
    @Test fun focusTimerLogsRealTimeCappedAtTarget() {
        val f = ActiveFocus(PlanKind.STUDY, "c", "x", startedAt = 0, targetMin = 25)
        val l = LifeData(activeFocus = f)
        assertEquals(10, l.finishFocus(10 * 60_000L, day).focus.single().minutes)
        assertEquals(25, l.finishFocus(9 * 3_600_000L, day).focus.single().minutes)
        val tooShort = l.finishFocus(30_000, day)
        assertTrue(tooShort.focus.isEmpty()); assertNull(tooShort.activeFocus)
        assertEquals(0L, f.leftSec(99_999_999)); assertEquals(0L, f.elapsedSec(-5000)) // clock moved back
    }

    // ---- Alerts ----
    @Test fun alertsCoverPrayersTasksAndFocus() {
        val life = LifeData(notifyPrayers = setOf(Prayer.ASR, Prayer.FAJR), notifyPlan = true)
            .withItem(PlanItem(id = "m", title = "Meet", epochDay = day, minute = 930))
            .withItem(PlanItem(id = "d", title = "Done", epochDay = day, minute = 940, doneAt = 1))
            .withItem(PlanItem(id = "n", title = "No time", epochDay = day))
        val a = Alerts.upcoming(life, now, cairo)
        assertEquals(listOf(Prayer.ASR, "m", Prayer.FAJR, Prayer.ASR), a.map { when (it) {
            is Alert.PrayerTime -> it.prayer; is Alert.ItemSoon -> it.item.id; is Alert.FocusEnd -> "f" } })
        assertEquals(sunday.atTime(15, 20), a[1].at)
        assertTrue(Alerts.upcoming(LifeData(), now, cairo).isEmpty())
    }
    @Test fun farAwayTaskStillGetsAnAlarm() {
        val life = LifeData(notifyPlan = true).withItem(PlanItem(title = "Exam", epochDay = day + 9, minute = 540))
        assertEquals(sunday.plusDays(9).atTime(8, 50), Alerts.upcoming(life, now, cairo).single().at)
    }
    @Test fun dueSkipsOldAlertsAfterThePhoneWasOff() {
        val life = LifeData(notifyPrayers = Prayer.all.toSet())
        val asr = PrayerTimes.forDay(life, sunday, cairo).getValue(Prayer.ASR)
        val at = sunday.atStartOfDay().plusMinutes(asr.toLong())
        assertEquals(1, Alerts.due(life, at.minusSeconds(1), at, cairo).size)
        assertEquals(0, Alerts.due(life, at, at, cairo).size) // not twice
        assertEquals(0, Alerts.due(life, sunday.atTime(1, 0), sunday.atTime(20, 0), cairo).size)
    }

    // ---- Gym ----
    @Test fun recordsAndLastSets() {
        val (g1, bench) = GymData().withExerciseNamed("Bench press")
        assertEquals(bench, g1.withExerciseNamed(" bench PRESS ").second)
        val w1 = Workout(id = "1", epochDay = day - 3, sets = listOf(SetEntry(bench, 8, 60_000), SetEntry(bench, 6, 62_500)), startedAt = 1, finishedAt = 2)
        val w2 = Workout(id = "2", epochDay = day, sets = listOf(SetEntry(bench, 7, 62_500)), startedAt = 3)
        val g = g1.withWorkout(w1).withWorkout(w2)
        assertEquals("2", g.active!!.id); assertEquals(w1.sets, g.lastSets(bench))
        assertTrue(g.isRecord(w2, w2.sets[0])); assertFalse(g.isRecord(w2, SetEntry(bench, 6, 62_500)))
        assertFalse("first time is not a record", GymData().withWorkout(w2).isRecord(w2, w2.sets[0]))
        assertEquals(480_000L + 375_000L, w1.volumeGrams)
    }
    @Test fun kilograms() {
        assertEquals("62.5", Kg.format(62_500, "en")); assertEquals("٦٢٫٥", Kg.format(62_500, "ar")); assertEquals("60", Kg.format(60_000, "en"))
        assertEquals(62_500, Kg.parse("٦٢٫٥")); assertEquals(62_500, Kg.parse("62,5")); assertEquals(0, Kg.parse("")); assertNull(Kg.parse("abc")); assertNull(Kg.parse("-5"))
    }

    // ---- Problems, review, storage ----
    @Test fun problemSearchIgnoresSpelling() {
        val p = Problem(title = "أرقام التقييم مش ثابتة", attempts = listOf(Attempt(text = "Set temperature to 0")))
        assertTrue(p.matches("ارقام ثابته")); assertTrue(p.matches("TEMPERATURE")); assertFalse(p.matches("قاعدة بيانات"))
    }
    @Test fun weeklyReviewAddsUp() {
        val ms = sunday.atTime(12, 0).atZone(cairo).toInstant().toEpochMilli()
        val life = LifeData(focus = listOf(FocusLog(epochDay = day, minutes = 50, kind = PlanKind.STUDY), FocusLog(epochDay = day - 7, minutes = 99, kind = PlanKind.STUDY)))
            .withPrayer(day, Prayer.FAJR, PrayerStatus.JAMAA).withPrayer(day - 6, Prayer.ASR, PrayerStatus.LATE).withPrayer(day - 7, Prayer.ASR, PrayerStatus.JAMAA)
            .withWird(day - 1, 4).withItem(PlanItem(title = "x", epochDay = day - 20, doneAt = ms))
        fun tx(d: Long, c: Long) = Transaction(amountCents = c, dateEpochDay = d)
        val r = Review.of(AppData(life = life, transactions = listOf(tx(day, 100), tx(day - 6, 50), tx(day - 7, 30), tx(day + 1, 999))), sunday, cairo)
        assertEquals(2, r.prayersLogged); assertEquals(1, r.inGroup); assertEquals(4, r.wirdPages); assertEquals(50, r.studyMin)
        assertEquals(1, r.tasksDone); assertEquals(150, r.spentCents); assertEquals(30, r.spentBeforeCents)
    }
    @Test fun everythingRoundTrips() {
        val (gym, ex) = GymData().withExerciseNamed("Squat")
        val life = LifeData(workHours = 7, studyGoalMin = 420, notifyPrayers = setOf(Prayer.FAJR), notifyPlan = true, alertsAsked = true,
            activeFocus = ActiveFocus(PlanKind.WORK, "i", "t", 123, 50), focus = listOf(FocusLog(epochDay = day, minutes = 5, kind = "work", refId = "i")),
            gym = gym.withRoutine(Routine(name = "Legs", exerciseIds = listOf(ex))).withWorkout(Workout(epochDay = day, name = "Legs", sets = listOf(SetEntry(ex, 5, 100_000)), finishedAt = 9)))
            .withCourse(Course(title = "كورس", goal = "g", lessons = listOf(Lesson(title = "1", done = true, review = true, steps = listOf(Step(text = "s", done = true)), question = "؟"))))
            .withSkill(Skill(name = "RAG", current = 2, target = 4, evidence = "project")).withProblem(Problem(title = "p", itemId = "i", attempts = listOf(Attempt(text = "a", helped = true, epochDay = day)), closedAt = 5, cause = "c", fix = "f"))
            .withItem(PlanItem(title = "t", steps = listOf(Step(text = "s")), note = "n", ticket = "DEMO-1", waitingOn = "IT", courseId = "c", repeat = Repeat.DAILY, fromId = "z"))
        assertEquals(life, LifeCodec.decode(JSONObject(LifeCodec.encode(life).toString())))
        assertEquals(LifeData(), LifeCodec.decode(JSONObject("{}")))
        // Wrong types in a hand-edited backup must not throw.
        LifeCodec.decode(JSONObject("""{"courses":"x","gym":[1],"plan":[1,null,{"title":"ok","minute":"zz"}],"notifyPrayers":{"a":1},"activeFocus":3}"""))
    }
}
