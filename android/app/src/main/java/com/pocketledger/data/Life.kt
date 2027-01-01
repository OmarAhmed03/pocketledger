package com.pocketledger.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField
import java.util.UUID
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

/*
 * Everything outside money: worship and the day plan. Pure Kotlin (no Android
 * types) so all of it is unit-tested on the JVM. Stored inside the same local
 * JSON file as the ledger, and so in the same backup.
 */

object Prayer {
    const val FAJR = "fajr"; const val DHUHR = "dhuhr"; const val ASR = "asr"
    const val MAGHRIB = "maghrib"; const val ISHA = "isha"
    val all = listOf(FAJR, DHUHR, ASR, MAGHRIB, ISHA)

    fun name(key: String, date: LocalDate, lang: String): String = when (key) {
        FAJR -> if (lang == "ar") "الفجر" else "Fajr"
        DHUHR -> if (date.dayOfWeek == DayOfWeek.FRIDAY) (if (lang == "ar") "الجمعة" else "Jumu'ah")
            else (if (lang == "ar") "الظهر" else "Dhuhr")
        ASR -> if (lang == "ar") "العصر" else "Asr"
        MAGHRIB -> if (lang == "ar") "المغرب" else "Maghrib"
        else -> if (lang == "ar") "العشاء" else "Isha"
    }
}

object PrayerStatus {
    const val JAMAA = "jamaa"; const val ON_TIME = "ontime"
    const val LATE = "late"; const val QADAA = "qadaa"
    val all = listOf(JAMAA, ON_TIME, LATE, QADAA)

    fun name(key: String, lang: String): String = when (key) {
        JAMAA -> if (lang == "ar") "جماعة" else "In group"
        ON_TIME -> if (lang == "ar") "في وقتها" else "On time"
        LATE -> if (lang == "ar") "متأخرة" else "Late"
        else -> if (lang == "ar") "قضاء" else "Made up"
    }
}

object Adhkar {
    const val MORNING = "morning"; const val EVENING = "evening"; const val SLEEP = "sleep"
    val all = listOf(MORNING, EVENING, SLEEP)
    fun name(key: String, lang: String): String = when (key) {
        MORNING -> if (lang == "ar") "أذكار الصباح" else "Morning adhkar"
        EVENING -> if (lang == "ar") "أذكار المساء" else "Evening adhkar"
        else -> if (lang == "ar") "أذكار النوم" else "Sleep adhkar"
    }
}

/** What was done on one day. One record per day, so days merge cleanly if sync is added. */
data class DayLog(
    val epochDay: Long,
    val prayers: Map<String, String> = emptyMap(), // Prayer key -> PrayerStatus
    val wirdPages: Int = 0,
    val adhkar: Set<String> = emptySet(),
    val fasting: Boolean = false,
    val updatedAt: Long = 0,
)

object PlanKind {
    const val WORK = "work"; const val STUDY = "study"; const val OTHER = "other"
    val all = listOf(WORK, STUDY, OTHER)
}

object Repeat {
    const val DAILY = "daily"; const val WORKDAYS = "workdays"; const val WEEKLY = "weekly"
    val all = listOf(DAILY, WORKDAYS, WEEKLY)

    /** The next day after [from] that is not already in the past. Workdays are Sunday to Thursday. */
    fun next(repeat: String, from: LocalDate, today: LocalDate): LocalDate? {
        if (repeat !in all) return null
        var d = from
        do {
            d = d.plusDays(if (repeat == WEEKLY) 7 else 1)
            while (repeat == WORKDAYS && (d.dayOfWeek == DayOfWeek.FRIDAY || d.dayOfWeek == DayOfWeek.SATURDAY)) d = d.plusDays(1)
        } while (d.isBefore(today))
        return d
    }
}

/** A task, study session or appointment. */
data class PlanItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val kind: String = PlanKind.WORK,
    val epochDay: Long? = null,   // null = no date yet
    val minute: Int? = null,      // minutes from midnight; null = any time that day
    val durationMin: Int? = null,
    val doneAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deleted: Boolean = false,
    val steps: List<Step> = emptyList(),
    val note: String = "",
    val ticket: String = "",      // e.g. a Jira key, typed by hand
    val waitingOn: String = "",   // not blank = blocked on someone or something
    val courseId: String? = null,
    val repeat: String = "",      // one of Repeat, blank = once
    val fromId: String? = null,   // the finished item this one repeats
) { val done: Boolean get() = doneAt != null }

