package com.pocketledger.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.util.UUID
import kotlin.math.abs
import kotlin.random.Random

/**
 * Standalone local store. Everything lives in one JSON file in the app's
 * private storage — no account, no server, no network. Writes are atomic
 * (tmp + rename). State is exposed as a StateFlow for Compose.
 */
class Repository private constructor(private val ctx: Context) {
    private val file = File(ctx.filesDir, "pocketledger-v2.json")
    private val _data = MutableStateFlow(loadInitial())
    val data: StateFlow<AppData> = _data

    private fun loadInitial(): AppData {
        val existing = readFile()
        if (existing != null) return ensurePresets(existing)
        // First run of v2: migrate v1 SharedPreferences transactions if present.
        val migrated = migrateV1()
        val base = AppData(
            accounts = Presets.accounts(), categories = Presets.categories(),
            transactions = migrated?.first ?: emptyList(),
            budgets = migrated?.second?.let { if (it > 0) listOf(Budget(amountCents = it)) else emptyList() } ?: emptyList(),
            settings = Settings(currency = migrated?.third ?: "EGP"),
        )
        persist(base)
        return base
    }

    private fun ensurePresets(d: AppData): AppData {
        val catIds = d.categories.map { it.id }.toSet()
        val missing = Presets.categories().filter { it.id !in catIds }
        val accIds = d.accounts.map { it.id }.toSet()
        val missingAcc = Presets.accounts().filter { it.id !in accIds }
        return if (missing.isEmpty() && missingAcc.isEmpty()) d
        else d.copy(categories = d.categories + missing, accounts = d.accounts + missingAcc)
    }

    private fun migrateV1(): Triple<List<Transaction>, Long, String>? {
        return try {
            val prefs = ctx.getSharedPreferences("pocketledger", Context.MODE_PRIVATE)
            val raw = prefs.getString("transactions", null) ?: return null
            val arr = JSONArray(raw)
            val nameToCat = mapOf(
                "Food" to "cat_food", "Transport" to "cat_transport", "Rent" to "cat_rent",
                "Bills" to "cat_bills", "Shopping" to "cat_shopping", "Health" to "cat_health",
                "Fun" to "cat_fun", "Salary" to "cat_salary", "Freelance" to "cat_freelance",
                "Gift" to "cat_gift_in", "Other" to "cat_other",
            )
            val accByName = Presets.accounts().associateBy { it.name.lowercase() }
            val txs = (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Transaction(
                    id = o.optString("id", UUID.randomUUID().toString()),
                    type = if (o.optString("type") == "income") TxType.INCOME else TxType.EXPENSE,
                    amountCents = abs(o.optLong("amountCents")),
                    categoryId = nameToCat[o.optString("category")] ?: "cat_other",
                    accountId = accByName[o.optString("account", "Cash").lowercase()]?.id ?: "acc_cash",
                    note = o.optString("note"),
                    dateEpochDay = runCatching { LocalDate.parse(o.optString("date")).toEpochDay() }
                        .getOrElse { LocalDate.now().toEpochDay() },
                    createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                    updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
                    deleted = o.optBoolean("deleted"),
                    source = "import",
                )
            }.filter { it.amountCents > 0 }
            Triple(txs, prefs.getLong("budgetCents", 0), prefs.getString("currency", "EGP") ?: "EGP")
        } catch (e: Exception) { null }
    }

    private fun readFile(): AppData? = try {
        if (!file.exists()) null else JsonCodec.decode(JSONObject(file.readText()))
    } catch (e: Exception) { null }

    @Synchronized
    private fun persist(d: AppData) {
        val tmp = File(ctx.filesDir, "pocketledger-v2.json.tmp")
        tmp.writeText(JsonCodec.encode(d).toString())
        if (!tmp.renameTo(file)) { file.writeText(tmp.readText()); tmp.delete() }
    }

    @Synchronized
    fun update(transform: (AppData) -> AppData) {
        val next = transform(_data.value)
        _data.value = next
        persist(next)
        WidgetBridge.refresh(ctx)
    }

