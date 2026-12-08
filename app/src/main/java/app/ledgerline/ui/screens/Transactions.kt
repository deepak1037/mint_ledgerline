package app.ledgerline.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.ledgerline.core.AppData
import app.ledgerline.core.Categories
import app.ledgerline.core.Dates
import app.ledgerline.core.Ledger
import app.ledgerline.core.Money
import app.ledgerline.core.Rule
import app.ledgerline.core.RulesEngine
import app.ledgerline.core.StatementImport
import app.ledgerline.core.Txn
import app.ledgerline.core.newId
import app.ledgerline.ui.AppUi
import app.ledgerline.ui.ChoiceDialog
import app.ledgerline.ui.ConfirmDialog
import app.ledgerline.ui.EmptyNote
import app.ledgerline.ui.L
import app.ledgerline.ui.MoneyField
import app.ledgerline.ui.Muted
import app.ledgerline.ui.Panel
import app.ledgerline.ui.PickerField
import app.ledgerline.ui.TxnRow
import app.ledgerline.ui.categoryOptions
import java.time.LocalDate
import kotlin.math.abs

@Composable
fun TransactionsScreen(ui: AppUi, data: AppData, ledger: Ledger) {
    val f = ui.filter
    var pick by remember { mutableStateOf<String?>(null) }
    var limit by remember { mutableStateOf(200) }
    val ctx = LocalContext.current
    val q = f.query.trim()
    val list = remember(data, f.query, f.account, f.category, f.month, f.needsReview) {
        data.txns.asSequence()
            .filter { f.account == null || it.accountId == f.account }
            .filter { f.category == null || ledger.inCategory(it, f.category!!) }
            .filter { f.month == null || it.date.startsWith(f.month!!) }
            .filter { !f.needsReview || it.category == Categories.UNCATEGORIZED }
            .filter { t ->
                q.isEmpty() || t.name.contains(q, true) || t.raw.contains(q, true) || t.category.contains(q, true) ||
                    t.note.contains(q, true) || t.tags.contains(q, true) || Money.format(abs(t.amount)).contains(q)
            }
            .sortedWith(compareByDescending<Txn> { it.date }.thenByDescending { it.createdAt })
            .toList()
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) {
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(StatementImport.toCsv(data, list).toByteArray()) }
            ui.message("Exported ${list.size} transactions")
        }
    }
    Screen(ui, "Transactions", back = false, actions = {
        IconButton(onClick = { export.launch("ledgerline-transactions.csv") }) { Icon(Icons.Outlined.FileDownload, "Export to CSV") }
    }, fab = {
        ExtendedFloatingActionButton(onClick = { ui.go("addtxn") }, icon = { Icon(Icons.Outlined.Add, null) }, text = { Text("Add") },
            containerColor = L.colors.accent, contentColor = androidx.compose.ui.graphics.Color.White)
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            OutlinedTextField(f.query, { f.query = it; limit = 200 }, placeholder = { Text("Search name, category, amount, note") },
                leadingIcon = { Icon(Icons.Outlined.Search, null) }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(f.account != null, { pick = "account" }, label = { Text(f.account?.let { ledger.account(it)?.name } ?: "All accounts") })
                FilterChip(f.category != null, { pick = "category" }, label = { Text(f.category ?: "All categories") })
                FilterChip(f.month != null, { pick = "month" }, label = { Text(f.month?.let { Dates.monthLabel(it, true) } ?: "All dates") })
                FilterChip(f.needsReview, { f.needsReview = !f.needsReview }, label = { Text("Needs a category") })
                if (f.account != null || f.category != null || f.month != null || f.needsReview || f.query.isNotEmpty())
                    TextButton(onClick = { f.clear() }) { Text("Clear") }
            }
            val spend = list.sumOf { ledger.spendOf(it) }
            val inc = list.sumOf { ledger.incomeOf(it) }
            Muted("${list.size} transactions · ${Money.format(spend, false)} spent · ${Money.format(inc, false)} income", Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            if (list.isEmpty()) EmptyNote(if (data.txns.isEmpty()) "No transactions yet. Link an account or import a statement from More." else "Nothing matches these filters.")
            LazyColumn(Modifier.fillMaxSize()) {
                val shown = list.take(limit)
                var lastDate = ""
                shown.forEach { t ->
                    if (t.date != lastDate) {
                        val d = t.date
                        item(key = "h$d") {
                            Text(Dates.pretty(d), style = MaterialTheme.typography.labelLarge, color = L.colors.muted,
                                modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(start = 16.dp, top = 14.dp, bottom = 4.dp))
                        }
                        lastDate = d
                    }
                    item(key = t.id) { TxnRow(t, ledger.account(t.accountId), data.customCategories) { ui.go("txn/${t.id}") } }
                }
                if (list.size > limit) item { TextButton(onClick = { limit += 300 }, modifier = Modifier.fillMaxWidth()) { Text("Show more") } }
                item { Spacer(Modifier.size(90.dp)) }
            }
        }
    }
    when (pick) {
        "account" -> ChoiceDialog("Account", listOf(Triple("", "All accounts", null)) + data.accounts.map { Triple(it.id, it.name, it.institution) }, f.account ?: "",
            { f.account = it.ifEmpty { null }; pick = null }, { pick = null })
        "category" -> ChoiceDialog("Category", listOf(Triple("", "All categories", null)) + categoryOptions(Categories.tree(data.customCategories), parents = true), f.category ?: "",
            { f.category = it.ifEmpty { null }; pick = null }, { pick = null })
        "month" -> ChoiceDialog("Month", listOf(Triple("", "All dates", null)) + ledger.months().reversed().map { Triple(it, Dates.monthLabel(it, true), null) }, f.month ?: "",
            { f.month = it.ifEmpty { null }; pick = null }, { pick = null })
    }
}

