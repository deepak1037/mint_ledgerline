package app.ledgerline.core

import java.time.LocalDate
import kotlin.math.abs

enum class AlertLevel { INFO, WARN, BAD, GOOD }

/** [target] says where tapping the alert goes, e.g. "budgets", "bills", "tx:<id>", "review". */
data class Alert(val id: String, val level: AlertLevel, val title: String, val body: String, val target: String)

object Alerts {

    fun compute(data: AppData, today: LocalDate): List<Alert> {
        val p = data.prefs
        val l = Ledger(data)
        val m = Dates.monthOf(today)
        val out = mutableListOf<Alert>()

        if (p.budgetAlerts) for (s in l.budgets(m)) {
            val name = Budgets.label(s.budget.category)
            if (s.percent >= 100 && s.spent > 0) {
                out += Alert("over-${s.budget.id}-$m", AlertLevel.BAD, "Over budget: $name",
                    "${Money.format(s.spent, false)} spent of ${Money.format(s.available, false)}, ${Money.format(-s.left, false)} over.", "budgets")
            } else if (s.percent >= p.budgetWarnPercent) {
                out += Alert("near-${s.budget.id}-$m", AlertLevel.WARN, "$name budget is ${s.percent.toInt()}% used",
                    "${Money.format(s.left, false)} left for the rest of ${Dates.monthLabel(m, true)}.", "budgets")
            }
        }

        if (p.billReminders) for (d in BillMath.upcoming(data, today)) {
            when (d.state) {
                BillMath.State.OVERDUE -> out += Alert("late-${d.bill.id}-${d.cycle}", AlertLevel.BAD, "${d.bill.name} looks unpaid",
                    "${Money.format(d.amount)} was due ${Dates.short(d.date.toString())}. Mark it paid if you already paid it.", "bills")
                BillMath.State.DUE_SOON -> out += Alert("soon-${d.bill.id}-${d.cycle}", AlertLevel.WARN,
                    if (d.daysAway == 0L) "${d.bill.name} is due today" else "${d.bill.name} is due in ${d.daysAway} day${if (d.daysAway == 1L) "" else "s"}",
                    "${Money.format(d.amount)} on ${Dates.pretty(d.date.toString())}${if (d.bill.autopay) " (autopay)" else ""}.", "bills")
                else -> {}
            }
        }

        val weekAgo = today.minusDays(7).toString()
        data.txns.filter { it.date >= weekAgo && l.spendOf(it) >= p.largeTxn }.forEach {
            out += Alert("big-${it.id}", AlertLevel.INFO, "Large purchase: ${it.name}",
                "${Money.format(-it.amount)} on ${Dates.pretty(it.date)}.", "tx:${it.id}")
        }
        data.txns.filter { it.date >= today.minusDays(30).toString() && l.parent(it.category) == "Fees" && it.amount < 0 }.forEach {
            out += Alert("fee-${it.id}", AlertLevel.WARN, "You were charged a fee",
                "${it.name}: ${Money.format(-it.amount)} on ${Dates.short(it.date)}.", "tx:${it.id}")
        }

        data.accounts.filter { !it.hidden && (it.type == AccountType.CHECKING) && it.balance < p.lowBalance }.forEach {
            out += Alert("low-${it.id}-${today}", AlertLevel.WARN, "Low balance in ${it.name}",
                "${Money.format(it.balance)} available.", "account:${it.id}")
        }
        data.accounts.filter { it.type == AccountType.CREDIT && it.creditLimit != null && it.creditLimit > 0 }.forEach {
            val used = abs(minOf(0, it.balance)) * 100 / it.creditLimit!!
            if (used >= 30) out += Alert("util-${it.id}-$m", AlertLevel.INFO, "${it.name} is ${used}% used",
                "Keeping card use under 30% of the limit helps your credit score.", "account:${it.id}")
        }

        if (p.unusualSpending && today.dayOfMonth >= 7) {
            val parents = Categories.defaults.keys - setOf(Categories.INCOME, Categories.TRANSFERS, Categories.UNCATEGORIZED)
            for (cat in parents) {
                val now = l.spent(m, cat)
                val avg = l.average(cat, m)
                if (avg > 50_00 && now > avg * 13 / 10 && now - avg > 75_00) {
                    out += Alert("unusual-$cat-$m", AlertLevel.INFO, "$cat spending is up",
                        "${Money.format(now, false)} so far this month, against a ${Money.format(avg, false)} monthly average.", "trends:$cat")
                }
            }
        }

        val review = data.txns.count { it.category == Categories.UNCATEGORIZED && !it.hidden }
        if (review > 0) out += Alert("review-$review", AlertLevel.INFO, "$review transaction${if (review == 1) " needs" else "s need"} a category",
            "Pick a category once and add a rule so it sticks.", "review")

        data.goals.map { l.goalStatus(it, today) }.filter { it.done }.forEach {
            out += Alert("goal-${it.goal.id}", AlertLevel.GOOD, "Goal reached: ${it.goal.name}", "Nice work. You hit ${Money.format(it.target, false)}.", "goals")
        }

        return out.filter { it.id !in data.dismissedAlerts }
    }
}