data class LifeData(
    val cityKey: String = "giza",
    val prayerAdjust: Map<String, Int> = emptyMap(), // Prayer key -> minutes
    val hijriOffset: Int = 0,
    val quranTotal: Int = 0,       // pages read overall; 604 pages = one khatma
    val wirdTarget: Int = 5,
    val days: List<DayLog> = emptyList(),
    val plan: List<PlanItem> = emptyList(),
    val courses: List<Course> = emptyList(),
    val skills: List<Skill> = emptyList(),
    val problems: List<Problem> = emptyList(),
    val focus: List<FocusLog> = emptyList(),
    val activeFocus: ActiveFocus? = null,
    val gym: GymData = GymData(),
    val workHours: Int = 6,         // hours a day for planned work
    val studyGoalMin: Int = 360,    // study goal per week
    val notifyPrayers: Set<String> = emptySet(),
    val notifyPlan: Boolean = false,
    val alertsAsked: Boolean = false, // the "turn on alerts" card was answered
    val notes: List<StudyNote> = emptyList(),           // the study file
    val suggestions: List<StudySuggestion> = emptyList(),    // from assistants; nothing applies before it is accepted
) {
    fun day(epochDay: Long): DayLog = days.firstOrNull { it.epochDay == epochDay } ?: DayLog(epochDay)
    val livePlan: List<PlanItem> get() = plan.filter { !it.deleted }
    val khatmas: Int get() = quranTotal / Quran.PAGES
    val khatmaPages: Int get() = quranTotal % Quran.PAGES
    /** The page to read next, 1..604. */
    val nextPage: Int get() = khatmaPages + 1

    private fun withDay(epochDay: Long, change: (DayLog) -> DayLog): LifeData {
        val next = change(day(epochDay)).copy(updatedAt = System.currentTimeMillis())
        return copy(days = (days.filter { it.epochDay != epochDay } + next).sortedBy { it.epochDay })
    }

    /** Null [status] clears the entry. */
    fun withPrayer(epochDay: Long, prayer: String, status: String?): LifeData = withDay(epochDay) {
        it.copy(prayers = if (status == null) it.prayers - prayer else it.prayers + (prayer to status))
    }

    fun withAdhkar(epochDay: Long, key: String, done: Boolean): LifeData = withDay(epochDay) {
        it.copy(adhkar = if (done) it.adhkar + key else it.adhkar - key)
    }

    fun withFasting(epochDay: Long, on: Boolean): LifeData = withDay(epochDay) { it.copy(fasting = on) }

    /** Add (or take back) pages read today; never below zero for the day. */
    fun withWird(epochDay: Long, delta: Int): LifeData {
        val before = day(epochDay).wirdPages
        val after = (before + delta).coerceAtLeast(0)
        val applied = after - before
        return withDay(epochDay) { it.copy(wirdPages = after) }
            .copy(quranTotal = (quranTotal + applied).coerceAtLeast(0))
    }

    /** Say where the reader already is, without counting those pages as read today. */
    fun withNextPage(page: Int): LifeData =
        copy(quranTotal = khatmas * Quran.PAGES + (page.coerceIn(1, Quran.PAGES) - 1))

    fun withItem(item: PlanItem): LifeData {
        val next = item.copy(updatedAt = System.currentTimeMillis())
        return copy(plan = if (plan.any { it.id == item.id }) plan.map { if (it.id == item.id) next else it } else plan + next)
    }

    /** Finishing a repeating item adds its next one; taking that back removes it again. */
    fun withItemDone(id: String, done: Boolean, today: LocalDate = LocalDate.now()): LifeData {
        val item = plan.firstOrNull { it.id == id } ?: return this
        if (item.done == done) return this
        val ms = System.currentTimeMillis()
        val marked = plan.map { if (it.id == id) it.copy(doneAt = if (done) ms else null, updatedAt = ms) else it }
        if (!done) return copy(plan = marked.filterNot { it.fromId == id && !it.done })
        val next = Repeat.next(item.repeat, item.epochDay?.let { LocalDate.ofEpochDay(it) } ?: today, today) ?: return copy(plan = marked)
        return copy(plan = marked + item.copy(id = UUID.randomUUID().toString(), epochDay = next.toEpochDay(), doneAt = null, fromId = id,
            steps = item.steps.map { it.copy(done = false) }, waitingOn = "", createdAt = ms, updatedAt = ms))
    }

    val liveCourses: List<Course> get() = courses.filter { !it.deleted }
    val liveSkills: List<Skill> get() = skills.filter { !it.deleted }
    val liveProblems: List<Problem> get() = problems.filter { !it.deleted }

    fun withCourse(c: Course): LifeData { val n = c.copy(updatedAt = System.currentTimeMillis())
        return copy(courses = if (courses.any { it.id == c.id }) courses.map { if (it.id == c.id) n else it } else courses + n) }
    fun withSkill(s: Skill): LifeData =
        copy(skills = if (skills.any { it.id == s.id }) skills.map { if (it.id == s.id) s else it } else skills + s)
    fun withProblem(p: Problem): LifeData { val n = p.copy(updatedAt = System.currentTimeMillis())
        return copy(problems = if (problems.any { it.id == p.id }) problems.map { if (it.id == p.id) n else it } else problems + n) }

    fun focusMinutes(kind: String, days: LongRange): Int = focus.filter { it.kind == kind && it.epochDay in days }.sumOf { it.minutes }

    /** Stop the timer and log the time, if it ran for at least a minute. */
    fun finishFocus(now: Long, epochDay: Long): LifeData {
        val f = activeFocus ?: return this
        val min = f.minutesToLog(now)
        return copy(activeFocus = null,
            focus = if (min < 1) focus else focus + FocusLog(epochDay = epochDay, minutes = min, kind = f.kind, refId = f.refId))
    }

    fun withItemDeleted(id: String, deleted: Boolean = true): LifeData = copy(plan = plan.map {
        if (it.id != id) it else it.copy(deleted = deleted, updatedAt = System.currentTimeMillis())
    })
}