    // ---- Transactions ----
    fun addTransaction(tx: Transaction) = update { d ->
        d.copy(transactions = (listOf(tx) + d.transactions)
            .sortedWith(compareByDescending<Transaction> { it.dateEpochDay }.thenByDescending { it.createdAt }))
    }
    fun addTransactions(txs: List<Transaction>) = update { d ->
        d.copy(transactions = (txs + d.transactions)
            .sortedWith(compareByDescending<Transaction> { it.dateEpochDay }.thenByDescending { it.createdAt }))
    }
    fun updateTransaction(tx: Transaction) = update { d ->
        d.copy(transactions = d.transactions.map { if (it.id == tx.id) tx.copy(updatedAt = System.currentTimeMillis()) else it })
    }
    fun deleteTransaction(id: String) = update { d ->
        d.copy(transactions = d.transactions.map { if (it.id == id) it.copy(deleted = true, updatedAt = System.currentTimeMillis()) else it })
    }
    fun restoreTransaction(id: String) = update { d ->
        d.copy(transactions = d.transactions.map { if (it.id == id) it.copy(deleted = false, updatedAt = System.currentTimeMillis()) else it })
    }

    /** Learn from a user-confirmed categorization. */
    fun learn(note: String, merchant: String, categoryId: String) {
        val keys = Categorizer.learnableKeywords(note, merchant)
        if (keys.isEmpty()) return
        update { d ->
            val map = d.learned.associateBy { it.keyword }.toMutableMap()
            keys.forEach { k ->
                val old = map[k]
                map[k] = if (old != null && old.categoryId == categoryId)
                    old.copy(count = old.count + 1, lastUsed = System.currentTimeMillis())
                else LearnedRule(k, categoryId, 1)
            }
            d.copy(learned = map.values.sortedByDescending { it.count }.take(500))
        }
    }

    // ---- Accounts / categories / budgets / recurring / goals / debts ----
    fun upsertAccount(a: Account) = update { d ->
        d.copy(accounts = if (d.accounts.any { it.id == a.id }) d.accounts.map { if (it.id == a.id) a else it } else d.accounts + a)
    }
    fun upsertCategory(c: Category) = update { d ->
        d.copy(categories = if (d.categories.any { it.id == c.id }) d.categories.map { if (it.id == c.id) c else it } else d.categories + c)
    }
    fun setBudget(categoryId: String?, amountCents: Long) = update { d ->
        val rest = d.budgets.filter { it.categoryId != categoryId }
        d.copy(budgets = if (amountCents > 0) rest + Budget(categoryId = categoryId, amountCents = amountCents) else rest)
    }
    fun upsertRecurring(r: Recurring) = update { d ->
        d.copy(recurring = if (d.recurring.any { it.id == r.id }) d.recurring.map { if (it.id == r.id) r else it } else d.recurring + r)
    }
    fun deleteRecurring(id: String) = update { d -> d.copy(recurring = d.recurring.filter { it.id != id }) }
    fun upsertGoal(g: Goal) = update { d ->
        d.copy(goals = if (d.goals.any { it.id == g.id }) d.goals.map { if (it.id == g.id) g else it } else d.goals + g)
    }
    fun deleteGoal(id: String) = update { d -> d.copy(goals = d.goals.filter { it.id != id }) }
    fun upsertDebt(debt: Debt) = update { d ->
        d.copy(debts = if (d.debts.any { it.id == debt.id }) d.debts.map { if (it.id == debt.id) debt else it } else d.debts + debt)
    }
    fun deleteDebt(id: String) = update { d -> d.copy(debts = d.debts.filter { it.id != id }) }
    fun updateSettings(s: Settings) = update { it.copy(settings = s) }

