package com.pocketledger.data

import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.roundToLong

data class Period(val start: LocalDate, val end: LocalDate) {
    fun contains(d: LocalDate) = !d.isBefore(start) && !d.isAfter(end)
    val days: Long get() = end.toEpochDay() - start.toEpochDay() + 1
    companion object {
        fun month(ym: YearMonth = YearMonth.now()) = Period(ym.atDay(1), ym.atEndOfMonth())
        fun week(today: LocalDate = LocalDate.now()): Period {
            val start = today.minusDays((today.dayOfWeek.value - 1).toLong())
            return Period(start, start.plusDays(6))
        }
        fun year(y: Int = LocalDate.now().year) = Period(LocalDate.of(y, 1, 1), LocalDate.of(y, 12, 31))
        fun lastDays(n: Long, today: LocalDate = LocalDate.now()) = Period(today.minusDays(n - 1), today)
    }
}

data class Summary(
    val incomeCents: Long, val expenseCents: Long, val netCents: Long,
    val savingsRate: Double, val txCount: Int, val avgDailyExpenseCents: Long,
    val noSpendDays: Int,
)

data class CategorySlice(val categoryId: String, val amountCents: Long, val share: Double, val count: Int)
data class MonthPoint(val month: YearMonth, val incomeCents: Long, val expenseCents: Long)
data class DayPoint(val date: LocalDate, val expenseCents: Long, val cumulativeCents: Long)
data class MerchantTotal(val name: String, val amountCents: Long, val count: Int)
data class BudgetStatus(val budget: Budget, val spentCents: Long, val fraction: Double, val over: Boolean)
data class Insight(val kind: String, val titleEn: String, val titleAr: String,
                   val detailEn: String, val detailAr: String, val amountCents: Long? = null)

object Reports {
    fun inPeriod(txs: List<Transaction>, p: Period) =
        txs.filter { !it.deleted && p.contains(it.date) }

    /** Balance in the account's own currency. */
    fun accountBalance(data: AppData, accountId: String): Long {
        val acc = data.account(accountId) ?: return 0
        var bal = acc.openingBalanceCents
        for (tx in data.liveTx()) {
            when {
                tx.type == TxType.INCOME && tx.accountId == accountId -> bal += tx.amountCents
                tx.type == TxType.EXPENSE && tx.accountId == accountId -> bal -= tx.amountCents
                tx.type == TxType.TRANSFER && tx.accountId == accountId -> bal -= tx.amountCents
                tx.type == TxType.TRANSFER && tx.toAccountId == accountId -> bal += tx.toAmountCents ?: tx.amountCents
                // Market value updates of an investment.
                tx.type == TxType.GAIN && tx.accountId == accountId -> bal += tx.amountCents
                tx.type == TxType.LOSS && tx.accountId == accountId -> bal -= tx.amountCents
                // Loan movements move real money but are not income/expense.
                (tx.type == TxType.LOAN_OUT || tx.type == TxType.REPAY_OUT) && tx.accountId == accountId -> bal -= tx.amountCents
                (tx.type == TxType.LOAN_IN || tx.type == TxType.REPAY_IN) && tx.accountId == accountId -> bal += tx.amountCents
            }
        }
        return bal
    }

    /** An account's balance in the main currency; null while its currency has no rate. */
    fun accountBalanceInMain(data: AppData, account: Account): Long? =
        Fx.toMain(accountBalance(data, account.id), account.currencyOr(data.settings.currency), data.settings)

    /** Everything the user has, in the main currency. Accounts with no known rate are left out. */
    fun totalBalance(data: AppData): Long =
        data.accounts.filter { !it.archived }.sumOf { accountBalanceInMain(data, it) ?: 0L }

    /** Currencies held in active accounts with money in them but no exchange rate yet. */
    fun missingRates(data: AppData): Set<String> =
        data.accounts.filter { !it.archived && accountBalanceInMain(data, it) == null &&
            accountBalance(data, it.id) != 0L }
            .map { Fx.code(it.currencyOr(data.settings.currency)) }.toSet()

    fun summary(txs: List<Transaction>, p: Period): Summary {
        val list = inPeriod(txs, p)
        val income = list.filter { it.type == TxType.INCOME }.sumOf { it.reportCents }
        val expense = list.filter { it.type == TxType.EXPENSE }.sumOf { it.reportCents }
        val spendDays = list.filter { it.type == TxType.EXPENSE }.map { it.dateEpochDay }.toSet()
        val elapsedDays = minOf(p.days, maxOf(1, LocalDate.now().toEpochDay() - p.start.toEpochDay() + 1))
        return Summary(
            incomeCents = income, expenseCents = expense, netCents = income - expense,
            savingsRate = if (income > 0) (income - expense).toDouble() / income else 0.0,
            txCount = list.count { it.type == TxType.INCOME || it.type == TxType.EXPENSE },
            avgDailyExpenseCents = if (elapsedDays > 0) expense / elapsedDays else 0,
            noSpendDays = (elapsedDays - spendDays.count { it in p.start.toEpochDay()..minOf(p.end, LocalDate.now()).toEpochDay() })
                .toInt().coerceAtLeast(0),
        )
    }

