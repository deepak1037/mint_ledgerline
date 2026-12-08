package app.ledgerline.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.abs

object BillMath {

    enum class State { PAID, DUE_SOON, UPCOMING, OVERDUE }

    data class Due(val bill: Bill, val date: LocalDate, val amount: Cents, val state: State, val daysAway: Long, val cycle: String)

    private fun clampDay(y: Int, m: Int, day: Int): LocalDate {
        val first = LocalDate.of(y, m, 1)
        return first.withDayOfMonth(day.coerceIn(1, first.lengthOfMonth()))
    }

    /** Due date of the cycle that contains [ref], or the most recent one before it. */
    fun cycleDate(b: Bill, ref: LocalDate): LocalDate = when (b.frequency) {
        Frequency.WEEKLY -> ref.with(TemporalAdjusters.previousOrSame(DayOfWeek.of(b.dueDay.coerceIn(1, 7))))
        Frequency.MONTHLY -> clampDay(ref.year, ref.monthValue, b.dueDay).let { if (it.isAfter(ref)) clampDay(ref.minusMonths(1).year, ref.minusMonths(1).monthValue, b.dueDay) else it }
        Frequency.QUARTERLY, Frequency.YEARLY -> {
            val step = if (b.frequency == Frequency.YEARLY) 12L else 3L
            var d = b.anchorDate?.let { Dates.parse(it) } ?: clampDay(ref.year, ref.monthValue, b.dueDay)
            while (d.isAfter(ref)) d = d.minusMonths(step).let { clampDay(it.year, it.monthValue, b.dueDay) }
            while (!d.plusMonths(step).isAfter(ref)) d = d.plusMonths(step).let { clampDay(it.year, it.monthValue, b.dueDay) }
            d
        }
    }

    fun nextCycle(b: Bill, d: LocalDate): LocalDate = when (b.frequency) {
        Frequency.WEEKLY -> d.plusWeeks(1)
        Frequency.MONTHLY -> d.plusMonths(1).let { clampDay(it.year, it.monthValue, b.dueDay) }
        Frequency.QUARTERLY -> d.plusMonths(3).let { clampDay(it.year, it.monthValue, b.dueDay) }
        Frequency.YEARLY -> d.plusMonths(12).let { clampDay(it.year, it.monthValue, b.dueDay) }
    }

    fun amountDue(b: Bill, accounts: List<Account>): Cents =
        b.accountId?.let { id -> accounts.firstOrNull { it.id == id }?.let { abs(minOf(0, it.balance)) } } ?: b.amount

    /** A payment that matches the bill within a window around its due date. */
    fun isPaid(b: Bill, due: LocalDate, txns: List<Txn>): Boolean {
        if (due.toString() in b.paidCycles) return true
        if (b.match.isBlank()) return false
        val key = b.match.uppercase(Locale.US)
        val windowBefore = if (b.frequency == Frequency.WEEKLY) 3L else 12L
        val from = due.minusDays(windowBefore)
        val to = due.plusDays(if (b.frequency == Frequency.WEEKLY) 3L else 20L)
        return txns.any { t ->
            t.amount < 0 && (t.raw.uppercase(Locale.US).contains(key) || t.name.uppercase(Locale.US).contains(key)) &&
                Dates.parse(t.date).let { !it.isBefore(from) && !it.isAfter(to) }
        }
    }

    /**
     * Where a bill stands today. A paid cycle shows the next due date; an unpaid one past its date is overdue,
     * unless it is on autopay, which is assumed paid after its date.
     */
    fun status(b: Bill, today: LocalDate, data: AppData): Due {
        val last = cycleDate(b, today)
        val next = nextCycle(b, last)
        val amount = amountDue(b, data.accounts)
        val lastPaid = isPaid(b, last, data.txns) || b.autopay
        if (!lastPaid && ChronoUnit.DAYS.between(last, today) <= 45) {
            val st = if (last == today) State.DUE_SOON else State.OVERDUE
            return Due(b, last, amount, st, ChronoUnit.DAYS.between(today, last), last.toString())
        }
        val after = data.txns.filter { Dates.parse(it.date).isAfter(last) }
        val days = ChronoUnit.DAYS.between(today, next)
        val st = when {
            isPaid(b, next, after) -> State.PAID
            days <= b.remindDaysBefore -> State.DUE_SOON
            else -> State.UPCOMING
        }
        return Due(b, next, amount, st, days, next.toString())
    }

    fun upcoming(data: AppData, today: LocalDate): List<Due> =
        data.bills.map { status(it, today, data) }.sortedWith(compareBy({ it.state != State.OVERDUE }, { it.date }))

    /** Expected monthly cost of all bills, for the bills summary. */
    fun monthlyTotal(data: AppData): Cents = data.bills.sumOf {
        val a = amountDue(it, data.accounts)
        when (it.frequency) {
            Frequency.WEEKLY -> a * 52 / 12
            Frequency.MONTHLY -> a
            Frequency.QUARTERLY -> a / 3
            Frequency.YEARLY -> a / 12
        }
    }

    // ---------- Recurring charge detection ----------

    data class Suggestion(val name: String, val amount: Cents, val dueDay: Int, val category: String, val match: String, val months: Int)

    /**
     * Finds charges with the same name and a steady amount in at least 3 of the last 4 months
     * that are not tracked as a bill yet.
     */
    fun detectRecurring(data: AppData, today: LocalDate): List<Suggestion> {
        val ledger = Ledger(data)
        val cur = Dates.monthOf(today)
        val window = (1..4).map { Dates.addMonths(cur, -it.toLong()) }.toSet()
        val tracked = data.bills.map { it.match.uppercase(Locale.US) }.filter { it.isNotBlank() } +
            data.bills.map { it.name.uppercase(Locale.US) }
        return data.txns.asSequence()
            .filter { it.amount < 0 && Dates.month(it.date) in window && ledger.spendOf(it) > 0 }
            .groupBy { it.name }
            .mapNotNull { (name, list) ->
                val months = list.map { Dates.month(it.date) }.toSet().size
                if (months < 3 || list.size > months + 1) return@mapNotNull null
                val amounts = list.map { -it.amount }
                val avg = amounts.sum() / amounts.size
                if (amounts.any { abs(it - avg) > avg / 10 }) return@mapNotNull null
                val up = name.uppercase(Locale.US)
                if (tracked.any { it.isNotBlank() && (up.contains(it) || it.contains(up)) }) return@mapNotNull null
                if (name in data.ignoredRecurring) return@mapNotNull null
                val day = list.map { Dates.parse(it.date).dayOfMonth }.sorted()[list.size / 2]
                Suggestion(name, avg, day, list.last().category, RulesEngine.suggestKey(list.last().raw), months)
            }
            .sortedByDescending { it.amount }
    }
}
