package app.ledgerline.core

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.max

/** Read-only calculations over [AppData]. Screens build one of these per state change. */
class Ledger(val data: AppData) {
    private val custom = data.customCategories
    private val byMonth: Map<String, List<Txn>> = data.txns.groupBy { Dates.month(it.date) }
    private val accountsById = data.accounts.associateBy { it.id }

    fun parent(cat: String) = Categories.parentOf(cat, custom)
    fun account(id: String) = accountsById[id]
    fun month(m: String): List<Txn> = byMonth[m].orEmpty()

    /** Counts toward spending: not hidden, not a transfer, not income, and its account is not hidden. */
    private fun counts(t: Txn) = !t.hidden && accountsById[t.accountId]?.hidden != true

    /** Spending as a positive number. Refunds in a spending category reduce it. */
    fun spendOf(t: Txn): Cents {
        if (!counts(t)) return 0
        val p = parent(t.category)
        if (p == Categories.TRANSFERS || p == Categories.INCOME) return 0
        return -t.amount
    }

    fun incomeOf(t: Txn): Cents =
        if (counts(t) && parent(t.category) == Categories.INCOME) t.amount else 0

    fun inCategory(t: Txn, cat: String) = t.category == cat || parent(t.category) == cat

    fun spent(month: String, cat: String? = null): Cents =
        month(month).filter { cat == null || inCategory(it, cat) }.sumOf { spendOf(it) }

    fun income(month: String): Cents = month(month).sumOf { incomeOf(it) }

    fun months(): List<String> = byMonth.keys.sorted()

    // ---------- Budgets ----------

    data class BudgetStatus(val budget: Budget, val spent: Cents, val available: Cents) {
        val left: Cents get() = available - spent
        val percent: Double get() = if (available <= 0) (if (spent > 0) 100.0 else 0.0) else spent * 100.0 / available
    }

    fun budgetSpent(b: Budget, month: String): Cents {
        val txns = month(month)
        if (b.category == Budgets.EVERYTHING_ELSE) {
            val covered = data.budgets.filter { it.category != Budgets.EVERYTHING_ELSE }.map { it.category }.toSet()
            return txns.filter { it.category !in covered && parent(it.category) !in covered }.sumOf { spendOf(it) }
        }
        return txns.filter { inCategory(it, b.category) }.sumOf { spendOf(it) }
    }

    fun budgetStatus(b: Budget, month: String): BudgetStatus {
        var available = b.amount
        if (b.rollover) {
            val prev = Dates.addMonths(month, -1)
            if (byMonth.containsKey(prev)) available += b.amount - budgetSpent(b, prev)
        }
        return BudgetStatus(b, budgetSpent(b, month), available)
    }

    fun budgets(month: String): List<BudgetStatus> = data.budgets.map { budgetStatus(it, month) }

    /** Average monthly spending in a category over the last [n] complete months before [month]. */
    fun average(cat: String, month: String, n: Int = 3): Cents {
        val ms = (1..n).map { Dates.addMonths(month, -it.toLong()) }.filter { byMonth.containsKey(it) }
        if (ms.isEmpty()) return 0
        return ms.sumOf { m -> if (cat == Budgets.EVERYTHING_ELSE) 0 else spent(m, cat) } / ms.size
    }

    /** Categories with spending this month that no budget covers. */
    fun unbudgeted(month: String): List<Pair<String, Cents>> {
        val covered = data.budgets.map { it.category }.toSet()
        if (Budgets.EVERYTHING_ELSE in covered) return emptyList()
        return month(month).filter { it.category !in covered && parent(it.category) !in covered }
            .groupBy { it.category }.mapValues { (_, l) -> l.sumOf { spendOf(it) } }
            .filter { it.value > 0 }.toList().sortedByDescending { it.second }
    }

    // ---------- Net worth ----------

    data class NetWorth(val assets: Cents, val debts: Cents) { val net: Cents get() = assets - debts }

    fun netWorth(): NetWorth {
        var a = 0L; var d = 0L
        data.accounts.filter { !it.hidden }.forEach { if (it.balance >= 0) a += it.balance else d += -it.balance }
        return NetWorth(a, d)
    }

    /** Stored month-end snapshots plus the live current month, oldest first. */
    fun netWorthSeries(today: LocalDate, months: Int = 12): List<NetWorthPoint> {
        val cur = Dates.monthOf(today)
        val nw = netWorth()
        val past = data.netWorth.filter { it.month < cur }.sortedBy { it.month }
        return (past + NetWorthPoint(cur, nw.assets, nw.debts)).takeLast(months)
    }

    fun groupTotal(group: String): Cents =
        data.accounts.filter { !it.hidden && it.type.group == group }.sumOf { it.balance }

    // ---------- Goals ----------

    data class GoalStatus(val goal: Goal, val progress: Cents, val target: Cents, val monthlyNeeded: Cents?, val onTrack: Boolean) {
        val percent: Double get() = if (target <= 0) 100.0 else (progress * 100.0 / target).coerceIn(0.0, 100.0)
        val done: Boolean get() = progress >= target
    }

    fun goalStatus(g: Goal, today: LocalDate): GoalStatus {
        val acct = g.accountId?.let { accountsById[it] }
        val (progress, target) = when (g.kind) {
            GoalKind.SAVE -> (acct?.let { max(0, it.balance) } ?: g.saved) to g.target
            GoalKind.PAY_OFF -> {
                val owed = acct?.let { abs(it.balance) } ?: (g.target - g.saved)
                val start = if (g.startBalance > 0) g.startBalance else g.target
                (start - owed).coerceAtLeast(0) to start
            }
        }
        val remaining = (target - progress).coerceAtLeast(0)
        var monthly: Cents? = null
        var onTrack = true
        g.targetDate?.let {
            val end = Dates.parse(it)
            val monthsLeft = java.time.temporal.ChronoUnit.MONTHS.between(today.withDayOfMonth(1), end.withDayOfMonth(1)).coerceAtLeast(1)
            monthly = remaining / monthsLeft
            onTrack = !end.isBefore(today) || remaining == 0L
        }
        return GoalStatus(g, progress, target, monthly, onTrack)
    }
}

object Budgets {
    const val EVERYTHING_ELSE = "__everything_else"
    fun label(cat: String) = if (cat == EVERYTHING_ELSE) "Everything else" else cat
}