// ---------------------------------------------------------------------------
// Prayer times
// ---------------------------------------------------------------------------

data class City(val key: String, val nameEn: String, val nameAr: String, val lat: Double, val lon: Double) {
    fun name(lang: String) = if (lang == "ar") nameAr else nameEn
}

object Cities {
    val all = listOf(
        City("cairo", "Cairo", "القاهرة", 30.0444, 31.2357),
        City("giza", "Giza", "الجيزة", 30.0131, 31.2089),
        City("alexandria", "Alexandria", "الإسكندرية", 31.2001, 29.9187),
        City("mansoura", "Mansoura", "المنصورة", 31.0409, 31.3785),
        City("tanta", "Tanta", "طنطا", 30.7865, 31.0004),
        City("ismailia", "Ismailia", "الإسماعيلية", 30.5965, 32.2715),
        City("suez", "Suez", "السويس", 29.9668, 32.5498),
        City("portsaid", "Port Said", "بورسعيد", 31.2653, 32.3019),
        City("hurghada", "Hurghada", "الغردقة", 27.2579, 33.8116),
        City("assiut", "Assiut", "أسيوط", 27.1809, 31.1837),
        City("luxor", "Luxor", "الأقصر", 25.6872, 32.6396),
        City("aswan", "Aswan", "أسوان", 24.0889, 32.8998),
    )
    fun of(key: String): City = all.firstOrNull { it.key == key } ?: all[1]
}

/**
 * Egyptian General Authority of Survey angles: Fajr 19.5°, Isha 17.5°; Asr at
 * one shadow length. Within a minute of the timetables published in the press
 * (see LifeTest.matchesPublishedEgyptianTimes).
 */
object PrayerTimes {
    private const val FAJR_ANGLE = 19.5
    private const val ISHA_ANGLE = 17.5
    private const val HORIZON = 0.833
    private fun rad(d: Double) = Math.toRadians(d)
    private fun deg(r: Double) = Math.toDegrees(r)
    private fun fix(a: Double, m: Double): Double { val r = a - m * floor(a / m); return if (r < 0) r + m else r }

    /** Sun declination (degrees) and equation of time (hours) for a Julian date. */
    private fun sun(jd: Double): Pair<Double, Double> {
        val d = jd - 2451545.0
        val g = fix(357.529 + 0.98560028 * d, 360.0)
        val q = fix(280.459 + 0.98564736 * d, 360.0)
        val l = fix(q + 1.915 * sin(rad(g)) + 0.020 * sin(rad(2 * g)), 360.0)
        val e = 23.439 - 0.00000036 * d
        val ra = fix(deg(atan2(cos(rad(e)) * sin(rad(l)), cos(rad(l)))) / 15, 24.0)
        var eqt = q / 15 - ra
        if (eqt > 12) eqt -= 24 else if (eqt < -12) eqt += 24
        return deg(asin(sin(rad(e)) * sin(rad(l)))) to eqt
    }

