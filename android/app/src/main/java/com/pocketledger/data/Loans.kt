package com.pocketledger.data

import java.time.LocalDate
import java.util.UUID

/**
 * Lending/borrowing and installments domain logic (pure, unit-testable).
 *
 * Money movement model: every cash movement is a [Transaction] linked via
 * [Transaction.linkId] so account balances stay true, but loan movements use
 * dedicated [TxType]s (loan_out / loan_in / repay_in / repay_out) that are
 * excluded from income/expense reporting — lending money is not spending it,
 * and being repaid is not income. Installment payments ARE expenses (you are
 * buying something over time), categorized by the plan's category.
 *
 * Migrated legacy debts create no transactions: the old Debts screen never
 * moved money, so inventing movements would corrupt balances.
 */

object LoanDirection { const val LENT = "lent"; const val BORROWED = "borrowed" }

data class Person(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val phone: String = "",
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

data class Loan(
    val id: String = UUID.randomUUID().toString(),
    val personId: String,
    val direction: String = LoanDirection.LENT, // lent = they owe me; borrowed = I owe them
    val principalCents: Long,
    val accountId: String = "acc_cash",
    val dateEpochDay: Long = LocalDate.now().toEpochDay(),
    val dueEpochDay: Long? = null,
    val note: String = "",
    val migrated: Boolean = false, // from legacy Debts; no linked transaction
    val createdAt: Long = System.currentTimeMillis(),
) { val date: LocalDate get() = LocalDate.ofEpochDay(dateEpochDay) }

data class Repayment(
    val id: String = UUID.randomUUID().toString(),
    val loanId: String,
    val amountCents: Long,
    val accountId: String = "acc_cash",
    val dateEpochDay: Long = LocalDate.now().toEpochDay(),
    val note: String = "",
    val migrated: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
) { val date: LocalDate get() = LocalDate.ofEpochDay(dateEpochDay) }

data class InstallmentItem(
    val id: String = UUID.randomUUID().toString(),
    val index: Int, // 1-based
    val dueEpochDay: Long,
    val amountCents: Long,
    val paidEpochDay: Long? = null,
    val paidAccountId: String? = null,
    val paidAmountCents: Long? = null,
) {
    val dueDate: LocalDate get() = LocalDate.ofEpochDay(dueEpochDay)
    val paid: Boolean get() = paidEpochDay != null
    fun isOverdue(today: LocalDate = LocalDate.now()) = !paid && dueDate.isBefore(today)
}

data class InstallmentPlan(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val seller: String = "",
    val totalCents: Long,
    val downPaymentCents: Long = 0,
    val installmentCents: Long,
    val count: Int,
    val startEpochDay: Long = LocalDate.now().toEpochDay(), // first installment due date
    val intervalDays: Int = 0, // 0 = monthly, else every N days
    val accountId: String = "acc_cash",
    val categoryId: String = "cat_shopping",
    val feesNote: String = "",
    val note: String = "",
    val items: List<InstallmentItem> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
) {
    val financedCents: Long get() = (totalCents - downPaymentCents).coerceAtLeast(0)
}

object LoanMath {
    fun repaidCents(loan: Loan, repayments: List<Repayment>): Long =
        repayments.filter { it.loanId == loan.id }.sumOf { it.amountCents }

    fun remainingCents(loan: Loan, repayments: List<Repayment>): Long =
        (loan.principalCents - repaidCents(loan, repayments)).coerceAtLeast(0)

    fun isSettled(loan: Loan, repayments: List<Repayment>): Boolean =
        remainingCents(loan, repayments) == 0L

    fun isOverdue(loan: Loan, repayments: List<Repayment>, today: LocalDate = LocalDate.now()): Boolean =
        !isSettled(loan, repayments) && loan.dueEpochDay != null &&
            LocalDate.ofEpochDay(loan.dueEpochDay).isBefore(today)

    fun isDueSoon(loan: Loan, repayments: List<Repayment>, today: LocalDate = LocalDate.now(),
                  withinDays: Long = 7): Boolean {
        if (isSettled(loan, repayments) || loan.dueEpochDay == null) return false
        val due = LocalDate.ofEpochDay(loan.dueEpochDay)
        return !due.isBefore(today) && !due.isAfter(today.plusDays(withinDays))
    }

    /** Positive = they owe me net; negative = I owe them net. */
    fun personNetCents(personId: String, loans: List<Loan>, repayments: List<Repayment>): Long =
        loans.filter { it.personId == personId }.sumOf { loan ->
            val rem = remainingCents(loan, repayments)
            if (loan.direction == LoanDirection.LENT) rem else -rem
        }

    fun owedToMeCents(loans: List<Loan>, repayments: List<Repayment>): Long =
        loans.filter { it.direction == LoanDirection.LENT }.sumOf { remainingCents(it, repayments) }

    fun iOweCents(loans: List<Loan>, repayments: List<Repayment>): Long =
        loans.filter { it.direction == LoanDirection.BORROWED }.sumOf { remainingCents(it, repayments) }

    fun findPerson(people: List<Person>, name: String): Person? {
        val n = name.trim().lowercase()
        if (n.isEmpty()) return null
        return people.firstOrNull { it.name.trim().lowercase() == n }
            ?: people.firstOrNull { it.name.trim().lowercase().startsWith(n) || n.startsWith(it.name.trim().lowercase()) }
    }

    /** Lossless migration of the legacy basic Debts list. No transactions are created. */
    fun migrateDebts(debts: List<Debt>): Triple<List<Person>, List<Loan>, List<Repayment>> {
        val people = mutableListOf<Person>()
        val loans = mutableListOf<Loan>()
        val repayments = mutableListOf<Repayment>()
        for (d in debts) {
            val person = findPerson(people, d.person)
                ?: Person(name = d.person.trim().ifBlank { "?" }).also { people += it }
            val loan = Loan(
                id = d.id, personId = person.id,
                direction = if (d.direction == "owed_to_me") LoanDirection.LENT else LoanDirection.BORROWED,
                principalCents = d.amountCents, dueEpochDay = d.dueEpochDay,
                note = d.note, migrated = true,
            )
            loans += loan
            if (d.settled && d.amountCents > 0) {
                repayments += Repayment(loanId = loan.id, amountCents = d.amountCents, migrated = true)
            }
        }
        return Triple(people, loans, repayments)
    }
}

object InstallmentMath {
    /** Equal installments; the last one absorbs rounding so the schedule sums to the financed amount. */
    fun schedule(financedCents: Long, count: Int, firstDue: LocalDate, intervalDays: Int = 0): List<InstallmentItem> {
        if (count <= 0 || financedCents <= 0) return emptyList()
        val base = financedCents / count
        return (1..count).map { i ->
            val amount = if (i == count) financedCents - base * (count - 1) else base
            val due = if (intervalDays > 0) firstDue.plusDays(intervalDays.toLong() * (i - 1))
                      else firstDue.plusMonths((i - 1).toLong())
            InstallmentItem(index = i, dueEpochDay = due.toEpochDay(), amountCents = amount)
        }
    }

    fun suggestedInstallmentCents(financedCents: Long, count: Int): Long =
        if (count <= 0) 0 else (financedCents + count - 1) / count

    fun paidCents(plan: InstallmentPlan): Long =
        plan.downPaymentCents + plan.items.filter { it.paid }.sumOf { it.paidAmountCents ?: it.amountCents }

    fun remainingCents(plan: InstallmentPlan): Long =
        plan.items.filter { !it.paid }.sumOf { it.amountCents }

    fun isComplete(plan: InstallmentPlan): Boolean = plan.items.all { it.paid }

    fun nextDue(plan: InstallmentPlan): InstallmentItem? =
        plan.items.filter { !it.paid }.minByOrNull { it.dueEpochDay }

    fun overdueItems(plans: List<InstallmentPlan>, today: LocalDate = LocalDate.now()): List<Pair<InstallmentPlan, InstallmentItem>> =
        plans.flatMap { p -> p.items.filter { it.isOverdue(today) }.map { p to it } }
            .sortedBy { it.second.dueEpochDay }

    fun dueBetweenCents(plans: List<InstallmentPlan>, from: LocalDate, to: LocalDate): Long =
        plans.sumOf { p -> p.items.filter { !it.paid && !it.dueDate.isBefore(from) && !it.dueDate.isAfter(to) }
            .sumOf { it.amountCents } }

    fun progress(plan: InstallmentPlan): Double {
        val total = plan.downPaymentCents + plan.items.sumOf { it.amountCents }
        return if (total <= 0) 1.0 else (paidCents(plan).toDouble() / total).coerceIn(0.0, 1.0)
    }
}
