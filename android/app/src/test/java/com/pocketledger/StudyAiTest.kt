package com.pocketledger

import com.pocketledger.data.*
import com.pocketledger.ui.inline
import com.pocketledger.ui.sharedNote
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.time.LocalDate

class StudyAiTest {
    private val today = LocalDate.of(2027, 1, 3)
    private val t0 = today.toEpochDay()
    private val ml = Course(id = "ml", title = "ML", goal = "a job", lessons = listOf(Lesson("l1", "One", done = true), Lesson("l2", "Two", question = "why?")))
    private val life = LifeData().withCourse(ml).withSkill(Skill(id = "k", name = "Statistics", current = 2, target = 3))
    private fun session(id: String = "s", day: Long = t0 + 1) = StudySuggestion(id = id, kind = SuggestionKind.SESSION, title = "Practice", text = "one example so far", epochDay = day, minute = 1200, durationMin = 50, courseId = "ml")

    // ---- The store ----

    @Test fun notesAndSuggestionsSurviveSaving() {
        val l = life.withNote(StudyNote("n", "Gradient", "steps", listOf("rate"), "ml", NoteSource.CHATGPT, t0, "c1", 5))
            .withSuggestions(listOf(session(), StudySuggestion(id = "c", kind = SuggestionKind.COURSE, title = "Stats", items = listOf("a", "b")))).withDecision("s", true, today)
        assertEquals(l, LifeCodec.decode(LifeCodec.encode(l)))
    }

    @Test fun nothingChangesBeforeItIsAccepted() {
        val l = life.withSuggestions(listOf(session()))
        assertTrue(l.livePlan.isEmpty())
        val yes = l.withDecision("s", true, today)
        val item = yes.livePlan.single()
        assertEquals(listOf("Practice", "one example so far", "ml", PlanKind.STUDY, 1200, 50), listOf(item.title, item.note, item.courseId, item.kind, item.minute, item.durationMin))
        assertEquals(yes, yes.withDecision("s", true, today)) // a second tap does nothing
        val back = yes.withDecisionUndone("s")
        assertTrue(back.livePlan.isEmpty()); assertEquals(1, back.waitingSuggestions.size)
        assertTrue(l.withDecision("s", false, today).run { livePlan.isEmpty() && waitingSuggestions.isEmpty() })
    }

    @Test fun aSessionAcceptedLateIsNotPutInThePast() =
        assertEquals(t0, life.withSuggestions(listOf(session(day = t0 - 3))).withDecision("s", true, today).livePlan.single().epochDay)

    @Test fun lessonsSkillsAndCoursesApply() {
        val l = life.withSuggestions(listOf(
            StudySuggestion(id = "a", kind = SuggestionKind.LESSON, title = "Two", courseId = "ml", lessonId = "l2"),
            StudySuggestion(id = "b", kind = SuggestionKind.SKILL, title = "Statistics", skillId = "k", level = 4, text = "solved it"),
            StudySuggestion(id = "c", kind = SuggestionKind.COURSE, title = "New", items = listOf("x", "y")),
            StudySuggestion(id = "d", kind = SuggestionKind.LESSON, title = "gone", courseId = "ml", lessonId = "nope")))
            .let { s -> listOf("a", "b", "c", "d").fold(s) { x, id -> x.withDecision(id, true, today) } }
        assertEquals(Lesson("l2", "Two", done = true, question = "why?"), l.liveCourses.first { it.id == "ml" }.lessons[1])
        assertEquals(listOf(4, 4), l.liveSkills.single().let { listOf(it.current, it.target) })
        assertEquals(listOf("x", "y"), l.liveCourses.first { it.title == "New" }.lessons.map { it.title })
        assertEquals(1, l.withDecisionUndone("c").liveCourses.size)
    }

    @Test fun repeatsAreLeftOutAndANewPlanReplacesTheOldOne() {
        val l = life.withSuggestions(listOf(session("s"))).withSuggestions(listOf(session("s"), session("twin")))
        assertEquals(listOf("s"), l.suggestions.map { it.id })
        val made = l.withAiPlan(listOf(session("p1", t0 + 2).copy(source = NoteSource.CLAUDE))).withAiPlan(listOf(session("p2", t0 + 3).copy(source = NoteSource.CLAUDE)))
        assertEquals(listOf("s", "p2"), made.suggestions.map { it.id }) // what the Claude app suggested stays
    }

    @Test fun aChatKeepsOneNote() {
        val n = StudyNote(title = "A", summary = "a", epochDay = t0)
        val l = life.withChatNote("c", n).withChatNote("c", n.copy(id = "other", title = "B"))
        assertEquals(listOf("B"), l.liveNotes.map { it.title })
        assertTrue(l.withChatNote("c", null).liveNotes.isEmpty())
    }

    // ---- What leaves the phone ----