    /** Minutes from local midnight for each prayer. */
    fun compute(date: LocalDate, city: City, zone: ZoneId = ZoneId.systemDefault(),
                adjust: Map<String, Int> = emptyMap()): Map<String, Int> {
        val jd0 = date.toEpochDay() + 2440587.5 - city.lon / 360.0
        val offset = zone.rules.getOffset(date.atTime(12, 0).atZone(zone).toInstant()).totalSeconds / 3600.0
        fun noon(h: Double) = 12 - sun(jd0 + h / 24).second
        fun angle(a: Double, h: Double, before: Boolean): Double {
            val decl = sun(jd0 + h / 24).first
            val c = (-sin(rad(a)) - sin(rad(decl)) * sin(rad(city.lat))) / (cos(rad(decl)) * cos(rad(city.lat)))
            val t = deg(acos(c.coerceIn(-1.0, 1.0))) / 15
            return noon(h) + if (before) -t else t
        }
        fun asr(h: Double): Double {
            val decl = sun(jd0 + h / 24).first
            return angle(-deg(atan(1 / (1 + tan(rad(abs(city.lat - decl)))))), h, false)
        }
        var f = 5.0; var d = 12.0; var a = 13.0; var m = 18.0; var i = 18.0
        repeat(3) {
            f = angle(FAJR_ANGLE, f, true); d = noon(d); a = asr(a)
            m = angle(HORIZON, m, false); i = angle(ISHA_ANGLE, i, false)
        }
        fun min(key: String, h: Double) =
            ((h + offset - city.lon / 15) * 60).roundToInt() + (adjust[key] ?: 0)
        return mapOf(
            Prayer.FAJR to min(Prayer.FAJR, f),
            Prayer.DHUHR to min(Prayer.DHUHR, d),
            Prayer.ASR to min(Prayer.ASR, a),
            Prayer.MAGHRIB to min(Prayer.MAGHRIB, m),
            Prayer.ISHA to min(Prayer.ISHA, i),
        )
    }

    fun forDay(life: LifeData, date: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Map<String, Int> =
        compute(date, Cities.of(life.cityKey), zone, life.prayerAdjust)

    data class Next(val prayer: String, val date: LocalDate, val minute: Int, val inMinutes: Int)

    /** The next prayer after [now]; after Isha that is tomorrow's Fajr. */
    fun next(life: LifeData, now: LocalDateTime, zone: ZoneId = ZoneId.systemDefault()): Next {
        val today = now.toLocalDate()
        val nowMin = now.hour * 60 + now.minute
        val times = forDay(life, today, zone)
        Prayer.all.firstOrNull { times.getValue(it) > nowMin }?.let {
            return Next(it, today, times.getValue(it), times.getValue(it) - nowMin)
        }
        val tomorrow = today.plusDays(1)
        val fajr = forDay(life, tomorrow, zone).getValue(Prayer.FAJR)
        return Next(Prayer.FAJR, tomorrow, fajr, fajr + 24 * 60 - nowMin)
    }
}

// ---------------------------------------------------------------------------
// Hijri calendar and voluntary fasting
// ---------------------------------------------------------------------------

data class Hijri(val day: Int, val month: Int, val year: Int) {
    fun label(lang: String): String =
        if (lang == "ar") "${Digits.of(day, "ar")} ${monthsAr[month - 1]} ${Digits.of(year, "ar")}"
        else "$day ${monthsEn[month - 1]} $year"

    companion object {
        private val monthsAr = listOf("محرم", "صفر", "ربيع الأول", "ربيع الآخر", "جمادى الأولى", "جمادى الآخرة",
            "رجب", "شعبان", "رمضان", "شوال", "ذو القعدة", "ذو الحجة")
        private val monthsEn = listOf("Muharram", "Safar", "Rabi I", "Rabi II", "Jumada I", "Jumada II",
            "Rajab", "Sha'ban", "Ramadan", "Shawwal", "Dhu al-Qi'dah", "Dhu al-Hijjah")

        /** Umm al-Qura calendar; [offset] days matches the local moon sighting. */
        fun of(date: LocalDate, offset: Int = 0): Hijri {
            val h = HijrahDate.from(date.plusDays(offset.toLong()))
            return Hijri(h.get(ChronoField.DAY_OF_MONTH), h.get(ChronoField.MONTH_OF_YEAR), h.get(ChronoField.YEAR))
        }

        /** First day of the next Ramadan strictly after [date]. */
        fun nextRamadan(date: LocalDate, offset: Int = 0): LocalDate {
            var d = date.plusDays(1)
            repeat(400) {
                val h = of(d, offset)
                if (h.month == 9 && h.day == 1) return d
                d = d.plusDays(1)
            }
            return d
        }
    }
}

object Fasting {
    enum class Reason { MONDAY, THURSDAY, WHITE_DAY }

