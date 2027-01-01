package com.pocketledger.data

import java.time.LocalDate
import java.util.UUID

object TxType {
    const val EXPENSE = "expense"; const val INCOME = "income"; const val TRANSFER = "transfer"
    // Loan money movements: affect balances, excluded from income/expense reports.
    const val LOAN_OUT = "loan_out"   // I lent money (balance down)
    const val LOAN_IN = "loan_in"     // I borrowed money (balance up)
    const val REPAY_IN = "repay_in"   // They repaid me (balance up)
    const val REPAY_OUT = "repay_out" // I repaid them (balance down)
    val loanTypes = setOf(LOAN_OUT, LOAN_IN, REPAY_IN, REPAY_OUT)
    // Market value changes of an investment or crypto account ("Update value"):
    // they move that account's balance but are never income or expense.
    const val GAIN = "gain"
    const val LOSS = "loss"
    val valueTypes = setOf(GAIN, LOSS)
}

data class Account(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val type: String = "cash", // cash|bank|card|wallet|savings|investment|crypto|other
    val icon: String = "payments",
    val colorHex: String = "#276749",
    val openingBalanceCents: Long = 0, // in this account's currency
    val archived: Boolean = false,
    val sortOrder: Int = 0,
    val currency: String = "", // ISO code; blank = the app's main currency
    val provider: String = "", // Providers key (nbe, telda, ...) or blank for a custom account
) {
    fun currencyOr(main: String): String = currency.ifBlank { main }
    /** Holdings whose value moves with the market: tracked with "Update value". */
    val isInvestment: Boolean get() = type == "investment" || type == "crypto"
}

data class Category(
    val id: String = UUID.randomUUID().toString(),
    val nameEn: String,
    val nameAr: String = nameEn,
    val type: String = TxType.EXPENSE,
    val icon: String = "label",
    val colorHex: String = "#5A6C7D",
    val custom: Boolean = false,
    val archived: Boolean = false,
    val sortOrder: Int = 0,
) { fun name(lang: String) = if (lang == "ar" && nameAr.isNotBlank()) nameAr else nameEn }

