package app.ledgerline.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import app.ledgerline.core.CreditScore
import app.ledgerline.core.Dates
import app.ledgerline.core.Goal
import app.ledgerline.core.GoalKind
import app.ledgerline.core.Ledger
import app.ledgerline.core.Money
import app.ledgerline.core.newId
import app.ledgerline.ui.AppUi
import app.ledgerline.ui.ChoiceDialog
import app.ledgerline.ui.ConfirmDialog
import app.ledgerline.ui.EmptyNote
import app.ledgerline.ui.L
import app.ledgerline.ui.LineChart
import app.ledgerline.ui.Meter
import app.ledgerline.ui.MoneyField
import app.ledgerline.ui.Muted
import app.ledgerline.ui.Panel
import app.ledgerline.ui.PanelHeader
import app.ledgerline.ui.PickerField
import app.ledgerline.ui.ScoreDial
import app.ledgerline.ui.Series
import java.time.LocalDate
import kotlin.math.abs

@Composable
fun GoalsScreen(ui: AppUi, data: AppData, ledger: Ledger) {
    val today = LocalDate.now()
    var adding by remember { mutableStateOf<Goal?>(null) }
    Screen(ui, "Goals", fab = {
        ExtendedFloatingActionButton(onClick = { ui.go("goal/new") }, icon = { Icon(Icons.Outlined.Add, null) }, text = { Text("Goal") },
            containerColor = L.colors.accent, contentColor = Color.White)
    }) { pad ->
        ScrollBody(pad) {
            if (data.goals.isEmpty()) EmptyNote("Save for something, or pay down a debt. Set a goal and Ledgerline tells you how much to put in each month.")
            data.goals.forEach { g ->
                val s = ledger.goalStatus(g, today)
                Panel {
                    Column(Modifier.fillMaxWidth().clickable { ui.go("goal/${g.id}") }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(g.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            Text("${s.percent.toInt()}%", style = MaterialTheme.typography.titleMedium, color = if (s.done) L.colors.ok else MaterialTheme.colorScheme.onSurface)
                        }
                        Spacer(Modifier.size(8.dp))
                        Meter((s.percent / 100).toFloat(), if (s.done) L.colors.ok else L.colors.accent, height = 12)
                        Spacer(Modifier.size(6.dp))
                        Text(if (g.kind == GoalKind.PAY_OFF) "${Money.format(s.progress, false)} paid off of ${Money.format(s.target, false)}"
                            else "${Money.format(s.progress, false)} saved of ${Money.format(s.target, false)}", fontWeight = FontWeight.Medium)
                        when {
                            s.done -> Muted("Done. Nice work.")
                            s.monthlyNeeded != null -> Muted("${Money.format(s.monthlyNeeded!!, false)} a month to reach it by ${Dates.monthLabel(Dates.month(g.targetDate!!), true)}")
                            else -> Muted("No target date")
                        }
                        g.accountId?.let { id -> data.accounts.firstOrNull { it.id == id }?.let { Muted("Tracks ${it.name}") } }
                    }
                    if (g.accountId == null && !s.done) TextButton(onClick = { adding = g }) { Text(if (g.kind == GoalKind.SAVE) "Add money" else "Record a payment") }
                }
            }
        }
    }
    adding?.let { g ->
        var amt by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { adding = null }, title = { Text(g.name) }, text = { MoneyField("Amount", amt, { amt = it }) },
            confirmButton = { TextButton(onClick = {
                Money.parse(amt)?.takeIf { it > 0 }?.let { a -> ui.change("Added ${Money.format(a)} to ${g.name}") { d -> d.copy(goals = d.goals.map { if (it.id == g.id) it.copy(saved = it.saved + a) else it }) } }
                adding = null
            }) { Text("Add") } },
            dismissButton = { TextButton(onClick = { adding = null }) { Text("Cancel") } })
    }
}

