package com.pocketledger.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/**
 * One sentence, several things: "دفعت ١٢٠ في الغدا، وفكرني أراجع الـ PR بكرة الساعة ١٠، وذاكرت ساعة".
 * Runs on the phone with plain rules. Anything that is not clearly a task,
 * study, wird or prayer is left for the money parser, which has its own preview.
 */
sealed interface QuickPart {
    data class Task(val item: PlanItem) : QuickPart
    data class Studied(val minutes: Int, val epochDay: Long) : QuickPart
    data class Wird(val pages: Int) : QuickPart
    data class Prayed(val prayer: String, val status: String) : QuickPart
}

data class QuickResult(val parts: List<QuickPart>, val moneyText: String)

object QuickSentence {
    private val remind = listOf("فكرني", "فكّرني", "افتكر", "ذكرني", "ذكّرني", "لازم", "محتاج", "عايز", "remind me to", "remind me", "i need to",
        "need to", "todo", "to do", "task", "مهمة")
    private val meeting = listOf("اجتماع", "ميتنج", "ميتينج", "معاد", "ميعاد", "meeting", "appointment", "call with", "مكالمة")
    private val studied = listOf("ذاكرت", "درست", "studied")
    private val study = listOf("هذاكر", "اذاكر", "أذاكر", "مذاكرة", "ادرس", "أدرس", "محاضرة", "كورس", "study", "lecture", "course")
    private val read = listOf("قريت", "قرأت", "read")
    private val prayed = listOf("صليت", "صلّيت", "prayed")
    private val pageWords = listOf("صفحة", "صفحات", "صفحتين", "page", "pages")
    private val prayers = mapOf("الفجر" to Prayer.FAJR, "fajr" to Prayer.FAJR, "الظهر" to Prayer.DHUHR, "الضهر" to Prayer.DHUHR,
        "الجمعة" to Prayer.DHUHR, "dhuhr" to Prayer.DHUHR, "jumuah" to Prayer.DHUHR, "العصر" to Prayer.ASR, "asr" to Prayer.ASR,
        "المغرب" to Prayer.MAGHRIB, "maghrib" to Prayer.MAGHRIB, "العشاء" to Prayer.ISHA, "العشا" to Prayer.ISHA, "isha" to Prayer.ISHA)
    private val weekdays = mapOf("السبت" to 6, "الأحد" to 7, "الاحد" to 7, "الاثنين" to 1, "الإثنين" to 1, "الاتنين" to 1, "الإتنين" to 1,
        "الثلاثاء" to 2, "التلات" to 2, "الأربعاء" to 3, "الاربعاء" to 3, "الأربع" to 3, "الاربع" to 3, "الخميس" to 4, "الجمعة" to 5,
        "saturday" to 6, "sunday" to 7, "monday" to 1, "tuesday" to 2, "wednesday" to 3, "thursday" to 4, "friday" to 5)
    private val moneyVerbs = listOf("دفعت", "صرفت", "اشتريت", "حولت", "حوّلت", "سحبت", "قبضت", "استلمت", "حاسبت", "سلفت", "استلفت",
        "paid", "spent", "bought", "moved", "transferred", "withdrew", "received", "earned", "lent", "borrowed")
    private val starters = remind + meeting + studied + study + read + prayed + moneyVerbs

