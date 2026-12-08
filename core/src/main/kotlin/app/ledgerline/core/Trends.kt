package app.ledgerline.core

import java.time.LocalDate

enum class Period(val label: String) {
    THIS_MONTH("This month"), LAST_MONTH("Last month"), LAST_3("Last 3 months"),
    LAST_6("Last 6 months"), THIS_YEAR("This year"), LAST_12("Last 12 months");

    /** Inclusive month range. */
    fun months(today: LocalDate): List<String> {
        val cur = Dates.monthOf(today)
        val (from, to) = when (this) {
            THIS_MONTH -> cur to cur
            LAST_MONTH -> Dates.addMonths(cur, -1) to Dates.addMonths(cur, -1)
            LAST_3 -> Dates.addMonths(cur, -2) to cur
            LAST_6 -> Dates.addMonths(cur, -5) to cur
            THIS_YEAR -> "${today.year}-01" to cur
            LAST_12 -> Dates.addMonths(cur, -11) to cur
        }
        val out = mutableListOf<String>()
        var m = from
        while (m <= to) { out += m; m = Dates.addMonths(m, 1) }
        return out
    }
}

object Trends {
    data class Slice(val name: String, val amount: Cents, val share: Double, val count: Int)
    data class MonthRow(val month: String, val income: Cents, val spending: Cents) { val net: Cents get() = income - spending }

    private fun txIn(l: Ledger, months: List<String>) = months.flatMap { l.month(it) }

    /** Spending by parent category, or by subcategory within [parent]. */
    fun byCategory(l: Ledger, months: List<String>, parent: String? = null): List<Slice> {
        val tx = txIn(l, months).filter { l.spendOf(it) != 0L && (parent == null || l.parent(it.category) == parent) }
        val groups = tx.groupBy { if (parent == null) l.parent(it.category) else it.category }
            .mapValues { (_, list) -> list.sumOf { l.spendOf(it) } to list.size }
            .filter { it.value.first > 0 }
        val total = groups.values.sumOf { it.first }.coerceAtLeast(1)
        return groups.map { (k, v) -> Slice(k, v.first, v.first.toDouble() / total, v.second) }.sortedByDescending { it.amount }
    }

    fun merchants(l: Ledger, months: List<String>, limit: Int = 20): List<Slice> {
        val tx = txIn(l, months).filter { l.spendOf(it) > 0 }
        val total = tx.sumOf { l.spendOf(it) }.coerceAtLeast(1)
        return tx.groupBy { it.name }.map { (k, list) ->
            val s = list.sumOf { l.spendOf(it) }
            Slice(k, s, s.toDouble() / total, list.size)
        }.sortedByDescending { it.amount }.take(limit)
    }

    /** Spending per month, optionally in one category. */
    fun overTime(l: Ledger, months: List<String>, category: String? = null): List<Pair<String, Cents>> =
        months.map { it to l.spent(it, category) }

    fun incomeVsSpending(l: Ledger, months: List<String>): List<MonthRow> =
        months.map { MonthRow(it, l.income(it), l.spent(it)) }

    /** Running total of spending per day for a month; days after [upToDay] are null. */
    fun cumulative(l: Ledger, month: String, upToDay: Int? = null): List<Long?> {
        val days = Dates.ym(month).lengthOfMonth()
        val perDay = LongArray(days + 1)
        l.month(month).forEach { perDay[Dates.parse(it.date).dayOfMonth] += l.spendOf(it) }
        var run = 0L
        return (1..days).map { d -> run += perDay[d]; if (upToDay != null && d > upToDay) null else run }
    }

    fun savingsRate(row: MonthRow): Int? = if (row.income <= 0) null else ((row.net * 100) / row.income).toInt()
}