    fun byCategory(txs: List<Transaction>, p: Period, type: String = TxType.EXPENSE): List<CategorySlice> {
        val list = inPeriod(txs, p).filter { it.type == type }
        val total = list.sumOf { it.reportCents }.coerceAtLeast(1)
        return list.groupBy { it.categoryId }
            .map { (cat, items) -> CategorySlice(cat, items.sumOf { it.reportCents },
                items.sumOf { it.reportCents }.toDouble() / total, items.size) }
            .sortedByDescending { it.amountCents }
    }

    fun monthlySeries(txs: List<Transaction>, months: Int, end: YearMonth = YearMonth.now()): List<MonthPoint> =
        (months - 1 downTo 0).map { back ->
            val ym = end.minusMonths(back.toLong())
            val s = summary(txs, Period.month(ym))
            MonthPoint(ym, s.incomeCents, s.expenseCents)
        }

    fun dailySeries(txs: List<Transaction>, p: Period): List<DayPoint> {
        val byDay = inPeriod(txs, p).filter { it.type == TxType.EXPENSE }
            .groupBy { it.dateEpochDay }.mapValues { (_, v) -> v.sumOf { it.reportCents } }
        var cum = 0L
        return (0 until p.days).map { i ->
            val d = p.start.plusDays(i)
            val amt = byDay[d.toEpochDay()] ?: 0
            cum += amt
            DayPoint(d, amt, cum)
        }
    }

    fun topExpenses(txs: List<Transaction>, p: Period, limit: Int = 10): List<Transaction> =
        inPeriod(txs, p).filter { it.type == TxType.EXPENSE }
            .sortedByDescending { it.reportCents }.take(limit)

    fun topMerchants(txs: List<Transaction>, p: Period, limit: Int = 10): List<MerchantTotal> =
        inPeriod(txs, p).filter { it.type == TxType.EXPENSE }
            .groupBy { it.merchant.ifBlank { it.note }.trim().lowercase() }
            .filterKeys { it.isNotBlank() }
            .map { (name, items) -> MerchantTotal(
                items.first().merchant.ifBlank { items.first().note },
                items.sumOf { it.reportCents }, items.size) }
            .sortedByDescending { it.amountCents }.take(limit)

    /** Run-rate forecast of total expense for the month containing [today]. */
    fun monthEndForecastCents(txs: List<Transaction>, today: LocalDate = LocalDate.now()): Long {
        val ym = YearMonth.from(today)
        val spent = summary(txs, Period(ym.atDay(1), today)).expenseCents
        if (today.dayOfMonth == 0) return spent
        return (spent.toDouble() / today.dayOfMonth * ym.lengthOfMonth()).roundToLong()
    }

    fun budgetStatuses(data: AppData, ym: YearMonth = YearMonth.now()): List<BudgetStatus> {
        val p = Period.month(ym)
        val expenses = inPeriod(data.transactions, p).filter { it.type == TxType.EXPENSE }
        return data.budgets.map { b ->
            val spent = if (b.categoryId == null) expenses.sumOf { it.reportCents }
            else expenses.filter { it.categoryId == b.categoryId }.sumOf { it.reportCents }
            BudgetStatus(b, spent, if (b.amountCents > 0) spent.toDouble() / b.amountCents else 0.0,
                spent > b.amountCents)
        }.sortedByDescending { it.fraction }
    }

    /** Detect likely subscriptions: same merchant/note + similar amount in >=2 distinct months. */
    fun detectRecurring(txs: List<Transaction>): List<MerchantTotal> =
        txs.filter { !it.deleted && it.type == TxType.EXPENSE }
            .groupBy { it.merchant.ifBlank { it.note }.trim().lowercase() }
            .filterKeys { it.isNotBlank() }
            .filter { (_, items) ->
                val months = items.map { YearMonth.from(it.date) }.toSet()
                if (months.size < 2 || items.size < 2) return@filter false
                val amounts = items.map { it.reportCents }
                val avg = amounts.average()
                amounts.all { abs(it - avg) <= avg * 0.25 }
            }
            .map { (_, items) -> MerchantTotal(items.first().merchant.ifBlank { items.first().note },
                items.map { it.reportCents }.average().roundToLong(), items.size) }
            .sortedByDescending { it.amountCents }

