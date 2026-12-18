package com.pocketledger.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import kotlin.math.roundToLong

/**
 * Optional cloud AI natural-language parsing with the user's own API keys.
 *
 * Omar chose cloud-only AI: Gemini primary, Groq fallback. Nothing runs
 * unless he pastes a key in Settings and types/speaks a sentence. Only the
 * sentence plus account/category/person/plan *names* are sent — never the
 * ledger, balances, or history. Every model response is validated on-device
 * against a strict schema before it can reach the preview screen, and
 * nothing is saved without his confirmation.
 */

enum class AiProvider(val label: String) { GEMINI("Gemini"), GROQ("Groq") }

enum class AiKind {
    EXPENSE, INCOME, TRANSFER, LEND, BORROW, REPAYMENT,
    INSTALLMENT_PLAN, INSTALLMENT_PAYMENT,
    VALUE_UPDATE, // the current total value of an investment/crypto account
}

data class AiAction(
    val kind: AiKind,
    val amountCents: Long,
    val categoryId: String = "cat_other",
    val accountId: String = "acc_cash",
    val toAccountId: String? = null,
    val personId: String? = null,
    val personName: String = "",
    val newPerson: Boolean = false,
    val note: String = "",
    val dateEpochDay: Long = LocalDate.now().toEpochDay(),
    val dueEpochDay: Long? = null,
    val confidence: Double = 0.8,
    // Installment plan fields
    val planTitle: String = "",
    val planId: String? = null,
    val totalCents: Long = 0,
    val downPaymentCents: Long = 0,
    val installmentCents: Long = 0,
    val count: Int = 0,
    val startEpochDay: Long = LocalDate.now().toEpochDay(),
    val warnings: List<String> = emptyList(),
    // Transfer between currencies: what arrived, in the destination's currency.
    val toAmountCents: Long? = null,
)

data class AiContext(
    val accounts: List<Account>,
    val categories: List<Category>,
    val people: List<Person>,
    val plans: List<InstallmentPlan>,
    val currency: String = "EGP",
    val today: LocalDate = LocalDate.now(),
    val defaultAccountId: String = "acc_cash",
) {
    companion object {
        fun from(data: AppData, defaultAccountId: String): AiContext = AiContext(
            // Known apps the user has not added yet are offered as "new:<key>"
            // ids, so "paid with Telda" can create the Telda account on save.
            accounts = data.accounts.filter { !it.archived } + Providers.missing(data).map { p ->
                Account(id = Providers.newRef(p.key), name = "${p.nameEn} (not added yet)", type = p.type,
                    currency = p.currency, provider = p.key)
            },
            categories = data.categories.filter { !it.archived },
            people = data.people,
            plans = data.installmentPlans.filter { !InstallmentMath.isComplete(it) },
            currency = data.settings.currency,
            defaultAccountId = defaultAccountId,
        )
    }
}

sealed interface AiParseResult {
    data class Success(
        val actions: List<AiAction>,
        val provider: AiProvider,
        val warnings: List<String> = emptyList(),
    ) : AiParseResult

    /** [reason]: no_keys | all_failed | empty */
    data class Failure(val reason: String) : AiParseResult
}

data class AiHttpResult(val code: Int, val body: String, val retryAfterSec: Long? = null)

fun interface AiTransport {
    @Throws(IOException::class)
    fun post(url: String, headers: Map<String, String>, body: String): AiHttpResult
}

object HttpAiTransport : AiTransport {
    override fun post(url: String, headers: Map<String, String>, body: String): AiHttpResult {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 12_000
                readTimeout = 25_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            val retryAfter = conn.getHeaderField("Retry-After")?.toLongOrNull()
            return AiHttpResult(code, text, retryAfter)
        } finally {
            conn?.disconnect()
        }
    }
}

object CloudAi {
    const val GEMINI_MODEL = "gemini-3.5-flash-lite"
    const val GROQ_MODEL = "qwen/qwen3.8-27b"
    private const val GEMINI_BASE = "https://generativelanguage.googleapis.com/v1beta"
    private const val GROQ_BASE = "https://api.groq.com/openai/v1"

