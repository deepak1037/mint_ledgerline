package app.ledgerline.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.ledgerline.core.AppData
import app.ledgerline.core.Budget
import app.ledgerline.core.Budgets
import app.ledgerline.core.Categories
import app.ledgerline.core.Dates
import app.ledgerline.core.Ledger
import app.ledgerline.core.Money
import app.ledgerline.core.newId
import app.ledgerline.ui.AppUi
import app.ledgerline.ui.ChoiceDialog
import app.ledgerline.ui.ConfirmDialog
import app.ledgerline.ui.Dot
import app.ledgerline.ui.L
import app.ledgerline.ui.Meter
import app.ledgerline.ui.MoneyField
import app.ledgerline.ui.Muted
import app.ledgerline.ui.Panel
import app.ledgerline.ui.PanelHeader
import app.ledgerline.ui.PickerField
import app.ledgerline.ui.catColor
import app.ledgerline.ui.categoryOptions
import java.time.LocalDate

@Composable
fun BudgetsScreen(ui: AppUi, data: AppData, ledger: Ledger) {
    val today = LocalDate.now()
    val cur = Dates.monthOf(today)
    var month by rememberSaveable { mutableStateOf(cur) }
    val list = ledger.budgets(month)
    val budgeted = list.sumOf { it.available }
    val spent = list.sumOf { it.spent }
    val income = ledger.income(month)
    val pace = if (month == cur) today.dayOfMonth.toFloat() / today.lengthOfMonth() else null
    Screen(ui, "Budgets", back = false, fab = {
        ExtendedFloatingActionButton(onClick = { ui.go("budget/new") }, icon = { Icon(Icons.Outlined.Add, null) }, text = { Text("Budget") },
            containerColor = L.colors.accent, contentColor = Color.White)
    }) { pad ->
        ScrollBody(pad) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { month = Dates.addMonths(month, -1) }) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "Previous month") }
                Text(Dates.monthLabel(month, true), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                IconButton(onClick = { month = Dates.addMonths(month, 1) }, enabled = month < cur) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "Next month") }
            }
            Panel {
                val left = budgeted - spent
                Text(if (left >= 0) "${Money.format(left, false)} left" else "${Money.format(-left, false)} over budget",
                    style = MaterialTheme.typography.headlineMedium, color = if (left >= 0) MaterialTheme.colorScheme.onSurface else L.colors.over)
                Muted("${Money.format(spent, false)} spent of ${Money.format(budgeted, false)} budgeted")
                Spacer(Modifier.size(10.dp))
                Meter(if (budgeted > 0) spent.toFloat() / budgeted else 0f, if (spent > budgeted) L.colors.over else L.colors.ok, pace, height = 14)
                Spacer(Modifier.size(10.dp))
                Row {
                    Column(Modifier.weight(1f)) { Muted("Income"); Text(Money.format(income, false), color = L.colors.income, fontWeight = FontWeight.SemiBold) }
                    Column(Modifier.weight(1f)) { Muted("Budgeted"); Text(Money.format(budgeted, false), fontWeight = FontWeight.SemiBold) }
                    Column(Modifier.weight(1f)) { Muted("Income left"); Text(Money.format(income - budgeted, false), fontWeight = FontWeight.SemiBold) }
                }
                if (pace != null) Muted("The tick on each bar marks where you'd be if you spent evenly through the month.", Modifier.padding(top = 8.dp))
            }
            Panel {
                PanelHeader("Spending budgets")
                if (list.isEmpty()) Muted("Add a budget for any category, or for everything else.")
                list.sortedBy { if (it.budget.category == Budgets.EVERYTHING_ELSE) 2 else if (it.percent >= 100) 0 else 1 }.forEach { BudgetLine(ui, it, pace, ledger) }
            }
            val un = ledger.unbudgeted(month)
            if (un.isNotEmpty()) Panel {
                PanelHeader("Not budgeted")
                Muted("Spending this month in categories with no budget.")
                un.take(8).forEach { (c, a) ->
                    Row(Modifier.fillMaxWidth().clickable { ui.openTransactions(category = c, month = month) }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Dot(catColor(c, data.customCategories)); Spacer(Modifier.size(8.dp))
                        Text(c, Modifier.weight(1f)); Text(Money.format(a, false), fontWeight = FontWeight.SemiBold)
                        TextButton(onClick = { ui.presetCategory = c; ui.go("budget/new") }) { Text("Budget") }
                    }
                }
            }
        }
    }
}