    @Test fun onlyStudyLeavesThePhone() {
        val l = life.withItem(PlanItem(title = "Secret work task", epochDay = t0, minute = 600, durationMin = 90))
            .withItem(PlanItem(title = "Lecture", kind = PlanKind.STUDY, epochDay = t0, minute = 900, durationMin = 50))
            .withPrayer(t0, Prayer.all[0], PrayerStatus.JAMAA)
        val s = StudyWire.snapshot(l, today, "Africa/Cairo", "en")
        val sent = s.toString() + StudyWire.planPrompt(l, today, "en") + ChatApi.system(l, Chat(provider = ChatProvider.CLAUDE, study = true), "en")
        assertFalse("Secret" in sent); assertFalse("jamaa" in sent.lowercase()); assertFalse("prayer" in sent.lowercase())
        assertEquals(140, s.getJSONArray("days").getJSONObject(0).getInt("plannedMin"))
        assertEquals("15:00", s.getJSONArray("sessions").getJSONObject(0).getString("time"))
        assertFalse("ML" in ChatApi.system(l, Chat(provider = ChatProvider.CLAUDE), "en")) // not a study chat
    }

    @Test fun theFileReadsWellAndStaysWithinItsLimit() {
        val l = life.withNote(StudyNote(title = "New", summary = "fresh", unclear = listOf("rate"), courseId = "ml", epochDay = t0))
            .withNote(StudyNote(title = "Old", summary = "x".repeat(5000), epochDay = t0 - 9))
        val md = StudyFile.markdown(l, "en")
        assertTrue(md.startsWith("# Study file\n\n## ML\nGoal: a job\nDone: 1 of 2\nNext: Two\nNeeds review: Two (why?)\n- **New** (Added by you, 2027-01-03): fresh\n  - Still unclear: rate"))
        assertTrue("Old" in md); assertFalse("Old" in StudyFile.markdown(l, "en", 1000))
    }

    // ---- What comes back ----

    @Test fun planAnswersAreChecked() {
        val ok = """Here: ```json
{"sessions":[{"title":"B","date":"2027-01-05","time":null,"minutes":40,"course_id":"ml","why":"w"},{"title":"A","date":"2027-01-04","time":"20:00","minutes":50,"course_id":"made-up"},
{"title":"past","date":"2026-01-01","minutes":50},{"title":"long","date":"2027-01-04","minutes":9000},{"title":"","date":"2027-01-04","minutes":30},"junk"]}
```"""
        val p = StudyWire.plan(ok, life, today, NoteSource.CLAUDE)!!
        assertEquals(listOf("A", "B"), p.map { it.title }); assertEquals(listOf(1200, null), p.map { it.minute }); assertEquals(listOf(null, "ml"), p.map { it.courseId })
        listOf("", "sorry", "{\"sessions\":[]}", "{\"sessions\":").forEach { assertNull(StudyWire.plan(it, life, today, NoteSource.CLAUDE)) }
    }

    @Test fun mailboxSuggestionsAreChecked() {
        val a = JSONArray("""[{"id":"1","at":5,"kind":"lesson","courseId":"ml","lessonId":"l2","status":"review","question":"q"},
{"id":"2","at":5,"kind":"skill","skillId":"k","level":9,"evidence":"e"},{"id":"3","at":5,"kind":"session","title":"S","date":"2027-01-09","time":"08:30","minutes":30},
{"id":"4","at":5,"kind":"note","title":"N","summary":"s","unclear":["u"]},{"id":"5","kind":"hack","title":"x"},{"kind":"note","title":"no id"},7]""")
        val s = StudyWire.suggestions(a, life)
        assertEquals(listOf("1", "3", "4"), s.map { it.id }); assertEquals("Two", s[0].title); assertTrue(s[0].review); assertEquals(510, s[1].minute)
    }

    @Test fun suggestionsAreSavedBeforeTheMailboxLetsGo() {
        val log = mutableListOf<String>()
        val box = Mailbox("https://m.example", "pw") { url, pw, body -> assertEquals("pw", pw); log += url.substringAfter("example") + body.take(9)
            if ("taken" in body) """{"v":1,"suggestions":[]}""" else """{"v":1,"suggestions":[{"id":"1"}]}""" }
        box.sync(JSONObject().put("v", 1)) { log += "saved" }
        assertEquals(listOf("/app/sync{\"snapsho", "saved", "/app/sync{\"taken\":"), log)
        log.clear()
        assertThrows(IOException::class.java) { box.sync(JSONObject()) { throw IOException("disk full") } }
        assertEquals(1, log.size) // never acknowledged
    }

    @Test fun mailboxAddresses() {
        assertEquals("https://a.b.workers.dev", Mailbox.address(" https://A.b.workers.dev/mcp "))
        assertEquals("https://a.workers.dev", Mailbox.address("a.workers.dev"))
        listOf("http://a.workers.dev", "", "hello", "https://x:y@a.dev", "https://").forEach { assertNull(it, Mailbox.address(it)) }
        assertTrue(Mailbox.newPassword().length >= 32); assertNotEquals(Mailbox.newPassword(), Mailbox.newPassword())
    }

    // ---- Chat ----

    private fun ask(p: ChatProvider, vararg events: String, end: () -> Unit = {}) =
        ChatApi.ask(p, AiRequest("", emptyMap(), ""), { _, _, on -> events.forEach(on); end() })

