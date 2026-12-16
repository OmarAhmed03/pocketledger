package com.pocketledger

import java.time.LocalDate

data class ParsedTx(
    val type: String, val amountCents: Long, val categoryId: String, val note: String,
    val date: String, val confidence: Double, val source: String = "nl",
) {
    fun toTransaction(accountId: String = "acc_cash") = com.pocketledger.data.Transaction(
        type = type, amountCents = amountCents, categoryId = categoryId, accountId = accountId,
        note = note, merchant = note,
        dateEpochDay = runCatching { java.time.LocalDate.parse(date).toEpochDay() }
            .getOrElse { java.time.LocalDate.now().toEpochDay() },
        source = source,
    )
}

/**
 * Natural language input: pure local rules, English + Egyptian Arabic.
 * Instant, offline, no model, no network. Category suggestion is refined
 * by data.Categorizer (dictionary + learned rules) in the UI layer.
 */
object NaturalLanguageParser {
    private val cats = listOf(
        "cat_salary" to listOf("salary", "paycheck", "مرتب", "المرتب", "راتب"),
        "cat_freelance" to listOf("freelance", "client paid", "فريلانس", "شغل حر"),
        "cat_gift_in" to listOf("gift", "هدية", "عيدية"),
        "cat_groceries" to listOf("groceries", "grocery", "supermarket", "carrefour", "سوبر ماركت", "سوبرماركت", "بقالة", "كارفور"),
        "cat_food" to listOf("restaurant", "coffee", "food", "lunch",
            "dinner", "breakfast", "bakery", "koshary", "pizza", "اكل", "أكل", "قهوة", "مطعم", "سوبر ماركت",
            "سوبرماركت", "خضار", "فاكهة", "عيش", "فطار", "غدا", "غداء", "عشا", "عشاء", "كشري", "لحمة", "فراخ", "سمك", "حلويات"),
        "cat_transport" to listOf("taxi", "uber", "careem", "bus", "metro", "train", "fuel", "gas", "petrol",
            "parking", "مواصلات", "تاكسي", "اوبر", "أوبر", "كريم", "مترو", "اتوبيس", "أوتوبيس", "بنزين", "اجرة", "أجرة", "قطر"),
        "cat_rent" to listOf("rent", "ايجار", "إيجار", "الايجار"),
        "cat_bills" to listOf("electricity", "water bill", "internet", "phone bill", "bill", "recharge",
            "فاتورة", "فواتير", "كهربا", "كهرباء", "مياه", "انترنت", "إنترنت", "نت", "شحن", "غاز"),
        "cat_health" to listOf("pharmacy", "doctor", "medicine", "hospital", "dentist", "صيدلية", "دكتور",
            "دوا", "دواء", "علاج", "مستشفى", "اسنان"),
        "cat_shopping" to listOf("clothes", "shoes", "amazon", "shopping", "shirt", "هدوم", "ملابس", "جزمة",
            "حذاء", "تسوق", "امازون"),
        "cat_fun" to listOf("cinema", "movie", "game", "netflix", "concert", "سينما", "فيلم", "لعبة", "خروجة", "فسحة"),
    )
    private val incomeWords = listOf("received", "got paid", "income", "earned", "bonus", "refund",
        "salary", "paycheck", "freelance", "قبضت", "استلمت", "جالي", "جاني", "دخل", "مكافأة", "مكافاه",
        "مرتب", "راتب", "هدية", "عيدية")
    private val expenseWords = listOf("spent", "paid", "bought", "buy", "pay", "دفعت", "اشتريت", "صرفت", "حاسبت", "دفع")
    private val wordNum = mapOf("one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6,
        "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10, "twenty" to 20, "thirty" to 30, "forty" to 40,
        "fifty" to 50, "sixty" to 60, "seventy" to 70, "eighty" to 80, "ninety" to 90, "hundred" to 100,
        "واحد" to 1, "اتنين" to 2, "اثنين" to 2, "تلاتة" to 3, "ثلاثة" to 3, "اربعة" to 4, "أربعة" to 4,
        "خمسة" to 5, "ستة" to 6, "سبعة" to 7, "تمانية" to 8, "ثمانية" to 8, "تسعة" to 9, "عشرة" to 10,
        "عشرين" to 20, "تلاتين" to 30, "ثلاثين" to 30, "اربعين" to 40, "خمسين" to 50, "ستين" to 60,
        "سبعين" to 70, "تمانين" to 80, "تسعين" to 90, "مية" to 100, "مائة" to 100)
    private val weekdays = mapOf("sunday" to 7, "monday" to 1, "tuesday" to 2, "wednesday" to 3,
        "thursday" to 4, "friday" to 5, "saturday" to 6, "الاحد" to 7, "الأحد" to 7, "الاتنين" to 1,
        "الاثنين" to 1, "التلات" to 2, "الثلاثاء" to 2, "الاربع" to 3, "الأربعاء" to 3, "الخميس" to 4,
        "الجمعة" to 5, "السبت" to 6)