    /** Why [date] is a recommended voluntary fast, or null. Never on Eid, Tashreeq or in Ramadan. */
    fun suggestion(date: LocalDate, hijriOffset: Int = 0): Reason? {
        val h = Hijri.of(date, hijriOffset)
        if (h.month == 9) return null
        if (h.month == 10 && h.day == 1) return null
        if (h.month == 12 && h.day in 10..13) return null
        return when {
            h.day in 13..15 -> Reason.WHITE_DAY
            date.dayOfWeek == DayOfWeek.MONDAY -> Reason.MONDAY
            date.dayOfWeek == DayOfWeek.THURSDAY -> Reason.THURSDAY
            else -> null
        }
    }
}

// ---------------------------------------------------------------------------
// Quran
// ---------------------------------------------------------------------------

/** Page numbers of the 604-page Madinah mushaf. */
object Quran {
    const val PAGES = 604
    private val juzStart = intArrayOf(1, 22, 42, 62, 82, 102, 121, 142, 162, 182, 201, 222, 242, 262, 282,
        302, 322, 342, 362, 382, 402, 422, 442, 462, 482, 502, 522, 542, 562, 582)
    private val surahStart = intArrayOf(1, 2, 50, 77, 106, 128, 151, 177, 187, 208, 221, 235, 249, 255, 262, 267,
        282, 293, 305, 312, 322, 332, 342, 350, 359, 367, 377, 385, 396, 404, 411, 415, 418, 428, 434, 440, 446,
        453, 458, 467, 477, 483, 489, 496, 499, 502, 507, 511, 515, 518, 520, 523, 526, 528, 531, 534, 537, 542,
        545, 549, 551, 553, 554, 556, 558, 560, 562, 564, 566, 568, 570, 572, 574, 575, 577, 578, 580, 582, 583,
        585, 586, 587, 587, 589, 590, 591, 591, 592, 593, 594, 595, 595, 596, 596, 597, 597, 598, 598, 599, 599,
        600, 600, 601, 601, 601, 602, 602, 602, 603, 603, 603, 604, 604, 604)
    private val surahAr = ("الفاتحة|البقرة|آل عمران|النساء|المائدة|الأنعام|الأعراف|الأنفال|التوبة|يونس|هود|يوسف|" +
        "الرعد|إبراهيم|الحجر|النحل|الإسراء|الكهف|مريم|طه|الأنبياء|الحج|المؤمنون|النور|الفرقان|الشعراء|النمل|" +
        "القصص|العنكبوت|الروم|لقمان|السجدة|الأحزاب|سبأ|فاطر|يس|الصافات|ص|الزمر|غافر|فصلت|الشورى|الزخرف|" +
        "الدخان|الجاثية|الأحقاف|محمد|الفتح|الحجرات|ق|الذاريات|الطور|النجم|القمر|الرحمن|الواقعة|الحديد|" +
        "المجادلة|الحشر|الممتحنة|الصف|الجمعة|المنافقون|التغابن|الطلاق|التحريم|الملك|القلم|الحاقة|المعارج|" +
        "نوح|الجن|المزمل|المدثر|القيامة|الإنسان|المرسلات|النبأ|النازعات|عبس|التكوير|الانفطار|المطففين|" +
        "الانشقاق|البروج|الطارق|الأعلى|الغاشية|الفجر|البلد|الشمس|الليل|الضحى|الشرح|التين|العلق|القدر|" +
        "البينة|الزلزلة|العاديات|القارعة|التكاثر|العصر|الهمزة|الفيل|قريش|الماعون|الكوثر|الكافرون|النصر|" +
        "المسد|الإخلاص|الفلق|الناس").split("|")
    private val surahEn = ("Al-Fatihah|Al-Baqarah|Aal Imran|An-Nisa|Al-Ma'idah|Al-An'am|Al-A'raf|Al-Anfal|At-Tawbah|" +
        "Yunus|Hud|Yusuf|Ar-Ra'd|Ibrahim|Al-Hijr|An-Nahl|Al-Isra|Al-Kahf|Maryam|Ta-Ha|Al-Anbiya|Al-Hajj|" +
        "Al-Mu'minun|An-Nur|Al-Furqan|Ash-Shu'ara|An-Naml|Al-Qasas|Al-Ankabut|Ar-Rum|Luqman|As-Sajdah|" +
        "Al-Ahzab|Saba|Fatir|Ya-Sin|As-Saffat|Sad|Az-Zumar|Ghafir|Fussilat|Ash-Shura|Az-Zukhruf|Ad-Dukhan|" +
        "Al-Jathiyah|Al-Ahqaf|Muhammad|Al-Fath|Al-Hujurat|Qaf|Adh-Dhariyat|At-Tur|An-Najm|Al-Qamar|Ar-Rahman|" +
        "Al-Waqi'ah|Al-Hadid|Al-Mujadilah|Al-Hashr|Al-Mumtahanah|As-Saff|Al-Jumu'ah|Al-Munafiqun|At-Taghabun|" +
        "At-Talaq|At-Tahrim|Al-Mulk|Al-Qalam|Al-Haqqah|Al-Ma'arij|Nuh|Al-Jinn|Al-Muzzammil|Al-Muddaththir|" +
        "Al-Qiyamah|Al-Insan|Al-Mursalat|An-Naba|An-Nazi'at|Abasa|At-Takwir|Al-Infitar|Al-Mutaffifin|" +
        "Al-Inshiqaq|Al-Buruj|At-Tariq|Al-A'la|Al-Ghashiyah|Al-Fajr|Al-Balad|Ash-Shams|Al-Layl|Ad-Duha|" +
        "Ash-Sharh|At-Tin|Al-Alaq|Al-Qadr|Al-Bayyinah|Az-Zalzalah|Al-Adiyat|Al-Qari'ah|At-Takathur|Al-Asr|" +
        "Al-Humazah|Al-Fil|Quraysh|Al-Ma'un|Al-Kawthar|Al-Kafirun|An-Nasr|Al-Masad|Al-Ikhlas|Al-Falaq|An-Nas")
        .split("|")

