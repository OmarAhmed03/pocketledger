package com.pocketledger

import com.pocketledger.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class CoreTest {
    @Test fun nlEnglishMulti() {
        val r = NaturalLanguageParser.parse("coffee 85 and taxi 120")
        assertEquals(2, r.size)
        assertEquals(8500L, r[0].amountCents); assertEquals("cat_food", r[0].categoryId)
        assertEquals(12000L, r[1].amountCents); assertEquals("cat_transport", r[1].categoryId)
    }
    @Test fun nlArabic() {
        val r = NaturalLanguageParser.parse("دفعت ٣٠٠ جنيه مواصلات امبارح")
        assertEquals(1, r.size); assertEquals(30000L, r[0].amountCents)
        assertEquals("cat_transport", r[0].categoryId)
        assertEquals(LocalDate.now().minusDays(1).toString(), r[0].date)
    }
    @Test fun nlIncome() {
        val r = NaturalLanguageParser.parse("قبضت المرتب 15000")
        assertEquals(TxType.INCOME, r[0].type); assertEquals("cat_salary", r[0].categoryId)
        assertEquals(1500000L, r[0].amountCents)
    }
    @Test fun categorizerDictionaryAndLearning() {
        val cats = Presets.categories()
        assertEquals("cat_groceries", Categorizer.suggest("Carrefour run", TxType.EXPENSE, emptyList(), cats)?.categoryId)
        assertEquals("cat_bills", Categorizer.suggest("فاتورة كهربا", TxType.EXPENSE, emptyList(), cats)?.categoryId)
        val learned = listOf(LearnedRule("zamalek market", "cat_groceries", 3))
        val s = Categorizer.suggest("zamalek market", TxType.EXPENSE, learned, cats)
        assertEquals("cat_groceries", s?.categoryId); assertTrue((s?.confidence ?: 0.0) > 0.9)
        // Learned rule overrides dictionary
        val override = listOf(LearnedRule("coffee", "cat_work", 5))
        assertEquals("cat_work", Categorizer.suggest("coffee with client", TxType.EXPENSE, override, cats)?.categoryId)
    }
    private fun tx(daysAgo: Long, type: String, amount: Long, cat: String, note: String = "") = Transaction(
        type = type, amountCents = amount * 100, categoryId = cat, note = note, merchant = note,
        dateEpochDay = LocalDate.now().minusDays(daysAgo).toEpochDay())
    @Test fun reportsSummaryAndCategories() {
        val today = LocalDate.now()
        val txs = listOf(
            tx(0, TxType.INCOME, 10000, "cat_salary"),
            tx(0, TxType.EXPENSE, 1000, "cat_food", "Restaurant"),
            tx(1, TxType.EXPENSE, 500, "cat_food", "Coffee"),
            tx(1, TxType.EXPENSE, 500, "cat_transport", "Uber"),
        ).filter { YearMonth.from(it.date) == YearMonth.from(today) }
        val s = Reports.summary(txs, Period.month())
        assertEquals(1000000L, s.incomeCents)
        assertTrue(s.expenseCents > 0)
        assertEquals(s.incomeCents - s.expenseCents, s.netCents)
        val slices = Reports.byCategory(txs, Period.month())
        assertTrue(slices.isNotEmpty()); assertEquals("cat_food", slices.first().categoryId)
        assertTrue(kotlin.math.abs(slices.sumOf { it.share } - 1.0) < 0.001)
    }
    @Test fun forecastRunRate() {
        val today = LocalDate.of(2026, 12, 10)
        val txs = listOf(Transaction(type = TxType.EXPENSE, amountCents = 3100_00,
            dateEpochDay = LocalDate.of(2026, 12, 5).toEpochDay()))
        // 3100 spent by day 10 of 31 -> forecast 9610
        assertEquals(9610_00L, Reports.monthEndForecastCents(txs, today))
    }
    @Test fun balancesAndTransfers() {
        val data = AppData(accounts = Presets.accounts(), categories = Presets.categories(),
            transactions = listOf(
                Transaction(type = TxType.INCOME, amountCents = 1000_00, accountId = "acc_bank"),
                Transaction(type = TxType.TRANSFER, amountCents = 300_00, accountId = "acc_bank", toAccountId = "acc_cash"),
                Transaction(type = TxType.EXPENSE, amountCents = 50_00, accountId = "acc_cash"),
            ))
        assertEquals(700_00L, Reports.accountBalance(data, "acc_bank"))
        assertEquals(250_00L, Reports.accountBalance(data, "acc_cash"))
        assertEquals(950_00L, Reports.totalBalance(data))
    }
    @Test fun smsParserBank() {
        val sms = SmsParser.parse("Your card was debited EGP 450.00 at CARREFOUR on 15/12. Available balance EGP 5,000",
            "CIB", System.currentTimeMillis())
        assertNotNull(sms); assertEquals(45000L, sms!!.amountCents); assertEquals(TxType.EXPENSE, sms.type)
        val ar = SmsParser.parse("تم خصم ٢٠٠ جنيه من حسابك شراء من سوبر ماركت", "NBE", System.currentTimeMillis())
        assertNotNull(ar); assertEquals(20000L, ar!!.amountCents)
        assertNull(SmsParser.parse("Your OTP is 123456", "Bank", System.currentTimeMillis()))
    }
    @Test fun receiptParser() {
        val r = ReceiptParser.parse("CARREFOUR CITY CENTER\nMilk 45.00\nBread 20.00\nTOTAL 265.50\n15/12/2026")
        assertEquals(26550L, r.amountCents)
        assertTrue(r.merchant.contains("CARREFOUR"))
        assertEquals(LocalDate.of(2026, 12, 15).toEpochDay(), r.dateEpochDay)
    }
    @Test fun recurringDetection() {
        val txs = (0..2).map { m -> Transaction(type = TxType.EXPENSE, amountCents = 299_00,
            note = "Netflix", merchant = "Netflix",
            dateEpochDay = LocalDate.now().minusMonths(m.toLong()).toEpochDay()) }
        val found = Reports.detectRecurring(txs)
        assertEquals(1, found.size); assertEquals(299_00L, found[0].amountCents)
    }
}
