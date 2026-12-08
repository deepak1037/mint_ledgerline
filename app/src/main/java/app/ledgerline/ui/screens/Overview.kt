package app.ledgerline.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.ledgerline.core.AccountType
import app.ledgerline.core.AlertLevel
import app.ledgerline.core.Alerts
import app.ledgerline.core.AppData
import app.ledgerline.core.BillMath
import app.ledgerline.core.Budgets
import app.ledgerline.core.Categories
import app.ledgerline.core.Dates
import app.ledgerline.core.Ledger
import app.ledgerline.core.Money
import app.ledgerline.core.Trends
import app.ledgerline.ui.AppUi
import app.ledgerline.ui.Divider
import app.ledgerline.ui.L
import app.ledgerline.ui.LineChart
import app.ledgerline.ui.Meter
import app.ledgerline.ui.Muted
import app.ledgerline.ui.Panel
import app.ledgerline.ui.PanelHeader
import app.ledgerline.ui.Series
import app.ledgerline.ui.TxnRow
import app.ledgerline.ui.catColor
import java.time.LocalDate

fun ago(ts: Long): String {
    if (ts <= 0) return "never"
    val s = (System.currentTimeMillis() - ts) / 1000
    return when {
        s < 60 -> "just now"; s < 3600 -> "${s / 60} min ago"; s < 86_400 -> "${s / 3600} h ago"; else -> "${s / 86_400} d ago"
    }
}

@Composable
fun OverviewScreen(ui: AppUi, data: AppData, ledger: Ledger) {
    val today = LocalDate.now()
    val month = Dates.monthOf(today)
    val alerts = Alerts.compute(data, today)
    Screen(ui, "Ledgerline", back = false, actions = {
        IconButton(onClick = { ui.sync() }) {
            if (ui.syncing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Icon(Icons.Outlined.Sync, "Refresh accounts")
        }
        IconButton(onClick = { ui.go("alerts") }) {
            BadgedBox(badge = { if (alerts.isNotEmpty()) Badge(containerColor = L.colors.accent) { Text("${alerts.size}") } }) {
                Icon(Icons.Outlined.Notifications, "Alerts")
            }
        }
    }) { pad ->
        ScrollBody(pad) {
            NetWorthHero(ui, ledger, today)
            if (data.accounts.any { it.source == "demo" }) DemoBanner(ui)

            alerts.take(2).forEach { a ->
                val c = when (a.level) { AlertLevel.BAD -> L.colors.over; AlertLevel.WARN -> L.colors.warn; AlertLevel.GOOD -> L.colors.ok; else -> L.colors.muted }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.copy(alpha = 0.1f)).clickable { ui.openTarget(a.target) }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(c))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(a.title, style = MaterialTheme.typography.titleMedium)
                        Muted(a.body, maxLines = 2)
                    }
                }
            }

            SpendingPanel(ui, ledger, month, today)
            BudgetsPanel(ui, ledger, month, today)
            BillsPanel(ui, data, today)
            AccountsPanel(ui, data, ledger)
            Panel {
                PanelHeader("Recent transactions", "See all") { ui.openTransactions() }
                val unc = data.txns.count { it.category == Categories.UNCATEGORIZED && !it.hidden }
                if (unc > 0) TextButton(onClick = { ui.openTransactions(review = true) }) { Text("$unc need a category. Review them") }
                data.txns.sortedWith(compareByDescending<app.ledgerline.core.Txn> { it.date }.thenByDescending { it.createdAt }).take(6).forEach { t ->
                    TxnRow(t, ledger.account(t.accountId), data.customCategories) { ui.go("txn/${t.id}") }
                }
            }
            if (data.goals.isNotEmpty()) Panel {
                PanelHeader("Goals", "All goals") { ui.go("goals") }
                data.goals.take(3).forEach { g ->
                    val s = ledger.goalStatus(g, today)
                    Column(Modifier.fillMaxWidth().clickable { ui.go("goal/${g.id}") }.padding(vertical = 8.dp)) {
                        Row { Text(g.name, Modifier.weight(1f), fontWeight = FontWeight.Medium); Text("${s.percent.toInt()}%") }
                        Spacer(Modifier.size(6.dp))
                        Meter((s.percent / 100).toFloat(), L.colors.ok)
                        Spacer(Modifier.size(4.dp))
                        Muted("${Money.format(s.progress, false)} of ${Money.format(s.target, false)}" + (s.monthlyNeeded?.let { " · ${Money.format(it, false)} a month to finish on time" } ?: ""))
                    }
                }
            }
        }
    }
}

