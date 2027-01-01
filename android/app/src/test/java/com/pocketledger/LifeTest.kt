package com.pocketledger

import com.pocketledger.data.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class LifeTest {
    private val cairo = ZoneId.of("Africa/Cairo")
    private val sunday = LocalDate.of(2026, 12, 27)
    private fun hm(h: Int, m: Int) = h * 60 + m

    /** Times printed by elbalad.news from the Egyptian General Authority of Survey. */
    @Test fun matchesPublishedEgyptianTimes() {
        fun check(date: LocalDate, city: String, vararg published: Int) {
            val t = PrayerTimes.compute(date, Cities.of(city), cairo)
            Prayer.all.zip(published.toList()).forEach { (k, v) ->
                assertTrue("$city $date $k ${t[k]} vs $v", kotlin.math.abs(t.getValue(k) - v) <= 1)
            }
        }
        val dec14 = LocalDate.of(2025, 12, 14); val jan11 = LocalDate.of(2026, 1, 11); val jan25 = LocalDate.of(2026, 1, 25)
        check(dec14, "cairo", hm(5, 10), hm(11, 50), hm(14, 38), hm(16, 56), hm(18, 19))
        check(dec14, "alexandria", hm(5, 17), hm(11, 55), hm(14, 41), hm(16, 59), hm(18, 23))
        check(dec14, "aswan", hm(4, 55), hm(11, 43), hm(14, 43), hm(17, 3), hm(18, 22))
        check(jan11, "giza", hm(5, 20), hm(12, 3), hm(14, 55), hm(17, 14), hm(18, 36))
        check(jan25, "giza", hm(5, 19), hm(12, 7), hm(15, 5), hm(17, 25), hm(18, 46))
    }

    @Test fun summerTimeIsApplied() {
        // Egypt observes DST in July: solar noon in Giza lands near 1 PM.
        val t = PrayerTimes.compute(LocalDate.of(2026, 7, 1), Cities.of("giza"), cairo)
        assertTrue(t.getValue(Prayer.DHUHR) in hm(12, 55)..hm(13, 5))
        assertEquals(Prayer.all.map { t.getValue(it) }.sorted(), Prayer.all.map { t.getValue(it) })
    }

    @Test fun adjustmentsMoveOnlyThatPrayer() {
        val a = PrayerTimes.compute(sunday, Cities.of("giza"), cairo)
        val b = PrayerTimes.compute(sunday, Cities.of("giza"), cairo, mapOf(Prayer.FAJR to 3))
        assertEquals(a.getValue(Prayer.FAJR) + 3, b.getValue(Prayer.FAJR))
        assertEquals(a - Prayer.FAJR, b - Prayer.FAJR)
    }

    @Test fun nextPrayerRollsOverToTomorrowFajr() {
        val life = LifeData()
        assertEquals(Prayer.ASR, PrayerTimes.next(life, sunday.atTime(13, 32), cairo).prayer)
        val late = PrayerTimes.next(life, sunday.atTime(23, 0), cairo)
        assertEquals(Prayer.FAJR, late.prayer)
        assertEquals(sunday.plusDays(1), late.date)
        assertTrue(late.inMinutes in 370..382)
        // 3:30 AM: still today's Fajr.
        assertEquals(sunday, PrayerTimes.next(life, sunday.atTime(3, 30), cairo).date)
    }

    @Test fun fridayDhuhrIsJumuah() {
        assertEquals("الجمعة", Prayer.name(Prayer.DHUHR, LocalDate.of(2026, 12, 25), "ar"))
        assertEquals("الظهر", Prayer.name(Prayer.DHUHR, sunday, "ar"))
    }

    @Test fun hijriDates() {
        assertEquals(Hijri(18, 7, 1448), Hijri.of(sunday))
        assertEquals("١٨ رجب ١٤٤٨", Hijri.of(sunday).label("ar"))
        assertEquals(Hijri(17, 7, 1448), Hijri.of(sunday, -1))
        assertEquals(LocalDate.of(2027, 2, 8), Hijri.nextRamadan(sunday))
    }

    @Test fun fastingSuggestionsSkipForbiddenDays() {
        assertEquals(Fasting.Reason.MONDAY, Fasting.suggestion(sunday.plusDays(1)))
        assertNull(Fasting.suggestion(sunday))
        var d = LocalDate.of(2026, 1, 1)
        repeat(800) {
            val h = Hijri.of(d)
            val forbidden = h.month == 9 || (h.month == 10 && h.day == 1) || (h.month == 12 && h.day in 10..13)
            if (forbidden) assertNull("$d $h", Fasting.suggestion(d))
            d = d.plusDays(1)
        }
    }

    @Test fun quranPagesAndPlan() {
        assertEquals(11, Quran.juzOf(212)); assertEquals("يونس", Quran.surahOf(212, "ar"))
        assertEquals(1, Quran.juzOf(1)); assertEquals(30, Quran.juzOf(604))
        assertEquals("An-Nas", Quran.surahOf(604, "en"))
        val life = LifeData().withNextPage(212)
        assertEquals(LocalDate.of(2027, 3, 15), Quran.finishDate(life, sunday, 5))
        assertEquals(LocalDate.of(2027, 2, 4), Quran.finishDate(life, sunday, 10))
        val per = Quran.pagesPerDayToFinishBefore(life, sunday, LocalDate.of(2027, 2, 8))
        assertEquals(10, per)
        assertTrue(Quran.finishDate(life, sunday, per).isBefore(LocalDate.of(2027, 2, 8)))
        // Reading part of today's pages does not move the finish date.
        assertEquals(LocalDate.of(2027, 3, 15), Quran.finishDate(life.withWird(sunday.toEpochDay(), 3), sunday, 5))
    }

    @Test fun wirdCountsAndWrapsIntoANewKhatma() {
        val day = sunday.toEpochDay()
        var life = LifeData().withNextPage(603)
        life = life.withWird(day, 5)
        assertEquals(1, life.khatmas); assertEquals(3, life.khatmaPages); assertEquals(5, life.day(day).wirdPages)
        life = life.withWird(day, -5)
        assertEquals(0, life.khatmas); assertEquals(603, life.nextPage)
        assertEquals(life.quranTotal, life.withWird(day, -1).quranTotal) // nothing read today: no change
    }

    @Test fun dayLogsMergePerDay() {
        val day = sunday.toEpochDay()
        val life = LifeData().withPrayer(day, Prayer.FAJR, PrayerStatus.JAMAA)
            .withPrayer(day, Prayer.DHUHR, PrayerStatus.ON_TIME).withPrayer(day, Prayer.FAJR, PrayerStatus.LATE)
            .withAdhkar(day, Adhkar.MORNING, true)
        assertEquals(1, life.days.size)
        assertEquals(mapOf(Prayer.FAJR to PrayerStatus.LATE, Prayer.DHUHR to PrayerStatus.ON_TIME), life.day(day).prayers)
        assertEquals(1, life.withPrayer(day, Prayer.FAJR, null).day(day).prayers.size)
    }

    @Test fun dayPlanOrdersAroundPrayers() {
        val day = sunday.toEpochDay()
        val life = LifeData().withPrayer(day, Prayer.FAJR, PrayerStatus.JAMAA)
            .withItem(PlanItem(id = "a", title = "Review", epochDay = day, minute = hm(13, 0)))
            .withItem(PlanItem(id = "b", title = "Any", epochDay = day))
            .withItem(PlanItem(id = "c", title = "Old", epochDay = day - 2))
            .withItem(PlanItem(id = "d", title = "Old done", epochDay = day - 2, doneAt = 1))
            .withItem(PlanItem(id = "e", title = "Gone", epochDay = day, minute = 60)).withItemDeleted("e")
        val v = DayPlan.build(life, sunday.atTime(13, 32), cairo)
        assertEquals(v.timeline.map { it.minute }.sorted(), v.timeline.map { it.minute })
        val names = v.timeline.map { when (it) {
            is DayEntry.PrayerEntry -> it.prayer; is DayEntry.AdhkarEntry -> it.key
            is DayEntry.WirdEntry -> "wird"; is DayEntry.ItemEntry -> it.item.id; is DayEntry.NowEntry -> "now" } }
        assertEquals(listOf("fajr", "morning", "dhuhr", "a", "now", "asr", "evening", "maghrib", "wird", "isha"), names)
        assertEquals(listOf("c", "b"), v.anytime.map { it.id })
        assertEquals(1, v.done); assertEquals(11, v.total)
    }

    @Test fun codecRoundTripAndOldFiles() {
        val day = sunday.toEpochDay()
        val life = LifeData(cityKey = "aswan", prayerAdjust = mapOf(Prayer.ISHA to -2), hijriOffset = -1, wirdTarget = 10)
            .withNextPage(50).withWird(day, 4).withPrayer(day, Prayer.ASR, PrayerStatus.QADAA)
            .withAdhkar(day, Adhkar.SLEEP, true).withFasting(day + 1, true)
            .withItem(PlanItem(title = "مراجعة", kind = PlanKind.STUDY, epochDay = day, minute = 480, durationMin = 50))
            .withItem(PlanItem(title = "No date"))
        val data = AppData(accounts = Presets.accounts(), life = life)
        val back = JsonCodec.decode(JSONObject(JsonCodec.encode(data).toString()))
        assertEquals(life, back.life)
        assertEquals(data.accounts, back.accounts)
        // A 0.2.0 file has no "life" key.
        val old = JsonCodec.encode(data).also { it.remove("life") }
        assertEquals(LifeData(), JsonCodec.decode(JSONObject(old.toString())).life)
    }

    @Test fun textHelpers() {
        assertEquals("٢:٤٤", Digits.time(hm(14, 44), "ar", marker = false))
        assertEquals("12:05 AM", Digits.time(5, "en")); assertEquals("١٢:٠٥ م", Digits.time(hm(12, 5), "ar"))
        assertEquals("بعد ساعة و١٢ دقيقة", Digits.until(72, "ar")); assertEquals("in 1 h 12 min", Digits.until(72, "en"))
        assertEquals("بعد ساعتين", Digits.until(120, "ar"))
        assertEquals("٥ صفحات", Digits.pages(5, "ar")); assertEquals("١١ صفحة", Digits.pages(11, "ar"))
    }

    @Test fun previewTimes() {
        // Guards against a broken city table: every city gives five ordered times all year.
        Cities.all.forEach { c ->
            for (d in 0L until 365L step 15) {
                val t = PrayerTimes.compute(LocalDate.of(2026, 1, 1).plusDays(d), c, cairo)
                val list = Prayer.all.map { t.getValue(it) }
                assertEquals("${c.key} $d", list.sorted(), list)
                assertTrue(list.first() > 120 && list.last() < 1440)
            }
        }
    }
}