    fun juzOf(page: Int): Int = juzStart.count { it <= page }.coerceAtLeast(1)
    fun juzFirstPage(juz: Int): Int = juzStart[juz - 1]
    /** The last surah that starts on or before [page]. */
    fun surahOf(page: Int, lang: String): String {
        val i = surahStart.count { it <= page }.coerceAtLeast(1) - 1
        return if (lang == "ar") surahAr[i] else surahEn[i]
    }

    /** The day the current khatma ends at [target] pages a day; today counts for at least the target. */
    fun finishDate(life: LifeData, today: LocalDate, target: Int = life.wirdTarget): LocalDate {
        val readToday = life.day(today.toEpochDay()).wirdPages
        val leftAfterToday = PAGES - life.khatmaPages - (target - readToday).coerceAtLeast(0)
        if (leftAfterToday <= 0 || target <= 0) return today
        return today.plusDays(((leftAfterToday + target - 1) / target).toLong())
    }

    /** Pages a day (from today) that finish the khatma the day before [deadline]. */
    fun pagesPerDayToFinishBefore(life: LifeData, today: LocalDate, deadline: LocalDate): Int {
        val days = (deadline.toEpochDay() - today.toEpochDay()).toInt()
        if (days <= 0) return PAGES
        val left = PAGES - life.khatmaPages + life.day(today.toEpochDay()).wirdPages.coerceAtMost(life.khatmaPages)
        return ((left + days - 1) / days).coerceAtLeast(1)
    }
}

// ---------------------------------------------------------------------------
// The day as one timeline
// ---------------------------------------------------------------------------

sealed interface DayEntry {
    /** Minutes from midnight. */
    val minute: Int
    data class PrayerEntry(override val minute: Int, val prayer: String, val status: String?) : DayEntry
    data class AdhkarEntry(override val minute: Int, val key: String, val done: Boolean) : DayEntry
    data class WirdEntry(override val minute: Int, val pages: Int, val target: Int) : DayEntry
    data class ItemEntry(override val minute: Int, val item: PlanItem) : DayEntry
    data class NowEntry(override val minute: Int) : DayEntry
}

data class DayView(
    val timeline: List<DayEntry>,
    val anytime: List<PlanItem>, // today without a time, plus unfinished items from earlier days
    val done: Int,
    val total: Int,
)

object DayPlan {
    fun build(life: LifeData, now: LocalDateTime, zone: ZoneId = ZoneId.systemDefault()): DayView {
        val today = now.toLocalDate()
        val epochDay = today.toEpochDay()
        val log = life.day(epochDay)
        val times = PrayerTimes.forDay(life, today, zone)
        val items = life.livePlan.filter { it.epochDay == epochDay }
        val overdue = life.livePlan.filter { it.epochDay != null && it.epochDay < epochDay && !it.done }

        // Same minute: the prayer first, then what follows it, then items.
        val ranked = buildList {
            Prayer.all.forEach { add(0 to DayEntry.PrayerEntry(times.getValue(it), it, log.prayers[it])) }
            add(1 to DayEntry.AdhkarEntry(times.getValue(Prayer.FAJR), Adhkar.MORNING, Adhkar.MORNING in log.adhkar))
            add(1 to DayEntry.AdhkarEntry(times.getValue(Prayer.ASR), Adhkar.EVENING, Adhkar.EVENING in log.adhkar))
            add(2 to DayEntry.WirdEntry(times.getValue(Prayer.MAGHRIB), log.wirdPages, life.wirdTarget))
            items.forEach { i -> i.minute?.let { add(3 to DayEntry.ItemEntry(it, i)) } }
            add(4 to DayEntry.NowEntry(now.hour * 60 + now.minute))
        }
        val timeline = ranked.sortedWith(compareBy({ it.second.minute }, { it.first })).map { it.second }
        val anytime = overdue.sortedBy { it.epochDay } + items.filter { it.minute == null }
        val done = log.prayers.size + listOf(Adhkar.MORNING, Adhkar.EVENING).count { it in log.adhkar } +
            (if (log.wirdPages >= life.wirdTarget) 1 else 0) + (items + overdue).count { it.done }
        return DayView(timeline, anytime, done, Prayer.all.size + 3 + items.size + overdue.size)
    }
}

// ---------------------------------------------------------------------------
// Text helpers
// ---------------------------------------------------------------------------

object Digits {
    fun of(n: Int, lang: String): String = localize(n.toString(), lang)
    fun localize(s: String, lang: String): String =
        if (lang != "ar") s else s.map { if (it in '0'..'9') '٠' + (it - '0') else it }.joinToString("")

