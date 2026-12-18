package com.pocketledger.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import kotlin.math.roundToLong

/**
 * Money across accounts and currencies: exchange rates, the account templates
 * this user banks with, recognising those accounts in a typed sentence, and
 * market-value updates for investments. Pure logic except [RateFetcher].
 */
object Fx {
    /** Currencies an account can hold. USDT and USDC are counted as USD. */
    val supported = listOf("EGP", "USD", "EUR", "GBP", "SAR", "AED")

    fun code(currency: String): String = when (val c = currency.trim().uppercase()) {
        "USDT", "USDC" -> "USD"
        else -> c
    }

    /** Units of the main currency for one unit of [currency]; null while no rate is known. */
    fun rate(settings: Settings, currency: String): Double? {
        val main = code(settings.currency)
        val c = code(currency.ifBlank { main })
        if (c == main) return 1.0
        return settings.rates[c]?.takeIf { it.isFinite() && it > 0 }
    }

    fun toMain(cents: Long, currency: String, settings: Settings): Long? =
        rate(settings, currency)?.let { (cents * it).roundToLong() }

    fun convert(cents: Long, from: String, to: String, settings: Settings): Long? {
        if (code(from) == code(to)) return cents
        val rf = rate(settings, from) ?: return null
        val rt = rate(settings, to) ?: return null
        return (cents * rf / rt).roundToLong()
    }

    fun accountCurrency(data: AppData, accountId: String?): String =
        code(data.account(accountId)?.currencyOr(data.settings.currency) ?: data.settings.currency)

    /** Currencies the active accounts hold other than the main one, most used first. */
    fun foreignCurrencies(data: AppData): List<String> {
        val main = code(data.settings.currency)
        return data.accounts.filter { !it.archived }
            .map { code(it.currencyOr(main)) }
            .filter { it != main }
            .groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }.map { it.key }
    }

    /** The main-currency amount to store with an entry in a foreign-currency account. */
    fun baseCentsFor(data: AppData, accountId: String, amountCents: Long): Long? {
        val cur = accountCurrency(data, accountId)
        if (cur == code(data.settings.currency)) return null
        return toMain(amountCents, cur, data.settings)
    }

    /**
     * Reads the free currency-api payload ({"date":..,"usd":{"egp":49.5,..}})
     * into main-currency rates for [wanted]. Null when the payload is unusable.
     */
    fun parseQuote(json: String, main: String, wanted: Collection<String>): Map<String, Double>? {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
        val usd = root.optJSONObject("usd") ?: return null
        fun perUsd(c: String): Double? = if (c == "USD") 1.0
            else usd.optDouble(c.lowercase(), Double.NaN).takeIf { it.isFinite() && it > 0 }
        val m = code(main)
        val mainPerUsd = perUsd(m) ?: return null
        val out = wanted.map(::code).filter { it != m }.distinct()
            .mapNotNull { c -> perUsd(c)?.let { c to mainPerUsd / it } }
            .toMap()
        return out.ifEmpty { null }
    }
}

/**
 * Fetches today's rates when the user taps "Fetch rate". Only this request
 * leaves the phone: a static file with public exchange rates, no user data.
 */
object RateFetcher {
    private val urls = listOf(
        "https://cdn.jsdelivr.net/npm/@fawazahmed0/currency-api@latest/v1/currencies/usd.json",
        "https://latest.currency-api.pages.dev/v1/currencies/usd.json",
    )

    suspend fun fetch(main: String, wanted: Collection<String>): Map<String, Double>? =
        withContext(Dispatchers.IO) {
            for (url in urls) {
                val body = runCatching { get(url) }.getOrNull() ?: continue
                Fx.parseQuote(body, main, wanted)?.let { return@withContext it }
            }
            null
        }

    private fun get(url: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "PocketLedger")
            }
            if (conn.responseCode == HttpURLConnection.HTTP_OK)
                conn.inputStream.bufferedReader().use { it.readText() } else null
        } finally {
            conn?.disconnect()
        }
    }
}

/** A bank, card, wallet or app the user keeps money in. */
data class Provider(
    val key: String,
    val nameEn: String,
    val nameAr: String,
    val type: String,
    val icon: String,
    val colorHex: String,
    val currency: String, // blank = the main currency
    val aliases: List<String>,
) {
    fun name(lang: String) = if (lang == "ar") nameAr else nameEn
}

