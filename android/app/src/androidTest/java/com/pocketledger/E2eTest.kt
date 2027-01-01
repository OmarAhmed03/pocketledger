package com.pocketledger

import android.app.NotificationManager
import android.content.Context
import android.os.ParcelFileDescriptor
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pocketledger.data.*
import com.pocketledger.notify.AlarmCenter
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalDateTime

/** Real taps through the installed app on an emulator, checked against what ends up stored. */
@RunWith(AndroidJUnit4::class)
class E2eTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context = ins.targetContext
    private val repo get() = Repository.get(ctx)
    private val life get() = repo.data.value.life
    private val hub get() = AiHub.get(ctx)
    private val today = LocalDate.now()
    private val day = today.toEpochDay()

    private fun shell(cmd: String): String = ParcelFileDescriptor.AutoCloseInputStream(
        ins.uiAutomation.executeShellCommand(cmd)).bufferedReader().use { it.readText() }

    @Before fun clean() {
        shell("pm grant ${ctx.packageName} android.permission.POST_NOTIFICATIONS")
        reset("en")
    }
    @After fun restoreFont() { shell("settings put system font_scale 1.0") }

    private fun reset(lang: String, theme: String = "light") {
        repo.wipeAll(); hub.readyForTest()
        Runtime.getRuntime().run { gc(); android.util.Log.i("E2E", "memory in use ${(totalMemory() - freeMemory()) / 1_048_576} of ${maxMemory() / 1_048_576} MB") }
        repo.updateSettings(Settings(language = lang, theme = theme, onboarded = true))
        repo.updateLife { it.copy(alertsAsked = true) }
        rule.waitForIdle()
    }

    private fun tap(text: String) { rule.onAllNodes(hasText(text) and hasClickAction()).onFirst().performClick(); rule.waitForIdle() }
    private fun tapIcon(desc: String) { rule.onAllNodes(hasContentDescription(desc)).onFirst().performClick(); rule.waitForIdle() }
    /** Bring something in the visible list on screen first. */
    private fun scrollTo(m: SemanticsMatcher) { rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(m); rule.waitForIdle() }
    private fun type(label: String, text: String) { rule.onNode(hasSetTextAction() and hasText(label)).performTextReplacement(text); rule.waitForIdle() }
    private fun shows(text: String) = assertTrue("\"$text\" is not on screen",
        rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty())
    private fun section(name: String) { tap("Sections"); scrollTo(hasText(name)); tap(name) }

    @Test fun addTaskFinishItAndUndoDelete() {
        tapIcon("Add"); tap("Task")
        type("What is it?", "Write the report"); tap("Save")
        scrollTo(hasText("Write the report")); shows("Write the report")
        tapIcon("Done: Write the report")
        assertTrue(life.livePlan.single().done)
        tap("Write the report"); tapIcon("Edit task")
        rule.onNode(hasText("Delete") and hasClickAction()).performScrollTo().performClick()
        rule.waitForIdle(); assertTrue(life.livePlan.isEmpty())
        tap("Undo"); assertEquals("Write the report", life.livePlan.single().title)
    }

    @Test fun oneSentenceBecomesSeveralThings() {
        tapIcon("Add")
        type("Type it like you say it", "remind me to call Ali tomorrow at 10, studied 45 minutes, read 3 pages")
        shows("Call Ali"); rule.onNode(hasText("Save") and hasClickAction()).performScrollTo().performClick(); rule.waitForIdle()
        val t = life.livePlan.single()
        assertEquals("Call Ali", t.title); assertEquals(day + 1, t.epochDay); assertEquals(600, t.minute)
        assertEquals(45, life.focusMinutes(PlanKind.STUDY, day..day)); assertEquals(3, life.day(day).wirdPages)
    }

    @Test fun sentenceWithMoneyGoesThroughTheMoneyPreview() {
        tapIcon("Add"); type("Type it like you say it", "paid 85 for coffee and remind me to call Ali tomorrow at 10")
        rule.onNode(hasText("Next") and hasClickAction()).performScrollTo().performClick(); rule.waitForIdle()
        assertEquals("Call Ali", life.livePlan.single().title)
        assertTrue("nothing is saved before the preview is confirmed", repo.data.value.transactions.isEmpty())
        shows("coffee")
    }

    @Test fun logYesterdaysPrayerThenClearIt() {
        tap("Worship")
        val yesterday = today.minusDays(1)
        val label = com.pocketledger.ui.longDate(yesterday, "en")
        scrollTo(hasContentDescription(label, substring = true))
        rule.onNode(hasContentDescription(label, substring = true)).performClick(); rule.waitForIdle()
        scrollTo(hasText("Fajr")); tap("Fajr"); rule.onNode(hasTextExactly("On time") and hasClickAction()).performClick(); rule.waitForIdle()
        assertEquals(PrayerStatus.ON_TIME, life.day(day - 1).prayers[Prayer.FAJR])
        tap("Fajr"); rule.onNode(hasTextExactly("On time") and hasClickAction()).performClick(); rule.waitForIdle()
        assertNull(life.day(day - 1).prayers[Prayer.FAJR])
    }

    @Test fun quranPagesAndPosition() {
        tap("Worship"); scrollTo(hasText("Quran wird")); tap("Quran wird")
        repeat(3) { tap("Read a page") }; tapIcon("One page less")
        assertEquals(2, life.day(day).wirdPages); assertEquals(3, life.nextPage)
        tap("Change"); type("Next page to read (1 to 604)", "212"); tap("Save")
        assertEquals(212, life.nextPage); assertEquals(2, life.day(day).wirdPages); shows("Yunus")
    }

    @Test fun tasbeehStopsAtOneHundred() {
        tap("Worship"); scrollTo(hasText("Tasbeeh after prayer")); tap("Tasbeeh after prayer")
        repeat(105) { rule.onNodeWithContentDescription("Count").performClick() }
        shows("Done. May Allah accept it.")
    }

    @Test fun courseLecturesAndReview() {
        section("Study"); tapIcon("New course")
        type("Name", "Agents"); type("How many lectures? (optional)", "3"); tap("Save")
        tapIcon("Done: Lecture 1"); tap("Lecture 2")
        rule.onNode(hasText("Needs review") and hasClickAction()).performScrollTo().performClick(); rule.waitForIdle()
        val c = life.liveCourses.single()
        assertEquals(3, c.lessons.size); assertEquals(1, c.doneCount); assertTrue(c.lessons[1].review); assertEquals("Lecture 2", c.nextLesson!!.title)
    }

    @Test fun problemFromAttemptToSearchableFix() {
        section("Work"); tap("Problems"); tapIcon("New problem")
        type("What's wrong?", "Eval scores drift"); tap("Save")
        type("I tried…", "Fixed the seed"); tap("Add")
        assertEquals("Fixed the seed", life.liveProblems.single().attempts.single().text)
        scrollTo(hasText("Solved it")); tap("Solved it"); type("Fix", "Average five runs"); tap("Save")
        assertFalse(life.liveProblems.single().open)
        tapIcon("Back"); type("Search problems and fixes", "average RUNS"); shows("Eval scores drift")
        type("Search problems and fixes", "zzz"); shows("Nothing matches")
    }

    @Test fun workoutWithARecord() {
        repo.updateLife { l -> val (g, id) = GymData().withExerciseNamed("Squat")
            l.copy(gym = g.withRoutine(Routine(name = "Legs", exerciseIds = listOf(id))).withWorkout(
                Workout(epochDay = day - 3, name = "Legs", sets = listOf(SetEntry(id, 5, 100_000)), startedAt = 1, finishedAt = 2))) }
        section("Gym"); tap("Start")
        type("kg", "102.5"); type("Reps", "5"); tap("Add set"); shows("Record")
        scrollTo(hasText("Finish workout")); tap("Finish workout")
        assertEquals(102_500, life.gym.live.maxByOrNull { it.startedAt }!!.sets.single().grams); assertNull(life.gym.active)
    }

    @Test fun focusTimerRunsAndSurvivesRecreation() {
        section("Study"); tap("Start 25 min"); assertNotNull(life.activeFocus)
        rule.activityRule.scenario.recreate(); rule.waitForIdle()
        tap("Today"); shows("Finish"); tap("Finish"); assertNull(life.activeFocus)
    }

    @Test fun oldMoneyFlowStillWorks() {
        tap("Money"); tapIcon("Add"); rule.waitForIdle()
        shows("Expense")
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle()
        listOf("Activity", "Reports", "More").forEach { tap(it) }
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle()
        tap("Today"); shows("Your day")
    }

    @Test fun smsImportExplainsItIsNotInTheTestVersion() {
        tap("Money"); tap("Activity"); tapIcon("Import from SMS")
        shows("This test version can't read SMS. Importing bank messages works in the full app.")
        rule.onAllNodes(hasText("Scan messages")).assertCountEquals(0)
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle()
        shows("Activity")
    }

    @Test fun everythingIsOnDiskAfterLeaving() {
        repo.updateLife { it.withPrayer(day, Prayer.FAJR, PrayerStatus.JAMAA).withItem(PlanItem(title = "ملف", epochDay = day)) }
        repo.flush()
        val stored = SafeStore(ctx.filesDir, "pocketledger-v2.json").peek { JsonCodec.decode(JSONObject(it)) }
        assertEquals(repo.data.value, stored)
        // A money-only backup from an older version keeps the rest.
        val old = JsonCodec.encode(AppData(accounts = Presets.accounts(), categories = Presets.categories())).also { it.remove("life") }
        assertTrue(repo.importJson(old.toString())); assertEquals(1, life.livePlan.size)
        assertFalse(repo.importJson("{ broken"))
    }

    @Test fun alertsArriveOnceAndLogFromTheNotification() {
        val nm = ctx.getSystemService(NotificationManager::class.java); nm.cancelAll()
        val start = LocalDateTime.now().plusMinutes(9)
        repo.updateLife { it.copy(notifyPlan = true).withItem(PlanItem(id = "soon", title = "Stand-up", epochDay = start.toLocalDate().toEpochDay(), minute = start.hour * 60 + start.minute)) }
        repo.flush(); AlarmCenter.sync(ctx)
        // Pretend the last look was a few minutes ago.
        ctx.getSharedPreferences("alarms", Context.MODE_PRIVATE).edit().putLong("last_checked", System.currentTimeMillis() - 5 * 60_000).commit()
        AlarmCenter.sync(ctx)
        fun titles() = nm.activeNotifications.map { it.notification.extras.getString("android.title") }
        rule.waitUntil(5000) { "Stand-up" in titles() }
        nm.cancelAll(); Thread.sleep(500); AlarmCenter.sync(ctx); Thread.sleep(500)
        assertFalse("shown twice", "Stand-up" in titles())
        AlarmCenter.logIntent(ctx, Prayer.ASR, today, PrayerStatus.JAMAA).send()
        rule.waitUntil(5000) { life.day(day).prayers[Prayer.ASR] == PrayerStatus.JAMAA }
        repo.updateLife { it.copy(notifyPrayers = Prayer.all.toSet()) }; repo.flush()
        assertTrue("no alarm set", shell("dumpsys alarm").contains("AlarmReceiver"))
    }

    @Test fun todayWidgetInflates() {
        ins.runOnMainSync {
            val v = RemoteViews(ctx.packageName, R.layout.widget_today)
            v.setTextViewText(R.id.tPrayer, "Asr"); v.setChronometerCountDown(R.id.tLeft, true); v.setChronometer(R.id.tLeft, 0, null, true)
            assertNotNull(v.apply(ctx, FrameLayout(ctx)))
        }
    }

    @Test fun fiveYearsOfDataStaysFast() {
        var l = LifeData()
        val days = (0L until 1825L).map { d -> DayLog(day - d, Prayer.all.associateWith { PrayerStatus.ON_TIME }, 5, Adhkar.all.toSet()) }
        l = l.copy(days = days.reversed(), quranTotal = 9000, plan = (0 until 4000).map { PlanItem(title = "Task $it", epochDay = day - it / 3, doneAt = 1) })
        val txs = (0 until 9000).map { Transaction(amountCents = 100L + it, dateEpochDay = day - it / 5, merchant = "Shop ${it % 40}") }
        val file = JsonCodec.encode(repo.data.value.copy(life = l, transactions = txs)).toString()
        val t0 = System.nanoTime(); assertTrue(repo.importJson(file)); val load = (System.nanoTime() - t0) / 1_000_000
        rule.waitForIdle(); repo.flush()
        val taps = (0 until 20).map { i -> val s = System.nanoTime(); repo.updateLife { it.withWird(day, if (i % 2 == 0) 1 else -1) }; (System.nanoTime() - s) / 1_000_000.0 }.sorted()
        val s1 = System.nanoTime(); repo.flush(); val save = (System.nanoTime() - s1) / 1_000_000
        val report = "file ${file.length / 1024} KB, load $load ms, tap median ${"%.2f".format(taps[10])} ms, worst ${"%.2f".format(taps[19])} ms, save $save ms"
        android.util.Log.i("E2E", report)
        assertTrue(report, load < 4000 && taps[10] < 8 && save < 4000)
        tap("Worship"); tap("Today"); shows("Your day")
    }

    @Test fun repeatingTaskComesBackTomorrow() {
        tapIcon("Add"); tap("Task"); type("What is it?", "Read the logs")
        rule.onNode(hasText("Every day") and hasClickAction()).performScrollTo().performClick(); tap("Save")
        scrollTo(hasText("Read the logs")); tapIcon("Done: Read the logs")
        assertEquals(listOf(day, day + 1), life.livePlan.map { it.epochDay }.sortedBy { it })
    }

    // ---- Every screen, both languages, normal and large text ----

    /** Claude, as far as the app can tell: a chat reply, a summary or a plan, by what was asked. */
    private fun fakeClaude(asked: MutableList<String>) {
        hub.readyForTest(ChatProvider.CLAUDE)
        hub.transport = ChatTransport { r, _, on ->
            asked += r.body
            val text = when {
                "Summarise this study chat" in r.body -> """{"title":"Gradient descent","summary":"Big steps overshoot","unclear":["Picking the rate"],"course_id":null}"""
                "Plan the next seven days" in r.body -> """{"sessions":[{"title":"Practise the rate","date":"${today.plusDays(1)}","time":"20:00","minutes":40,"course_id":null,"why":"One example so far"}]}"""
                else -> "Because the step **overshoots**."
            }
            on(JSONObject().put("type", "content_block_delta").put("delta", JSONObject().put("type", "text_delta").put("text", text)).toString())
            on("""{"type":"message_stop"}""")
        }
    }

    @Test fun studyChatFillsTheFileAndThePlan() {
        val asked = mutableListOf<String>(); fakeClaude(asked)
        section("Study"); tap("Study with Claude")
        rule.onNode(hasSetTextAction()).performTextReplacement("Why does a big rate diverge?"); rule.waitForIdle(); tapIcon("Send")
        rule.waitUntil(10_000) { rule.onAllNodes(hasText("Because the step overshoots.")).fetchSemanticsNodes().isNotEmpty() }
        tapIcon("Back")
        rule.waitUntil(10_000) { life.liveNotes.any { it.title == "Gradient descent" } }
        scrollTo(hasText("Study file")); tap("Study file"); scrollTo(hasText("Big steps overshoot", substring = true)); shows("Picking the rate"); tapIcon("Back")
        scrollTo(hasText("AI plan")); tap("AI plan"); tap("Make a plan for the week")
        rule.waitUntil(10_000) { life.waitingSuggestions.isNotEmpty() }
        assertTrue("the plan reads the study file", "Picking the rate" in asked.last())
        assertTrue("nothing is planned before it is accepted", life.livePlan.isEmpty())
        rule.waitForIdle(); scrollTo(hasText("Add it")); tap("Add it")
        assertEquals("Practise the rate", life.livePlan.single().title); assertEquals(1200, life.livePlan.single().minute)
        scrollTo(hasText("Take it back")); tap("Take it back"); assertTrue(life.livePlan.isEmpty())
    }

    @Test fun ordinaryChatStaysOutOfTheStudyFile() {
        val asked = mutableListOf<String>(); fakeClaude(asked)
        section("Chat"); tap("Claude")
        rule.onNode(hasSetTextAction()).performTextReplacement("Dinner ideas?"); rule.waitForIdle(); tapIcon("Send")
        rule.waitUntil(10_000) { hub.chats.value.single().messages.size == 2 }
        tapIcon("Back"); shows("Dinner ideas?"); Thread.sleep(500)
        assertEquals(1, asked.size); assertTrue(life.liveNotes.isEmpty())
    }

    @Test fun aSavedKeyIsEncryptedAndCanBeRemoved() {
        section("Chat"); tapIcon("Links and keys"); tap("ChatGPT")
        type("Paste the key", "sk-test-0123456789abcdefWXYZ"); tap("Save")
        assertTrue(ChatProvider.CHATGPT in hub.ready.value); assertEquals("sk-t••••••WXYZ", hub.maskedKey(ChatProvider.CHATGPT))
        val stored = ctx.getSharedPreferences("pocketledger_ai_keys", Context.MODE_PRIVATE).all.values.joinToString()
        assertFalse("0123456789" in stored); assertFalse("adding a chat key must not change Money", AiKeys(ctx).hasAny())
        tap("ChatGPT"); tap("Delete"); assertNull(hub.maskedKey(ChatProvider.CHATGPT))
    }

    @Test fun sharedSummaryGoesToTheStudyFile() {
        val activity = rule.activity; val first = activity.intent
        rule.activityRule.scenario.onActivity { it.startActivity(android.content.Intent(android.content.Intent.ACTION_SEND).setClass(it, MainActivity::class.java)
            .setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, "Confidence intervals\nWhat 95% means")) }
        rule.waitUntil(10_000) { rule.onAllNodes(hasText("In the study file")).fetchSemanticsNodes().isNotEmpty() }
        // The test rule recognises its activity by this intent when it closes it.
        ins.runOnMainSync { activity.intent = first }
        tap("Save"); val n = life.liveNotes.single()
        assertEquals(listOf("Confidence intervals", "What 95% means", NoteSource.SHARED), listOf(n.title, n.summary, n.source))
    }

    private fun seed(ar: Boolean) = repo.updateLife { l ->
        val (g, id) = GymData().withExerciseNamed(if (ar) "بنش بالبار المائل" else "Incline barbell bench press")
        var x = l.withNextPage(212).withWird(day, 3).withAdhkar(day, Adhkar.MORNING, true).withFasting(day + 1, true)
        for (d in 0L..6L) Prayer.all.forEachIndexed { i, p -> x = x.withPrayer(day - d, p, PrayerStatus.all[(i + d.toInt()) % 4]) }
        x.withItem(PlanItem(id = "w", title = if (ar) "راجع نتايج التقييم قبل اجتماع الفريق" else "Review the evaluation results before the team meeting", epochDay = day, minute = 780, durationMin = 120, ticket = "DEMO-128", steps = listOf(Step(text = "one", done = true), Step(text = "two"))))
            .withItem(PlanItem(id = "l", title = if (ar) "مهمة قديمة" else "Old task", epochDay = day - 2, durationMin = 400))
            .withItem(PlanItem(id = "q", title = if (ar) "صلاحية السيرفر" else "Server access", epochDay = day, waitingOn = "IT"))
            .withItem(PlanItem(id = "s", title = if (ar) "المحاضرة الخامسة" else "Lecture 5", kind = PlanKind.STUDY, epochDay = day, minute = 1200, durationMin = 50))
            .withCourse(Course(id = "c", title = "CMU 11-768", subtitle = "AI Agents", goal = if (ar) "أنظمة أحسن" else "Better systems", lessons = (1..4).map { Lesson(id = "$it", title = if (ar) "المحاضرة $it" else "Lecture $it", done = it < 3, review = it == 2) }))
            .withSkill(Skill(name = if (ar) "أساسيات هندسة البرمجيات" else "Software engineering fundamentals", current = 2, target = 4, evidence = "PocketLedger"))
            .withNote(StudyNote(title = if (ar) "الانحدار التدريجي" else "Gradient descent", summary = if (ar) "ليه الخطوة الكبيرة بتخلي الخطأ يعلى" else "Why a big step makes the error grow",
                unclear = listOf(if (ar) "اختيار الـ learning rate" else "Picking the learning rate"), courseId = "c", epochDay = day))
            .withSuggestions(listOf("s1", "s2").map { StudySuggestion(id = it, kind = SuggestionKind.SESSION, title = if (ar) "تمرين على الـ learning rate $it" else "Practise the learning rate $it",
                text = if (ar) "لسه ما حلتش غير مثال واحد" else "You have solved one example so far", epochDay = day + 1, minute = 1200, durationMin = 50, courseId = "c") }).withDecision("s2", false, today)
            .withProblem(Problem(id = "p", title = if (ar) "أرقام التقييم مش ثابتة" else "Evaluation scores are unstable", attempts = listOf(Attempt(text = "temperature 0"))))
            .copy(gym = g.withRoutine(Routine(name = if (ar) "يوم الصدر" else "Push day", exerciseIds = listOf(id))).withWorkout(Workout(epochDay = day - 2, name = "Push", sets = listOf(SetEntry(id, 8, 60_000)), startedAt = 1, finishedAt = 2)))
    }

    /** Page through the visible list and collect layout problems on the way. */
    private fun audit(screen: String, into: MutableSet<String>) {
        android.util.Log.i("E2eTest", "screen: $screen")
        into += LayoutAudit.run(rule, screen)
        repeat(8) {
            val lists = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy))
            if (lists.fetchSemanticsNodes().isEmpty()) return
            val list = lists.onLast()
            val before = list.fetchSemanticsNode().config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange) ?: return
            if (before.value() >= before.maxValue()) return
            list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 1200f) }
            into += LayoutAudit.run(rule, screen)
        }
    }

    private fun tour(lang: String, scale: String) {
        shell("settings put system font_scale $scale"); Thread.sleep(1500); rule.waitForIdle()
        reset(lang); seed(lang == "ar"); repo.setBudget(null, 8000_00); rule.waitForIdle()
        fun l(en: String, ar: String) = if (lang == "ar") ar else en
        val found = linkedSetOf<String>(); val tag = "$lang x$scale"
        fun back() { rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }
        fun see(name: String) = audit("$tag $name", found)
        see("Today")
        tap(l("Money", "الفلوس")); see("Money")
        tap(l("Worship", "العبادات")); see("Worship")
        tapIcon(l("Prayer time settings", "إعدادات المواقيت").also { scrollTo(hasContentDescription(it)) }); see("Prayer settings"); back()
        scrollTo(hasText(l("Quran wird", "ورد القرآن"))); tap(l("Quran wird", "ورد القرآن")); see("Quran"); back()
        val tasbeeh = l("Tasbeeh after prayer", "تسبيح بعد الصلاة"); scrollTo(hasText(tasbeeh)); tap(tasbeeh); see("Tasbeeh"); back()
        val sections = l("Sections", "الأقسام"); tap(sections); see("Sections")
        fun open(en: String, ar: String) { tap(sections); scrollTo(hasText(l(en, ar))); rule.onAllNodes(hasText(l(en, ar)) and hasClickAction()).onLast().performClick(); rule.waitForIdle(); see(en) }
        open("Work", "الشغل"); tap(l("Week", "أسبوع")); see("Work week"); tap(l("Problems", "المشاكل")); see("Problems")
        tap(l("Evaluation scores are unstable", "أرقام التقييم مش ثابتة")); see("Problem"); back()
        open("Study", "الدراسة"); scrollTo(hasText("CMU 11-768")); tap("CMU 11-768"); see("Course"); back()
        val skills = l("Skills map", "خريطة المهارات"); scrollTo(hasText(skills)); tap(skills); see("Skills"); back()
        val file = l("Study file", "ملف المذاكرة"); scrollTo(hasText(file)); tap(file); see("Study file"); back()
        val plan = l("AI plan", "خطة الـ AI"); scrollTo(hasText(plan)); tap(plan); see("AI plan"); back()
        open("Chat", "الشات"); tap(l("Claude", "Claude")); see("Chat with Claude"); back()
        tapIcon(l("Links and keys", "الربط والمفاتيح")); see("Links")
        val setUp = l("Set it up", "ابدأ التجهيز"); scrollTo(hasText(setUp)); tap(setUp); see("Mailbox setup"); back(); back()
        open("Gym", "الجيم"); tap(l("Start", "ابدأ")); see("Workout"); back()
        open("Your week", "أسبوعك"); open("Settings", "الإعدادات")
        tap(l("Today", "اليوم")); tapIcon(l("Add", "إضافة")); see("Add sheet")
        assertTrue("\n" + found.joinToString("\n"), found.isEmpty())
    }

    @Test fun tourEnglish() = tour("en", "1.0")
    @Test fun tourArabic() = tour("ar", "1.0")
    @Test fun tourEnglishLargeText() = tour("en", "1.3")
    @Test fun tourArabicLargeText() = tour("ar", "1.3")
}