    private fun digits(s: String) = s.map { if (it in '٠'..'٩') '0' + (it - '٠') else it }.joinToString("")
    private fun hasWord(t: String, w: String) = Regex("(?<![\\p{L}\\p{N}])(?:و|ب|ل)?${Regex.escape(w)}(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE).containsMatchIn(t)
    private fun any(t: String, l: List<String>) = l.any { hasWord(t, it) }

    /** Split on punctuation, and on "و"/"and" only where the next word starts a new thing. */
    fun clauses(text: String): List<String> {
        val alt = starters.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
        val marked = digits(text)
            .replace(Regex("\\s*[،;؛\\n]\\s*|\\s*,\\s+|\\.\\s+"), "\u0001")
            .replace(Regex("\\s+(?:و\\s*|and\\s+(?:i\\s+)?|then\\s+|وبعدين\\s+)(?=(?:$alt)(?![\\p{L}\\p{N}]))", RegexOption.IGNORE_CASE), "\u0001")
        return marked.split('\u0001').map { it.trim().trimEnd('.').trim() }.filter { it.isNotBlank() }
            .map { c -> c.replace(Regex("^(?:و\\s*)(?=(?:$alt)(?![\\p{L}\\p{N}]))"), "") }
    }

    fun parse(text: String, now: LocalDateTime, life: LifeData, zone: ZoneId = ZoneId.systemDefault()): QuickResult {
        val parts = mutableListOf<QuickPart>()
        val money = mutableListOf<String>()
        for (c in clauses(text)) {
            val isMoney = any(c, moneyVerbs)
            val number = Regex("\\d+").find(c)?.value?.toIntOrNull()
            val prayer = prayers.entries.firstOrNull { hasWord(c, it.key) }?.value
            when {
                isMoney -> money += c
                any(c, prayed) && prayer != null -> parts += QuickPart.Prayed(prayer, when {
                    any(c, listOf("جماعة", "in group", "jamaa", "الجامع", "المسجد", "mosque")) -> PrayerStatus.JAMAA
                    any(c, listOf("قضاء", "made up")) -> PrayerStatus.QADAA
                    any(c, listOf("متأخر", "متأخرة", "late")) -> PrayerStatus.LATE
                    else -> PrayerStatus.ON_TIME
                })
                any(c, read) && any(c, pageWords) -> {
                    val pages = number ?: if (hasWord(c, "صفحتين")) 2 else 1
                    if (pages in 1..Quran.PAGES) parts += QuickPart.Wird(pages)
                }
                any(c, studied) -> parts += QuickPart.Studied(duration(c)?.first ?: 60,
                    if (any(c, listOf("امبارح", "إمبارح", "yesterday"))) now.toLocalDate().toEpochDay() - 1 else now.toLocalDate().toEpochDay())
                any(c, remind) || any(c, meeting) || any(c, study) -> parts += QuickPart.Task(item(c, now, life, zone))
                else -> money += c
            }
        }
        return QuickResult(parts, money.joinToString(if (text.any { it in 'ء'..'ي' }) "، " else ", "))
    }

    /** Minutes, and the matched text. */
    private fun duration(c: String): Pair<Int, String>? {
        val rules = listOf<Pair<String, (MatchResult) -> Int>>(
            "(\\d+(?:\\.\\d+)?)\\s*(?:ساعات|ساعة|ساعه|hours?|hrs?|h)(?![\\p{L}])" to { m -> (m.groupValues[1].toDouble() * 60).toInt() },
            "(\\d+)\\s*(?:دقيقة|دقيقه|دقايق|دقائق|minutes?|mins?|min)(?![\\p{L}])" to { m -> m.groupValues[1].toInt() },
            "(?<![\\p{L}])(?:ساعة|ساعه)\\s+ونص(?![\\p{L}])" to { _ -> 90 },
            "(?<![\\p{L}])ساعتين(?![\\p{L}])" to { _ -> 120 },
            "(?<![\\p{L}])نص\\s+ساعة(?![\\p{L}])|half an hour" to { _ -> 30 },
            "(?<![\\p{L}])ربع\\s+ساعة(?![\\p{L}])" to { _ -> 15 },
            // "ساعة" alone is an hour; "الساعة" is a clock time and does not match.
            "(?<![\\p{L}])(?:ساعة|ساعه)(?![\\p{L}])|an hour" to { _ -> 60 },
        )
        for ((re, f) in rules) Regex(re, RegexOption.IGNORE_CASE).find(c)?.let { m ->
            f(m).takeIf { it in 1..1440 }?.let { return it to m.value } }
        return null
    }

    private fun item(raw: String, now: LocalDateTime, life: LifeData, zone: ZoneId): PlanItem {
        var c = " $raw "
        val today = now.toLocalDate()
        var date: LocalDate? = null
        var minute: Int? = null
        fun cut(m: String) { c = c.replaceFirst(m, " ") }

        // Clock time: "الساعة 10 ونص الصبح", "at 10:30 pm".
        val clock = Regex("(?:الساعة|الساعه|at)\\s*(\\d{1,2})(?::(\\d{2}))?\\s*(ونص|وربع|إلا ربع|الا ربع)?\\s*(am|pm|الصبح|صباحا|بالليل|الليل|مساء|العصر|الضهر|الظهر|ص|م)?(?![\\p{L}\\p{N}])",
            RegexOption.IGNORE_CASE).find(c) ?: Regex("(?<![\\d:])(\\d{1,2})(?::(\\d{2}))?()\\s*(am|pm)(?![\\p{L}])", RegexOption.IGNORE_CASE).find(c)
        if (clock != null) {
            var h = clock.groupValues[1].toInt()
            var m = clock.groupValues[2].toIntOrNull() ?: 0
            when (clock.groupValues[3]) { "ونص" -> m = 30; "وربع" -> m = 15; "إلا ربع", "الا ربع" -> { m = 45; h -= 1 } }
            if (h in 0..23 && m in 0..59) {
                when (clock.groupValues[4].lowercase()) {
                    "am", "الصبح", "صباحا", "ص" -> if (h == 12) h = 0
                    "" -> if (h in 1..6) h += 12 // "الساعة 3" is the afternoon; 7 to 11 is the morning
                    else -> if (h in 1..11) h += 12
                }
                minute = h * 60 + m
                cut(clock.value)
            }
        }
        val dayWords = listOf("بعد بكرة" to 2L, "بعد بكره" to 2L, "day after tomorrow" to 2L, "بكرة" to 1L, "بكره" to 1L, "tomorrow" to 1L,
            "النهاردة" to 0L, "النهارده" to 0L, "today" to 0L, "الليلة" to 0L, "tonight" to 0L)
        dayWords.firstOrNull { hasWord(c, it.first) }?.let { (w, d) ->
            date = today.plusDays(d); c = c.replaceFirst(Regex("(?<![\\p{L}])$w(?![\\p{L}])", RegexOption.IGNORE_CASE), " ") }
        if (date == null) weekdays.entries.firstOrNull { (w, _) ->
            Regex("(?:يوم|on)\\s+$w(?![\\p{L}])", RegexOption.IGNORE_CASE).containsMatchIn(c) }?.let { (w, d) ->
            date = today.with(TemporalAdjusters.next(DayOfWeek.of(d)))
            c = c.replaceFirst(Regex("(?:يوم|on)\\s+$w", RegexOption.IGNORE_CASE), " ")
        }
        // "بعد العصر" means shortly after that prayer.
        if (minute == null) prayers.entries.firstOrNull { (w, _) ->
            Regex("(?:بعد|after)\\s+(?:صلاة\\s+)?$w(?![\\p{L}])", RegexOption.IGNORE_CASE).containsMatchIn(c) }?.let { (w, p) ->
            minute = PrayerTimes.forDay(life, date ?: today, zone).getValue(p) + 15
            c = c.replaceFirst(Regex("(?:بعد|after)\\s+(?:صلاة\\s+)?$w", RegexOption.IGNORE_CASE), " ")
        }
        val dur = duration(c)
        if (dur != null) c = c.replaceFirst(Regex("(?:لمدة|for)?\\s*" + Regex.escape(dur.second)), " ")
        // A time already past today, with no day said, means tomorrow.
        if (date == null) date = if (minute != null && minute!! <= now.hour * 60 + now.minute) today.plusDays(1) else today
        val kind = when { any(raw, study) -> PlanKind.STUDY; else -> PlanKind.WORK }
        val lead = remind.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
        var title = c.replace(Regex("^\\s*(?:$lead)(?![\\p{L}])\\s*(?:إني|اني|to\\s)?\\s*", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\s+"), " ").trim(' ', '،', ',', '.', '-')
        if (title.isBlank()) title = raw.trim()
        return PlanItem(title = title.replaceFirstChar { it.uppercase() }, kind = kind, epochDay = date!!.toEpochDay(),
            minute = minute, durationMin = dur?.first)
    }
}