data class Transaction(
    val id: String = UUID.randomUUID().toString(),
    val type: String = TxType.EXPENSE,
    val amountCents: Long,
    val categoryId: String = "cat_other",
    val accountId: String = "acc_cash",
    val toAccountId: String? = null,
    val note: String = "",
    val merchant: String = "",
    val dateEpochDay: Long = LocalDate.now().toEpochDay(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deleted: Boolean = false,
    val source: String = "manual", // manual|nl|voice|receipt|sms|recurring|sample|import|loan|installment|ai
    val recurringId: String? = null,
    val linkId: String? = null, // loan / repayment / installment-plan / installment-item id
    // Transfer between accounts in different currencies: what arrived, in the
    // destination account's currency. Null means the same as amountCents.
    val toAmountCents: Long? = null,
    // The amount in the app's main currency when the account uses another one,
    // fixed at the rate of the day it was recorded. Null means amountCents.
    val baseCents: Long? = null,
) {
    val date: LocalDate get() = LocalDate.ofEpochDay(dateEpochDay)
    /** The amount every report, budget and total counts, in the main currency. */
    val reportCents: Long get() = baseCents ?: amountCents
}

data class Budget(
    val id: String = UUID.randomUUID().toString(),
    val categoryId: String? = null, // null = overall monthly
    val amountCents: Long,
)

data class Recurring(
    val id: String = UUID.randomUUID().toString(),
    val type: String = TxType.EXPENSE,
    val amountCents: Long,
    val categoryId: String = "cat_other",
    val accountId: String = "acc_cash",
    val note: String = "",
    val frequency: String = "monthly", // daily|weekly|monthly|yearly
    val interval: Int = 1,
    val nextDueEpochDay: Long = LocalDate.now().toEpochDay(),
    val active: Boolean = true,
    val autoPost: Boolean = true,
)

data class Goal(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val targetCents: Long,
    val savedCents: Long = 0,
    val icon: String = "savings",
    val colorHex: String = "#2B6CB0",
    val deadlineEpochDay: Long? = null,
)

data class Debt(
    val id: String = UUID.randomUUID().toString(),
    val person: String,
    val amountCents: Long,
    val direction: String = "i_owe", // i_owe|owed_to_me
    val dueEpochDay: Long? = null,
    val settled: Boolean = false,
    val note: String = "",
)

data class LearnedRule(val keyword: String, val categoryId: String, val count: Int = 1, val lastUsed: Long = System.currentTimeMillis())

data class Settings(
    val currency: String = "EGP",
    val theme: String = "system", // system|light|dark
    val language: String = "system", // system|en|ar
    val onboarded: Boolean = false,
    val sampleData: Boolean = false,
    val notifyDue: Boolean = true,
    // Exchange rates: units of the main currency for one unit of each currency
    // (for example "USD" to 49.5). Fetched on tap or typed in by the user.
    val rates: Map<String, Double> = emptyMap(),
    val ratesUpdatedAt: Long = 0,
    val ratesSource: String = "", // auto|manual
)

data class AppData(
    val accounts: List<Account> = emptyList(),
    val categories: List<Category> = emptyList(),
    val transactions: List<Transaction> = emptyList(),
    val budgets: List<Budget> = emptyList(),
    val recurring: List<Recurring> = emptyList(),
    val goals: List<Goal> = emptyList(),
    val debts: List<Debt> = emptyList(), // legacy, migrated into people/loans on decode
    val people: List<Person> = emptyList(),
    val loans: List<Loan> = emptyList(),
    val repayments: List<Repayment> = emptyList(),
    val installmentPlans: List<InstallmentPlan> = emptyList(),
    val learned: List<LearnedRule> = emptyList(),
    val settings: Settings = Settings(),
    val life: LifeData = LifeData(), // worship and the day plan (Life.kt)
) {
    fun account(id: String?) = accounts.firstOrNull { it.id == id }
    fun category(id: String?) = categories.firstOrNull { it.id == id }
    fun liveTx() = transactions.filter { !it.deleted }
    fun person(id: String?) = people.firstOrNull { it.id == id }
}

object Presets {
    fun accounts() = listOf(
        Account("acc_cash", "Cash", "cash", "payments", "#276749", 0, false, 0),
        Account("acc_bank", "Bank", "bank", "account_balance", "#2B6CB0", 0, false, 1),
        Account("acc_card", "Card", "card", "credit_card", "#553C9A", 0, false, 2),
        Account("acc_wallet", "Wallet", "wallet", "wallet", "#C05621", 0, false, 3),
    )

    fun categories(): List<Category> {
        var i = 0
        fun e(id: String, en: String, ar: String, icon: String, color: String) =
            Category(id, en, ar, TxType.EXPENSE, icon, color, false, false, i++)
        fun inc(id: String, en: String, ar: String, icon: String, color: String) =
            Category(id, en, ar, TxType.INCOME, icon, color, false, false, i++)
        return listOf(
            e("cat_food", "Food & Drink", "أكل وشرب", "restaurant", "#C05621"),
            e("cat_groceries", "Groceries", "بقالة وسوبر ماركت", "shopping_cart", "#2F855A"),
            e("cat_transport", "Transport", "مواصلات", "directions_car", "#2B6CB0"),
            e("cat_rent", "Rent & Housing", "إيجار وسكن", "home", "#6B46C1"),
            e("cat_bills", "Bills & Utilities", "فواتير ومرافق", "receipt_long", "#B7791F"),
            e("cat_health", "Health", "صحة", "medical_services", "#C53030"),
            e("cat_shopping", "Shopping", "تسوق", "shopping_bag", "#B83280"),
            e("cat_fun", "Entertainment", "ترفيه وخروجات", "movie", "#553C9A"),
            e("cat_education", "Education", "تعليم", "school", "#276749"),
            e("cat_family", "Family & Kids", "عيلة وأطفال", "family_restroom", "#DD6B20"),
            e("cat_travel", "Travel", "سفر", "flight", "#2C7A7B"),
            e("cat_clothing", "Clothing", "ملابس", "checkroom", "#4C7A34"),
            e("cat_personal", "Personal Care", "عناية شخصية", "content_cut", "#718355"),
            e("cat_sports", "Sports & Fitness", "رياضة", "fitness_center", "#2C7A7B"),
            e("cat_pets", "Pets", "حيوانات أليفة", "pets", "#795548"),
            e("cat_gifts", "Gifts & Charity", "هدايا وصدقة", "redeem", "#B83280"),
            e("cat_fees", "Fees & Taxes", "رسوم وضرائب", "gavel", "#4A5568"),
            e("cat_work", "Work Expenses", "مصاريف شغل", "work", "#3C4A8A"),
            e("cat_subscriptions", "Subscriptions", "اشتراكات", "subscriptions", "#6D4C41"),
            e("cat_other", "Other", "أخرى", "label", "#5A6C7D"),
            inc("cat_salary", "Salary", "مرتب", "payments", "#276749"),
            inc("cat_freelance", "Freelance", "شغل حر", "laptop_mac", "#276749"),
            inc("cat_business", "Business", "بيزنس", "business", "#2B6CB0"),
            inc("cat_investment", "Investment", "استثمار", "trending_up", "#2F855A"),
            inc("cat_gift_in", "Gifts", "هدايا", "redeem", "#B83280"),
            inc("cat_refund", "Refund", "استرجاع", "undo", "#2C7A7B"),
            inc("cat_bonus", "Bonus", "مكافأة", "star", "#B7791F"),
            inc("cat_other_income", "Other Income", "دخل آخر", "attach_money", "#5A6C7D"),
            Category("cat_loan", "Loans", "سلف وديون", "loan", "handshake", "#C05621", false, false, i++),
            Category("cat_market", "Gains & losses", "أرباح وخسائر", "market", "trending_up", "#2F855A", false, false, i++),
        )
    }
}
