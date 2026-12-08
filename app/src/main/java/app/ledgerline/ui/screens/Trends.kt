package app.ledgerline.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.ledgerline.core.AppData
import app.ledgerline.core.Categories
import app.ledgerline.core.Dates
import app.ledgerline.core.Ledger
import app.ledgerline.core.Money
import app.ledgerline.core.Period
import app.ledgerline.core.Trends
import app.ledgerline.ui.AppUi
import app.ledgerline.ui.BarChart
import app.ledgerline.ui.ChoiceDialog
import app.ledgerline.ui.Donut
import app.ledgerline.ui.Dot
import app.ledgerline.ui.L
import app.ledgerline.ui.LineChart
import app.ledgerline.ui.Meter
import app.ledgerline.ui.Muted
import app.ledgerline.ui.Panel
import app.ledgerline.ui.PickerField
import app.ledgerline.ui.Series
import app.ledgerline.ui.catColor
import app.ledgerline.ui.categoryOptions
import java.time.LocalDate

private val tabNames = listOf("By category", "Over time", "Income vs spending", "Net worth", "Merchants")

@Composable
fun TrendsScreen(ui: AppUi, data: AppData, ledger: Ledger) {
    val today = LocalDate.now()
    var period by rememberSaveable { mutableStateOf(Period.THIS_MONTH) }
    Screen(ui, "Trends", back = false) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            ScrollableTabRow(selectedTabIndex = ui.trendsTab, edgePadding = 12.dp, containerColor = MaterialTheme.colorScheme.background) {
                tabNames.forEachIndexed { i, n -> Tab(ui.trendsTab == i, { ui.trendsTab = i }, text = { Text(n, maxLines = 1) }) }
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (ui.trendsTab == 0 || ui.trendsTab == 4) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Period.entries.forEach { p -> FilterChip(period == p, { period = p }, label = { Text(p.label) }) }
                    }
                }
                when (ui.trendsTab) {
                    0 -> ByCategory(ui, data, ledger, period.months(today))
                    1 -> OverTime(ui, data, ledger, today)
                    2 -> IncomeVsSpending(ledger, today)
                    3 -> NetWorthTrend(ledger, today)
                    else -> Merchants(ui, ledger, period.months(today))
                }
                Spacer(Modifier.size(40.dp))
            }
        }
    }
}