private class SplitLine(amount: String, category: String) {
    var amount by mutableStateOf(amount)
    var category by mutableStateOf(category)
}

@Composable
fun TxnScreen(ui: AppUi, data: AppData, id: String) {
    val t = data.txns.firstOrNull { it.id == id }
    if (t == null) { Screen(ui, "Transaction") { EmptyNote("This transaction was deleted.") }; return }
    var name by rememberSaveable(id) { mutableStateOf(t.name) }
    var cat by rememberSaveable(id) { mutableStateOf(t.category) }
    var date by rememberSaveable(id) { mutableStateOf(t.date) }
    var amount by rememberSaveable(id) { mutableStateOf(moneyInput(t.amount)) }
    var note by rememberSaveable(id) { mutableStateOf(t.note) }
    var tags by rememberSaveable(id) { mutableStateOf(t.tags) }
    var hidden by rememberSaveable(id) { mutableStateOf(t.hidden) }
    var makeRule by rememberSaveable(id) { mutableStateOf(false) }
    var ruleKey by rememberSaveable(id) { mutableStateOf(RulesEngine.suggestKey(t.raw)) }
    var applyPast by rememberSaveable(id) { mutableStateOf(true) }
    var splitting by rememberSaveable(id) { mutableStateOf(false) }
    val splits = remember(id) { mutableStateListOf(SplitLine(moneyInput(abs(t.amount) / 2), t.category), SplitLine(moneyInput(abs(t.amount) - abs(t.amount) / 2), t.category)) }
    var picking by remember { mutableStateOf<Int?>(null) } // -1 = main category, n = split line
    var confirmDelete by remember { mutableStateOf(false) }
    val tree = Categories.tree(data.customCategories)
    val account = data.accounts.firstOrNull { it.id == t.accountId }
    val matching = if (makeRule && ruleKey.isNotBlank()) data.txns.count { it.id != t.id && it.raw.contains(ruleKey.trim(), true) } else 0

    Screen(ui, "Transaction", actions = {
        IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.Delete, "Delete") }
    }) { pad ->
        FormBody(pad) {
            Panel {
                Text(Money.format(t.amount, sign = true), style = MaterialTheme.typography.headlineMedium, color = if (t.amount > 0) L.colors.income else MaterialTheme.colorScheme.onSurface)
                Muted("${Dates.pretty(t.date)} · ${account?.name ?: "Unknown account"}${if (t.pending) " · Pending" else ""}")
                Muted("Bank description: ${t.raw}")
            }
            OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            if (!splitting) {
                PickerField("Category", cat) { picking = -1 }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(makeRule, { makeRule = it })
                    Text("Always use this category for similar transactions")
                }
                if (makeRule) {
                    OutlinedTextField(ruleKey, { ruleKey = it }, label = { Text("When the bank description contains") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(applyPast, { applyPast = it })
                        Text("Also update $matching past transaction${if (matching == 1) "" else "s"}")
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                DateField("Date", date, { date = it }, Modifier.weight(1f))
                MoneyField("Amount", amount, { amount = it }, Modifier.weight(1f), supporting = "Negative is spending")
            }
            OutlinedTextField(tags, { tags = it }, label = { Text("Tags") }, placeholder = { Text("tax, reimbursable") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(note, { note = it }, label = { Text("Note") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("Exclude from budgets and trends"); Muted("For reimbursed or one-off items") }
                Switch(hidden, { hidden = it })
            }
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("Split this transaction", fontWeight = FontWeight.Medium); Muted("Spread one payment across categories") }
                    Switch(splitting, { splitting = it })
                }
                if (splitting) {
                    val total = abs(t.amount)
                    val used = splits.sumOf { Money.parse(it.amount) ?: 0 }
                    splits.forEachIndexed { i, s ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                            MoneyField("Amount", s.amount, { s.amount = it }, Modifier.weight(0.9f))
                            PickerField("Category", s.category, Modifier.weight(1.1f)) { picking = i }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { splits.add(SplitLine(moneyInput((total - used).coerceAtLeast(0)), t.category)) }) { Text("Add a line") }
                        if (splits.size > 2) TextButton(onClick = { splits.removeAt(splits.lastIndex) }) { Text("Remove last") }
                    }
                    Muted(if (used == total) "Adds up to ${Money.format(total)}." else "${Money.format(total - used)} left to assign of ${Money.format(total)}.")
                }
            }
            Button(onClick = {
                val amt = Money.parse(amount) ?: t.amount
                if (splitting) {
                    val parts = splits.map { (Money.parse(it.amount) ?: 0L) to it.category }
                    if (parts.any { it.first <= 0 } || parts.sumOf { it.first } != abs(t.amount)) { ui.message("Split lines must add up to ${Money.format(abs(t.amount))}"); return@Button }
                    val sign = if (t.amount < 0) -1 else 1
                    ui.change("Transaction split") { d ->
                        val children = parts.map { (a, c) ->
                            t.copy(id = newId(), name = name, amount = a * sign, category = c, userCategory = true, splitFrom = t.id, externalId = null, note = note, tags = tags, hidden = hidden)
                        }
                        d.copy(txns = d.txns.filter { it.id != t.id } + children)
                    }
                    ui.back(); return@Button
                }
                ui.change("Transaction saved") { d ->
                    var rules = d.rules
                    var txns = d.txns.map {
                        if (it.id != t.id) it else it.copy(name = name.ifBlank { it.name }, category = cat, date = date, amount = amt, note = note, tags = tags, hidden = hidden,
                            userCategory = it.userCategory || cat != t.category, userName = it.userName || name != t.name)
                    }
                    if (makeRule && ruleKey.isNotBlank()) {
                        val minOrder = (rules.minOfOrNull { it.order } ?: 0).coerceAtMost(0) - 1
                        rules = listOf(Rule(newId(), ruleKey.trim(), cat, if (name != t.name) name else "", order = minOrder)) + rules
                        if (applyPast) txns = txns.map {
                            if (it.id != t.id && it.raw.contains(ruleKey.trim(), true) && it.splitFrom == null)
                                it.copy(category = cat, userCategory = false, name = if (name != t.name && !it.userName) name else it.name) else it
                        }
                    }
                    d.copy(txns = txns, rules = rules)
                }
                ui.back()
            }, modifier = Modifier.fillMaxWidth()) { Text("Save") }
        }
    }
    picking?.let { p ->
        ChoiceDialog("Category", categoryOptions(tree, parents = false), if (p == -1) cat else splits[p].category,
            { if (p == -1) cat = it else splits[p].category = it; picking = null }, { picking = null })
    }
    if (confirmDelete) ConfirmDialog("Delete this transaction?", "It will be removed from budgets and trends. A linked bank may send it again if it still shows on your statement.", "Delete",
        { ui.change("Transaction deleted") { d -> d.copy(txns = d.txns.filter { it.id != t.id }) }; ui.back() }, { confirmDelete = false })
}

