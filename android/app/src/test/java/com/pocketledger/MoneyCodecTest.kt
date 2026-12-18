package com.pocketledger

import com.pocketledger.data.Account
import com.pocketledger.data.AppData
import com.pocketledger.data.JsonCodec
import com.pocketledger.data.Settings
import com.pocketledger.data.Transaction
import com.pocketledger.data.TxType
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MoneyCodecTest {
    @Test fun currencyFieldsSurviveSaveAndLoad() {
        val d = AppData(
            accounts = listOf(
                Account(id = "acc_nbe", name = "NBE", type = "bank", provider = "nbe"),
                Account(id = "acc_kast", name = "Kast", type = "card", currency = "USD", provider = "kast"),
            ),
            transactions = listOf(
                Transaction(id = "t1", type = TxType.TRANSFER, amountCents = 5_000_00, accountId = "acc_nbe",
                    toAccountId = "acc_kast", toAmountCents = 99_00, createdAt = 1, updatedAt = 1),
                Transaction(id = "t2", type = TxType.EXPENSE, amountCents = 20_00, accountId = "acc_kast",
                    baseCents = 990_00, createdAt = 2, updatedAt = 2),
                Transaction(id = "t3", type = TxType.GAIN, amountCents = 1_200_00, accountId = "acc_kast",
                    categoryId = "cat_market", source = "valuation", createdAt = 3, updatedAt = 3),
            ),
            settings = Settings(rates = mapOf("USD" to 49.5), ratesUpdatedAt = 123L, ratesSource = "auto"),
        )
        val back = JsonCodec.decode(JSONObject(JsonCodec.encode(d).toString()))
        assertEquals(d.accounts, back.accounts)
        assertEquals(d.transactions, back.transactions)
        assertEquals(d.settings, back.settings)
    }

    @Test fun filesFromBeforeCurrenciesStillLoad() {
        val old = JSONObject("""
            {"version":3,
             "accounts":[{"id":"acc_cash","name":"Cash","type":"cash","icon":"payments","colorHex":"#276749",
                          "openingBalanceCents":0,"archived":false,"sortOrder":0}],
             "transactions":[{"id":"t","type":"expense","amountCents":8500,"categoryId":"cat_food",
                              "accountId":"acc_cash","toAccountId":null,"note":"coffee","merchant":"",
                              "dateEpochDay":20000,"createdAt":1,"updatedAt":1,"deleted":false,
                              "source":"manual","recurringId":null,"linkId":null}],
             "settings":{"currency":"EGP","theme":"system","language":"system","onboarded":true,
                         "sampleData":false,"notifyDue":true}}
        """.trimIndent())
        val d = JsonCodec.decode(old)
        assertEquals("", d.accounts.single().currency)
        assertEquals("", d.accounts.single().provider)
        assertNull(d.transactions.single().toAmountCents)
        assertNull(d.transactions.single().baseCents)
        assertEquals(8500L, d.transactions.single().reportCents)
        assertTrue(d.settings.rates.isEmpty())
    }
}
