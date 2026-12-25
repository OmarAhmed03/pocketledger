package com.pocketledger

import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.pocketledger.data.Debt
import com.pocketledger.data.Goal
import com.pocketledger.data.Recurring
import com.pocketledger.data.Repository
import com.pocketledger.data.Settings
import com.pocketledger.data.TxType
import com.pocketledger.ui.AddEditScreen
import com.pocketledger.ui.PocketApp
import com.pocketledger.ui.PocketTheme
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test

/**
 * JVM screenshot tests (Paparazzi/layoutlib) rendering the real composables
 * with the app's built-in sample data. Record with:
 *   gradle :app:recordPaparazziDebug
 */
class ScreenshotTest {

    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_6,
        theme = "android:Theme.Material.NoActionBar",
        showSystemUi = false,
    )

    private val resultRegistryOwner = FakeResultRegistryOwner()

    /** Snapshot with an ActivityResultRegistryOwner, which Paparazzi lacks (no Activity). */
    private fun snap(name: String, content: @Composable () -> Unit) =
        paparazzi.snapshot(name = name) {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides resultRegistryOwner) {
                content()
            }
        }

    private fun repo(theme: String, language: String): Repository {
        val repo = Repository.get(paparazzi.context)
        repo.wipeAll()
        repo.loadSampleData()
        val today = LocalDate.now()
        repo.upsertRecurring(
            Recurring(
                id = "rec_salary", type = TxType.INCOME, amountCents = 25000_00,
                categoryId = "cat_salary", accountId = "acc_bank", note = "Salary",
                frequency = "monthly", nextDueEpochDay = today.plusDays(12).toEpochDay(),
            ),
        )
        repo.upsertRecurring(
            Recurring(
                id = "rec_rent", type = TxType.EXPENSE, amountCents = 6000_00,
                categoryId = "cat_rent", accountId = "acc_bank", note = "Rent",
                frequency = "monthly", nextDueEpochDay = today.plusDays(9).toEpochDay(),
            ),
        )
        repo.upsertGoal(
            Goal(
                id = "goal_trip", name = "Summer trip", targetCents = 40000_00,
                savedCents = 16500_00, deadlineEpochDay = today.plusMonths(5).toEpochDay(),
            ),
        )
        repo.upsertDebt(
            Debt(
                id = "debt_1", person = "Ahmed", amountCents = 1500_00,
                direction = "owed_to_me", dueEpochDay = today.plusDays(6).toEpochDay(),
            ),
        )
        repo.updateSettings(
            Settings(
                currency = "EGP", theme = theme, language = language,
                onboarded = true, sampleData = false,
            ),
        )
        return repo
    }

    @Test fun homeLight() {
        val repo = repo("light", "en")
        snap("01-home-light") { PocketApp(repo, initialTabName = "HOME") }
    }

    @Test fun transactionsLight() {
        val repo = repo("light", "en")
        snap("02-transactions-light") {
            PocketApp(repo, initialTabName = "ACTIVITY")
        }
    }

    @Test fun addLight() {
        val repo = repo("light", "en")
        snap("03-add-light") {
            PocketTheme(themeSetting = "light", language = "en") {
                AddEditScreen(
                    repo = repo, lang = "en", existing = null,
                    initialType = TxType.EXPENSE, onDone = {}, onClose = {},
                )
            }
        }
    }

    @Test fun reportsLight() {
        val repo = repo("light", "en")
        snap("04-reports-light") {
            PocketApp(repo, initialTabName = "REPORTS")
        }
    }

    @Test fun moreLight() {
        val repo = repo("light", "en")
        snap("05-more-light") {
            PocketApp(repo, initialTabName = "MORE")
        }
    }

    @Test fun homeDark() {
        val repo = repo("dark", "en")
        snap("06-home-dark") { PocketApp(repo, initialTabName = "HOME") }
    }

    @Test fun reportsDark() {
        val repo = repo("dark", "en")
        snap("07-reports-dark") {
            PocketApp(repo, initialTabName = "REPORTS")
        }
    }

    @Test fun addArabic() {
        val repo = repo("light", "ar")
        snap("09-add-arabic") {
            PocketTheme(themeSetting = "light", language = "ar") {
                AddEditScreen(
                    repo = repo, lang = "ar", existing = null,
                    initialType = TxType.EXPENSE, onDone = {}, onClose = {},
                )
            }
        }
    }

    @Test fun homeArabic() {
        val repo = repo("light", "ar")
        snap("08-home-arabic") { PocketApp(repo, initialTabName = "HOME") }
    }
}