    /** 12-hour clock: "2:44 PM" in English, "٢:٤٤ م" in Arabic; [marker] false drops the am/pm part. */
    fun time(minute: Int, lang: String, marker: Boolean = true): String {
        val m = ((minute % 1440) + 1440) % 1440
        val h = (m / 60 + 11) % 12 + 1
        val base = localize("$h:${(m % 60).toString().padStart(2, '0')}", lang)
        if (!marker) return base
        val pm = m >= 720
        return "$base " + if (lang == "ar") (if (pm) "م" else "ص") else (if (pm) "PM" else "AM")
    }

    /** "in 1 h 12 min" / "بعد ساعة و١٢ دقيقة". */
    fun until(minutes: Int, lang: String): String {
        val h = minutes / 60; val m = minutes % 60
        if (lang != "ar") return "in " + listOfNotNull(
            if (h > 0) "$h h" else null, if (m > 0 || h == 0) "$m min" else null).joinToString(" ")
        val hours = when (h) { 0 -> null; 1 -> "ساعة"; 2 -> "ساعتين"
            in 3..10 -> "${of(h, lang)} ساعات"; else -> "${of(h, lang)} ساعة" }
        val mins = when (m) { 0 -> if (h == 0) "أقل من دقيقة" else null; 1 -> "دقيقة"; 2 -> "دقيقتين"
            in 3..10 -> "${of(m, lang)} دقايق"; else -> "${of(m, lang)} دقيقة" }
        return "بعد " + listOfNotNull(hours, mins).joinToString(" و")
    }