    /** Post due recurring transactions (auto-post ones), advance next due. Returns count posted. */
    fun processRecurring(today: LocalDate = LocalDate.now()): Int {
        var posted = 0
        update { d ->
            val newTx = mutableListOf<Transaction>()
            val updated = d.recurring.map { r ->
                if (!r.active || !r.autoPost) return@map r
                var next = LocalDate.ofEpochDay(r.nextDueEpochDay)
                var guard = 0
                while (!next.isAfter(today) && guard < 60) {
                    newTx += Transaction(type = r.type, amountCents = r.amountCents, categoryId = r.categoryId,
                        accountId = r.accountId, note = r.note, dateEpochDay = next.toEpochDay(),
                        source = "recurring", recurringId = r.id)
                    posted++; guard++
                    next = when (r.frequency) {
                        "daily" -> next.plusDays(r.interval.toLong())
                        "weekly" -> next.plusWeeks(r.interval.toLong())
                        "yearly" -> next.plusYears(r.interval.toLong())
                        else -> next.plusMonths(r.interval.toLong())
                    }
                }
                r.copy(nextDueEpochDay = next.toEpochDay())
            }
            d.copy(recurring = updated, transactions = (newTx + d.transactions)
                .sortedWith(compareByDescending<Transaction> { it.dateEpochDay }.thenByDescending { it.createdAt }))
        }
        return posted
    }

    // ---- Backup / sample data ----
    fun exportJson(): String = JsonCodec.encode(_data.value).toString(2)
    fun importJson(text: String): Boolean = try {
        val decoded = ensurePresets(JsonCodec.decode(JSONObject(text)))
        update { decoded }
        true
    } catch (e: Exception) { false }

    fun loadSampleData() {
        val rnd = Random(42)
        val today = LocalDate.now()
        val txs = mutableListOf<Transaction>()
        fun add(daysAgo: Long, type: String, amount: Long, cat: String, note: String, acc: String = "acc_cash") {
            txs += Transaction(type = type, amountCents = amount * 100, categoryId = cat, accountId = acc,
                note = note, merchant = note, dateEpochDay = today.minusDays(daysAgo).toEpochDay(), source = "sample")
        }
        for (m in 5 downTo 0) {
            val base = m * 30L
            add(base + 2, TxType.INCOME, 25000, "cat_salary", "Salary", "acc_bank")
            add(base + 3, TxType.EXPENSE, 6000, "cat_rent", "Rent", "acc_bank")
            add(base + 5, TxType.EXPENSE, 450 + rnd.nextLong(300), "cat_bills", "Electricity bill")
            add(base + 6, TxType.EXPENSE, 600, "cat_bills", "Internet")
            add(base + 7, TxType.EXPENSE, 299, "cat_subscriptions", "Netflix", "acc_card")
            repeat(14) { i ->
                val cats = listOf("cat_food" to "Restaurant", "cat_groceries" to "Carrefour",
                    "cat_transport" to "Uber", "cat_food" to "Coffee", "cat_shopping" to "Amazon",
                    "cat_health" to "Pharmacy", "cat_fun" to "Cinema")
                val (cat, note) = cats[rnd.nextInt(cats.size)]
                add(base + rnd.nextLong(0, 28), TxType.EXPENSE, 60 + rnd.nextLong(900), cat, note,
                    listOf("acc_cash", "acc_card", "acc_wallet")[rnd.nextInt(3)])
            }
            if (m % 2 == 0) add(base + 10, TxType.INCOME, 3000 + rnd.nextLong(4000), "cat_freelance", "Freelance project", "acc_bank")
        }
        update { d ->
            d.copy(
                transactions = txs.filter { it.dateEpochDay <= today.toEpochDay() } + d.transactions,
                budgets = listOf(Budget(amountCents = 15000_00), Budget(categoryId = "cat_food", amountCents = 4000_00),
                    Budget(categoryId = "cat_transport", amountCents = 2000_00)),
                settings = d.settings.copy(sampleData = true),
            )
        }
    }

    fun clearSampleData() = update { d ->
        d.copy(transactions = d.transactions.filter { it.source != "sample" },
            settings = d.settings.copy(sampleData = false))
    }

    fun wipeAll() = update {
        AppData(accounts = Presets.accounts(), categories = Presets.categories(),
            settings = it.settings.copy(sampleData = false, onboarded = true))
    }

