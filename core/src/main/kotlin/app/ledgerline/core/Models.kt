package app.ledgerline.core

import kotlinx.serialization.Serializable

/** All money is stored as whole cents. Spending is negative, income and refunds are positive. */
typealias Cents = Long

@Serializable
enum class AccountType(val label: String, val isDebt: Boolean, val group: String) {
    CHECKING("Checking", false, "Cash"),
    SAVINGS("Savings", false, "Cash"),
    CASH("Cash", false, "Cash"),
    CREDIT("Credit card", true, "Credit cards"),
    INVESTMENT("Investment", false, "Investments"),
    LOAN("Loan", true, "Loans"),
    PROPERTY("Property", false, "Property");

    companion object {
        val groups = listOf("Cash", "Credit cards", "Investments", "Loans", "Property")
    }
}

@Serializable
data class Account(
    val id: String,
    val name: String,
    val institution: String,
    val type: AccountType,
    val mask: String = "",
    /** Debts (credit cards, loans) are stored as negative balances. */
    val balance: Cents,
    val creditLimit: Cents? = null,
    /** "plaid", "demo", or "manual". */
    val source: String = "manual",
    val plaidItemId: String? = null,
    val plaidAccountId: String? = null,
    val hidden: Boolean = false,
    val lastSynced: Long = 0,
)

@Serializable
data class Txn(
    val id: String,
    val accountId: String,
    /** ISO date, yyyy-MM-dd. */
    val date: String,
    /** Description exactly as the bank sent it. Rules match on this. */
    val raw: String,
    /** Clean display name. */
    val name: String,
    val amount: Cents,
    val category: String = Categories.UNCATEGORIZED,
    val note: String = "",
    val tags: String = "",
    val hidden: Boolean = false,
    val pending: Boolean = false,
    val userCategory: Boolean = false,
    val userName: Boolean = false,
    val splitFrom: String? = null,
    val externalId: String? = null,
    /** "plaid", "demo", "csv", or "manual". */
    val source: String = "manual",
    val createdAt: Long = 0,
)

@Serializable
data class Rule(
    val id: String,
    /** Case-insensitive text the bank description must contain. */
    val contains: String,
    val category: String,
    val rename: String = "",
    val minAmount: Cents? = null,
    val maxAmount: Cents? = null,
    val builtIn: Boolean = false,
    /** Lower runs first. User rules get negative numbers so they win over built-ins. */
    val order: Int = 0,
)

@Serializable
data class Budget(
    val id: String,
    /** A category, a parent category, or [Budgets.EVERYTHING_ELSE]. */
    val category: String,
    val amount: Cents,
    val rollover: Boolean = false,
)

@Serializable
enum class Frequency(val label: String) { WEEKLY("Weekly"), MONTHLY("Monthly"), QUARTERLY("Every 3 months"), YEARLY("Yearly") }

@Serializable
data class Bill(
    val id: String,
    val name: String,
    val amount: Cents,
    val frequency: Frequency = Frequency.MONTHLY,
    /** Day of month (1-31), or day of week (1 = Monday) for weekly bills. */
    val dueDay: Int,
    /** First due date for quarterly and yearly bills (yyyy-MM-dd). */
    val anchorDate: String? = null,
    val category: String = "Subscriptions",
    /** Text in a transaction that marks this bill as paid. */
    val match: String = "",
    val autopay: Boolean = false,
    val remindDaysBefore: Int = 3,
    /** When set, the amount due is this account's balance owed (credit cards). */
    val accountId: String? = null,
    /** Cycle keys marked paid by hand, like "2026-12-01". */
    val paidCycles: List<String> = emptyList(),
)

@Serializable
enum class GoalKind { SAVE, PAY_OFF }

@Serializable
data class Goal(
    val id: String,
    val name: String,
    val kind: GoalKind = GoalKind.SAVE,
    val target: Cents,
    /** Manual progress, used when no account is linked. */
    val saved: Cents = 0,
    val targetDate: String? = null,
    val accountId: String? = null,
    /** For pay-off goals: the balance owed when the goal started. */
    val startBalance: Cents = 0,
)

@Serializable
data class CreditScore(val id: String, val date: String, val score: Int, val source: String = "")

@Serializable
data class NetWorthPoint(val month: String, val assets: Cents, val debts: Cents) {
    val net: Cents get() = assets - debts
}

@Serializable
data class CustomCategory(val name: String, val parent: String)

@Serializable
data class Prefs(
    val budgetWarnPercent: Int = 85,
    val largeTxn: Cents = 500_00,
    val lowBalance: Cents = 500_00,
    val billReminders: Boolean = true,
    val budgetAlerts: Boolean = true,
    val unusualSpending: Boolean = true,
    val appLock: Boolean = false,
    val serverUrl: String = "",
    val serverKey: String = "",
    val currency: String = "USD",
)

/** Everything the app stores. Used for backups and as the in-memory view of the database. */
@Serializable
data class AppData(
    val accounts: List<Account> = emptyList(),
    val txns: List<Txn> = emptyList(),
    val rules: List<Rule> = emptyList(),
    val budgets: List<Budget> = emptyList(),
    val bills: List<Bill> = emptyList(),
    val goals: List<Goal> = emptyList(),
    val scores: List<CreditScore> = emptyList(),
    val netWorth: List<NetWorthPoint> = emptyList(),
    val customCategories: List<CustomCategory> = emptyList(),
    val dismissedAlerts: List<String> = emptyList(),
    val ignoredRecurring: List<String> = emptyList(),
    val prefs: Prefs = Prefs(),
    val version: Int = 1,
)
