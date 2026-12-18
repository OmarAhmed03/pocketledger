package com.pocketledger

import com.pocketledger.data.AppData
import com.pocketledger.data.Presets
import com.pocketledger.data.Settings
import com.pocketledger.data.Transaction
import com.pocketledger.data.TxType
import com.pocketledger.data.Usage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class UsageTest {
    private val today = LocalDate.of(2026, 12, 18)
    private var clock = 1_000_000L

    private fun tx(
        daysAgo: Long,
        amount: Long,
        cat: String,
        label: String,
        acc: String = "acc_cash",
        type: String = TxType.EXPENSE,
        source: String = "manual",
    ) = Transaction(
        type = type, amountCents = amount * 100, categoryId = cat, accountId = acc,
        note = label, merchant = label, dateEpochDay = today.minusDays(daysAgo).toEpochDay(),
        source = source, createdAt = (clock + 10_000).also { clock = it },
    )

    private fun data(vararg txs: Transaction) = AppData(
        accounts = Presets.accounts(), categories = Presets.categories(),
        transactions = txs.toList(), settings = Settings(onboarded = true),
    )

    @Test fun inputModeFollowsHabit() {
        val manual = (1..5).map { tx(it.toLong(), 50, "cat_food", "Coffee") }
        assertEquals(Usage.MODE_MANUAL, Usage.preferredInputMode(manual))
        val sentences = (1..6).map { tx(it.toLong(), 50, "cat_food", "Coffee", source = "ai") }
        assertEquals(Usage.MODE_SENTENCE, Usage.preferredInputMode(manual + sentences))
        // Too little history: keep the manual form.
        assertEquals(Usage.MODE_MANUAL, Usage.preferredInputMode(sentences.take(2)))
    }

    @Test fun multiItemSentenceCountsOnce() {
        val t = 5_000_000L
        // One sentence that produced four items, saved together.
        val batch = (0 until 4).map {
            tx(0, 20, "cat_food", "Item $it", source = "ai").copy(createdAt = t + it)
        }
        val manual = (1..3).map { tx(it.toLong(), 50, "cat_food", "Coffee") }
        assertEquals(Usage.MODE_MANUAL, Usage.preferredInputMode(batch + manual))
    }

    @Test fun recurringAndLoanEntriesDoNotCount() {
        val auto = (1..10).map { tx(it.toLong(), 6000, "cat_rent", "Rent", acc = "acc_bank", source = "recurring") }
        val mine = (1..3).map { tx(it.toLong(), 85, "cat_food", "Coffee", acc = "acc_wallet") }
        val d = data(*(auto + mine).toTypedArray())
        assertEquals("acc_wallet", Usage.preferredAccountId(d, TxType.EXPENSE, today))
        assertEquals("cat_food", Usage.rankedCategories(d, TxType.EXPENSE, today).first().id)
    }

    @Test fun preferredAccountWeighsRecentUse() {
        // Used to pay cash, switched to the card this month.
        val old = (40..50).map { tx(it.toLong(), 100, "cat_food", "Lunch", acc = "acc_cash") }
        val recent = (1..5).map { tx(it.toLong(), 100, "cat_food", "Lunch", acc = "acc_card") }
        assertEquals("acc_card", Usage.preferredAccountId(data(*(old + recent).toTypedArray()), TxType.EXPENSE, today))
        assertNull(Usage.preferredAccountId(data(), TxType.EXPENSE, today))
    }

    @Test fun rankedCategoriesKeepsEveryCategory() {
        val d = data(
            tx(1, 120, "cat_transport", "Uber"), tx(2, 90, "cat_transport", "Uber"),
            tx(3, 85, "cat_food", "Coffee"),
        )
        val ranked = Usage.rankedCategories(d, TxType.EXPENSE, today)
        assertEquals(listOf("cat_transport", "cat_food"), ranked.take(2).map { it.id })
        assertEquals(Presets.categories().count { it.type == TxType.EXPENSE }, ranked.size)
        // Unused categories keep their preset order after the used ones.
        val rest = ranked.drop(2).map { it.sortOrder }
        assertEquals(rest.sorted(), rest)
    }

    @Test fun usualsFindRepeatedEntriesWithTypicalAmount() {
        val d = data(
            tx(1, 85, "cat_food", "Coffee", acc = "acc_wallet"),
            tx(2, 85, "cat_food", "coffee", acc = "acc_wallet"),
            tx(4, 90, "cat_food", "Coffee", acc = "acc_wallet"),
            tx(3, 430, "cat_groceries", "Carrefour"),
            tx(9, 1210, "cat_groceries", "Carrefour"),
            tx(5, 300, "cat_shopping", "One-off"),
        )
        val usuals = Usage.usuals(d, today = today)
        assertEquals(2, usuals.size)
        val coffee = usuals.first()
        assertEquals("Coffee", coffee.label)
        assertEquals(8500L, coffee.amountCents)
        assertTrue(coffee.fixedAmount)
        assertEquals("acc_wallet", coffee.accountId)
        assertEquals(3, coffee.count)
        // Groceries vary too much to repeat with one tap.
        val groceries = usuals.first { it.categoryId == "cat_groceries" }
        assertFalse(groceries.fixedAmount)
    }

    @Test fun usualsIgnoreOldAndDeletedEntries() {
        val d = data(
            tx(100, 85, "cat_food", "Coffee"), tx(120, 85, "cat_food", "Coffee"),
            tx(1, 50, "cat_food", "Tea"), tx(2, 50, "cat_food", "Tea").copy(deleted = true),
        )
        assertTrue(Usage.usuals(d, today = today).isEmpty())
    }

    @Test fun merchantSuggestionsMatchArabicAndPrefix() {
        val d = data(
            tx(1, 85, "cat_food", "قهوة"),
            tx(2, 120, "cat_transport", "Uber"),
            tx(3, 60, "cat_transport", "Uber"),
            tx(4, 40, "cat_food", "Sugar cane juice"),
        )
        // Teh marbuta and alef variants are normalized.
        assertEquals("قهوة", Usage.merchantSuggestions(d, "قهوه ", TxType.EXPENSE, today = today).firstOrNull()?.label)
        val u = Usage.merchantSuggestions(d, "u", TxType.EXPENSE, today = today)
        assertEquals("Uber", u.first().label) // prefix beats "Sugar cane juice"
        assertEquals("cat_transport", u.first().categoryId)
        // A fully typed name still offers itself (to fill category/account);
        // a blank query lists the most used.
        assertEquals(listOf("Uber"), Usage.merchantSuggestions(d, "UBER", TxType.EXPENSE, today = today).map { it.label })
        assertEquals("Uber", Usage.merchantSuggestions(d, "", TxType.EXPENSE, today = today).first().label)
        assertTrue(Usage.merchantSuggestions(d, "zzz", TxType.EXPENSE, today = today).isEmpty())
    }

    @Test fun frequentAmounts() {
        val d = data(
            tx(1, 85, "cat_food", "Coffee"), tx(2, 85, "cat_food", "Coffee"),
            tx(3, 150, "cat_food", "Lunch"), tx(4, 150, "cat_food", "Lunch"), tx(30, 150, "cat_food", "Lunch"),
            tx(5, 999, "cat_food", "Dinner"),
            tx(1, 20, "cat_transport", "Metro"), tx(2, 20, "cat_transport", "Metro"),
        )
        assertEquals(listOf(15000L, 8500L), Usage.frequentAmounts(d, TxType.EXPENSE, "cat_food", today = today))
        assertEquals(listOf(2000L), Usage.frequentAmounts(d, TxType.EXPENSE, "cat_transport", today = today))
        assertEquals(3, Usage.frequentAmounts(d, TxType.EXPENSE, null, today = today).size)
    }

    @Test fun dailyAllowance() {
        // 18 Dec: 14 days left including today.
        assertEquals(14, Usage.daysLeftInMonth(today))
        assertEquals(1000_00L, Usage.dailyAllowanceCents(20000_00, 6000_00, today))
        assertEquals(0L, Usage.dailyAllowanceCents(5000_00, 6000_00, today))
        val d = data(tx(0, 85, "cat_food", "Coffee"), tx(0, 15, "cat_transport", "Metro"), tx(1, 999, "cat_food", "X"))
        assertEquals(100_00L, Usage.spentOn(d, today))
    }
}