@Composable
fun AddTxnScreen(ui: AppUi, data: AppData) {
    var name by rememberSaveable { mutableStateOf("") }
    var amount by rememberSaveable { mutableStateOf("") }
    var expense by rememberSaveable { mutableStateOf(true) }
    var date by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var cat by rememberSaveable { mutableStateOf(Categories.UNCATEGORIZED) }
    var acct by rememberSaveable { mutableStateOf(data.accounts.firstOrNull { it.type == app.ledgerline.core.AccountType.CASH }?.id ?: data.accounts.firstOrNull()?.id ?: "") }
    var note by rememberSaveable { mutableStateOf("") }
    var picking by remember { mutableStateOf<String?>(null) }
    Screen(ui, "Add a transaction") { pad ->
        FormBody(pad) {
            Muted("For cash and anything your bank doesn't show.")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(expense, { expense = true }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Spending") }
                SegmentedButton(!expense, { expense = false }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Income") }
            }
            OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            MoneyField("Amount", amount, { amount = it })
            DateField("Date", date, { date = it })
            PickerField("Category", cat) { picking = "cat" }
            PickerField("Account", data.accounts.firstOrNull { it.id == acct }?.name ?: "Cash (no account)") { picking = "acct" }
            OutlinedTextField(note, { note = it }, label = { Text("Note") }, modifier = Modifier.fillMaxWidth())
            Button(onClick = {
                val c = Money.parse(amount)
                if (name.isBlank() || c == null || c == 0L) { ui.message("Add a name and an amount"); return@Button }
                val signed = if (expense) -abs(c) else abs(c)
                ui.change("Transaction added") { d ->
                    var accounts = d.accounts
                    var accountId = acct
                    if (accountId.isEmpty()) {
                        val cash = app.ledgerline.core.Account(newId(), "Cash", "Wallet", app.ledgerline.core.AccountType.CASH, balance = 0)
                        accounts = accounts + cash; accountId = cash.id
                    }
                    // Manual and cash accounts track their own balance.
                    accounts = accounts.map { if (it.id == accountId && it.source == "manual") it.copy(balance = it.balance + signed) else it }
                    val t = Txn(newId(), accountId, date, name, name, signed, category = cat, note = note, userCategory = cat != Categories.UNCATEGORIZED,
                        userName = true, source = "manual", createdAt = System.currentTimeMillis())
                    d.copy(accounts = accounts, txns = d.txns + t)
                }
                ui.back()
            }, modifier = Modifier.fillMaxWidth()) { Text("Add") }
        }
    }
    when (picking) {
        "cat" -> ChoiceDialog("Category", categoryOptions(Categories.tree(data.customCategories), parents = false), cat, { cat = it; picking = null }, { picking = null })
        "acct" -> ChoiceDialog("Account", listOf(Triple("", "Cash (no account)", null)) + data.accounts.map { Triple(it.id, it.name, it.institution) }, acct, { acct = it; picking = null }, { picking = null })
    }
}