    @Test fun repliesAreReadFromEachProvider() {
        assertEquals(AiReply("Hi there"), ask(ChatProvider.CLAUDE, """{"type":"content_block_delta","delta":{"type":"thinking_delta","thinking":"hmm"}}""",
            """{"type":"content_block_delta","delta":{"type":"text_delta","text":"Hi "}}""", """{"type":"content_block_delta","delta":{"type":"text_delta","text":"there"}}""",
            """{"type":"message_delta","delta":{"stop_reason":"end_turn"}}""", """{"type":"message_stop"}"""))
        assertEquals(AiReply("Hi"), ask(ChatProvider.CHATGPT, """{"type":"response.output_text.delta","delta":"Hi"}""", """{"type":"response.completed","response":{}}"""))
        assertEquals(AiReply("Hi"), ask(ChatProvider.GEMINI, """{"candidates":[{"content":{"parts":[{"text":"plan","thought":true},{"text":"Hi"}]}}]}""", """{"candidates":[{"finishReason":"STOP"}]}"""))
    }

    @Test fun refusalsCutsAndErrorsAreTold() {
        assertEquals(AiFail.REFUSED, ask(ChatProvider.CLAUDE, """{"type":"message_delta","delta":{"stop_reason":"refusal"}}""", """{"type":"message_stop"}""").fail)
        assertEquals(AiFail.REFUSED, ask(ChatProvider.GEMINI, """{"promptFeedback":{"blockReason":"SAFETY"}}""").fail)
        assertEquals(AiFail.CREDIT, ask(ChatProvider.CHATGPT, """{"type":"response.failed","response":{"error":{"code":"insufficient_quota"}}}""").fail)
        assertEquals(AiReply("Hi", cut = true), ask(ChatProvider.CHATGPT, """{"type":"response.output_text.delta","delta":"Hi"}""") { throw IOException() })
        assertEquals(AiFail.OFFLINE, ask(ChatProvider.CLAUDE) { throw IOException() }.fail)
        assertEquals(AiFail.BAD_KEY, ask(ChatProvider.CLAUDE) { throw HttpFailure(401, "") }.fail)
        assertEquals(AiFail.BAD_KEY, ask(ChatProvider.GEMINI) { throw HttpFailure(400, "API_KEY_INVALID") }.fail)
        assertEquals(AiFail.CREDIT, ask(ChatProvider.CLAUDE) { throw HttpFailure(400, "Your credit balance is too low") }.fail)
        assertEquals(AiFail.LIMIT, ask(ChatProvider.GEMINI) { throw HttpFailure(429, "") }.fail)
    }

    @Test fun requestsCarryTheKeyOnlyInHeaders() = ChatProvider.entries.forEach { p -> listOf(false, true).forEach { strong ->
        val r = ChatApi.request(p, strong, "SECRET", "sys", listOf(ChatMessage(true, "q")))
        assertFalse("SECRET" in r.url + r.body); assertTrue(r.headers.values.any { "SECRET" in it }); assertTrue(r.url.startsWith("https://"))
        val b = JSONObject(r.body)
        if (p == ChatProvider.CHATGPT) assertFalse(b.getBoolean("store"))
        if (p == ChatProvider.CLAUDE) assertEquals(strong, b.has("fallbacks"))
    } }

    @Test fun historyIsCappedAndAlternates() {
        val long = List(100) { ChatMessage(it % 2 == 0, "m$it") }
        ChatApi.history(long).let { assertTrue(it.size <= 40 && it.first().mine && it.last().text == "m99") }
        assertEquals(listOf("a\n\nb"), ChatApi.history(listOf(ChatMessage(false, "x"), ChatMessage(true, "a"), ChatMessage(true, "b"))).map { it.text })
        assertEquals(1, ChatApi.history(listOf(ChatMessage(true, "y".repeat(70_000)))).size)
        assertEquals(listOf("new"), ChatApi.history(listOf(ChatMessage(true, "y".repeat(70_000)), ChatMessage(false, "z"), ChatMessage(true, "new"))).map { it.text })
    }

    @Test fun chatsSurviveSaving() {
        val c = Chat(provider = ChatProvider.GEMINI, study = true, courseId = "ml").plus(ChatMessage(true, "first line\nsecond", 1)).plus(ChatMessage(false, "answer", 2, cut = true))
        assertEquals("first line", c.title); assertTrue(c.needsNote); assertFalse(c.copy(noted = 2).needsNote)
        assertEquals(listOf(c), ChatCodec.decode(ChatCodec.encode(listOf(c))))
    }

    @Test fun markdownAndSharedText() {
        assertEquals("Title\n• one bold and code", inline("## Title\n- one **bold** and `code`").text)
        assertEquals("2 * 3 * 4", inline("2 * 3 * 4").text)
        sharedNote("# Gradient\nbody\nmore", today).let { assertEquals(listOf("Gradient", "body\nmore"), listOf(it.title, it.summary)) }
        sharedNote("just one line", today).let { assertEquals(listOf("", "just one line"), listOf(it.title, it.summary)) }
    }
}