    // Rate-limit cooldowns, honoring Retry-After where the provider sends it.
    private val cooldownUntil = mutableMapOf<AiProvider, Long>()

    internal fun resetCooldowns() = cooldownUntil.clear()

    private fun inCooldown(provider: AiProvider, nowMs: Long): Boolean =
        (cooldownUntil[provider] ?: 0L) > nowMs

    private fun markCooldown(provider: AiProvider, retryAfterSec: Long?, nowMs: Long) {
        val waitMs = (retryAfterSec?.coerceIn(1, 3600) ?: 60L) * 1000
        cooldownUntil[provider] = nowMs + waitMs
    }

    fun buildPrompt(sentence: String, ctx: AiContext): String {
        val accounts = ctx.accounts.joinToString(", ") { a ->
            val cur = a.currencyOr(ctx.currency)
            "\"${a.id}\"=${a.name}" + (if (cur != ctx.currency) " [$cur]" else "") +
                (if (a.isInvestment) " (investment)" else "")
        }
        val expCats = ctx.categories.filter { it.type == TxType.EXPENSE }
            .joinToString(", ") { "\"${it.id}\"=${it.nameEn}/${it.nameAr}" }
        val incCats = ctx.categories.filter { it.type == TxType.INCOME }
            .joinToString(", ") { "\"${it.id}\"=${it.nameEn}/${it.nameAr}" }
        val people = if (ctx.people.isEmpty()) "(none yet)"
            else ctx.people.joinToString(", ") { "\"${it.id}\"=${it.name}" }
        val plans = if (ctx.plans.isEmpty()) "(none)"
            else ctx.plans.joinToString(", ") { "\"${it.id}\"=${it.title}" }
        return """
You convert one money sentence (English or Egyptian Arabic, possibly several items) into structured actions for a personal money tracker. Today is ${ctx.today} (${ctx.today.dayOfWeek}). Currency is ${ctx.currency}.

Accounts (id=name): $accounts
Expense categories (id=name): $expCats
Income categories (id=name): $incCats
People (id=name): $people
Open installment plans (id=title): $plans

Reply with ONLY a JSON object, no markdown, in exactly this shape:
{"actions":[{"kind":"expense|income|transfer|lend|borrow|repayment|installment_plan|installment_payment|value_update","amount":123.45,"category_id":"cat_food","account_id":"acc_cash","to_account_id":null,"to_amount":null,"person_id":null,"person_name":"","new_person":false,"note":"short note in the sentence's language","date":"${ctx.today}","due_date":null,"confidence":0.9,"plan_title":"","plan_id":null,"total":0,"down_payment":0,"installment_amount":0,"count":0,"start_date":null}]}

Rules:
- One action per money item; split multi-item sentences ("coffee 85 and taxi 120" = two expenses).
- amount is a plain number in major units of the account's currency (${ctx.currency} unless the account shows another one in [brackets]; for a transfer, the from account). Understand Arabic-Indic digits (٣٠٠), ألف/k = x1000, and spelled-out numbers. to_amount: only for a transfer between accounts with different currencies when the received amount is stated, else null.
- kind meanings: expense/income = spending/earning; transfer = moving money between my accounts (set account_id=from, to_account_id=to); lend = I gave someone money they must repay; borrow = someone lent me money; repayment = a loan being paid back (either direction; set person); installment_plan = buying something in installments (set plan_title,total,down_payment,installment_amount,count,start_date=first installment due date; amount=total); installment_payment = paying one installment of an existing plan (set plan_id if it matches, else plan_title; amount=amount paid); value_update = the user states what an (investment) account is worth now, e.g. "Thndr is 52000 now" (set account_id; amount=the new total value).
- Accounts: match bank/app names (NBE/الأهلي, Telda/تلدا, Vodafone Cash/محفظة, Thndr/ثاندر, Kast/كاست, Bybit/بايبت, cash/كاش) to the ids above; an id like "new:telda" means that account is created when saved.
- Use ONLY the ids listed above. If account is not mentioned use "${ctx.defaultAccountId}". If category is unclear use "cat_other" (expense) or "cat_other_income" (income).
- person_id only if the person matches the People list; otherwise person_id=null, person_name=the name as written, new_person=true.
- date: resolve relative dates (امبارح=yesterday, بكرة=tomorrow, weekday names = most recent past occurrence unless clearly future). Default today. due_date only for lend/borrow when a repayment date is stated.
- note: short human note (merchant or purpose), never the amount or date words.
- If the sentence contains no money action, return {"actions":[]}.
- Never invent amounts, people, or items that are not in the sentence.

Sentence: $sentence
""".trimIndent()
    }

