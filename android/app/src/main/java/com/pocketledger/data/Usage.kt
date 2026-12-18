package com.pocketledger.data

import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.pow

/**
 * Something the user records again and again, learned from their own history
 * (for example "Coffee · 85" or "Uber"). [amountCents] is 0 when the amount
 * varies too much to repeat blindly; the UI then asks for the amount.
 */
data class Usual(
    val type: String,
    val label: String,
    val merchant: String,
    val note: String,
    val categoryId: String,
    val accountId: String,
    val amountCents: Long,
    val count: Int,
    val lastEpochDay: Long,
) {
    val fixedAmount: Boolean get() = amountCents > 0
}

/**
 * Adapts the app to how this person actually uses it. Everything is derived
 * on-device from the ledger itself: no tracking, no extra stored state, and
 * it follows the user as their habits change (recent activity weighs more).
 */
object Usage {
    const val MODE_MANUAL = "manual"
    const val MODE_SENTENCE = "nl"

    private val sentenceSources = setOf("nl", "ai", "voice")
    private val manualSources = setOf("manual", "receipt")

    /** Entries the app made on its own; they say nothing about the user's choices. */
    private val autoSources = setOf("recurring", "loan", "installment")

    private const val HALF_LIFE_DAYS = 30.0

    /** Recency weight: an entry from a month ago counts half as much as today's. */
    fun weight(epochDay: Long, today: LocalDate): Double {
        val age = (today.toEpochDay() - epochDay).coerceAtLeast(0)
        return 0.5.pow(age / HALF_LIFE_DAYS)
    }

    private fun userEntered(tx: Transaction) = !tx.deleted && tx.source !in autoSources

    fun labelOf(tx: Transaction): String = tx.merchant.ifBlank { tx.note }.trim()

    /**
     * Which add mode the user reaches for: typing/speaking a sentence or the
     * manual form. Looks at the last 20 entries (a multi-item sentence counts
     * once) and needs at least 3 before it changes the default.
     */
    fun preferredInputMode(txs: List<Transaction>): String {
        val entries = txs.asSequence()
            .filter { !it.deleted && (it.source in sentenceSources || it.source in manualSources) }
            .sortedByDescending { it.createdAt }
            // Items saved together from one sentence share (almost) the same timestamp.
            .distinctBy { if (it.source in sentenceSources) "${it.source}:${it.createdAt / 2000}" else it.id }
            .take(20)
            .toList()
        if (entries.size < 3) return MODE_MANUAL
        val sentence = entries.count { it.source in sentenceSources }
        return if (sentence * 2 > entries.size) MODE_SENTENCE else MODE_MANUAL
    }

    /** The account the user most often uses for [type], weighted toward recent use. */
    fun preferredAccountId(data: AppData, type: String, today: LocalDate = LocalDate.now()): String? {
        val active = data.accounts.filter { !it.archived }.map { it.id }.toSet()
        return data.transactions.asSequence()
            .filter { userEntered(it) && it.type == type && it.accountId in active }
            .sortedByDescending { it.dateEpochDay }
            .take(60)
            .groupBy { it.accountId }
            .mapValues { (_, txs) -> txs.sumOf { weight(it.dateEpochDay, today) } }
            .maxByOrNull { it.value }?.key
    }

    /** Usual destination for transfers out of [fromAccountId]. */
    fun preferredTransferTarget(data: AppData, fromAccountId: String, today: LocalDate = LocalDate.now()): String? {
        val active = data.accounts.filter { !it.archived }.map { it.id }.toSet()
        return data.transactions.asSequence()
            .filter {
                userEntered(it) && it.type == TxType.TRANSFER && it.accountId == fromAccountId &&
                    it.toAccountId != null && it.toAccountId != fromAccountId && it.toAccountId in active
            }
            .sortedByDescending { it.dateEpochDay }
            .take(30)
            .groupBy { it.toAccountId!! }
            .mapValues { (_, txs) -> txs.sumOf { weight(it.dateEpochDay, today) } }
            .maxByOrNull { it.value }?.key
    }

    /** Categories of [type], the ones this user picks most (recently) first. */
    fun rankedCategories(data: AppData, type: String, today: LocalDate = LocalDate.now()): List<Category> {
        val since = today.minusDays(120).toEpochDay()
        val scores = data.transactions.asSequence()
            .filter { userEntered(it) && it.type == type && it.dateEpochDay >= since }
            .groupBy { it.categoryId }
            .mapValues { (_, txs) -> txs.sumOf { weight(it.dateEpochDay, today) } }
        return data.categories.filter { !it.archived && it.type == type }
            .sortedWith(compareByDescending<Category> { scores[it.id] ?: 0.0 }.thenBy { it.sortOrder })
    }

    private data class Group(val usual: Usual, val score: Double)

