package com.pocketledger.data

data class Suggestion(val categoryId: String, val confidence: Double, val reason: String)

/**
 * Smart categorizer: learned rules first (from user corrections), then a
 * built-in English + Egyptian Arabic keyword/merchant dictionary.
 * Pure rules, fully on-device, no model download.
 */
object Categorizer {
    // keyword -> preset category id. Longer/more specific phrases first via length sort at match time.
    val dictionary: Map<String, String> = buildMap<String, String> {
        fun add(cat: String, vararg words: String) { words.forEach { put(it, cat) } }
        add("cat_salary", "salary", "paycheck", "مرتب", "المرتب", "راتب", "قبضت المرتب")
        add("cat_freelance", "freelance", "client paid", "upwork", "fiverr", "فريلانس", "شغل حر")
        add("cat_bonus", "bonus", "مكافأة", "مكافاه", "بونص")
        add("cat_refund", "refund", "cashback", "استرجاع", "استرداد", "رجعلي")
        add("cat_gift_in", "gift received", "عيدية", "هدية جاتلي")
        add("cat_investment", "dividend", "stocks", "بورصة", "اسهم", "أسهم", "ارباح", "أرباح")
        add("cat_groceries", "groceries", "grocery", "supermarket", "carrefour", "spinneys", "metro market",
            "kazyon", "bim", "hyper", "سوبر ماركت", "سوبرماركت", "بقالة", "كارفور", "خضار", "فاكهة",
            "لحمة", "فراخ", "سمك", "عيش", "جبنة", "لبن", "بيض", "رز", "سكر", "زيت", "كازيون")
        add("cat_food", "restaurant", "coffee", "cafe", "lunch", "dinner", "breakfast", "bakery", "koshary",
            "pizza", "burger", "sushi", "talabat", "elmenus", "mcdonald", "kfc", "starbucks", "costa",
            "اكل", "أكل", "قهوة", "مطعم", "كشري", "فطار", "غدا", "غداء", "عشا", "عشاء", "حلويات",
            "طلبات", "بيتزا", "برجر", "شاورما", "فول", "طعمية", "سندوتش", "عصير")
        add("cat_transport", "taxi", "uber", "careem", "indrive", "bus", "metro", "train", "fuel", "petrol",
            "gas station", "parking", "toll", "مواصلات", "تاكسي", "اوبر", "أوبر", "كريم", "مترو",
            "اتوبيس", "أوتوبيس", "بنزين", "اجرة", "أجرة", "قطر", "ميكروباص", "توك توك", "ركنة")
        add("cat_rent", "rent", "landlord", "ايجار", "إيجار", "الايجار", "سكن")
        add("cat_bills", "electricity", "water bill", "internet", "phone bill", "recharge", "vodafone",
            "orange", "etisalat", "we ", "فاتورة", "فواتير", "كهربا", "كهرباء", "مياه", "انترنت",
            "إنترنت", "شحن", "غاز", "فودافون", "اورانج", "اتصالات", "باقة")
        add("cat_health", "pharmacy", "doctor", "medicine", "hospital", "dentist", "clinic", "lab",
            "صيدلية", "دكتور", "دوا", "دواء", "علاج", "مستشفى", "اسنان", "أسنان", "تحليل", "كشف")
        add("cat_shopping", "amazon", "noon", "jumia", "shopping", "electronics", "phone", "laptop",
            "امازون", "نون", "جوميا", "تسوق", "موبايل", "لاب توب", "اجهزة", "أجهزة")
        add("cat_clothing", "clothes", "shoes", "shirt", "dress", "zara", "h&m", "هدوم", "ملابس",
            "جزمة", "حذاء", "قميص", "بنطلون", "فستان")
        add("cat_fun", "cinema", "movie", "game", "concert", "party", "سينما", "فيلم", "لعبة",
            "خروجة", "فسحة", "حفلة", "بلايستيشن")
        add("cat_subscriptions", "netflix", "spotify", "youtube premium", "icloud", "chatgpt", "shahid",
            "watch it", "اشتراك", "نتفليكس", "سبوتيفاي", "شاهد")
        add("cat_education", "course", "tuition", "school", "university", "book", "udemy", "coursera",
            "كورس", "مدرسة", "جامعة", "كتاب", "دروس", "مصاريف مدرسة")
        add("cat_family", "kids", "baby", "diapers", "toys", "اطفال", "أطفال", "حفاضات", "لعب", "ابني", "بنتي")
        add("cat_travel", "flight", "hotel", "airbnb", "booking", "طيران", "فندق", "سفر", "رحلة", "تذكرة")
        add("cat_personal", "barber", "salon", "haircut", "perfume", "حلاق", "كوافير", "برفان", "عطر", "قص شعر")
        add("cat_sports", "gym", "fitness", "protein", "جيم", "تمرين", "بروتين", "كورة")
        add("cat_pets", "vet", "cat food", "dog", "بيطري", "اكل قطة", "كلب", "قطة")
        add("cat_gifts", "gift", "charity", "donation", "zakat", "هدية", "صدقة", "تبرع", "زكاة")
        add("cat_fees", "tax", "fee", "fine", "government", "ضرائب", "ضريبة", "رسوم", "غرامة", "مخالفة", "حكومة")
        add("cat_work", "office", "printing", "coworking", "مكتب", "طباعة", "شغل")
    }