@Composable
private fun ByCategory(ui: AppUi, data: AppData, ledger: Ledger, months: List<String>) {
    val parent = ui.trendsParent
    val slices = Trends.byCategory(ledger, months, parent)
    val total = slices.sumOf { it.amount }
    Panel {
        if (parent != null) TextButton(onClick = { ui.trendsParent = null }) { Text("‹ All categories") }
        val top = slices.firstOrNull()
        Text(
            if (top == null) "No spending in this period" else "${top.name} is ${(top.share * 100).toInt()}% of ${parent ?: "your"} spending",
            style = MaterialTheme.typography.titleLarge,
        )
        Muted("${Money.format(total, false)} spent" + if (months.size > 1) " · ${Money.format(total / months.size, false)} a month on average" else "")
        Spacer(Modifier.size(12.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Donut(slices.map { it.amount to catColor(if (parent == null) it.name else it.name, data.customCategories).let { c -> if (parent != null) c.copy(alpha = (1f - 0.12f * slices.indexOf(it)).coerceAtLeast(0.35f)) else c } },
                Modifier.size(190.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(Money.format(total, false), style = MaterialTheme.typography.titleLarge)
                Muted(parent ?: "Total")
            }
        }
    }
    Panel {
        slices.forEach { s ->
            Column(Modifier.fillMaxWidth().clickable {
                if (parent == null && s.name != Categories.UNCATEGORIZED) ui.trendsParent = s.name
                else ui.openTransactions(category = s.name, month = months.singleOrNull())
            }.heightIn(min = 56.dp).padding(vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dot(catColor(s.name, data.customCategories)); Spacer(Modifier.width(8.dp))
                    Text(s.name, Modifier.weight(1f), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(Money.format(s.amount, false), fontWeight = FontWeight.SemiBold)
                    Muted("  ${(s.share * 100).toInt()}%")
                }
                Spacer(Modifier.size(6.dp))
                Meter(s.share.toFloat() / (slices.first().share.toFloat()), catColor(s.name, data.customCategories), height = 8)
                Muted("${s.count} transaction${if (s.count == 1) "" else "s"}")
            }
        }
    }
}

@Composable
private fun OverTime(ui: AppUi, data: AppData, ledger: Ledger, today: LocalDate) {
    var cat by rememberSaveable { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }
    val months = Period.LAST_6.months(today)
    val rows = Trends.overTime(ledger, months, cat)
    val full = rows.dropLast(1)
    val avg = if (full.isNotEmpty()) full.sumOf { it.second } / full.size else 0L
    PickerField("Category", cat ?: "All spending") { picking = true }
    Panel {
        Text("You spend about ${Money.format(avg, false)} a month" + (cat?.let { " on $it" } ?: ""), style = MaterialTheme.typography.titleLarge)
        Muted("Average of the last ${full.size} full months. This month so far: ${Money.format(rows.last().second, false)}.")
        Spacer(Modifier.size(12.dp))
        BarChart(months.map { Dates.monthLabel(it) }, listOf(rows.map { it.second } to L.colors.accent), average = avg, highlightLast = true)
    }
    Panel {
        rows.reversed().forEach { (m, v) ->
            Row(Modifier.fillMaxWidth().clickable { ui.openTransactions(category = cat, month = m) }.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(Dates.monthLabel(m, true), Modifier.weight(1f))
                val d = v - avg
                if (avg > 0) Muted(if (d >= 0) "+${Money.format(d, false)}  " else "−${Money.format(-d, false)}  ")
                Text(Money.format(v, false), fontWeight = FontWeight.SemiBold)
            }
        }
    }
    if (picking) ChoiceDialog("Category", listOf(Triple("", "All spending", null)) + categoryOptions(Categories.tree(data.customCategories).filterKeys { it != Categories.INCOME && it != Categories.TRANSFERS }, parents = true),
        cat ?: "", { cat = it.ifEmpty { null }; picking = false }, { picking = false })
}

@Composable
private fun IncomeVsSpending(ledger: Ledger, today: LocalDate) {
    val months = Period.LAST_6.months(today)
    val rows = Trends.incomeVsSpending(ledger, months)
    val full = rows.dropLast(1)
    val saved = full.sumOf { it.net }
    Panel {
        Text(if (saved >= 0) "You kept ${Money.format(saved, false)} over ${full.size} months" else "You spent ${Money.format(-saved, false)} more than you earned",
            style = MaterialTheme.typography.titleLarge)
        val rate = full.sumOf { it.income }.takeIf { it > 0 }?.let { saved * 100 / it }
        rate?.let { Muted("That's a $it% savings rate.") }
        Spacer(Modifier.size(12.dp))
        BarChart(months.map { Dates.monthLabel(it) }, listOf(rows.map { it.income } to L.colors.income, rows.map { it.spending } to L.colors.accent))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { Legend(L.colors.income, "Income"); Legend(L.colors.accent, "Spending") }
    }
    Panel {
        Row { Muted("Month", Modifier.weight(1f)); Muted("Income", Modifier.weight(1f)); Muted("Spending", Modifier.weight(1f)); Muted("Net", Modifier.weight(0.9f)) }
        rows.reversed().forEach { r ->
            Row(Modifier.padding(vertical = 8.dp)) {
                Text(Dates.monthLabel(r.month), Modifier.weight(1f))
                Text(Money.format(r.income, false), Modifier.weight(1f))
                Text(Money.format(r.spending, false), Modifier.weight(1f))
                Text(Money.format(r.net, false), Modifier.weight(0.9f), color = if (r.net >= 0) L.colors.income else L.colors.over, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun NetWorthTrend(ledger: Ledger, today: LocalDate) {
    val s = ledger.netWorthSeries(today)
    val change = s.last().net - s.first().net
    Panel {
        Text("Net worth ${if (change >= 0) "up" else "down"} ${Money.format(kotlin.math.abs(change), false)} since ${Dates.monthLabel(s.first().month, true)}",
            style = MaterialTheme.typography.titleLarge)
        Muted("Now ${Money.format(s.last().net, false)}: ${Money.format(s.last().assets, false)} in assets, ${Money.format(s.last().debts, false)} in debts.")
        Spacer(Modifier.size(12.dp))
        LineChart(listOf(Series(s.map { it.net }, L.colors.accent, fill = true), Series(s.map { it.assets }, L.colors.ok, width = 2f), Series(s.map { -it.debts }, L.colors.over, width = 2f)),
            s.map { Dates.monthLabel(it.month) }, heightDp = 240)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { Legend(L.colors.accent, "Net worth"); Legend(L.colors.ok, "Assets"); Legend(L.colors.over, "Debts") }
    }
}

@Composable
private fun Merchants(ui: AppUi, ledger: Ledger, months: List<String>) {
    val list = Trends.merchants(ledger, months, 25)
    Panel {
        Text(list.firstOrNull()?.let { "You spent the most at ${it.name}" } ?: "No spending in this period", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.size(8.dp))
        list.forEach { m ->
            Column(Modifier.fillMaxWidth().clickable { ui.filter.clear(); ui.filter.query = m.name; ui.filter.month = months.singleOrNull(); ui.go("transactions") }
                .heightIn(min = 52.dp).padding(vertical = 6.dp)) {
                Row {
                    Text(m.name, Modifier.weight(1f), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(Money.format(m.amount, false), fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.size(4.dp))
                Meter((m.amount.toFloat() / list.first().amount), L.colors.accent, height = 6)
                Muted("${m.count} visit${if (m.count == 1) "" else "s"} · ${Money.format(m.amount / m.count, false)} average")
            }
        }
    }
}