    /** Group past entries by what they were (label + category) and summarize each. */
    private fun groups(
        data: AppData,
        types: Set<String>,
        sinceEpochDay: Long,
        today: LocalDate,
        minCount: Int,
    ): List<Group> {
        val activeAccounts = data.accounts.filter { !it.archived }.map { it.id }.toSet()
        val fallbackAccount = data.accounts.filter { !it.archived }.minByOrNull { it.sortOrder }?.id
            ?: "acc_cash"
        val liveCategories = data.categories.filter { !it.archived }.map { it.id }.toSet()
        return data.transactions.asSequence()
            .filter {
                userEntered(it) && it.type in types && it.dateEpochDay >= sinceEpochDay &&
                    it.categoryId in liveCategories && labelOf(it).isNotBlank()
            }
            .groupBy { Triple(it.type, Categorizer.normalize(labelOf(it)), it.categoryId) }
            .filter { (_, txs) -> txs.size >= minCount }
            .map { (_, txs) ->
                val newest = txs.maxWith(compareBy<Transaction> { it.dateEpochDay }.thenBy { it.createdAt })
                // The amount they usually pay: the most frequent one, if it really is typical.
                val byAmount = txs.groupBy { it.amountCents }
                val topCount = byAmount.values.maxOf { it.size }
                val typical = byAmount.filter { it.value.size == topCount }
                    .maxByOrNull { (_, same) -> same.maxOf { it.dateEpochDay } }!!.key
                val fixed = if (txs.size == 1) newest.amountCents
                    else if (topCount >= 2 && topCount * 2 >= txs.size) typical else 0L
                // Account they usually pay this with, weighted toward recent use.
                val account = txs.filter { it.accountId in activeAccounts }
                    .groupBy { it.accountId }
                    .mapValues { (_, same) -> same.sumOf { weight(it.dateEpochDay, today) } }
                    .maxByOrNull { it.value }
                    ?.key ?: fallbackAccount
                Group(
                    Usual(
                        type = newest.type,
                        label = labelOf(newest),
                        merchant = newest.merchant.trim(),
                        note = newest.note.trim(),
                        categoryId = newest.categoryId,
                        accountId = account,
                        amountCents = fixed,
                        count = txs.size,
                        lastEpochDay = newest.dateEpochDay,
                    ),
                    txs.sumOf { weight(it.dateEpochDay, today) },
                )
            }
    }

    /**
     * The user's "usuals": things recorded at least twice in the last 90 days,
     * ranked by how often and how recently. Shown as one-tap shortcuts.
     */
    fun usuals(data: AppData, limit: Int = 6, today: LocalDate = LocalDate.now()): List<Usual> =
        groups(data, setOf(TxType.EXPENSE, TxType.INCOME), today.minusDays(90).toEpochDay(), today, 2)
            .sortedByDescending { it.score }
            .map { it.usual }
            .take(limit)

    /**
     * Past places/notes matching what the user is typing (all of them, most
     * used first, when [query] is blank). Prefix matches rank above others.
     */
    fun merchantSuggestions(
        data: AppData,
        query: String,
        type: String,
        limit: Int = 6,
        today: LocalDate = LocalDate.now(),
    ): List<Usual> {
        val q = Categorizer.normalize(query)
        val all = groups(data, setOf(type), today.minusDays(365).toEpochDay(), today, 1)
        // One suggestion per label: keep its most used category.
        val perLabel = all.groupBy { Categorizer.normalize(it.usual.label) }
            .map { (_, same) -> same.maxBy { it.score } }
        return perLabel
            .filter { g -> q.isEmpty() || Categorizer.normalize(g.usual.label).contains(q) }
            .sortedWith(
                compareByDescending<Group> { q.isNotEmpty() && Categorizer.normalize(it.usual.label).startsWith(q) }
                    .thenByDescending { it.score },
            )
            .map { it.usual }
            .take(limit)
    }

    /**
     * Amounts the user enters again and again (at least twice in the last
     * 120 days) for [categoryId], or for any category of [type] when null.
     */
    fun frequentAmounts(
        data: AppData,
        type: String,
        categoryId: String?,
        limit: Int = 3,
        today: LocalDate = LocalDate.now(),
    ): List<Long> {
        val since = today.minusDays(120).toEpochDay()
        return data.transactions.asSequence()
            .filter {
                userEntered(it) && it.type == type && it.dateEpochDay >= since &&
                    (categoryId == null || it.categoryId == categoryId)
            }
            .groupBy { it.amountCents }
            .filter { it.value.size >= 2 }
            .entries
            .sortedWith(
                compareByDescending<Map.Entry<Long, List<Transaction>>> { e ->
                    e.value.sumOf { weight(it.dateEpochDay, today) }
                }.thenBy { it.key },
            )
            .map { it.key }
            .take(limit)
    }

    /** Expenses recorded for [day]. */
    fun spentOn(data: AppData, day: LocalDate = LocalDate.now()): Long =
        data.transactions.filter { !it.deleted && it.type == TxType.EXPENSE && it.dateEpochDay == day.toEpochDay() }
            .sumOf { it.amountCents }

    /** Days left in the month including [today]. */
    fun daysLeftInMonth(today: LocalDate = LocalDate.now()): Int =
        YearMonth.from(today).lengthOfMonth() - today.dayOfMonth + 1

    /** What can still be spent per day this month and stay within [budgetCents]. */
    fun dailyAllowanceCents(budgetCents: Long, spentCents: Long, today: LocalDate = LocalDate.now()): Long {
        val remaining = budgetCents - spentCents
        if (remaining <= 0) return 0
        return remaining / daysLeftInMonth(today)
    }
}