    companion object {
        @Volatile private var instance: Repository? = null
        fun get(ctx: Context): Repository = instance ?: synchronized(this) {
            instance ?: Repository(ctx.applicationContext).also { instance = it }
        }
        /** Read-only snapshot for widgets (no singleton side effects beyond file read). */
        fun snapshot(ctx: Context): AppData {
            val f = File(ctx.filesDir, "pocketledger-v2.json")
            return try {
                if (f.exists()) JsonCodec.decode(JSONObject(f.readText()))
                else AppData(accounts = Presets.accounts(), categories = Presets.categories())
            } catch (e: Exception) {
                AppData(accounts = Presets.accounts(), categories = Presets.categories())
            }
        }
    }
}

/** Indirection so data layer doesn't depend on widget package at compile-order level. */
object WidgetBridge {
    @Volatile var refresher: ((Context) -> Unit)? = null
    fun refresh(ctx: Context) { runCatching { refresher?.invoke(ctx) } }
}

object JsonCodec {
    fun encode(d: AppData): JSONObject = JSONObject().apply {
        put("version", 2)
        put("accounts", JSONArray().also { a -> d.accounts.forEach { a.put(JSONObject()
            .put("id", it.id).put("name", it.name).put("type", it.type).put("icon", it.icon)
            .put("colorHex", it.colorHex).put("openingBalanceCents", it.openingBalanceCents)
            .put("archived", it.archived).put("sortOrder", it.sortOrder)) } })
        put("categories", JSONArray().also { a -> d.categories.forEach { a.put(JSONObject()
            .put("id", it.id).put("nameEn", it.nameEn).put("nameAr", it.nameAr).put("type", it.type)
            .put("icon", it.icon).put("colorHex", it.colorHex).put("custom", it.custom)
            .put("archived", it.archived).put("sortOrder", it.sortOrder)) } })
        put("transactions", JSONArray().also { a -> d.transactions.forEach { a.put(JSONObject()
            .put("id", it.id).put("type", it.type).put("amountCents", it.amountCents)
            .put("categoryId", it.categoryId).put("accountId", it.accountId)
            .put("toAccountId", it.toAccountId ?: JSONObject.NULL).put("note", it.note)
            .put("merchant", it.merchant).put("dateEpochDay", it.dateEpochDay)
            .put("createdAt", it.createdAt).put("updatedAt", it.updatedAt).put("deleted", it.deleted)
            .put("source", it.source).put("recurringId", it.recurringId ?: JSONObject.NULL)) } })
        put("budgets", JSONArray().also { a -> d.budgets.forEach { a.put(JSONObject()
            .put("id", it.id).put("categoryId", it.categoryId ?: JSONObject.NULL)
            .put("amountCents", it.amountCents)) } })
        put("recurring", JSONArray().also { a -> d.recurring.forEach { a.put(JSONObject()
            .put("id", it.id).put("type", it.type).put("amountCents", it.amountCents)
            .put("categoryId", it.categoryId).put("accountId", it.accountId).put("note", it.note)
            .put("frequency", it.frequency).put("interval", it.interval)
            .put("nextDueEpochDay", it.nextDueEpochDay).put("active", it.active).put("autoPost", it.autoPost)) } })
        put("goals", JSONArray().also { a -> d.goals.forEach { a.put(JSONObject()
            .put("id", it.id).put("name", it.name).put("targetCents", it.targetCents)
            .put("savedCents", it.savedCents).put("icon", it.icon).put("colorHex", it.colorHex)
            .put("deadlineEpochDay", it.deadlineEpochDay ?: JSONObject.NULL)) } })
        put("debts", JSONArray().also { a -> d.debts.forEach { a.put(JSONObject()
            .put("id", it.id).put("person", it.person).put("amountCents", it.amountCents)
            .put("direction", it.direction).put("dueEpochDay", it.dueEpochDay ?: JSONObject.NULL)
            .put("settled", it.settled).put("note", it.note)) } })
        put("learned", JSONArray().also { a -> d.learned.forEach { a.put(JSONObject()
            .put("keyword", it.keyword).put("categoryId", it.categoryId)
            .put("count", it.count).put("lastUsed", it.lastUsed)) } })
        put("settings", JSONObject().put("currency", d.settings.currency).put("theme", d.settings.theme)
            .put("language", d.settings.language).put("onboarded", d.settings.onboarded)
            .put("sampleData", d.settings.sampleData))
    }

