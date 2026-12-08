package app.ledgerline.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.ledgerline.core.AccountType
import app.ledgerline.core.AppData
import app.ledgerline.core.Bill
import app.ledgerline.core.BillMath
import app.ledgerline.core.Categories
import app.ledgerline.core.Dates
import app.ledgerline.core.Frequency
import app.ledgerline.core.Money
import app.ledgerline.core.newId
import app.ledgerline.ui.AppUi
import app.ledgerline.ui.ChoiceDialog
import app.ledgerline.ui.ConfirmDialog
import app.ledgerline.ui.L
import app.ledgerline.ui.MoneyField
import app.ledgerline.ui.Muted
import app.ledgerline.ui.Panel
import app.ledgerline.ui.PanelHeader
import app.ledgerline.ui.PickerField
import app.ledgerline.ui.categoryOptions
import java.time.LocalDate

@Composable
fun BillsScreen(ui: AppUi, data: AppData) {
    val today = LocalDate.now()
    val all = BillMath.upcoming(data, today)
    val unpaid = all.filter { it.state != BillMath.State.PAID }
    val next30 = unpaid.filter { it.daysAway <= 30 }
    val suggestions = BillMath.detectRecurring(data, today)
    Screen(ui, "Bills and subscriptions", fab = {
        ExtendedFloatingActionButton(onClick = { ui.go("bill/new") }, icon = { Icon(Icons.Outlined.Add, null) }, text = { Text("Bill") },
            containerColor = L.colors.accent, contentColor = Color.White)
    }) { pad ->
        ScrollBody(pad) {
            Panel {
                Text("${Money.format(next30.sumOf { it.amount }, false)} due in the next 30 days", style = MaterialTheme.typography.titleLarge)
                Muted("${next30.size} bill${if (next30.size == 1) "" else "s"} · about ${Money.format(BillMath.monthlyTotal(data), false)} a month across all bills")
                val late = all.count { it.state == BillMath.State.OVERDUE }
                if (late > 0) Text("$late look${if (late == 1) "s" else ""} unpaid", color = L.colors.over, modifier = Modifier.padding(top = 6.dp))
            }
            Panel {
                PanelHeader("Coming up")
                if (unpaid.isEmpty()) Muted("No bills yet. Add one, or track a subscription found below.")
                unpaid.forEach { BillLine(ui, it) }
            }
            val paid = all.filter { it.state == BillMath.State.PAID }
            if (paid.isNotEmpty()) Panel {
                PanelHeader("Paid early")
                paid.forEach { BillLine(ui, it) }
            }
            if (suggestions.isNotEmpty()) Panel {
                PanelHeader("Recurring charges we found")
                Muted("These showed up at the same price in ${suggestions.first().months}+ recent months. Track them to get reminders.")
                suggestions.forEach { s ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(s.name, fontWeight = FontWeight.Medium)
                            Muted("${Money.format(s.amount)} around the ${ordinal(s.dueDay)} · ${s.category}")
                        }
                        TextButton(onClick = { ui.change("Stopped suggesting ${s.name}") { d -> d.copy(ignoredRecurring = d.ignoredRecurring + s.name) } }) { Text("Ignore") }
                        TextButton(onClick = {
                            ui.change("${s.name} added to bills") { d ->
                                d.copy(bills = d.bills + Bill(newId(), s.name, s.amount, dueDay = s.dueDay, category = s.category, match = s.match, autopay = true))
                            }
                        }) { Text("Track") }
                    }
                }
            }
        }
    }
}