object Providers {
    val all = listOf(
        Provider("nbe", "NBE", "البنك الأهلي", "bank", "account_balance", "#2C7A7B", "",
            listOf("nbe", "national bank", "el ahly", "ahly", "البنك الاهلي", "الاهلي", "بنك الاهلي")),
        Provider("telda", "Telda", "تلدا", "card", "credit_card", "#553C9A", "",
            listOf("telda", "تلدا")),
        Provider("wallet", "Mobile wallet", "محفظة موبايل", "wallet", "phone_android", "#C53030", "",
            listOf("mobile wallet", "vodafone cash", "etisalat cash", "orange cash", "we pay", "wallet",
                "فودافون كاش", "اتصالات كاش", "اورنج كاش", "المحفظه", "محفظه")),
        Provider("thndr", "Thndr", "ثاندر", "investment", "show_chart", "#3C4A8A", "",
            listOf("thndr", "thunder", "ثاندر")),
        Provider("kast", "Kast", "كاست", "card", "credit_card", "#B7791F", "USD",
            listOf("kast", "كاست")),
        Provider("bybit", "Bybit", "بايبت", "crypto", "currency_exchange", "#C05621", "USD",
            listOf("bybit", "by bit", "بايبت", "باي بت")),
        Provider("cash", "Cash", "كاش", "cash", "payments", "#276749", "",
            listOf("cash", "كاش", "نقدي", "نقدا", "كاش في ايدي")),
    )

    fun byKey(key: String?): Provider? = all.firstOrNull { it.key == key }

    private fun matchesName(p: Provider, name: String): Boolean {
        val n = Categorizer.normalize(name)
        return n == Categorizer.normalize(p.nameEn) || n == Categorizer.normalize(p.nameAr) ||
            p.aliases.any { Categorizer.normalize(it) == n }
    }

    /** The provider an account stands for: its saved key, its name, or "cash" for a cash account. */
    fun of(account: Account): Provider? =
        byKey(account.provider)
            ?: all.firstOrNull { matchesName(it, account.name) }
            ?: if (account.type == "cash") byKey("cash") else null

    /** Providers the user has no active account for yet. */
    fun missing(data: AppData): List<Provider> {
        val have = data.accounts.filter { !it.archived }.mapNotNull { of(it)?.key }.toSet()
        return all.filter { it.key !in have }
    }

    /** A new account from a template, with an id that is free in [data]. */
    fun newAccount(data: AppData, key: String, lang: String): Account? {
        val p = byKey(key) ?: return null
        val ids = data.accounts.map { it.id }.toSet()
        var id = "acc_${p.key}"
        var n = 2
        while (id in ids) id = "acc_${p.key}_${n++}"
        return Account(
            id = id, name = p.name(lang), type = p.type, icon = p.icon, colorHex = p.colorHex,
            openingBalanceCents = 0, archived = false,
            sortOrder = (data.accounts.maxOfOrNull { it.sortOrder } ?: -1) + 1,
            currency = p.currency, provider = p.key,
        )
    }

    const val NEW_PREFIX = "new:"
    fun isNewRef(ref: String?) = ref?.startsWith(NEW_PREFIX) == true
    fun newRef(key: String) = NEW_PREFIX + key
    fun keyOfRef(ref: String) = ref.removePrefix(NEW_PREFIX)
}

/** Where a sentence mentions one of the user's accounts (or a known one they have not added). */
data class AccountMention(
    val ref: String, // account id, or "new:<provider key>"
    val start: Int,
    val end: Int,
    val role: Role,
    val investment: Boolean,
) {
    enum class Role { FROM, TO, NONE }
}

object AccountMentions {
    private val fromWords = setOf("from", "off", "out of", "من")
    private val toWords = setOf("to", "into", "in", "onto", "الى", "إلى", "لـ", "ل", "على", "عل", "في")
    private val fillers = setOf("my", "the", "account", "حساب", "حسابي")

    // Arabic letters that may be glued to the front of a name: و/ف + ب/ل/لل/بال/عال/ال.
    private const val AR_PREFIX = "(?:[وف])?(?:بال|وال|عال|فال|لل|ال|ب|ل|ع)?ـ?"

    private fun flex(alias: String): String = buildString {
        for (c in Categorizer.normalize(alias)) append(
            when (c) {
                'ا' -> "[اأإآ]"
                'ه' -> "[هة]"
                'ي' -> "[يى]"
                ' ' -> "\\s+"
                else -> Regex.escape(c.toString())
            },
        )
    }

    private fun isArabic(s: String) = s.any { it in '\u0600'..'\u06FF' }

    private data class Candidate(val ref: String, val alias: String, val investment: Boolean)

    private fun candidates(data: AppData): List<Candidate> {
        val active = data.accounts.filter { !it.archived }
        val out = mutableListOf<Candidate>()
        for (a in active) {
            val p = Providers.of(a)
            val names = (listOf(a.name) + (p?.aliases ?: emptyList()) +
                listOfNotNull(p?.nameEn, p?.nameAr)).filter { it.isNotBlank() }
            names.distinct().forEach { out += Candidate(a.id, it, a.isInvestment) }
        }
        val known = active.mapNotNull { Providers.of(it)?.key }.toSet()
        for (p in Providers.all) if (p.key !in known) {
            (p.aliases + p.nameEn + p.nameAr).distinct().forEach {
                out += Candidate(Providers.newRef(p.key), it, p.type == "investment" || p.type == "crypto")
            }
        }
        // Longest names first, so "vodafone cash" wins over "cash".
        return out.sortedByDescending { Categorizer.normalize(it.alias).length }
    }