@Composable
private fun NetWorthHero(ui: AppUi, ledger: Ledger, today: LocalDate) {
    val series = ledger.netWorthSeries(today)
    val nw = ledger.netWorth()
    val prev = series.dropLast(1).lastOrNull()?.net ?: nw.net
    val change = nw.net - prev
    val hero = L.colors.hero; val ink = L.colors.heroInk
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(hero).clickable { ui.go("networth") }.padding(top = 18.dp)) {
        Column(Modifier.padding(horizontal = 18.dp)) {
            Text("Net worth", color = ink.copy(alpha = 0.75f), style = MaterialTheme.typography.labelLarge)
            Text(Money.format(nw.net, false), color = ink, style = MaterialTheme.typography.displaySmall, maxLines = 1)
            Text((if (change >= 0) "▲ " else "▼ ") + Money.format(kotlin.math.abs(change), false) + " since last month",
                color = if (change >= 0) Color(0xFF7FD8F0) else Color(0xFFFF8FB5), style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Column { Text("Assets", color = ink.copy(alpha = 0.7f), style = MaterialTheme.typography.labelMedium); Text(Money.format(nw.assets, false), color = ink, fontWeight = FontWeight.SemiBold) }
                Column { Text("Debts", color = ink.copy(alpha = 0.7f), style = MaterialTheme.typography.labelMedium); Text(Money.format(nw.debts, false), color = ink, fontWeight = FontWeight.SemiBold) }
            }
        }
        LineChart(
            listOf(Series(series.map { it.net }, L.colors.accent, fill = true)),
            labels = series.map { Dates.monthLabel(it.month) },
            axis = false, zeroBased = false, heightDp = 130, axisColor = ink.copy(alpha = 0.6f), gridColor = Color.Transparent,
            modifier = Modifier.padding(top = 8.dp, bottom = 10.dp, start = 8.dp, end = 8.dp),
        )
    }
}

@Composable
private fun DemoBanner(ui: AppUi) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(L.colors.soft).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("You're looking at sample data", style = MaterialTheme.typography.titleMedium)
            Muted("Link your bank or import a statement. You can clear the samples in Settings.")
        }
        TextButton(onClick = { ui.go("link") }) { Text("Add") }
    }
}

@Composable
private fun SpendingPanel(ui: AppUi, ledger: Ledger, month: String, today: LocalDate) {
    val spent = ledger.spent(month)
    val income = ledger.income(month)
    val budgeted = ledger.data.budgets.sumOf { it.amount }
    val thisM = Trends.cumulative(ledger, month, today.dayOfMonth)
    val lastM = Trends.cumulative(ledger, Dates.addMonths(month, -1))
    val lastSame = lastM.getOrNull(today.dayOfMonth - 1) ?: lastM.lastOrNull() ?: 0L
    Panel {
        PanelHeader("Spending in ${Dates.monthLabel(month, true).substringBefore(' ')}", "Trends") { ui.trendsTab = 1; ui.go("trends") }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(Money.format(spent, false), style = MaterialTheme.typography.headlineMedium)
            if (budgeted > 0) Muted("  of ${Money.format(budgeted, false)} budgeted", Modifier.padding(bottom = 4.dp))
        }
        val diff = spent - (lastSame ?: 0L)
        Muted((if (diff > 0) "${Money.format(diff, false)} more" else "${Money.format(-diff, false)} less") + " than this point last month")
        Spacer(Modifier.size(8.dp))
        val days = thisM.size
        LineChart(
            listOf(
                Series((0 until days).map { lastM.getOrNull(it) ?: lastM.lastOrNull() }, L.colors.muted, dashed = true, width = 2f),
                Series(thisM, L.colors.accent, fill = true),
            ),
            labels = (1..days).map { "$it" }, refLine = budgeted.takeIf { it > 0 }, refColor = L.colors.ok, heightDp = 170,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(top = 6.dp)) {
            Legend(L.colors.accent, "This month"); Legend(L.colors.muted, "Last month"); if (budgeted > 0) Legend(L.colors.ok, "Budget")
        }
        Divider()
        Row(Modifier.padding(top = 10.dp)) {
            Column(Modifier.weight(1f)) { Muted("Income"); Text(Money.format(income, false), color = L.colors.income, fontWeight = FontWeight.SemiBold) }
            Column(Modifier.weight(1f)) { Muted("Spending"); Text(Money.format(spent, false), fontWeight = FontWeight.SemiBold) }
            Column(Modifier.weight(1f)) { Muted("Left over"); Text(Money.format(income - spent, false), fontWeight = FontWeight.SemiBold) }
        }
    }
}

