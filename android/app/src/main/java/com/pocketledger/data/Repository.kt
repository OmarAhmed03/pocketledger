package com.pocketledger.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.random.Random

/**
 * Standalone local store. Everything lives in one JSON file in the app's
 * private storage — no account, no server, no network here; [AiHub] is the part
 * that talks to an assistant, when the user has set one up. [SafeStore] keeps it
 * safe on disk. State is exposed as a StateFlow for Compose.
 */
class Repository private constructor(private val ctx: Context) {
    private val store = SafeStore(ctx.filesDir, FILE_NAME)
    /** True when this start had to fall back to the last good copy of the data. */
    var restoredFromBackup = false
        private set
    // Saving happens off the UI thread, newest state only: ten quick taps are one or two writes.
    private val saver = Executors.newSingleThreadExecutor { r -> Thread(r, "ledger-saver") }
    private val pending = AtomicReference<AppData?>(null)
    private val _data = MutableStateFlow(loadInitial())
    val data: StateFlow<AppData> = _data

    private fun loadInitial(): AppData {
        val loaded = store.load { JsonCodec.decode(JSONObject(it)) }
        restoredFromBackup = loaded.source == SafeStore.Source.BACKUP
        val existing = loaded.value
        if (existing != null) return ensurePresets(existing)
        // First run of v2: migrate v1 SharedPreferences transactions if present.
        val migrated = migrateV1()
        val base = AppData(
            accounts = Presets.accounts(), categories = Presets.categories(),
            transactions = migrated?.first ?: emptyList(),
            budgets = migrated?.second?.let { if (it > 0) listOf(Budget(amountCents = it)) else emptyList() } ?: emptyList(),
            settings = Settings(currency = migrated?.third ?: "EGP"),
        )
        store.save(JsonCodec.encode(base).toString())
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

    private fun writePending() {
        val next = pending.getAndSet(null) ?: return
        val saved = runCatching { store.save(JsonCodec.encode(next).toString()) }.isSuccess
        // Disk full or similar: keep it queued so the next change or flush tries again.
        if (!saved) pending.compareAndSet(null, next)
        else WidgetBridge.refresh(ctx)
    }

    /** Wait until everything is on disk. Called when the app leaves the screen. */
    fun flush(): Boolean =
        // Nothing left waiting means the write went through.
        runCatching { saver.submit { writePending() }.get(5, TimeUnit.SECONDS) }.isSuccess && pending.get() == null

    @Synchronized
    fun update(transform: (AppData) -> AppData) {
        val next = transform(_data.value)
        if (next == _data.value) return
        _data.value = next
        pending.set(next)
        saver.execute { writePending() }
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

    // ---- People / loans / repayments ----
    fun upsertPerson(person: Person) = update { d ->
        d.copy(people = if (d.people.any { it.id == person.id })
            d.people.map { if (it.id == person.id) person else it } else d.people + person)
    }

    /** Add a loan and its linked money-movement transaction (unless migrated). */
    fun addLoan(loan: Loan) = update { d ->
        val tx = if (loan.migrated) null else Transaction(
            type = if (loan.direction == LoanDirection.LENT) TxType.LOAN_OUT else TxType.LOAN_IN,
            amountCents = loan.principalCents, categoryId = "cat_loan", accountId = loan.accountId,
            note = d.person(loan.personId)?.name ?: "", merchant = d.person(loan.personId)?.name ?: "",
            dateEpochDay = loan.dateEpochDay, source = "loan", linkId = loan.id)
        d.copy(loans = d.loans + loan,
            transactions = if (tx == null) d.transactions else (listOf(tx) + d.transactions)
                .sortedWith(compareByDescending<Transaction> { it.dateEpochDay }.thenByDescending { it.createdAt }))
    }

    /** Edit loan fields; the linked transaction follows amount/account/date. */
    fun updateLoan(loan: Loan) = update { d ->
        d.copy(loans = d.loans.map { if (it.id == loan.id) loan else it },
            transactions = d.transactions.map { tx ->
                if (tx.linkId == loan.id && tx.type in TxType.loanTypes &&
                    (tx.type == TxType.LOAN_OUT || tx.type == TxType.LOAN_IN))
                    tx.copy(amountCents = loan.principalCents, accountId = loan.accountId,
                        dateEpochDay = loan.dateEpochDay,
                        type = if (loan.direction == LoanDirection.LENT) TxType.LOAN_OUT else TxType.LOAN_IN,
                        updatedAt = System.currentTimeMillis())
                else tx
            })
    }

    /** Delete a loan, its repayments, and all linked transactions (balances corrected). */
    fun deleteLoan(loanId: String) = update { d ->
        val repaymentIds = d.repayments.filter { it.loanId == loanId }.map { it.id }.toSet()
        d.copy(loans = d.loans.filter { it.id != loanId },
            repayments = d.repayments.filter { it.loanId != loanId },
            transactions = d.transactions.filter { it.linkId != loanId && it.linkId !in repaymentIds })
    }

    fun deletePerson(personId: String) = update { d ->
        val loanIds = d.loans.filter { it.personId == personId }.map { it.id }.toSet()
        val repaymentIds = d.repayments.filter { it.loanId in loanIds }.map { it.id }.toSet()
        d.copy(people = d.people.filter { it.id != personId },
            loans = d.loans.filter { it.personId != personId },
            repayments = d.repayments.filter { it.loanId !in loanIds },
            transactions = d.transactions.filter { it.linkId !in loanIds && it.linkId !in repaymentIds })
    }

    /** Record a (partial or full) repayment; creates the linked money movement. */
    fun recordRepayment(repayment: Repayment) = update { d ->
        val loan = d.loans.firstOrNull { it.id == repayment.loanId }
        val tx = if (repayment.migrated || loan == null) null else Transaction(
            type = if (loan.direction == LoanDirection.LENT) TxType.REPAY_IN else TxType.REPAY_OUT,
            amountCents = repayment.amountCents, categoryId = "cat_loan", accountId = repayment.accountId,
            note = d.person(loan.personId)?.name ?: "", merchant = d.person(loan.personId)?.name ?: "",
            dateEpochDay = repayment.dateEpochDay, source = "loan", linkId = repayment.id)
        d.copy(repayments = d.repayments + repayment,
            transactions = if (tx == null) d.transactions else (listOf(tx) + d.transactions)
                .sortedWith(compareByDescending<Transaction> { it.dateEpochDay }.thenByDescending { it.createdAt }))
    }

    fun deleteRepayment(repaymentId: String) = update { d ->
        d.copy(repayments = d.repayments.filter { it.id != repaymentId },
            transactions = d.transactions.filter { it.linkId != repaymentId })
    }

    // ---- Installment plans ----
    /** Add a plan; a positive down payment posts an expense transaction. */
    fun addInstallmentPlan(plan: InstallmentPlan) = update { d ->
        val tx = if (plan.downPaymentCents > 0) Transaction(
            type = TxType.EXPENSE, amountCents = plan.downPaymentCents,
            categoryId = plan.categoryId, accountId = plan.accountId,
            note = plan.title, merchant = plan.seller.ifBlank { plan.title },
            dateEpochDay = plan.createdAt.let { java.time.Instant.ofEpochMilli(it)
                .atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay() },
            source = "installment", linkId = plan.id) else null
        d.copy(installmentPlans = d.installmentPlans + plan,
            transactions = if (tx == null) d.transactions else (listOf(tx) + d.transactions)
                .sortedWith(compareByDescending<Transaction> { it.dateEpochDay }.thenByDescending { it.createdAt }))
    }

    fun updateInstallmentPlan(plan: InstallmentPlan) = update { d ->
        d.copy(installmentPlans = d.installmentPlans.map { if (it.id == plan.id) plan else it })
    }

    /** Delete a plan and its linked transactions (down payment + paid installments). */
    fun deleteInstallmentPlan(planId: String) = update { d ->
        val itemIds = d.installmentPlans.firstOrNull { it.id == planId }?.items?.map { it.id }?.toSet() ?: emptySet()
        d.copy(installmentPlans = d.installmentPlans.filter { it.id != planId },
            transactions = d.transactions.filter { it.linkId != planId && it.linkId !in itemIds })
    }

    /** Pay one installment from an account; posts the expense transaction. */
    fun payInstallment(planId: String, itemId: String, accountId: String,
                       dateEpochDay: Long = LocalDate.now().toEpochDay(),
                       amountCents: Long? = null) = update { d ->
        val plan = d.installmentPlans.firstOrNull { it.id == planId } ?: return@update d
        val item = plan.items.firstOrNull { it.id == itemId } ?: return@update d
        if (item.paid) return@update d
        val amount = amountCents ?: item.amountCents
        val newPlan = plan.copy(items = plan.items.map {
            if (it.id == itemId) it.copy(paidEpochDay = dateEpochDay, paidAccountId = accountId,
                paidAmountCents = amount) else it
        })
        val tx = Transaction(type = TxType.EXPENSE, amountCents = amount,
            categoryId = plan.categoryId, accountId = accountId,
            note = "${plan.title} (${item.index}/${plan.count})",
            merchant = plan.seller.ifBlank { plan.title },
            dateEpochDay = dateEpochDay, source = "installment", linkId = item.id)
        d.copy(installmentPlans = d.installmentPlans.map { if (it.id == planId) newPlan else it },
            transactions = (listOf(tx) + d.transactions)
                .sortedWith(compareByDescending<Transaction> { it.dateEpochDay }.thenByDescending { it.createdAt }))
    }

    /** Undo an installment payment and remove its transaction. */
    fun unpayInstallment(planId: String, itemId: String) = update { d ->
        d.copy(installmentPlans = d.installmentPlans.map { plan ->
            if (plan.id != planId) plan else plan.copy(items = plan.items.map {
                if (it.id == itemId) it.copy(paidEpochDay = null, paidAccountId = null, paidAmountCents = null) else it
            })
        }, transactions = d.transactions.filter { it.linkId != itemId })
    }

    fun updateSettings(s: Settings) = update { it.copy(settings = s) }

    // ---- Worship and the day plan ----
    fun updateLife(change: (LifeData) -> LifeData) = update { it.copy(life = change(it.life)) }

    // ---- Accounts across apps and currencies ----
    /** Save exchange rates (main-currency units per unit), fetched or typed in. */
    fun setRates(rates: Map<String, Double>, source: String) = update { d ->
        d.copy(settings = d.settings.copy(rates = d.settings.rates + rates,
            ratesUpdatedAt = System.currentTimeMillis(), ratesSource = source))
    }

    /** Add an account from a known template (NBE, Telda, ...); returns its id. */
    fun addProviderAccount(key: String, lang: String): String? {
        var id: String? = null
        update { d ->
            val existing = d.accounts.firstOrNull { !it.archived && Providers.of(it)?.key == key }
            if (existing != null) { id = existing.id; return@update d }
            val acc = Providers.newAccount(d, key, lang) ?: return@update d
            id = acc.id
            d.copy(accounts = d.accounts + acc)
        }
        return id
    }

    /** Bring an investment account to the value the user reads in its app today. */
    fun setAccountValue(accountId: String, valueCents: Long,
                        dateEpochDay: Long = LocalDate.now().toEpochDay()) {
        val tx = Valuation.adjustment(_data.value, accountId, valueCents, dateEpochDay) ?: return
        addTransaction(tx)
    }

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
        val json = JSONObject(text)
        val decoded = ensurePresets(JsonCodec.decode(json))
        // Backups from before 0.3.0 hold money only: keep the worship log and plan already here.
        update { current -> if (json.has("life")) decoded else decoded.copy(life = current.life) }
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
                people = d.people.filter { !it.id.startsWith("sample_") } +
                    Person("sample_ahmed", "Ahmed"),
                loans = d.loans.filter { !it.id.startsWith("sample_") } + Loan(
                    id = "sample_loan_1", personId = "sample_ahmed",
                    direction = LoanDirection.LENT, principalCents = 2000_00,
                    dateEpochDay = today.minusDays(10).toEpochDay(),
                    dueEpochDay = today.plusDays(5).toEpochDay(), migrated = true),
                repayments = d.repayments.filter { !it.id.startsWith("sample_") } + Repayment(
                    id = "sample_repay_1", loanId = "sample_loan_1", amountCents = 500_00,
                    dateEpochDay = today.minusDays(3).toEpochDay(), migrated = true),
                installmentPlans = d.installmentPlans.filter { !it.id.startsWith("sample_") } +
                    InstallmentPlan(
                        id = "sample_plan_1", title = "Phone", seller = "Store",
                        totalCents = 18000_00, downPaymentCents = 3000_00,
                        installmentCents = 1250_00, count = 12,
                        startEpochDay = today.plusDays(12).toEpochDay(),
                        items = InstallmentMath.schedule(15000_00, 12, today.plusDays(12))),
            )
        }
    }

    fun clearSampleData() = update { d ->
        d.copy(transactions = d.transactions.filter { it.source != "sample" },
            people = d.people.filter { !it.id.startsWith("sample_") },
            loans = d.loans.filter { !it.id.startsWith("sample_") },
            repayments = d.repayments.filter { !it.id.startsWith("sample_") },
            installmentPlans = d.installmentPlans.filter { !it.id.startsWith("sample_") },
            settings = d.settings.copy(sampleData = false))
    }

    fun wipeAll() {
        update {
            AppData(accounts = Presets.accounts(), categories = Presets.categories(),
                settings = it.settings.copy(sampleData = false, onboarded = true))
        }
        // "Erase everything" includes the safety copies.
        flush()
        store.deleteCopies()
        AiHub.eraseChats(ctx)
    }

    companion object {
        private const val FILE_NAME = "pocketledger-v2.json"
        @Volatile private var instance: Repository? = null
        fun get(ctx: Context): Repository = instance ?: synchronized(this) {
            instance ?: Repository(ctx.applicationContext).also { instance = it }
        }
        /** Read-only snapshot for widgets (no singleton side effects beyond file read). */
        fun snapshot(ctx: Context): AppData {
            // The live state when the app is running, so widgets never show an older save.
            instance?.let { return it.data.value }
            return SafeStore(ctx.filesDir, FILE_NAME).peek { JsonCodec.decode(JSONObject(it)) }
                ?: AppData(accounts = Presets.accounts(), categories = Presets.categories())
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
        put("version", 3)
        put("life", LifeCodec.encode(d.life))
        put("accounts", JSONArray().also { a -> d.accounts.forEach { a.put(JSONObject()
            .put("id", it.id).put("name", it.name).put("type", it.type).put("icon", it.icon)
            .put("colorHex", it.colorHex).put("openingBalanceCents", it.openingBalanceCents)
            .put("archived", it.archived).put("sortOrder", it.sortOrder)
            .put("currency", it.currency).put("provider", it.provider)) } })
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
            .put("source", it.source).put("recurringId", it.recurringId ?: JSONObject.NULL)
            .put("linkId", it.linkId ?: JSONObject.NULL)
            .put("toAmountCents", it.toAmountCents ?: JSONObject.NULL)
            .put("baseCents", it.baseCents ?: JSONObject.NULL)) } })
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
            .put("sampleData", d.settings.sampleData).put("notifyDue", d.settings.notifyDue)
            .put("rates", JSONObject().also { r -> d.settings.rates.forEach { (k, v) -> r.put(k, v) } })
            .put("ratesUpdatedAt", d.settings.ratesUpdatedAt).put("ratesSource", d.settings.ratesSource))
        put("people", JSONArray().also { a -> d.people.forEach { a.put(JSONObject()
            .put("id", it.id).put("name", it.name).put("phone", it.phone).put("note", it.note)
            .put("createdAt", it.createdAt)) } })
        put("loans", JSONArray().also { a -> d.loans.forEach { a.put(JSONObject()
            .put("id", it.id).put("personId", it.personId).put("direction", it.direction)
            .put("principalCents", it.principalCents).put("accountId", it.accountId)
            .put("dateEpochDay", it.dateEpochDay).put("dueEpochDay", it.dueEpochDay ?: JSONObject.NULL)
            .put("note", it.note).put("migrated", it.migrated).put("createdAt", it.createdAt)) } })
        put("repayments", JSONArray().also { a -> d.repayments.forEach { a.put(JSONObject()
            .put("id", it.id).put("loanId", it.loanId).put("amountCents", it.amountCents)
            .put("accountId", it.accountId).put("dateEpochDay", it.dateEpochDay)
            .put("note", it.note).put("migrated", it.migrated).put("createdAt", it.createdAt)) } })
        put("installmentPlans", JSONArray().also { a -> d.installmentPlans.forEach { plan -> a.put(JSONObject()
            .put("id", plan.id).put("title", plan.title).put("seller", plan.seller)
            .put("totalCents", plan.totalCents).put("downPaymentCents", plan.downPaymentCents)
            .put("installmentCents", plan.installmentCents).put("count", plan.count)
            .put("startEpochDay", plan.startEpochDay).put("intervalDays", plan.intervalDays)
            .put("accountId", plan.accountId).put("categoryId", plan.categoryId)
            .put("feesNote", plan.feesNote).put("note", plan.note).put("createdAt", plan.createdAt)
            .put("items", JSONArray().also { ia -> plan.items.forEach { ia.put(JSONObject()
                .put("id", it.id).put("index", it.index).put("dueEpochDay", it.dueEpochDay)
                .put("amountCents", it.amountCents)
                .put("paidEpochDay", it.paidEpochDay ?: JSONObject.NULL)
                .put("paidAccountId", it.paidAccountId ?: JSONObject.NULL)
                .put("paidAmountCents", it.paidAmountCents ?: JSONObject.NULL)) } })) } })
    }

    private fun JSONArray.objs(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
    private fun JSONObject.strOrNull(k: String): String? = if (isNull(k)) null else optString(k).ifBlank { null }
    private fun JSONObject.longOrNull(k: String): Long? = if (isNull(k) || !has(k)) null else optLong(k)

    fun decode(o: JSONObject): AppData = AppData(
        life = LifeCodec.decode(o.optJSONObject("life")),
        accounts = o.optJSONArray("accounts")?.objs()?.map { Account(it.optString("id"), it.optString("name"),
            it.optString("type", "cash"), it.optString("icon", "payments"), it.optString("colorHex", "#2E7D32"),
            it.optLong("openingBalanceCents"), it.optBoolean("archived"), it.optInt("sortOrder"),
            currency = it.optString("currency"), provider = it.optString("provider")) } ?: emptyList(),
        categories = o.optJSONArray("categories")?.objs()?.map { Category(it.optString("id"), it.optString("nameEn"),
            it.optString("nameAr"), it.optString("type", TxType.EXPENSE), it.optString("icon", "label"),
            it.optString("colorHex", "#607D8B"), it.optBoolean("custom"), it.optBoolean("archived"),
            it.optInt("sortOrder")) } ?: emptyList(),
        transactions = o.optJSONArray("transactions")?.objs()?.map { Transaction(it.optString("id"),
            it.optString("type", TxType.EXPENSE), it.optLong("amountCents"), it.optString("categoryId", "cat_other"),
            it.optString("accountId", "acc_cash"), it.strOrNull("toAccountId"), it.optString("note"),
            it.optString("merchant"), it.optLong("dateEpochDay", LocalDate.now().toEpochDay()),
            it.optLong("createdAt"), it.optLong("updatedAt"), it.optBoolean("deleted"),
            it.optString("source", "manual"), it.strOrNull("recurringId"), it.strOrNull("linkId"),
            toAmountCents = it.longOrNull("toAmountCents"), baseCents = it.longOrNull("baseCents")) } ?: emptyList(),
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
            it.optBoolean("onboarded"), it.optBoolean("sampleData"),
            it.optBoolean("notifyDue", true),
            rates = it.optJSONObject("rates")?.let { r ->
                r.keys().asSequence().mapNotNull { k ->
                    r.optDouble(k, Double.NaN).takeIf { v -> v.isFinite() && v > 0 }?.let { v -> k to v }
                }.toMap()
            } ?: emptyMap(),
            ratesUpdatedAt = it.optLong("ratesUpdatedAt"),
            ratesSource = it.optString("ratesSource")) } ?: Settings(),
        people = o.optJSONArray("people")?.objs()?.map { Person(it.optString("id"), it.optString("name"),
            it.optString("phone"), it.optString("note"), it.optLong("createdAt")) } ?: emptyList(),
        loans = o.optJSONArray("loans")?.objs()?.map { Loan(it.optString("id"), it.optString("personId"),
            it.optString("direction", LoanDirection.LENT), it.optLong("principalCents"),
            it.optString("accountId", "acc_cash"), it.optLong("dateEpochDay", LocalDate.now().toEpochDay()),
            it.longOrNull("dueEpochDay"), it.optString("note"), it.optBoolean("migrated"),
            it.optLong("createdAt")) } ?: emptyList(),
        repayments = o.optJSONArray("repayments")?.objs()?.map { Repayment(it.optString("id"),
            it.optString("loanId"), it.optLong("amountCents"), it.optString("accountId", "acc_cash"),
            it.optLong("dateEpochDay", LocalDate.now().toEpochDay()), it.optString("note"),
            it.optBoolean("migrated"), it.optLong("createdAt")) } ?: emptyList(),
        installmentPlans = o.optJSONArray("installmentPlans")?.objs()?.map { plan ->
            InstallmentPlan(plan.optString("id"), plan.optString("title"), plan.optString("seller"),
                plan.optLong("totalCents"), plan.optLong("downPaymentCents"),
                plan.optLong("installmentCents"), plan.optInt("count"),
                plan.optLong("startEpochDay", LocalDate.now().toEpochDay()), plan.optInt("intervalDays"),
                plan.optString("accountId", "acc_cash"), plan.optString("categoryId", "cat_shopping"),
                plan.optString("feesNote"), plan.optString("note"),
                plan.optJSONArray("items")?.objs()?.map { InstallmentItem(it.optString("id"),
                    it.optInt("index"), it.optLong("dueEpochDay"), it.optLong("amountCents"),
                    it.longOrNull("paidEpochDay"), it.strOrNull("paidAccountId"),
                    it.longOrNull("paidAmountCents")) } ?: emptyList(),
                plan.optLong("createdAt"))
        } ?: emptyList(),
    ).let { d ->
        // Legacy Debts -> People/Loans/Repayments, losslessly, once.
        if (d.loans.isEmpty() && d.debts.isNotEmpty()) {
            val (people, loans, repayments) = LoanMath.migrateDebts(d.debts)
            d.copy(people = people, loans = loans, repayments = repayments, debts = emptyList())
        } else d.copy(debts = emptyList())
    }
}