    fun normalize(s: String): String {
        val ar = "٠١٢٣٤٥٦٧٨٩"; val fa = "۰۱۲۳۴۵۶۷۸۹"
        return s.lowercase().map { c ->
            when { c in ar -> '0' + ar.indexOf(c); c in fa -> '0' + fa.indexOf(c); else -> c }
        }.joinToString("").replace(Regex("[ً-ٰٟ]"), "")
            .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
            .replace('ة', 'ه').replace('ى', 'ي').trim()
    }

    fun suggest(text: String, type: String, learned: List<LearnedRule>, categories: List<Category>): Suggestion? {
        val t = normalize(text); if (t.isBlank()) return null
        val valid = categories.filter { !it.archived && it.type == type }.map { it.id }.toSet()
        // 1) Learned rules: exact keyword containment, strongest count wins.
        val learnedHit = learned.filter { it.categoryId in valid && it.keyword.isNotBlank() && t.contains(normalize(it.keyword)) }
            .maxWithOrNull(compareBy<LearnedRule> { it.count }.thenBy { it.keyword.length })
        if (learnedHit != null) return Suggestion(learnedHit.categoryId,
            minOf(0.99, 0.8 + learnedHit.count * 0.05), "learned")
        // 2) Dictionary: longest matching keyword wins (specific beats generic).
        val hit = dictionary.entries
            .filter { (k, cat) -> cat in valid && t.contains(normalize(k)) }
            .maxByOrNull { it.key.length }
        if (hit != null) return Suggestion(hit.value, if (hit.key.length >= 5) 0.9 else 0.75, "keyword:${hit.key}")
        // 3) Category name mentioned directly.
        val byName = categories.firstOrNull { !it.archived && it.type == type &&
            (t.contains(normalize(it.nameEn)) || t.contains(normalize(it.nameAr))) }
        if (byName != null) return Suggestion(byName.id, 0.85, "name")
        return null
    }

    /** Keywords worth learning from a note/merchant when the user picks a category. */
    fun learnableKeywords(note: String, merchant: String): List<String> {
        val src = listOf(merchant, note).firstOrNull { it.isNotBlank() } ?: return emptyList()
        val cleaned = normalize(src).replace(Regex("[^\\p{L}\\p{N} ]"), " ")
            .replace(Regex("\\s+"), " ").trim()
        if (cleaned.length < 3) return emptyList()
        val stop = setOf("the", "and", "for", "paid", "spent", "bought", "دفعت", "اشتريت", "صرفت", "على", "في", "من")
        val words = cleaned.split(" ").filter { it.length >= 3 && it !in stop }
        return (listOf(cleaned) + words).distinct().take(4)
    }
}
