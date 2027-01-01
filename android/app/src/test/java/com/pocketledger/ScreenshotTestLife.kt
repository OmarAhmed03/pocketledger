package com.pocketledger

import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.pocketledger.data.Adhkar
import com.pocketledger.data.LifeData
import com.pocketledger.data.PlanItem
import com.pocketledger.data.PlanKind
import com.pocketledger.data.Prayer
import com.pocketledger.data.PrayerStatus
import com.pocketledger.data.Repository
import com.pocketledger.data.Settings
import com.pocketledger.ui.LifeTheme
import com.pocketledger.ui.PocketApp
import com.pocketledger.ui.PocketTheme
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
    @Test fun worshipArabic() { val r = repo("light", "ar"); snap("24-worship-ar") { PocketApp(r, initialTabName = "WORSHIP", fixedNow = now) } }
    @Test fun worshipDark() { val r = repo("dark", "ar"); snap("25-worship-ar-dark") { PocketApp(r, initialTabName = "WORSHIP", fixedNow = now) } }
    @Test fun quranArabic() = worship("26-quran-ar", WorshipDest.QURAN)
    @Test fun tasbeehArabic() = worship("27-tasbeeh-ar", WorshipDest.TASBEEH)
    @Test fun prayerSettings() = worship("28-prayer-settings-ar", WorshipDest.SETTINGS)
    @Test fun worshipEnglish() = worship("29-worship-en", WorshipDest.MAIN, language = "en")
}