    /** Every account mentioned in [text], in reading order, at most once each. */
    fun find(text: String, data: AppData): List<AccountMention> {
        val low = text.lowercase()
        val taken = mutableListOf<IntRange>()
        val found = mutableListOf<AccountMention>()
        for (c in candidates(data)) {
            if (Categorizer.normalize(c.alias).length < 2) continue
            val core = flex(c.alias)
            val variants = mutableListOf(core)
            // "ال" names glued to "ل" collapse: لل + اهلي.
            val norm = Categorizer.normalize(c.alias)
            if (norm.startsWith("ال") && norm.length > 3) variants += "لل" + flex(norm.drop(2))
            val prefix = if (isArabic(c.alias)) AR_PREFIX else ""
            val pattern = Regex(
                "(?<![\\p{L}\\p{N}])($prefix)(${variants.joinToString("|")})(?![\\p{L}\\p{N}])",
            )
            for (m in pattern.findAll(low)) {
                val range = m.range
                if (taken.any { it.first <= range.last && range.first <= it.last }) continue
                if (found.any { it.ref == c.ref }) continue
                taken += range
                found += AccountMention(c.ref, range.first, range.last + 1,
                    roleOf(low, range.first, m.groupValues[1], m.groupValues[2]), c.investment)
            }
        }
        return found.sortedBy { it.start }
    }

    private fun roleOf(low: String, start: Int, glued: String, name: String): AccountMention.Role {
        // A glued "ل"/"لل" means "to": لتلدا، للاهلي.
        val g = glued.removePrefix("و").removePrefix("ف").removeSuffix("ـ")
        if (g == "ل" || g == "لل" || (glued.isEmpty() && name.startsWith("لل"))) return AccountMention.Role.TO
        val words = Regex("[\\p{L}ـ]+").findAll(low.substring(0, start)).map { it.value }
            .toList().takeLast(4).toMutableList()
        while (words.isNotEmpty() && words.last() in fillers) words.removeAt(words.lastIndex)
        val word = words.lastOrNull() ?: return AccountMention.Role.NONE
        val pair = if (words.size >= 2) words[words.size - 2] + " " + word else word
        return when {
            word in fromWords || pair == "out of" -> AccountMention.Role.FROM
            word in toWords -> AccountMention.Role.TO
            else -> AccountMention.Role.NONE
        }
    }

    /** [text] with the mentions (and the "from"/"to"/"with" word in front of each) cut out. */
    fun strip(text: String, mentions: List<AccountMention>): String {
        var out = text
        for (m in mentions.sortedByDescending { it.start }) {
            if (m.end > out.length) continue
            var cut = m.start
            // Peel "from my", "to the", "من" ... off the front of the name.
            repeat(2) {
                val connector = Regex(
                    "(?<![\\p{L}\\p{N}])(?:from|to|into|in|onto|with|via|using|on|by|my|the|account|من|الى|إلى|على|عل|في|حساب|حسابي)\\s*$",
                    RegexOption.IGNORE_CASE,
                ).find(out.substring(0, cut))
                if (connector != null) cut = connector.range.first
            }
            out = out.substring(0, cut) + " " + out.substring(m.end)
        }
        return out.replace(Regex("\\s+"), " ").trim()
    }
}

/** What an investment or crypto account has done since the user started tracking it. */
data class Holding(
    val valueCents: Long,
    val investedCents: Long,
    val gainCents: Long,
    val lastUpdateEpochDay: Long?,
) {
    val returnFraction: Double? get() = if (investedCents > 0) gainCents.toDouble() / investedCents else null
}

object Valuation {
    /**
     * The gain or loss entry that brings [accountId] to the [valueCents] the
     * user reads in their app today. Null when nothing changed.
     */
    fun adjustment(
        data: AppData, accountId: String, valueCents: Long,
        dateEpochDay: Long = LocalDate.now().toEpochDay(), noteEn: String = "Value update",
    ): Transaction? {
        val acc = data.account(accountId) ?: return null
        val diff = valueCents - Reports.accountBalance(data, accountId)
        if (diff == 0L) return null
        val cents = kotlin.math.abs(diff)
        return Transaction(
            type = if (diff > 0) TxType.GAIN else TxType.LOSS,
            amountCents = cents,
            categoryId = "cat_market",
            accountId = acc.id,
            note = noteEn,
            dateEpochDay = dateEpochDay,
            source = "valuation",
            baseCents = Fx.baseCentsFor(data, acc.id, cents),
        )
    }

    fun holding(data: AppData, accountId: String): Holding {
        if (data.account(accountId) == null) return Holding(0, 0, 0, null)
        // Gains are what "Update value" recorded; everything else the user put in or took out.
        var gain = 0L
        var last: Long? = null
        for (tx in data.liveTx()) {
            if (tx.accountId != accountId || tx.type !in TxType.valueTypes) continue
            gain += if (tx.type == TxType.GAIN) tx.amountCents else -tx.amountCents
            last = maxOf(last ?: tx.dateEpochDay, tx.dateEpochDay)
        }
        val value = Reports.accountBalance(data, accountId)
        return Holding(value, value - gain, gain, last)
    }
}
