package com.pocketledger

import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.pocketledger.data.*
import com.pocketledger.ui.AiPlanScreen
import com.pocketledger.ui.ChatSection
import com.pocketledger.ui.LifeTheme
import com.pocketledger.ui.PocketApp
import com.pocketledger.ui.PocketTheme
import com.pocketledger.ui.StudyFileScreen
import com.pocketledger.ui.StudySection
import com.pocketledger.ui.WorshipDest
import com.pocketledger.ui.WorshipSection
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.util.TimeZone

/** Today, Worship and Sections with made-up entries at a fixed moment. Tall frames show whole screens. */
class ScreenshotTestLife {

    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_6.copy(screenHeight = 3300),
        theme = "android:Theme.Material.NoActionBar",
        showSystemUi = false,
    )

    private val owner = FakeResultRegistryOwner()
    private val date = LocalDate.of(2026, 12, 27)
    private val now = date.atTime(13, 32)
    private lateinit var zone: TimeZone

    @Before fun cairo() { zone = TimeZone.getDefault(); TimeZone.setDefault(TimeZone.getTimeZone("Africa/Cairo")) }
    @After fun restore() { TimeZone.setDefault(zone) }

    private fun repo(theme: String, language: String): Repository {
        val repo = Repository.get(paparazzi.context)
        repo.wipeAll()
        repo.updateSettings(Settings(theme = theme, language = language, onboarded = true))
        repo.setBudget(null, 8000_00)
        val ar = language == "ar"
        val d = date.toEpochDay()
        var life = LifeData().withNextPage(212)
        val j = PrayerStatus.JAMAA; val o = PrayerStatus.ON_TIME; val l = PrayerStatus.LATE; val q = PrayerStatus.QADAA
        listOf(listOf(j, o, o, j, o), listOf(l, j, o, j, j), listOf(j, o, j, o, o), listOf(o, j, o, o, q),
            listOf(j, j, j, j, o), listOf(o, o, j, j, j), listOf(j, o)).forEachIndexed { i, day ->
            day.forEachIndexed { p, s -> life = life.withPrayer(d - 6 + i, Prayer.all[p], s) }
        }
        listOf(5, 5, 0, 8, 5, 5).forEachIndexed { i, n -> life = life.withWird(d - 6 + i, n) }
        life = life.withNextPage(212).withAdhkar(d, Adhkar.MORNING, true)
            .withItem(PlanItem(id = "1", title = if (ar) "راجع نتايج التقييم" else "Review eval results", epochDay = d, minute = 780, durationMin = 120))
            .withItem(PlanItem(id = "2", title = if (ar) "اجتماع الفريق" else "Team meeting", epochDay = d, minute = 930, durationMin = 30))
            .withItem(PlanItem(id = "3", title = if (ar) "المحاضرة الخامسة" else "Lecture 5", kind = PlanKind.STUDY, epochDay = d, minute = 1200, durationMin = 50))
            .withItem(PlanItem(id = "4", title = if (ar) "نضّف الـ backlog" else "Tidy the backlog", epochDay = d - 1))
        repo.updateLife { life }
        return repo
    }

    private fun snap(name: String, content: @Composable () -> Unit) = paparazzi.snapshot(name = name) {
        CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) { content() }
    }

    private fun worship(name: String, dest: WorshipDest, language: String = "ar", theme: String = "light") {
        val repo = repo(theme, language)
        snap(name) {
            PocketTheme(theme, language) {
                LifeTheme { Surface(color = MaterialTheme.colorScheme.background) { WorshipSection(repo, language, dest, {}, now) } }
            }
        }
    }

    @Test fun todayArabic() { val r = repo("light", "ar"); snap("20-today-ar") { PocketApp(r, fixedNow = now) } }
    @Test fun todayDark() { val r = repo("dark", "ar"); snap("21-today-ar-dark") { PocketApp(r, fixedNow = now) } }
    @Test fun todayEnglish() { val r = repo("light", "en"); snap("22-today-en") { PocketApp(r, fixedNow = now) } }
    @Test fun sectionsArabic() { val r = repo("light", "ar"); snap("23-sections-ar") { PocketApp(r, initialTabName = "SECTIONS", fixedNow = now) } }
    private fun ai(name: String, language: String = "ar", theme: String = "light", screen: @Composable (AiHub, Repository) -> Unit) {
        val r = repo(theme, language); val hub = AiHub.get(paparazzi.context); val d = date.toEpochDay()
        val ml = Course(id = "ml", title = "تعلّم الآلة", lessons = List(12) { Lesson("l$it", "المحاضرة ${it + 1}", done = it < 4) })
        fun s(id: String, day: Int, title: String, why: String) = StudySuggestion(id = id, kind = SuggestionKind.SESSION, title = title, text = why, epochDay = d + day,
            minute = 1200, durationMin = 50, courseId = "ml", source = NoteSource.CLAUDE)
        r.updateLife { it.withCourse(ml)
            .withNote(StudyNote(title = "الانحدار التدريجي", summary = "فهمت ليه الخطوة الكبيرة بتخلي الخطأ يعلى بدل ما يقل.", unclear = listOf("اختيار الـ learning rate"), courseId = "ml", source = NoteSource.CLAUDE, epochDay = d, chatId = "c"))
            .withNote(StudyNote(title = "فترات الثقة", summary = "يعني إيه ٩٥٪ لو كررنا العينة ١٠٠ مرة.", source = NoteSource.SHARED, epochDay = d - 1))
            .withSuggestions(listOf(s("a", 1, "تمرين على الـ learning rate", "فهمت الفكرة في شات Claude، بس لسه ما حلتش غير مثال واحد."),
                s("b", 2, "مراجعة فترات الثقة", "سألت عنها مرتين وهي محتاجة مراجعة."), s("c", 3, "المحاضرة السادسة", "اللي بعد الخامسة في الكورس.")))
            .withDecision("c", true, date) }
        hub.readyForTest(ChatProvider.CLAUDE, ChatProvider.GEMINI)
        hub.chatsForTest(listOf(
            Chat("c", ChatProvider.CLAUDE, "الانحدار التدريجي", study = true, updatedAt = 3, messages = listOf(
                ChatMessage(true, "ليه الـ learning rate الكبير بيبوّظ التدريب؟"),
                ChatMessage(false, "عشان الخطوة **بتعدّي أقل نقطة** وترجع تعدّيها من الناحية التانية:\n\n- الخطأ بيعلى بدل ما يقل\n- والأرقام بتكبر كل مرة\n\nجرّبها:\n```python\nx = 1\nfor _ in range(3): x -= 1.1 * 2 * x\n```"),
                ChatMessage(true, "طلعت -١٫٢ وبعدين ١٫٤٤، بتكبر فعلًا"))),
            Chat("g", ChatProvider.CHATGPT, "Confidence intervals with an example", study = true, updatedAt = 2, messages = listOf(ChatMessage(true, "q"))),
            Chat("m", ChatProvider.GEMINI, "أفكار للعشا", updatedAt = 1, messages = listOf(ChatMessage(true, "q")))))
        snap(name) { CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
            PocketTheme(themeSetting = theme, language = language) { LifeTheme { Surface(color = MaterialTheme.colorScheme.background) { screen(hub, r) } } } } }
    }

    @Test fun chatList() = ai("30-chats-ar") { h, r -> ChatSection(h, r, "ar", null) {} }
    @Test fun chatOpen() = ai("31-chat-ar") { h, r -> ChatSection(h, r, "ar", "c") {} }
    @Test fun chatDark() = ai("32-chat-dark", theme = "dark") { h, r -> ChatSection(h, r, "ar", "g") {} }
    @Test fun chatLinks() = ai("33-links-ar") { h, r -> ChatSection(h, r, "ar", "links") {} }
    @Test fun chatLinksEnglish() = ai("34-links-en", language = "en") { h, r -> ChatSection(h, r, "en", "links") {} }
    @Test fun studyAi() = ai("35-study-ar") { _, r -> StudySection(r, "ar", date, {}, {}, {}, {}) }
    @Test fun studyFile() = ai("36-study-file-ar") { h, r -> StudyFileScreen(h, r, r.data.value.life, "ar", date, {}, {}, {}) }
    @Test fun studyPlan() = ai("37-ai-plan-ar") { h, r -> AiPlanScreen(h, r, r.data.value.life, "ar", date, {}, {}) }
    @Test fun studyPlanDark() = ai("38-ai-plan-dark", theme = "dark") { h, r -> AiPlanScreen(h, r, r.data.value.life, "ar", date, {}, {}) }
    @Test fun worshipArabic() { val r = repo("light", "ar"); snap("24-worship-ar") { PocketApp(r, initialTabName = "WORSHIP", fixedNow = now) } }
    @Test fun worshipDark() { val r = repo("dark", "ar"); snap("25-worship-ar-dark") { PocketApp(r, initialTabName = "WORSHIP", fixedNow = now) } }
    @Test fun quranArabic() = worship("26-quran-ar", WorshipDest.QURAN)
    @Test fun tasbeehArabic() = worship("27-tasbeeh-ar", WorshipDest.TASBEEH)
    @Test fun prayerSettings() = worship("28-prayer-settings-ar", WorshipDest.SETTINGS)
    @Test fun worshipEnglish() = worship("29-worship-en", WorshipDest.MAIN, language = "en")
}