    private fun geminiRequestBody(prompt: String): String = JSONObject().apply {
        put("contents", JSONArray().put(JSONObject().apply {
            put("role", "user")
            put("parts", JSONArray().put(JSONObject().put("text", prompt)))
        }))
        put("generationConfig", JSONObject().apply {
            put("temperature", 0)
            put("responseMimeType", "application/json")
            put("maxOutputTokens", 2048)
        })
    }.toString()

    private fun groqRequestBody(prompt: String): String = JSONObject().apply {
        put("model", GROQ_MODEL)
        put("temperature", 0)
        put("max_tokens", 2048)
        put("response_format", JSONObject().put("type", "json_object"))
        put("messages", JSONArray().put(JSONObject().apply {
            put("role", "user")
            put("content", prompt)
        }))
    }.toString()

    /** Extract the model's text from a provider response envelope; null if unusable. */
    fun extractText(provider: AiProvider, body: String): String? = runCatching {
        val root = JSONObject(body)
        when (provider) {
            AiProvider.GEMINI -> {
                val parts = root.optJSONArray("candidates")?.optJSONObject(0)
                    ?.optJSONObject("content")?.optJSONArray("parts") ?: return null
                val sb = StringBuilder()
                for (i in 0 until parts.length()) {
                    sb.append(parts.optJSONObject(i)?.optString("text") ?: "")
                }
                sb.toString().ifBlank { null }
            }
            AiProvider.GROQ -> root.optJSONArray("choices")?.optJSONObject(0)
                ?.optJSONObject("message")?.optString("content")?.ifBlank { null }
        }
    }.getOrNull()

    private fun callProvider(
        provider: AiProvider, key: String, prompt: String, transport: AiTransport,
    ): AiHttpResult = when (provider) {
        AiProvider.GEMINI -> transport.post(
            "$GEMINI_BASE/models/$GEMINI_MODEL:generateContent",
            mapOf("x-goog-api-key" to key),
            geminiRequestBody(prompt),
        )
        AiProvider.GROQ -> transport.post(
            "$GROQ_BASE/chat/completions",
            mapOf("Authorization" to "Bearer $key"),
            groqRequestBody(prompt),
        )
    }

    /**
     * Parse [sentence] with Gemini first, Groq as fallback. Falls back on
     * HTTP 429/5xx, network failure/timeout, or unparseable/invalid output.
     * An explicit empty action list is a valid answer (no money mentioned)
     * and does not burn the fallback provider.
     */
    fun parseBlocking(
        sentence: String,
        ctx: AiContext,
        geminiKey: String?,
        groqKey: String?,
        transport: AiTransport = HttpAiTransport,
        nowMs: Long = System.currentTimeMillis(),
    ): AiParseResult {
        val providers = listOfNotNull(
            geminiKey?.takeIf { it.isNotBlank() }?.let { AiProvider.GEMINI to it },
            groqKey?.takeIf { it.isNotBlank() }?.let { AiProvider.GROQ to it },
        )
        if (providers.isEmpty()) return AiParseResult.Failure("no_keys")
        val prompt = buildPrompt(sentence, ctx)
        // Providers in cooldown go last; if all are cooling down, still try
        // (a manual tap deserves an attempt) in original order.
        val ordered = providers.sortedBy { if (inCooldown(it.first, nowMs)) 1 else 0 }
        for ((provider, key) in ordered) {
            val result = try {
                callProvider(provider, key, prompt, transport)
            } catch (e: IOException) {
                continue // network down / timeout -> fallback
            } catch (e: Exception) {
                continue
            }
            when {
                result.code == 429 -> {
                    markCooldown(provider, result.retryAfterSec, nowMs); continue
                }
                result.code in 500..599 -> continue
                result.code !in 200..299 -> continue // bad key etc.: other provider may work
            }
            val text = extractText(provider, result.body) ?: continue
            val validated = AiSchema.validate(text, ctx) ?: continue
            if (validated.actions.isEmpty() && validated.explicitEmpty) {
                return AiParseResult.Failure("empty")
            }
            if (validated.actions.isEmpty()) continue
            return AiParseResult.Success(validated.actions, provider, validated.warnings)
        }
        return AiParseResult.Failure("all_failed")
    }