fun ordinal(n: Int) = "$n" + if (n in 11..13) "th" else when (n % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" }

@Composable
fun BillScreen(ui: AppUi, data: AppData, id: String) {
    val isNew = id == "new"
    val b = data.bills.firstOrNull { it.id == id }
    if (!isNew && b == null) { Screen(ui, "Bill") { app.ledgerline.ui.EmptyNote("This bill was deleted.") }; return }
    var name by rememberSaveable { mutableStateOf(b?.name ?: "") }
    var amount by rememberSaveable { mutableStateOf(b?.let { moneyInput(it.amount) } ?: "") }
    var freq by rememberSaveable { mutableStateOf(b?.frequency ?: Frequency.MONTHLY) }
    var day by rememberSaveable { mutableStateOf((b?.dueDay ?: LocalDate.now().dayOfMonth).toString()) }
    var anchor by rememberSaveable { mutableStateOf(b?.anchorDate ?: LocalDate.now().toString()) }
    var cat by rememberSaveable { mutableStateOf(b?.category ?: "Subscriptions") }
    var match by rememberSaveable { mutableStateOf(b?.match ?: "") }
    var autopay by rememberSaveable { mutableStateOf(b?.autopay ?: false) }
    var remind by rememberSaveable { mutableStateOf((b?.remindDaysBefore ?: 3).toString()) }
    var acct by rememberSaveable { mutableStateOf(b?.accountId) }
    var pick by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }
    val status = b?.let { BillMath.status(it, LocalDate.now(), data) }
    Screen(ui, if (isNew) "New bill" else b!!.name, actions = { if (!isNew) IconButton(onClick = { confirm = true }) { Icon(Icons.Outlined.Delete, "Delete bill") } }) { pad ->
        FormBody(pad) {
            status?.let { s ->
                Panel {
                    Text(when (s.state) {
                        BillMath.State.OVERDUE -> "Looks unpaid. It was due ${Dates.pretty(s.date.toString())}"
                        BillMath.State.PAID -> "Paid. Next due ${Dates.pretty(s.date.toString())}"
                        else -> "Next due ${Dates.pretty(s.date.toString())}"
                    }, style = MaterialTheme.typography.titleMedium)
                    Muted("${Money.format(s.amount)}${if (s.bill.accountId != null) " (your current card balance)" else ""}")
                    if (s.state != BillMath.State.PAID) OutlinedButton(onClick = {
                        ui.change("Marked paid") { d -> d.copy(bills = d.bills.map { if (it.id == id) it.copy(paidCycles = (it.paidCycles + s.cycle).takeLast(24)) else it }) }
                    }, modifier = Modifier.padding(top = 8.dp)) { Text("Mark as paid") }
                    else if (s.bill.paidCycles.isNotEmpty()) TextButton(onClick = {
                        ui.change("Marked unpaid") { d -> d.copy(bills = d.bills.map { if (it.id == id) it.copy(paidCycles = it.paidCycles.dropLast(1)) else it }) }
                    }) { Text("Undo mark as paid") }
                }
            }
            OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            PickerField("Pay with the balance of", acct?.let { a -> data.accounts.firstOrNull { it.id == a }?.name } ?: "A fixed amount") { pick = "acct" }
            if (acct == null) MoneyField("Amount", amount, { amount = it })
            PickerField("Repeats", freq.label) { pick = "freq" }
            when (freq) {
                Frequency.WEEKLY -> PickerField("Day of the week", java.time.DayOfWeek.of(day.toIntOrNull()?.coerceIn(1, 7) ?: 1).getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.US)) { pick = "dow" }
                Frequency.MONTHLY -> OutlinedTextField(day, { s -> day = s.filter { it.isDigit() }.take(2) }, label = { Text("Day of the month") }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                else -> DateField("Next due date", anchor, { anchor = it; day = LocalDate.parse(it).dayOfMonth.toString() })
            }
            PickerField("Category", cat) { pick = "cat" }
            OutlinedTextField(match, { match = it }, label = { Text("Payment shows up as") }, placeholder = { Text("NETFLIX") }, singleLine = true,
                supportingText = { Text("Text from the bank description. When a matching payment appears, the bill is marked paid.") }, modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("Autopay"); Muted("Assume it's paid on the due date") }
                Switch(autopay, { autopay = it })
            }
            OutlinedTextField(remind, { s -> remind = s.filter { it.isDigit() }.take(2) }, label = { Text("Remind me this many days before") }, singleLine = true,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
            Button(onClick = {
                val amt = if (acct != null) 0L else Money.parse(amount)
                val d = day.toIntOrNull()
                if (name.isBlank() || amt == null || d == null || d !in 1..31) { ui.message("Add a name, an amount and a due day"); return@Button }
                val bill = Bill(b?.id ?: newId(), name.trim(), amt, freq, d, if (freq == Frequency.QUARTERLY || freq == Frequency.YEARLY) anchor else null,
                    cat, match.trim(), autopay, remind.toIntOrNull() ?: 3, acct, b?.paidCycles ?: emptyList())
                ui.change(if (isNew) "Bill added" else "Bill saved") { x -> x.copy(bills = if (isNew) x.bills + bill else x.bills.map { if (it.id == id) bill else it }) }
                ui.back()
            }, modifier = Modifier.fillMaxWidth()) { Text("Save") }
        }
    }
    when (pick) {
        "freq" -> ChoiceDialog("Repeats", Frequency.entries.map { Triple(it.name, it.label, null) }, freq.name, { freq = Frequency.valueOf(it); pick = null }, { pick = null })
        "dow" -> ChoiceDialog("Day", (1..7).map { Triple("$it", java.time.DayOfWeek.of(it).getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.US), null) }, day, { day = it; pick = null }, { pick = null })
        "cat" -> ChoiceDialog("Category", categoryOptions(Categories.tree(data.customCategories), parents = false), cat, { cat = it; pick = null }, { pick = null })
        "acct" -> ChoiceDialog("Amount", listOf(Triple("", "A fixed amount", null)) + data.accounts.filter { it.type == AccountType.CREDIT || it.type == AccountType.LOAN }.map { Triple(it.id, it.name, "Balance owed on") },
            acct ?: "", { acct = it.ifEmpty { null }; pick = null }, { pick = null })
    }
    if (confirm) ConfirmDialog("Delete this bill?", "You'll stop getting reminders for it.", "Delete",
        { ui.change("Bill deleted") { d -> d.copy(bills = d.bills.filter { it.id != id }) }; ui.back() }, { confirm = false })
}

