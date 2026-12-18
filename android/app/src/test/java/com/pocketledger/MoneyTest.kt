package com.pocketledger

import com.pocketledger.data.Account
import com.pocketledger.data.AccountMentions
import com.pocketledger.data.AiContext
import com.pocketledger.data.AiKind
import com.pocketledger.data.AiSchema
import com.pocketledger.data.AppData
import com.pocketledger.data.Fx
import com.pocketledger.data.Period
import com.pocketledger.data.Presets
import com.pocketledger.data.Providers
import com.pocketledger.data.Reports
import com.pocketledger.data.Settings
import com.pocketledger.data.Transaction
import com.pocketledger.data.TxType
import com.pocketledger.data.Usage
import com.pocketledger.data.Valuation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class MoneyTest {
    private val today = LocalDate.of(2026, 12, 18)
    private val day = today.toEpochDay()

    private fun acc(key: String, lang: String = "en", base: AppData = AppData(accounts = Presets.accounts())) =
        Providers.newAccount(base, key, lang)!!

    /** Presets plus the user's own NBE, Telda, Thndr and Kast accounts; 1 USD = 50 EGP. */
    private fun ledger(txs: List<Transaction> = emptyList(), rates: Map<String, Double> = mapOf("USD" to 50.0)): AppData {
        var d = AppData(accounts = Presets.accounts(), categories = Presets.categories())
        for (k in listOf("nbe", "telda", "thndr", "kast")) d = d.copy(accounts = d.accounts + acc(k, base = d))
        return d.copy(transactions = txs, settings = Settings(rates = rates))
    }

    private fun tx(type: String, cents: Long, account: String, to: String? = null, daysAgo: Long = 1,
                   toCents: Long? = null, base: Long? = null, note: String = "") =
        Transaction(type = type, amountCents = cents, accountId = account, toAccountId = to,
            dateEpochDay = day - daysAgo, toAmountCents = toCents, baseCents = base, note = note,
            categoryId = if (type == TxType.EXPENSE) "cat_food" else "cat_other")

    @Test fun ratesConvertToMainCurrency() {
        val s = Settings(rates = mapOf("USD" to 50.0))
        assertEquals(500_00L, Fx.toMain(10_00, "USD", s))
        assertEquals(500_00L, Fx.toMain(10_00, "usdt", s))
        assertEquals(123_45L, Fx.toMain(123_45, "", s))
        assertEquals(2_00L, Fx.convert(100_00, "EGP", "USD", s))
        assertNull(Fx.toMain(10_00, "EUR", s))
    }

    @Test fun parsesPublicRatePayload() {
        val json = """{"date":"2026-12-17","usd":{"egp":49.5,"eur":0.9,"usd":1,"usdt":1.0}}"""
        val rates = Fx.parseQuote(json, "EGP", listOf("USD", "EUR", "USDT", "EGP"))!!
        assertEquals(49.5, rates["USD"]!!, 1e-9)
        assertEquals(55.0, rates["EUR"]!!, 1e-9)
        assertEquals(setOf("USD", "EUR"), rates.keys)
        assertNull(Fx.parseQuote("""{"date":"x"}""", "EGP", listOf("USD")))
        assertNull(Fx.parseQuote("not json", "EGP", listOf("USD")))
    }

    @Test fun crossCurrencyTransferAndTotals() {
        // 5,000 EGP from NBE arrived as $99 on Kast; then $20 spent on Kast.
        val d = ledger(listOf(
            tx(TxType.INCOME, 30_000_00, "acc_nbe", daysAgo = 5),
            tx(TxType.TRANSFER, 5_000_00, "acc_nbe", "acc_kast", daysAgo = 3, toCents = 99_00),
            tx(TxType.EXPENSE, 20_00, "acc_kast", daysAgo = 2, base = 1_000_00),
        ))
        assertEquals(25_000_00L, Reports.accountBalance(d, "acc_nbe"))
        assertEquals(79_00L, Reports.accountBalance(d, "acc_kast"))
        assertEquals(25_000_00L + 79_00L * 50, Reports.totalBalance(d))
        val s = Reports.summary(d.transactions, Period(today.minusDays(30), today))
        assertEquals(1_000_00L, s.expenseCents) // the $20 at the day's rate, not 20 pounds
        assertTrue(Reports.missingRates(d).isEmpty())
        assertEquals(setOf("USD"), Reports.missingRates(d.copy(settings = Settings())))
        assertEquals(25_000_00L, Reports.totalBalance(d.copy(settings = Settings())))
    }

    @Test fun valueUpdateRecordsGainOutsideIncome() {
        val d = ledger(listOf(tx(TxType.TRANSFER, 10_000_00, "acc_nbe", "acc_thndr", daysAgo = 30)))
        val gain = Valuation.adjustment(d, "acc_thndr", 12_500_00, day)!!
        assertEquals(TxType.GAIN, gain.type)
        assertEquals(2_500_00L, gain.amountCents)
        val after = d.copy(transactions = d.transactions + gain)
        assertEquals(12_500_00L, Reports.accountBalance(after, "acc_thndr"))
        val h = Valuation.holding(after, "acc_thndr")
        assertEquals(10_000_00L, h.investedCents)
        assertEquals(2_500_00L, h.gainCents)
        assertEquals(0.25, h.returnFraction!!, 1e-9)
        assertEquals(0L, Reports.summary(after.transactions, Period(today.minusDays(60), today)).incomeCents)
        val loss = Valuation.adjustment(after, "acc_thndr", 12_000_00, day)!!
        assertEquals(TxType.LOSS, loss.type)
        assertEquals(500_00L, loss.amountCents)
        assertNull(Valuation.adjustment(after, "acc_thndr", 12_500_00, day))
    }

    @Test fun providersMatchExistingAccounts() {
        val d = ledger()
        assertEquals("cash", Providers.of(d.account("acc_cash")!!)?.key)
        assertEquals("wallet", Providers.of(d.account("acc_wallet")!!)?.key)
        assertEquals(listOf("bybit"), Providers.missing(d).map { it.key })
        val kast = d.account("acc_kast")!!
        assertEquals("USD", kast.currency)
        assertEquals("acc_kast_2", Providers.newAccount(d, "kast", "en")!!.id)
        assertEquals("البنك الأهلي", acc("nbe", "ar").name)
    }

    @Test fun findsAccountsInSentences() {
        val d = ledger()
        val m = AccountMentions.find("moved 5000 from my NBE to telda", d)
        assertEquals(listOf("acc_nbe", "acc_telda"), m.map { it.ref })
        assertEquals(listOf("FROM", "TO"), m.map { it.role.name })
        val ar = AccountMentions.find("حولت 2000 من الأهلي لتلدا", d)
        assertEquals(listOf("acc_nbe", "acc_telda"), ar.map { it.ref })
        assertEquals("TO", ar[1].role.name)
        // Longest name wins: Vodafone Cash is the wallet, not cash.
        assertEquals(listOf("acc_wallet"), AccountMentions.find("paid 50 with vodafone cash", d).map { it.ref })
        assertEquals(listOf("new:bybit"), AccountMentions.find("bybit is 300 now", d).map { it.ref })
        assertEquals("uber", AccountMentions.strip("uber from my telda", AccountMentions.find("uber from my telda", d)))
    }

    @Test fun sentenceTransferBetweenAccounts() {
        val d = ledger()
        val r = NaturalLanguageParser.parse("moved 5000 from nbe to telda", data = d).single()
        assertEquals("transfer", r.type)
        assertEquals(5_000_00L, r.amountCents)
        assertEquals("acc_nbe", r.accountRef)
        assertEquals("acc_telda", r.toAccountRef)
        val ar = NaturalLanguageParser.parse("حولت ٢٠٠٠ من الأهلي لتلدا", data = d).single()
        assertEquals("transfer", ar.type)
        assertEquals("acc_nbe", ar.accountRef)
        assertEquals("acc_telda", ar.toAccountRef)
    }

    @Test fun sentenceWithdrawGoesToCash() {
        val r = NaturalLanguageParser.parse("سحبت 1000 من الأهلي", data = ledger()).single()
        assertEquals("transfer", r.type)
        assertEquals("acc_nbe", r.accountRef)
        assertEquals("acc_cash", r.toAccountRef)
    }

    @Test fun sentenceExpenseUsesNamedAccount() {
        val r = NaturalLanguageParser.parse("paid 200 uber with telda", data = ledger()).single()
        assertEquals("expense", r.type)
        assertEquals("acc_telda", r.accountRef)
        assertEquals("cat_transport", r.categoryId)
        assertEquals("uber", r.note.lowercase())
        val usd = NaturalLanguageParser.parse("netflix 15$ kast", data = ledger()).single()
        assertEquals("USD", usd.currency)
        assertEquals("acc_kast", usd.accountRef)
        assertEquals("netflix", usd.note.lowercase())
    }

    @Test fun sentenceValueUpdateAndNewAccount() {
        val d = ledger()
        val v = NaturalLanguageParser.parse("thndr is 52000 now", data = d).single()
        assertEquals("value", v.type)
        assertEquals("acc_thndr", v.accountRef)
        assertEquals(52_000_00L, v.amountCents)
        val nb = NaturalLanguageParser.parse("bybit بقى 300 دولار", data = d).single()
        assertEquals("value", nb.type)
        assertEquals("new:bybit", nb.accountRef)
        assertEquals("USD", nb.currency)
        // Without account data the parser behaves exactly as before.
        assertEquals("expense", NaturalLanguageParser.parse("thndr is 52000 now").single().type)
    }

    @Test fun transferRoutesAndVisibleAccounts() {
        val txs = (1..3).map { tx(TxType.TRANSFER, 5_000_00, "acc_nbe", "acc_telda", daysAgo = it * 10L) } +
            tx(TxType.EXPENSE, 300_00, "acc_telda", daysAgo = 2)
        val d = ledger(txs).copy(transactions = txs + tx(TxType.INCOME, 20_000_00, "acc_nbe", daysAgo = 40))
        val route = Usage.transferRoutes(d, today = today).single()
        assertEquals("acc_nbe", route.accountId)
        assertEquals("acc_telda", route.toAccountId)
        assertEquals(5_000_00L, route.amountCents)
        val visible = Usage.visibleAccounts(d, today).map { it.id }
        assertEquals(listOf("acc_telda", "acc_nbe"), visible)
        assertEquals("acc_nbe", Usage.preferredTransferSource(d, "acc_telda", today))
    }

    @Test fun aiValueUpdateAndNewAccounts() {
        val d = ledger()
        val ctx = AiContext.from(d, "acc_cash")
        assertTrue(ctx.accounts.any { it.id == "new:bybit" })
        val v = AiSchema.validate(
            """{"actions":[{"kind":"value_update","amount":52000,"account_id":"acc_thndr"}]}""", ctx)!!
        val a = v.actions.single()
        assertEquals(AiKind.VALUE_UPDATE, a.kind)
        assertEquals("cat_market", a.categoryId)
        assertEquals("acc_thndr", a.accountId)
        val t = AiSchema.validate(
            """{"actions":[{"kind":"transfer","amount":5000,"account_id":"acc_nbe","to_account_id":"acc_kast","to_amount":99}]}""",
            ctx)!!.actions.single()
        assertEquals(99_00L, t.toAmountCents)
        assertNotNull(Account(name = "x").currencyOr("EGP"))
    }
}