@Composable
fun BudgetScreen(ui: AppUi, data: AppData, ledger: Ledger, idArg: String) {
    val isNew = idArg == "new"
    val presetCat = remember { ui.presetCategory.also { ui.presetCategory = null } }
    val existing = data.budgets.firstOrNull { it.id == idArg }
    val month = Dates.monthOf(LocalDate.now())
    var cat by rememberSaveable { mutableStateOf(existing?.category ?: presetCat ?: "") }
    var amount by rememberSaveable { mutableStateOf(existing?.let { moneyInput(it.amount) } ?: "") }
    var rollover by rememberSaveable { mutableStateOf(existing?.rollover ?: false) }
    var picking by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val avg = if (cat.isNotEmpty() && cat != Budgets.EVERYTHING_ELSE) ledger.average(cat, month) else 0L
    Screen(ui, if (isNew) "New budget" else "Edit budget", actions = {
        if (!isNew) IconButton(onClick = { confirm = true }) { Icon(Icons.Outlined.Delete, "Delete budget") }
    }) { pad ->
        FormBody(pad) {
            PickerField("Category", if (cat.isEmpty()) "Choose a category" else Budgets.label(cat)) { picking = true }
            MoneyField("Monthly amount", amount, { amount = it }, supporting = if (avg > 0) "You spent about ${Money.format(avg, false)} a month lately" else null)
            if (avg > 0 && amount.isEmpty()) OutlinedButton(onClick = { amount = moneyInput((avg + 999) / 1000 * 1000) }) { Text("Use ${Money.format((avg + 999) / 1000 * 1000, false)}") }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Roll over")
                    Muted("Carry what's left (or what you overspent) into next month")
                }
                Switch(rollover, { rollover = it })
            }
            existing?.let { b ->
                val s = ledger.budgetStatus(b, month)
                Panel {
                    Text("This month", fontWeight = FontWeight.Medium)
                    Muted("${Money.format(s.spent)} spent of ${Money.format(s.available)}")
                    TextButton(onClick = { ui.openTransactions(category = if (b.category == Budgets.EVERYTHING_ELSE) null else b.category, month = month) }) { Text("See these transactions") }
                }
            }
            Button(onClick = {
                val a = Money.parse(amount)
                if (cat.isEmpty() || a == null || a <= 0) { ui.message("Pick a category and an amount"); return@Button }
                if (isNew && data.budgets.any { it.category == cat }) { ui.message("${Budgets.label(cat)} already has a budget"); return@Button }
                ui.change(if (isNew) "Budget added" else "Budget saved") { d ->
                    if (isNew) d.copy(budgets = d.budgets + Budget(newId(), cat, a, rollover))
                    else d.copy(budgets = d.budgets.map { if (it.id == idArg) it.copy(category = cat, amount = a, rollover = rollover) else it })
                }
                ui.back()
            }, modifier = Modifier.fillMaxWidth()) { Text("Save") }
        }
    }
    if (picking) ChoiceDialog("Budget category", categoryOptions(Categories.tree(data.customCategories).filterKeys { it != Categories.INCOME && it != Categories.TRANSFERS }, parents = true, everythingElse = true),
        cat, { cat = it; picking = false }, { picking = false })
    if (confirm) ConfirmDialog("Delete this budget?", "Your transactions stay as they are.", "Delete",
        { ui.change("Budget deleted") { d -> d.copy(budgets = d.budgets.filter { it.id != idArg }) }; ui.back() }, { confirm = false })
}

