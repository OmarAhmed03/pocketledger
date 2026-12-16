package com.pocketledger

import com.pocketledger.data.AppData
import com.pocketledger.data.Debt
import com.pocketledger.data.InstallmentMath
import com.pocketledger.data.InstallmentPlan
import com.pocketledger.data.JsonCodec
import com.pocketledger.data.Loan
import com.pocketledger.data.LoanDirection
import com.pocketledger.data.LoanMath
import com.pocketledger.data.Person
import com.pocketledger.data.Presets
import com.pocketledger.data.Repayment
import com.pocketledger.data.Reports
import com.pocketledger.data.Transaction
import com.pocketledger.data.TxType
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LoansTest {

    @Test fun legacyDebtsMigrateLosslessly() {
        val debts = listOf(
            Debt(id = "d1", person = "Ahmed", amountCents = 500_00, direction = "owed_to_me",
                dueEpochDay = 20000, settled = false, note = "for rent"),
            Debt(id = "d2", person = "Ahmed", amountCents = 300_00, direction = "i_owe", settled = true),
            Debt(id = "d3", person = "Mona", amountCents = 100_00, direction = "i_owe"),
        )
        val (people, loans, repayments) = LoanMath.migrateDebts(debts)
        assertEquals(2, people.size) // Ahmed deduped
        assertEquals(3, loans.size)
        val ahmed = people.first { it.name == "Ahmed" }
        assertEquals(500_00L, LoanMath.owedToMeCents(loans, repayments))
        assertEquals(100_00L, LoanMath.iOweCents(loans, repayments)) // settled 300 excluded
        assertEquals(500_00L, LoanMath.personNetCents(ahmed.id, loans, repayments))
        assertTrue(loans.all { it.migrated })
        assertEquals("for rent", loans.first { it.id == "d1" }.note)
    }

    @Test fun partialRepaymentsAndRemaining() {
        val loan = Loan(personId = "p1", direction = LoanDirection.LENT, principalCents = 1000_00)
        val reps = listOf(
            Repayment(loanId = loan.id, amountCents = 250_00),
            Repayment(loanId = loan.id, amountCents = 250_00),
            Repayment(loanId = "other", amountCents = 999_00),
        )
        assertEquals(500_00L, LoanMath.remainingCents(loan, reps))
        assertFalse(LoanMath.isSettled(loan, reps))
        assertTrue(LoanMath.isSettled(loan, reps + Repayment(loanId = loan.id, amountCents = 500_00)))
        // Over-repayment clamps at zero.
        assertEquals(0L, LoanMath.remainingCents(loan,
            reps + Repayment(loanId = loan.id, amountCents = 900_00)))
    }

    @Test fun overdueAndDueSoon() {
        val today = LocalDate.of(2026, 12, 16)
        val overdue = Loan(personId = "p", principalCents = 100_00,
            dueEpochDay = today.minusDays(1).toEpochDay())
        val soon = Loan(personId = "p", principalCents = 100_00,
            dueEpochDay = today.plusDays(3).toEpochDay())
        assertTrue(LoanMath.isOverdue(overdue, emptyList(), today))
        assertTrue(LoanMath.isDueSoon(soon, emptyList(), today))
        assertFalse(LoanMath.isDueSoon(overdue, emptyList(), today))
    }

    @Test fun installmentScheduleSumsToFinanced() {
        val items = InstallmentMath.schedule(15000_00, 12, LocalDate.of(2027, 1, 15))
        assertEquals(12, items.size)
        assertEquals(15000_00L, items.sumOf { it.amountCents })
        assertEquals(LocalDate.of(2027, 1, 15), items.first().dueDate)
        assertEquals(LocalDate.of(2027, 12, 15), items.last().dueDate)
        // Rounding absorbed by last item.
        val odd = InstallmentMath.schedule(1000_00, 3, LocalDate.of(2027, 1, 1))
        assertEquals(1000_00L, odd.sumOf { it.amountCents })
        // Every-N-days interval.
        val weekly = InstallmentMath.schedule(400_00, 4, LocalDate.of(2027, 1, 1), intervalDays = 7)
        assertEquals(LocalDate.of(2027, 1, 22), weekly.last().dueDate)
    }

    @Test fun installmentRemainingAndDueWindow() {
        val start = LocalDate.of(2027, 1, 10)
        var items = InstallmentMath.schedule(3000_00, 3, start)
        items = items.mapIndexed { i, item ->
            if (i == 0) item.copy(paidEpochDay = start.toEpochDay(), paidAmountCents = item.amountCents)
            else item
        }
        val plan = InstallmentPlan(title = "Phone", totalCents = 4000_00, downPaymentCents = 1000_00,
            installmentCents = 1000_00, count = 3, items = items)
        assertEquals(2000_00L, InstallmentMath.remainingCents(plan))
        assertEquals(2000_00L, InstallmentMath.paidCents(plan)) // down + first
        assertEquals(1000_00L, InstallmentMath.dueBetweenCents(listOf(plan),
            LocalDate.of(2027, 2, 1), LocalDate.of(2027, 2, 28)))
        assertEquals(2, InstallmentMath.nextDue(plan)?.index)
    }

    @Test fun loanMovementsAffectBalanceNotReports() {
        val data = AppData(
            accounts = Presets.accounts(), categories = Presets.categories(),
            transactions = listOf(
                Transaction(type = TxType.INCOME, amountCents = 10000_00, categoryId = "cat_salary"),
                Transaction(type = TxType.LOAN_OUT, amountCents = 2000_00, categoryId = "cat_loan"),
                Transaction(type = TxType.REPAY_IN, amountCents = 500_00, categoryId = "cat_loan"),
                Transaction(type = TxType.EXPENSE, amountCents = 300_00, categoryId = "cat_food"),
            ),
        )
        assertEquals(10000_00L - 2000_00 + 500_00 - 300_00,
            Reports.accountBalance(data, "acc_cash"))
        val summary = Reports.summary(data.transactions,
            com.pocketledger.data.Period.lastDays(30))
        assertEquals(10000_00L, summary.incomeCents)
        assertEquals(300_00L, summary.expenseCents)
        assertEquals(2, summary.txCount)
    }

    @Test fun codecRoundTripWithLoansAndPlans() {
        val person = Person(id = "p1", name = "Ahmed", phone = "0100")
        val loan = Loan(id = "l1", personId = "p1", direction = LoanDirection.BORROWED,
            principalCents = 700_00, dueEpochDay = 21000)
        val rep = Repayment(id = "r1", loanId = "l1", amountCents = 200_00)
        val plan = InstallmentPlan(id = "pl1", title = "TV", seller = "B.Tech",
            totalCents = 12000_00, downPaymentCents = 2000_00, installmentCents = 1000_00,
            count = 10, items = InstallmentMath.schedule(10000_00, 10, LocalDate.of(2027, 2, 1)))
        val data = AppData(accounts = Presets.accounts(), categories = Presets.categories(),
            people = listOf(person), loans = listOf(loan), repayments = listOf(rep),
            installmentPlans = listOf(plan),
            transactions = listOf(Transaction(type = TxType.LOAN_IN, amountCents = 700_00,
                categoryId = "cat_loan", linkId = "l1", source = "loan")))
        val decoded = JsonCodec.decode(JSONObject(JsonCodec.encode(data).toString()))
        assertEquals(1, decoded.people.size)
        assertEquals("Ahmed", decoded.people[0].name)
        assertEquals(500_00L, LoanMath.remainingCents(decoded.loans[0], decoded.repayments))
        assertEquals(10, decoded.installmentPlans[0].items.size)
        assertEquals(10000_00L, decoded.installmentPlans[0].items.sumOf { it.amountCents })
        assertEquals("l1", decoded.transactions[0].linkId)
        assertTrue(decoded.debts.isEmpty())
    }

    @Test fun oldBackupWithDebtsDecodesIntoLoans() {
        val old = JSONObject().apply {
            put("version", 2)
            put("debts", org.json.JSONArray().put(JSONObject()
                .put("id", "d1").put("person", "Sara").put("amountCents", 450_00)
                .put("direction", "owed_to_me").put("settled", false).put("note", "")))
        }
        val decoded = JsonCodec.decode(old)
        assertEquals(1, decoded.people.size)
        assertEquals("Sara", decoded.people[0].name)
        assertEquals(450_00L, LoanMath.owedToMeCents(decoded.loans, decoded.repayments))
    }
}