    fun insights(data: AppData, today: LocalDate = LocalDate.now()): List<Insight> {
        val out = mutableListOf<Insight>()
        val cur = Period.month(YearMonth.from(today))
        val prev = Period.month(YearMonth.from(today).minusMonths(1))
        val curS = summary(data.transactions, cur)
        val prevS = summary(data.transactions, prev)
        val langCat = { id: String -> data.category(id) }

        // Biggest category change vs last month
        val curCats = byCategory(data.transactions, cur).associateBy { it.categoryId }
        val prevCats = byCategory(data.transactions, prev).associateBy { it.categoryId }
        (curCats.keys + prevCats.keys).map { id ->
            id to ((curCats[id]?.amountCents ?: 0) - (prevCats[id]?.amountCents ?: 0))
        }.maxByOrNull { abs(it.second) }?.takeIf { abs(it.second) >= 100_00 }?.let { (id, delta) ->
            val c = langCat(id)
            out += Insight("category_change",
                "${c?.nameEn ?: id} ${if (delta > 0) "up" else "down"} vs last month",
                "${c?.nameAr ?: id} ${if (delta > 0) "زادت" else "قلت"} عن الشهر اللي فات",
                "Difference so far this month compared with all of last month.",
                "الفرق لحد دلوقتي مقارنة بالشهر اللي فات كله.", delta)
        }
        // Unusual expense: > 3x median expense this month and top item
        val expenses = inPeriod(data.transactions, cur).filter { it.type == TxType.EXPENSE }
            .sortedBy { it.reportCents }
        if (expenses.size >= 5) {
            val median = expenses[expenses.size / 2].reportCents
            val biggest = expenses.last()
            if (median > 0 && biggest.reportCents > median * 3) {
                out += Insight("unusual", "Unusually large expense", "مصروف كبير غير معتاد",
                    "${biggest.note.ifBlank { biggest.merchant }} is well above your typical purchase this month.",
                    "${biggest.note.ifBlank { biggest.merchant }} أكبر بكتير من مشترياتك المعتادة الشهر ده.",
                    biggest.reportCents)
            }
        }
        // Savings rate
        if (curS.incomeCents > 0) {
            val pct = (curS.savingsRate * 100).roundToLong()
            out += Insight("savings", "Saving $pct% of income this month", "بتوفر $pct٪ من دخلك الشهر ده",
                if (pct >= 20) "That's a healthy savings rate." else "Aim for 20% if you can.",
                if (pct >= 20) "دي نسبة توفير كويسة." else "حاول توصل لـ٢٠٪ لو تقدر.", curS.netCents)
        }
        // Forecast vs income
        val forecast = monthEndForecastCents(data.transactions, today)
        if (forecast > 0 && today.dayOfMonth >= 5) {
            out += Insight("forecast", "On pace to spend this much by month-end",
                "متوقع تصرف المبلغ ده لحد آخر الشهر",
                "Based on your daily spending so far this month.",
                "حسب معدل صرفك اليومي لحد دلوقتي.", forecast)
        }
        // No-spend days + avg daily
        if (curS.noSpendDays > 0) out += Insight("no_spend",
            "${curS.noSpendDays} no-spend day${if (curS.noSpendDays == 1) "" else "s"} this month",
            "${curS.noSpendDays} يوم من غير مصاريف الشهر ده",
            "Average daily spend is shown in Reports.", "متوسط الصرف اليومي موجود في التقارير.",
            curS.avgDailyExpenseCents)
        // Subscriptions detected
        detectRecurring(data.transactions).take(1).firstOrNull()?.let { sub ->
            out += Insight("subscription", "Looks like a recurring payment: ${sub.name}",
                "يبدو إن ده دفع متكرر: ${sub.name}",
                "Seen ${sub.count} times at a similar amount. Add it under Recurring to track it.",
                "ظهر ${sub.count} مرات بمبلغ قريب. ضيفه في المتكرر عشان تتابعه.", sub.amountCents)
        }
        // Month over month total
        if (prevS.expenseCents > 0 && curS.expenseCents > 0) {
            val deltaPct = ((curS.expenseCents - prevS.expenseCents).toDouble() / prevS.expenseCents * 100).roundToLong()
            out += Insight("mom", "Spending ${if (deltaPct >= 0) "up" else "down"} ${abs(deltaPct)}% vs last month",
                "الصرف ${if (deltaPct >= 0) "زاد" else "قل"} ${abs(deltaPct)}٪ عن الشهر اللي فات",
                "Month-to-date compared with the whole previous month.",
                "من أول الشهر لحد دلوقتي مقارنة بالشهر اللي فات كله.",
                curS.expenseCents - prevS.expenseCents)
        }
        return out
    }

    /** Upcoming fixed commitments in [from, to]: unpaid installments + loan amounts due. */
    fun commitmentsCents(data: AppData, from: LocalDate, to: LocalDate): Long {
        val installments = InstallmentMath.dueBetweenCents(data.installmentPlans, from, to)
        val loansDue = data.loans.filter { loan ->
            loan.direction == LoanDirection.BORROWED && loan.dueEpochDay != null &&
                !LoanMath.isSettled(loan, data.repayments) &&
                !LocalDate.ofEpochDay(loan.dueEpochDay).isBefore(from) &&
                !LocalDate.ofEpochDay(loan.dueEpochDay).isAfter(to)
        }.sumOf { LoanMath.remainingCents(it, data.repayments) }
        return installments + loansDue
    }
}