    suspend fun parse(
        sentence: String, ctx: AiContext, geminiKey: String?, groqKey: String?,
    ): AiParseResult = withContext(Dispatchers.IO) {
        parseBlocking(sentence, ctx, geminiKey, groqKey)
    }

    /** One tiny request to check a key. Returns HTTP code, or -1 on network failure. */
    fun testKeyBlocking(
        provider: AiProvider, key: String, transport: AiTransport = HttpAiTransport,
    ): Int = try {
        val prompt = "Reply with the single word OK."
        val result = when (provider) {
            AiProvider.GEMINI -> transport.post(
                "$GEMINI_BASE/models/$GEMINI_MODEL:generateContent",
                mapOf("x-goog-api-key" to key),
                JSONObject().apply {
                    put("contents", JSONArray().put(JSONObject().apply {
                        put("role", "user")
                        put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                    }))
                    put("generationConfig", JSONObject().apply {
                        put("temperature", 0); put("maxOutputTokens", 8)
                    })
                }.toString(),
            )
            AiProvider.GROQ -> transport.post(
                "$GROQ_BASE/chat/completions",
                mapOf("Authorization" to "Bearer $key"),
                JSONObject().apply {
                    put("model", GROQ_MODEL); put("temperature", 0); put("max_tokens", 8)
                    put("messages", JSONArray().put(JSONObject().apply {
                        put("role", "user"); put("content", prompt)
                    }))
                }.toString(),
            )
        }
        result.code
    } catch (e: Exception) {
        -1
    }

    suspend fun testKey(provider: AiProvider, key: String): Int =
        withContext(Dispatchers.IO) { testKeyBlocking(provider, key) }
}

/**
 * Strict on-device validation of model output. Nothing is repaired silently:
 * every substitution (unknown category/account, bad date) becomes a warning
 * shown in the preview, and structurally invalid actions are dropped with a
 * warning. Returns null only when the payload is not usable JSON at all.
 */
object AiSchema {
    data class Validated(
        val actions: List<AiAction>,
        val warnings: List<String>,
        val explicitEmpty: Boolean,
    )

    private const val MAX_MAJOR = 1_000_000_000.0 // sanity cap, EGP major units