@Composable
fun GoalScreen(ui: AppUi, data: AppData, id: String) {
    val isNew = id == "new"
    val g = data.goals.firstOrNull { it.id == id }
    if (!isNew && g == null) { Screen(ui, "Goal") { EmptyNote("This goal was deleted.") }; return }
    var name by rememberSaveable { mutableStateOf(g?.name ?: "") }
    var kind by rememberSaveable { mutableStateOf(g?.kind ?: GoalKind.SAVE) }
    var target by rememberSaveable { mutableStateOf(g?.let { moneyInput(it.target) } ?: "") }
    var saved by rememberSaveable { mutableStateOf(g?.let { moneyInput(it.saved) } ?: "") }
    var date by rememberSaveable { mutableStateOf(g?.targetDate ?: LocalDate.now().plusYears(1).toString()) }
    var acct by rememberSaveable { mutableStateOf(g?.accountId) }
    var pick by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    Screen(ui, if (isNew) "New goal" else g!!.name, actions = { if (!isNew) IconButton(onClick = { confirm = true }) { Icon(Icons.Outlined.Delete, "Delete goal") } }) { pad ->
        FormBody(pad) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(kind == GoalKind.SAVE, { kind = GoalKind.SAVE; acct = null }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Save up") }
                SegmentedButton(kind == GoalKind.PAY_OFF, { kind = GoalKind.PAY_OFF; acct = null }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Pay off debt") }
            }
            OutlinedTextField(name, { name = it }, label = { Text("Name") }, placeholder = { Text(if (kind == GoalKind.SAVE) "Emergency fund, trip, new car" else "Student loan, credit card") },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            val accounts = data.accounts.filter { if (kind == GoalKind.SAVE) !it.type.isDebt else it.type.isDebt }
            PickerField(if (kind == GoalKind.SAVE) "Track an account's balance" else "Debt account", acct?.let { a -> data.accounts.firstOrNull { it.id == a }?.name } ?: "Don't link, I'll update it") { pick = true }
            if (kind == GoalKind.SAVE) {
                MoneyField("Target", target, { target = it })
                if (acct == null) MoneyField("Saved so far", saved, { saved = it })
            } else {
                val owed = acct?.let { a -> data.accounts.firstOrNull { it.id == a }?.balance?.let { abs(it) } }
                MoneyField("Starting balance owed", target, { target = it }, supporting = owed?.let { "It's ${Money.format(it)} today" })
                if (acct == null) MoneyField("Paid so far", saved, { saved = it })
            }
            DateField("Target date", date, { date = it })
            Button(onClick = {
                val t = Money.parse(target)
                if (name.isBlank() || t == null || t <= 0) { ui.message("Add a name and an amount"); return@Button }
                val goal = Goal(g?.id ?: newId(), name.trim(), kind, if (kind == GoalKind.SAVE) t else 0, Money.parse(saved) ?: 0, date, acct,
                    if (kind == GoalKind.PAY_OFF) t else 0)
                ui.change(if (isNew) "Goal added" else "Goal saved") { d -> d.copy(goals = if (isNew) d.goals + goal else d.goals.map { if (it.id == id) goal else it }) }
                ui.back()
            }, modifier = Modifier.fillMaxWidth()) { Text("Save") }
            if (pick) ChoiceDialog("Account", listOf(Triple("", "Don't link, I'll update it", null)) + accounts.map { Triple(it.id, it.name, it.institution) }, acct ?: "",
                { acct = it.ifEmpty { null }; pick = false }, { pick = false })
        }
    }
    if (confirm) ConfirmDialog("Delete this goal?", "Your accounts aren't affected.", "Delete",
        { ui.change("Goal deleted") { d -> d.copy(goals = d.goals.filter { it.id != id }) }; ui.back() }, { confirm = false })
}

@Composable
fun NetWorthScreen(ui: AppUi, data: AppData, ledger: Ledger) {
    Screen(ui, "Net worth") { pad ->
        ScrollBody(pad) {
            NetWorthTrend(ledger, LocalDate.now())
            listOf("Assets" to false, "Debts" to true).forEach { (title, debt) ->
                val accts = data.accounts.filter { !it.hidden && (it.balance < 0) == debt }.sortedByDescending { abs(it.balance) }
                Panel {
                    PanelHeader("$title · ${Money.format(accts.sumOf { abs(it.balance) }, false)}")
                    accts.forEach { a ->
                        Row(Modifier.fillMaxWidth().clickable { ui.go("account/${a.id}") }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) { Text(a.name); Muted(a.type.label) }
                            Text(Money.format(abs(a.balance), false), fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (accts.isEmpty()) Muted("None")
                }
            }
            OutlinedButton(onClick = { ui.go("link") }, modifier = Modifier.fillMaxWidth()) { Text("Add a house, car or other asset") }
        }
    }
}

private fun band(score: Int) = when { score < 580 -> "Poor"; score < 670 -> "Fair"; score < 740 -> "Good"; score < 800 -> "Very good"; else -> "Excellent" }

@Composable
fun CreditScreen(ui: AppUi, data: AppData) {
    val scores = data.scores.sortedBy { it.date }
    var adding by remember { mutableStateOf(false) }
    Screen(ui, "Credit score", fab = {
        ExtendedFloatingActionButton(onClick = { adding = true }, icon = { Icon(Icons.Outlined.Add, null) }, text = { Text("Score") },
            containerColor = L.colors.accent, contentColor = Color.White)
    }) { pad ->
        ScrollBody(pad) {
            val last = scores.lastOrNull()
            Panel {
                if (last == null) Muted("Add your score from your card's app or a free report, and track it here over time.") else {
                    Box(Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.BottomCenter) {
                        ScoreDial(last.score, Modifier.fillMaxWidth().height(140.dp))
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("${last.score}", style = MaterialTheme.typography.displaySmall)
                            Muted(band(last.score))
                        }
                    }
                    val prev = scores.dropLast(1).lastOrNull()
                    Muted("As of ${Dates.pretty(last.date)}" + (prev?.let { p -> val d = last.score - p.score; " · ${if (d >= 0) "up" else "down"} ${abs(d)} since ${Dates.short(p.date)}" } ?: "") +
                        if (last.source.isNotBlank()) " · ${last.source}" else "", Modifier.padding(top = 8.dp))
                }
            }
            if (scores.size > 1) Panel {
                PanelHeader("History")
                LineChart(listOf(Series(scores.map { it.score.toLong() * 100 }, L.colors.ok)), scores.map { Dates.short(it.date) }, zeroBased = false, heightDp = 160, yFormat = { "${it / 100}" })
            }
            Panel {
                PanelHeader("What moves your score")
                Muted("Payment history and how much of your card limits you use matter most. Ledgerline warns you when a card goes over 30% of its limit and before bills are due.")
            }
            Muted("A free score straight from a credit bureau needs a bureau partnership, so for now you add it yourself.")
            scores.reversed().forEach { s ->
                Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(Dates.pretty(s.date), Modifier.weight(1f)); Text("${s.score}", fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = { ui.change("Score removed") { d -> d.copy(scores = d.scores.filter { it.id != s.id }) } }) { Text("Remove") }
                }
            }
        }
    }
    if (adding) {
        var score by remember { mutableStateOf("") }
        var source by remember { mutableStateOf("") }
        var date by remember { mutableStateOf(LocalDate.now().toString()) }
        AlertDialog(onDismissRequest = { adding = false }, title = { Text("Add a score") }, text = {
            Column {
                OutlinedTextField(score, { s -> score = s.filter { it.isDigit() }.take(3) }, label = { Text("Score (300 to 850)") }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number))
                Spacer(Modifier.size(8.dp))
                OutlinedTextField(source, { source = it }, label = { Text("From (optional)") }, placeholder = { Text("Card app, Experian") }, singleLine = true)
                Spacer(Modifier.size(8.dp))
                DateField("Date", date, { date = it })
            }
        }, confirmButton = { TextButton(onClick = {
            val s = score.toIntOrNull()
            if (s != null && s in 300..850) ui.change("Score added") { d -> d.copy(scores = d.scores + CreditScore(newId(), date, s, source.trim())) }
            adding = false
        }) { Text("Add") } }, dismissButton = { TextButton(onClick = { adding = false }) { Text("Cancel") } })
    }
}

@Suppress("unused") private fun unusedAccountType() = AccountType.CASH