    private fun JSONArray.objs(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
    private fun JSONObject.strOrNull(k: String): String? = if (isNull(k)) null else optString(k).ifBlank { null }
    private fun JSONObject.longOrNull(k: String): Long? = if (isNull(k) || !has(k)) null else optLong(k)

    fun decode(o: JSONObject): AppData = AppData(
        accounts = o.optJSONArray("accounts")?.objs()?.map { Account(it.optString("id"), it.optString("name"),
            it.optString("type", "cash"), it.optString("icon", "payments"), it.optString("colorHex", "#2E7D32"),
            it.optLong("openingBalanceCents"), it.optBoolean("archived"), it.optInt("sortOrder")) } ?: emptyList(),
        categories = o.optJSONArray("categories")?.objs()?.map { Category(it.optString("id"), it.optString("nameEn"),
            it.optString("nameAr"), it.optString("type", TxType.EXPENSE), it.optString("icon", "label"),
            it.optString("colorHex", "#607D8B"), it.optBoolean("custom"), it.optBoolean("archived"),
            it.optInt("sortOrder")) } ?: emptyList(),
        transactions = o.optJSONArray("transactions")?.objs()?.map { Transaction(it.optString("id"),
            it.optString("type", TxType.EXPENSE), it.optLong("amountCents"), it.optString("categoryId", "cat_other"),
            it.optString("accountId", "acc_cash"), it.strOrNull("toAccountId"), it.optString("note"),
            it.optString("merchant"), it.optLong("dateEpochDay", LocalDate.now().toEpochDay()),
            it.optLong("createdAt"), it.optLong("updatedAt"), it.optBoolean("deleted"),
            it.optString("source", "manual"), it.strOrNull("recurringId")) } ?: emptyList(),
        budgets = o.optJSONArray("budgets")?.objs()?.map { Budget(it.optString("id"), it.strOrNull("categoryId"),
            it.optLong("amountCents")) } ?: emptyList(),
        recurring = o.optJSONArray("recurring")?.objs()?.map { Recurring(it.optString("id"),
            it.optString("type", TxType.EXPENSE), it.optLong("amountCents"), it.optString("categoryId", "cat_other"),
            it.optString("accountId", "acc_cash"), it.optString("note"), it.optString("frequency", "monthly"),
            it.optInt("interval", 1), it.optLong("nextDueEpochDay", LocalDate.now().toEpochDay()),
            it.optBoolean("active", true), it.optBoolean("autoPost", true)) } ?: emptyList(),
        goals = o.optJSONArray("goals")?.objs()?.map { Goal(it.optString("id"), it.optString("name"),
            it.optLong("targetCents"), it.optLong("savedCents"), it.optString("icon", "savings"),
            it.optString("colorHex", "#1565C0"), it.longOrNull("deadlineEpochDay")) } ?: emptyList(),
        debts = o.optJSONArray("debts")?.objs()?.map { Debt(it.optString("id"), it.optString("person"),
            it.optLong("amountCents"), it.optString("direction", "i_owe"), it.longOrNull("dueEpochDay"),
            it.optBoolean("settled"), it.optString("note")) } ?: emptyList(),
        learned = o.optJSONArray("learned")?.objs()?.map { LearnedRule(it.optString("keyword"),
            it.optString("categoryId"), it.optInt("count", 1), it.optLong("lastUsed")) } ?: emptyList(),
        settings = o.optJSONObject("settings")?.let { Settings(it.optString("currency", "EGP"),
            it.optString("theme", "system"), it.optString("language", "system"),
            it.optBoolean("onboarded"), it.optBoolean("sampleData")) } ?: Settings(),
    )
}