@Composable
fun Legend(c: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = 14.dp, height = 3.dp).background(c)); Spacer(Modifier.width(6.dp)); Muted(text)
    }
}

@Composable
private fun BudgetsPanel(ui: AppUi, ledger: Ledger, month: String, today: LocalDate) {
    val list = ledger.budgets(month).sortedByDescending { it.percent }.take(4)
    Panel {
        PanelHeader("Budgets", "All budgets") { ui.go("budgets") }
        if (list.isEmpty()) Muted("No budgets yet. Set one and Ledgerline tracks it as you spend.")
        val pace = today.dayOfMonth.toFloat() / today.lengthOfMonth()
        list.forEach { s -> BudgetLine(ui, s, pace, ledger) }
    }
}

@Composable
fun BudgetLine(ui: AppUi, s: Ledger.BudgetStatus, pace: Float?, ledger: Ledger) {
    val warn = ledger.data.prefs.budgetWarnPercent
    val col = when { s.percent >= 100 -> L.colors.over; s.percent >= warn -> L.colors.warn; else -> L.colors.ok }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { ui.go("budget/${s.budget.id}") }.heightIn(min = 56.dp).padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            app.ledgerline.ui.Dot(catColor(s.budget.category, ledger.data.customCategories))
            Spacer(Modifier.width(8.dp))
            Text(Budgets.label(s.budget.category), Modifier.weight(1f), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(Money.format(s.spent, false), fontWeight = FontWeight.SemiBold)
            Muted(" of ${Money.format(s.available, false)}")
        }
        Spacer(Modifier.size(6.dp))
        Meter((s.percent / 100).toFloat(), col, pace)
        Spacer(Modifier.size(4.dp))
        Text(if (s.left >= 0) "${Money.format(s.left, false)} left" else "${Money.format(-s.left, false)} over",
            color = if (s.left >= 0) L.colors.muted else L.colors.over, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun BillsPanel(ui: AppUi, data: AppData, today: LocalDate) {
    val due = BillMath.upcoming(data, today).filter { it.state != BillMath.State.PAID }.take(4)
    Panel {
        PanelHeader("Upcoming bills", "All bills") { ui.go("bills") }
        if (due.isEmpty()) Muted("Nothing due soon.")
        due.forEach { BillLine(ui, it) }
    }
}

@Composable
fun BillLine(ui: AppUi, d: BillMath.Due) {
    val c = when (d.state) { BillMath.State.OVERDUE -> L.colors.over; BillMath.State.DUE_SOON -> L.colors.warn; BillMath.State.PAID -> L.colors.ok; else -> L.colors.muted }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { ui.go("bill/${d.bill.id}") }.heightIn(min = 56.dp).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(52.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(d.date.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.US), style = MaterialTheme.typography.labelMedium, color = c)
            Text("${d.date.dayOfMonth}", style = MaterialTheme.typography.headlineSmall, color = c)
        }
        Column(Modifier.weight(1f).padding(start = 8.dp)) {
            Text(d.bill.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Muted(when (d.state) {
                BillMath.State.OVERDUE -> "Looks unpaid"
                BillMath.State.PAID -> "Paid"
                else -> when (d.daysAway) { 0L -> "Due today"; 1L -> "Due tomorrow"; else -> "In ${d.daysAway} days" }
            } + if (d.bill.autopay) " · Autopay" else "")
        }
        Text(Money.format(d.amount), fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun AccountsPanel(ui: AppUi, data: AppData, ledger: Ledger) {
    Panel {
        PanelHeader("Accounts", "Manage") { ui.go("accounts") }
        AccountType.groups.forEach { g ->
            val accts = data.accounts.filter { it.type.group == g && !it.hidden }
            if (accts.isEmpty()) return@forEach
            Row(Modifier.fillMaxWidth().clickable { ui.go("accounts") }.heightIn(min = 48.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(g, fontWeight = FontWeight.Medium)
                    Muted("${accts.size} account${if (accts.size == 1) "" else "s"}")
                }
                Text(Money.format(ledger.groupTotal(g)), fontWeight = FontWeight.SemiBold)
            }
        }
        val last = data.accounts.filter { it.source != "manual" }.maxOfOrNull { it.lastSynced } ?: 0
        if (last > 0) Muted("Updated ${ago(last)}")
        TextButton(onClick = { ui.go("link") }) { Text("Add an account") }
    }
}