    fun parse(input: String, learned: List<com.pocketledger.data.LearnedRule> = emptyList(),
              categories: List<com.pocketledger.data.Category> = com.pocketledger.data.Presets.categories()): List<ParsedTx> {
        if (input.isBlank()) return emptyList()
        val parts = input.split(Regex("""\s*(?:;|\n|\band\b|\+)\s*""", RegexOption.IGNORE_CASE))
            .flatMap { it.split(Regex("""\s+و\s+""")) }
        val parsed = parts.mapNotNull { parseSegment(it) }
        val result = parsed.ifEmpty { listOfNotNull(parseSegment(input)) }
        return result.map { tx ->
            val sug = com.pocketledger.data.Categorizer.suggest(tx.note, tx.type, learned, categories)
            if (sug != null && sug.confidence >= 0.75) tx.copy(categoryId = sug.categoryId,
                confidence = maxOf(tx.confidence, sug.confidence)) else tx
        }
    }

    private fun normDigits(s: String): String {
        val ar = "٠١٢٣٤٥٦٧٨٩"; val fa = "۰۱۲۳۴۵۶۷۸۹"
        return s.map { c -> when { c in ar -> '0' + ar.indexOf(c); c in fa -> '0' + fa.indexOf(c); else -> c } }
            .joinToString("")
    }

    private fun parseSegment(raw: String): ParsedTx? {
        val text = normDigits(raw).trim(); if (text.isEmpty()) return null
        val low = text.lowercase()

        var amount: Double? = null; var amountText = ""
        val m = Regex("""(\d[\d,]*(?:\.\d+)?)\s*(k|الف|ألف|الاف|آلاف)?""").find(low)
        if (m != null) {
            amount = m.groupValues[1].replace(",", "").toDouble() * if (m.groupValues[2].isNotEmpty()) 1000 else 1
            amountText = m.value
        } else {
            for ((w, v) in wordNum) if (Regex("""(^|\s)${Regex.escape(w)}(\s|$)""").containsMatchIn(low)) {
                amount = v.toDouble(); amountText = w; break
            }
        }
        if (amount == null || amount <= 0) return null

        var date = LocalDate.now(); var dateExplicit = false
        val ago = Regex("""(\d+)\s*(days? ago|ايام|أيام|يوم)""").find(low)
            ?: Regex("""من\s*(\d+)""").find(low)
        when {
            Regex("""yesterday|امبارح|أمس|امس""").containsMatchIn(low) -> { date = date.minusDays(1); dateExplicit = true }
            Regex("""tomorrow|بكرة|بكره|غدا""").containsMatchIn(low) -> { date = date.plusDays(1); dateExplicit = true }
            Regex("""last week|الاسبوع اللي فات|الأسبوع الماضي""").containsMatchIn(low) -> { date = date.minusDays(7); dateExplicit = true }
            ago != null && Regex("""ago|من|ايام|أيام""").containsMatchIn(low) -> {
                date = date.minusDays(ago.groupValues[1].toLong()); dateExplicit = true }
            Regex("""today|النهاردة|النهارده|اليوم""").containsMatchIn(low) -> dateExplicit = true
            else -> for ((name, dow) in weekdays) if (low.contains(name)) {
                var diff = (date.dayOfWeek.value - dow + 7) % 7; if (diff == 0) diff = 7
                date = date.minusDays(diff.toLong()); dateExplicit = true; break
            }
        }

        var category = "cat_other"; var catKnown = false
        for ((cat, words) in cats) if (words.any { low.contains(it) }) { category = cat; catKnown = true; break }
        val isIncome = incomeWords.any { low.contains(it) } || category in listOf("cat_salary", "cat_freelance", "cat_gift_in")
        val typeExplicit = isIncome || expenseWords.any { low.contains(it) }
        val type = if (isIncome) "income" else "expense"
        if (type == "expense" && category in listOf("cat_salary", "cat_freelance", "cat_gift_in")) category = "cat_other"

        var note = text.replace(amountText, " ", ignoreCase = true)
            .replace(Regex("""\d+\s*days?\s*ago""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""\b(egp|usd|eur|pounds?|spent|paid|bought|buy|pay|received|got|on|for|at|yesterday|today|tomorrow)\b""",
                RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""(جنيه|جنيها|بـ|دفعت|اشتريت|صرفت|قبضت|استلمت|امبارح|النهاردة|النهارده|بكرة|بكره|على|في|من)"""), " ")
            .replace(Regex("""\s+"""), " ").trim().trim('-', '–', '—', ':').trim()
        if (note.isEmpty()) note = ""

        val confidence = minOf(1.0, 0.5 + (if (catKnown) 0.25 else 0.0) +
            (if (typeExplicit) 0.15 else 0.0) + (if (dateExplicit) 0.1 else 0.0))
        return ParsedTx(type, Math.round(amount * 100), category, note, date.toString(), confidence, "nl")
    }
}
