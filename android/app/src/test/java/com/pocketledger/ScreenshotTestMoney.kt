package com.pocketledger

import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.pocketledger.data.Repository
import com.pocketledger.data.Settings
import com.pocketledger.data.Transaction
import com.pocketledger.data.TxType
import com.pocketledger.data.Usual
import com.pocketledger.ui.AccountsScreen
import com.pocketledger.ui.AddEditScreen
import com.pocketledger.ui.PocketApp
import com.pocketledger.ui.PocketTheme
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

/**
 * Money across several apps and currencies: NBE, Telda, mobile wallet, Thndr,
 * Kast (USD), Bybit (USD), cash. Home shows what a phone shows; the Accounts
 * screen shows the whole list.
 * Recorded together with [ScreenshotTest] by `gradle :app:recordPaparazziDebug -Pscreenshots`.
 */
class ScreenshotTestMoney {

    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_6,
        theme = "android:Theme.Material.NoActionBar",
        showSystemUi = false,
    )

    private val resultRegistryOwner = FakeResultRegistryOwner()

    private fun snap(name: String, content: @Composable () -> Unit) =
        paparazzi.snapshot(name = name) {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides resultRegistryOwner) {
                content()
            }
        }

    private fun repo(theme: String, language: String): Repository {
        val repo = Repository.get(paparazzi.context)
        repo.wipeAll()
        repo.updateSettings(
            Settings(currency = "EGP", theme = theme, language = language, onboarded = true, sampleData = false),
        )
        val ids = listOf("nbe", "telda", "thndr", "kast", "bybit").associateWith {
            repo.addProviderAccount(it, language)!!
        }
        repo.setRates(mapOf("USD" to 49.6), "auto")
        val today = LocalDate.now()
        fun day(ago: Long) = today.minusDays(ago).toEpochDay()
        fun tx(type: String, cents: Long, from: String, ago: Long, to: String? = null, toCents: Long? = null,
               cat: String = "cat_other", label: String = "", base: Long? = null) =
            Transaction(type = type, amountCents = cents, accountId = from, toAccountId = to,
                toAmountCents = toCents, categoryId = cat, merchant = label, dateEpochDay = day(ago),
                baseCents = base, source = "manual")
        val nbe = ids.getValue("nbe"); val telda = ids.getValue("telda"); val thndr = ids.getValue("thndr")
        val kast = ids.getValue("kast"); val bybit = ids.getValue("bybit")
        repo.addTransactions(
            listOf(
                tx(TxType.INCOME, 30_000_00, nbe, 50, cat = "cat_salary", label = "Salary"),
                tx(TxType.INCOME, 30_000_00, nbe, 20, cat = "cat_salary", label = "Salary"),
                tx(TxType.TRANSFER, 10_000_00, nbe, 45, to = thndr),
                tx(TxType.TRANSFER, 5_000_00, nbe, 42, to = telda),
                tx(TxType.TRANSFER, 5_000_00, nbe, 19, to = telda),
                tx(TxType.TRANSFER, 5_000_00, nbe, 4, to = telda),
                tx(TxType.TRANSFER, 2_000_00, nbe, 6, to = "acc_cash"),
                tx(TxType.TRANSFER, 1_500_00, nbe, 9, to = "acc_wallet"),
                tx(TxType.TRANSFER, 15_000_00, nbe, 30, to = kast, toCents = 300_00),
                tx(TxType.TRANSFER, 200_00, kast, 28, to = bybit),
                tx(TxType.EXPENSE, 15_00, kast, 3, cat = "cat_subscriptions", label = "Netflix", base = 744_00),
                tx(TxType.EXPENSE, 450_00, telda, 2, cat = "cat_food", label = "Talabat"),
                tx(TxType.EXPENSE, 180_00, telda, 1, cat = "cat_transport", label = "Uber"),
                tx(TxType.EXPENSE, 180_00, telda, 8, cat = "cat_transport", label = "Uber"),
                tx(TxType.EXPENSE, 85_00, "acc_cash", 1, cat = "cat_food", label = "Coffee"),
                tx(TxType.EXPENSE, 85_00, "acc_cash", 5, cat = "cat_food", label = "Coffee"),
                tx(TxType.EXPENSE, 300_00, "acc_wallet", 7, cat = "cat_bills", label = "Internet"),
            ),
        )
        repo.setAccountValue(thndr, 11_350_00, day(1))
        repo.setAccountValue(bybit, 231_40, day(0))
        return repo
    }

    @Test fun homeMoney() {
        val repo = repo("light", "en")
        snap("10-home-money") { PocketApp(repo, initialTabName = "HOME") }
    }

    @Test fun homeMoneyArabic() {
        val repo = repo("light", "ar")
        snap("11-home-money-arabic") { PocketApp(repo, initialTabName = "HOME") }
    }

    @Test fun transferToUsdAccount() {
        val repo = repo("light", "en")
        val d = repo.data.value
        val nbe = d.accounts.first { it.provider == "nbe" }.id
        val kast = d.accounts.first { it.provider == "kast" }.id
        snap("12-transfer-to-kast") {
            PocketTheme(themeSetting = "light", language = "en") {
                AddEditScreen(
                    repo = repo, lang = "en", existing = null, initialType = TxType.TRANSFER,
                    onDone = {}, onClose = {}, initialMode = "manual",
                    prefill = Usual(
                        type = TxType.TRANSFER, label = "", merchant = "", note = "", categoryId = "cat_other",
                        accountId = nbe, amountCents = 5_000_00, count = 2, lastEpochDay = 0, toAccountId = kast,
                    ),
                )
            }
        }
    }

    @Test fun accountsMoney() {
        val repo = repo("light", "en")
        snap("13-accounts-money") {
            PocketTheme(themeSetting = "light", language = "en") {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AccountsScreen(repo = repo, lang = "en", onBack = {})
                }
            }
        }
    }
}