    /** "5 pages" / "٥ صفحات". */
    fun pages(n: Int, lang: String): String = if (lang != "ar") (if (n == 1) "1 page" else "$n pages") else when (n) {
        1 -> "صفحة"; 2 -> "صفحتين"; in 3..10 -> "${of(n, lang)} صفحات"; else -> "${of(n, lang)} صفحة"
    }
}

// ---------------------------------------------------------------------------
// JSON
// ---------------------------------------------------------------------------

object LifeCodec {
    fun encode(l: LifeData): JSONObject = JSONObject().apply {
        put("cityKey", l.cityKey); put("hijriOffset", l.hijriOffset)
        put("quranTotal", l.quranTotal); put("wirdTarget", l.wirdTarget)
        put("prayerAdjust", JSONObject().also { o -> l.prayerAdjust.forEach { (k, v) -> o.put(k, v) } })
        put("days", JSONArray().also { a -> l.days.forEach { d -> a.put(JSONObject()
            .put("epochDay", d.epochDay).put("wirdPages", d.wirdPages).put("fasting", d.fasting)
            .put("updatedAt", d.updatedAt)
            .put("prayers", JSONObject().also { o -> d.prayers.forEach { (k, v) -> o.put(k, v) } })
            .put("adhkar", JSONArray().also { x -> d.adhkar.forEach { x.put(it) } })) } })
        put("plan", JSONArray().also { a -> l.plan.forEach { p -> a.put(JSONObject()
            .put("id", p.id).put("title", p.title).put("kind", p.kind)
            .put("epochDay", p.epochDay ?: JSONObject.NULL).put("minute", p.minute ?: JSONObject.NULL)
            .put("durationMin", p.durationMin ?: JSONObject.NULL).put("doneAt", p.doneAt ?: JSONObject.NULL)
            .put("createdAt", p.createdAt).put("updatedAt", p.updatedAt).put("deleted", p.deleted)
            .put("steps", MoreCodec.steps(p.steps)).put("note", p.note).put("ticket", p.ticket)
            .put("repeat", p.repeat).put("fromId", p.fromId ?: JSONObject.NULL).put("waitingOn", p.waitingOn).put("courseId", p.courseId ?: JSONObject.NULL)) } })
        MoreCodec.encode(l, this)
    }

    private fun JSONArray?.objs(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
    private fun JSONObject.longOrNull(k: String): Long? = if (!has(k) || isNull(k)) null else optLong(k)
    private fun JSONObject.intOrNull(k: String): Int? = if (!has(k) || isNull(k)) null else optInt(k)
    private fun JSONObject?.keyList(): List<String> = this?.keys()?.asSequence()?.toList() ?: emptyList()

    fun decode(o: JSONObject?): LifeData {
        if (o == null) return LifeData()
        val adjust = o.optJSONObject("prayerAdjust")
        return MoreCodec.decode(LifeData(
            cityKey = Cities.of(o.optString("cityKey")).key,
            prayerAdjust = adjust.keyList().filter { it in Prayer.all }.associateWith { adjust!!.optInt(it) }
                .filterValues { it != 0 },
            hijriOffset = o.optInt("hijriOffset").coerceIn(-2, 2),
            quranTotal = o.optInt("quranTotal").coerceAtLeast(0),
            wirdTarget = o.optInt("wirdTarget", 5).coerceIn(1, Quran.PAGES),
            days = o.optJSONArray("days").objs().map { d ->
                val prayers = d.optJSONObject("prayers")
                val adhkar = d.optJSONArray("adhkar")
                DayLog(
                    epochDay = d.optLong("epochDay"),
                    prayers = prayers.keyList().filter { it in Prayer.all }
                        .associateWith { prayers!!.optString(it) }.filterValues { it in PrayerStatus.all },
                    wirdPages = d.optInt("wirdPages").coerceAtLeast(0),
                    adhkar = if (adhkar == null) emptySet()
                        else (0 until adhkar.length()).map { adhkar.optString(it) }.filter { it in Adhkar.all }.toSet(),
                    fasting = d.optBoolean("fasting"), updatedAt = d.optLong("updatedAt"))
            }.distinctBy { it.epochDay }.sortedBy { it.epochDay },
            plan = o.optJSONArray("plan").objs().filter { it.optString("title").isNotBlank() }.map { p ->
                PlanItem(
                    id = p.optString("id").ifBlank { UUID.randomUUID().toString() }, title = p.optString("title"),
                    kind = p.optString("kind").takeIf { it in PlanKind.all } ?: PlanKind.OTHER,
                    epochDay = p.longOrNull("epochDay"), minute = p.intOrNull("minute")?.coerceIn(0, 1439),
                    durationMin = p.intOrNull("durationMin"), doneAt = p.longOrNull("doneAt"),
                    createdAt = p.optLong("createdAt"), updatedAt = p.optLong("updatedAt"),
                    deleted = p.optBoolean("deleted"),
                    steps = MoreCodec.stepsOf(p), note = p.optString("note"), ticket = p.optString("ticket"),
                    waitingOn = p.optString("waitingOn"), repeat = p.optString("repeat").takeIf { it in Repeat.all } ?: "",
                    fromId = if (p.isNull("fromId")) null else p.optString("fromId").ifBlank { null },
                    courseId = if (p.isNull("courseId")) null else p.optString("courseId").ifBlank { null })
            },
        ), o)
    }
}