    fun validate(text: String, ctx: AiContext): Validated? {
        val jsonText = extractJsonObject(text) ?: return null
        val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null
        val arr = root.optJSONArray("actions") ?: return null
        if (arr.length() == 0) return Validated(emptyList(), emptyList(), explicitEmpty = true)
        val actions = mutableListOf<AiAction>()
        val warnings = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i)
            if (obj == null) { warnings += "item ${i + 1}: not an object, skipped"; continue }
            val action = validateAction(obj, ctx, warnings)
            if (action != null) actions += action
        }
        return Validated(actions, warnings, explicitEmpty = false)
    }

    /** Strip code fences / reasoning chatter and pull out the JSON object. */
    fun extractJsonObject(text: String): String? {
        var t = text.trim()
        // Drop <think>...</think> blocks some models emit.
        t = t.replace(Regex("(?s)<think>.*?</think>"), "").trim()
        if (t.startsWith("```")) {
            t = t.removePrefix("```json").removePrefix("```").trim()
            if (t.endsWith("```")) t = t.removeSuffix("```").trim()
        }
        val start = t.indexOf('{')
        val end = t.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return t.substring(start, end + 1)
    }

    private fun moneyCents(obj: JSONObject, key: String): Long? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val v = obj.optDouble(key, Double.NaN)
        if (v.isNaN() || v <= 0 || v > MAX_MAJOR) return null
        return (v * 100).roundToLong().takeIf { it > 0 }
    }

    private fun parseDate(raw: String?, ctx: AiContext, warnings: MutableList<String>,
                          field: String): Long? {
        if (raw.isNullOrBlank() || raw == "null") return null
        val date = runCatching { LocalDate.parse(raw.trim()) }.getOrNull()
        if (date == null) {
            warnings += "$field date \"$raw\" is not a valid date"
            return null
        }
        if (date.isBefore(ctx.today.minusYears(5)) || date.isAfter(ctx.today.plusYears(5))) {
            warnings += "$field date $date is far from today"
            return null
        }
        return date.toEpochDay()
    }

    private fun validateAction(
        obj: JSONObject, ctx: AiContext, warnings: MutableList<String>,
    ): AiAction? {
        val local = mutableListOf<String>()
        val kind = when (obj.optString("kind").trim().lowercase()) {
            "expense" -> AiKind.EXPENSE
            "income" -> AiKind.INCOME
            "transfer" -> AiKind.TRANSFER
            "lend" -> AiKind.LEND
            "borrow" -> AiKind.BORROW
            "repayment" -> AiKind.REPAYMENT
            "installment_plan" -> AiKind.INSTALLMENT_PLAN
            "installment_payment" -> AiKind.INSTALLMENT_PAYMENT
            "value_update" -> AiKind.VALUE_UPDATE
            else -> { warnings += "unknown kind \"${obj.optString("kind")}\", skipped"; return null }
        }

        // Amounts: installment plans carry total/down/installment instead.
        val total = moneyCents(obj, "total") ?: 0L
        val amount = moneyCents(obj, "amount")
            ?: if (kind == AiKind.INSTALLMENT_PLAN && total > 0) total else null
        if (amount == null) {
            warnings += "${kind.name.lowercase()}: missing or invalid amount, skipped"
            return null
        }

        // Account
        var accountId = obj.optString("account_id").trim()
        if (ctx.accounts.none { it.id == accountId }) {
            if (accountId.isNotBlank() && accountId != "null") {
                local += "unknown account \"$accountId\", using default"
            }
            accountId = ctx.defaultAccountId
        }
        var toAccountId: String? = obj.optString("to_account_id").trim()
            .takeIf { it.isNotBlank() && it != "null" }
        if (kind == AiKind.TRANSFER) {
            if (toAccountId == null || ctx.accounts.none { it.id == toAccountId }) {
                local += "transfer destination unclear — check before saving"
                toAccountId = ctx.accounts.firstOrNull { it.id != accountId }?.id
            }
            if (toAccountId == accountId) local += "transfer source and destination are the same"
        } else toAccountId = null

        // Category (expense/income/installment plan)
        val wantType = when (kind) {
            AiKind.EXPENSE, AiKind.INSTALLMENT_PLAN, AiKind.INSTALLMENT_PAYMENT -> TxType.EXPENSE
            AiKind.INCOME -> TxType.INCOME
            else -> null
        }
        var categoryId = obj.optString("category_id").trim()
        if (wantType != null) {
            val cat = ctx.categories.firstOrNull { it.id == categoryId }
            if (cat == null || cat.type != wantType) {
                if (categoryId.isNotBlank() && categoryId != "null") {
                    local += "unknown category \"$categoryId\", using Other"
                }
                categoryId = if (wantType == TxType.INCOME) "cat_other_income" else "cat_other"
            }
        } else categoryId = when (kind) {
            AiKind.VALUE_UPDATE -> "cat_market"
            AiKind.TRANSFER -> "cat_other"
            else -> "cat_loan"
        }

        // Person (lend/borrow/repayment)
        var personId: String? = obj.optString("person_id").trim()
            .takeIf { it.isNotBlank() && it != "null" }
        var personName = obj.optString("person_name").trim()
        var newPerson = obj.optBoolean("new_person", false)
        if (kind in listOf(AiKind.LEND, AiKind.BORROW, AiKind.REPAYMENT)) {
            val matched = personId?.let { id -> ctx.people.firstOrNull { it.id == id } }
                ?: personName.takeIf { it.isNotBlank() }
                    ?.let { LoanMath.findPerson(ctx.people, it) }
            when {
                matched != null -> { personId = matched.id; personName = matched.name; newPerson = false }
                personName.isNotBlank() -> {
                    personId = null
                    if (!newPerson) local += "\"$personName\" is a new person"
                    newPerson = true
                }
                else -> {
                    warnings += "${kind.name.lowercase()}: no person named, skipped"
                    return null
                }
            }
        } else { personId = null; personName = ""; newPerson = false }

        val date = parseDate(obj.optString("date"), ctx, local, "transaction")
            ?: ctx.today.toEpochDay()
        val due = parseDate(obj.optString("due_date"), ctx, local, "due")

        // Installment plan specifics
        var count = 0; var down = 0L; var installment = 0L
        var start = ctx.today.toEpochDay()
        var planTitle = obj.optString("plan_title").trim()
        var planId: String? = obj.optString("plan_id").trim()
            .takeIf { it.isNotBlank() && it != "null" }
        if (kind == AiKind.INSTALLMENT_PLAN) {
            count = obj.optInt("count", 0)
            down = moneyCents(obj, "down_payment") ?: 0L
            installment = moneyCents(obj, "installment_amount") ?: 0L
            if (planTitle.isBlank()) planTitle = obj.optString("note").trim()
                .ifBlank { "Installments" }
            if (count !in 1..120) {
                warnings += "installment plan: invalid count $count, skipped"; return null
            }
            if (total <= 0) {
                warnings += "installment plan: missing total, skipped"; return null
            }
            if (down >= total) {
                warnings += "installment plan: down payment covers the total, skipped"; return null
            }
            if (installment <= 0) {
                installment = InstallmentMath.suggestedInstallmentCents(total - down, count)
                local += "installment amount calculated from total"
            }
            start = parseDate(obj.optString("start_date"), ctx, local, "first installment")
                ?: ctx.today.plusMonths(1).toEpochDay()
            planId = null
        }
        if (kind == AiKind.INSTALLMENT_PAYMENT) {
            val matched = planId?.let { id -> ctx.plans.firstOrNull { it.id == id } }
                ?: planTitle.takeIf { it.isNotBlank() }?.let { title ->
                    ctx.plans.firstOrNull {
                        it.title.equals(title, ignoreCase = true) ||
                            it.title.contains(title, ignoreCase = true) ||
                            title.contains(it.title, ignoreCase = true)
                    }
                }
            if (matched != null) { planId = matched.id; planTitle = matched.title }
            else local += "no matching installment plan — check before saving"
        }

        val confidence = obj.optDouble("confidence", 0.8).coerceIn(0.0, 1.0)
        warnings += local
        return AiAction(
            kind = kind,
            amountCents = amount,
            categoryId = categoryId,
            accountId = accountId,
            toAccountId = toAccountId,
            personId = personId,
            personName = personName,
            newPerson = newPerson,
            note = obj.optString("note").trim().take(120),
            dateEpochDay = date,
            dueEpochDay = due,
            confidence = confidence,
            planTitle = planTitle,
            planId = planId,
            totalCents = total,
            downPaymentCents = down,
            installmentCents = installment,
            count = count,
            startEpochDay = start,
            warnings = local,
            toAmountCents = if (kind == AiKind.TRANSFER) moneyCents(obj, "to_amount") else null,
        )
    }
}
