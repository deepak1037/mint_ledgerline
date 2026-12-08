package app.ledgerline.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.CreditScore
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.ledgerline.core.Account
import app.ledgerline.core.AccountType
import app.ledgerline.core.AlertLevel
import app.ledgerline.core.Alerts
import app.ledgerline.core.AppData
import app.ledgerline.core.Backup
import app.ledgerline.core.Categories
import app.ledgerline.core.CustomCategory
import app.ledgerline.core.Ledger
import app.ledgerline.core.Money
import app.ledgerline.core.Rule
import app.ledgerline.core.RulesEngine
import app.ledgerline.core.StatementImport
import app.ledgerline.core.newId
import app.ledgerline.ui.AppUi
import app.ledgerline.ui.ChoiceDialog
import app.ledgerline.ui.ConfirmDialog
import app.ledgerline.ui.Divider
import app.ledgerline.ui.EmptyNote
import app.ledgerline.ui.L
import app.ledgerline.ui.MoneyField
import app.ledgerline.ui.Muted
import app.ledgerline.ui.Panel
import app.ledgerline.ui.PanelHeader
import app.ledgerline.ui.PickerField
import app.ledgerline.ui.SettingRow
import app.ledgerline.ui.categoryOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

@Composable
fun MoreScreen(ui: AppUi, data: AppData, ledger: Ledger) {
    val items = listOf(
        Triple(Icons.Outlined.AccountBalance, "Accounts", "accounts") to "${data.accounts.size} accounts · link a bank or add one by hand",
        Triple(Icons.Outlined.CalendarMonth, "Bills and subscriptions", "bills") to "Due dates, reminders and recurring charges",
        Triple(Icons.Outlined.Flag, "Goals", "goals") to "Save up or pay down debt",
        Triple(Icons.Outlined.TrendingUp, "Net worth", "networth") to Money.format(ledger.netWorth().net, false),
        Triple(Icons.Outlined.CreditScore, "Credit score", "credit") to (data.scores.maxByOrNull { it.date }?.let { "${it.score} on ${it.date}" } ?: "Track your score"),
        Triple(Icons.Outlined.AutoFixHigh, "Rules", "rules") to "How transactions get categorized and renamed",
        Triple(Icons.Outlined.Category, "Categories", "categories") to "Add your own categories",
        Triple(Icons.Outlined.UploadFile, "Import a statement", "import") to "CSV, OFX or QFX from your bank",
        Triple(Icons.Outlined.Notifications, "Alerts", "alerts") to "${Alerts.compute(data, LocalDate.now()).size} active",
        Triple(Icons.Outlined.Settings, "Settings and backup", "settings") to "App lock, alerts, bank server, encrypted backup",
    )
    Screen(ui, "More", back = false) { pad ->
        ScrollBody(pad) {
            Panel {
                items.forEachIndexed { i, (t, sub) ->
                    MoreRow(t.first, t.second, sub) { ui.go(t.third) }
                    if (i < items.lastIndex) Divider()
                }
            }
        }
    }
}

@Composable
private fun MoreRow(icon: ImageVector, title: String, sub: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 60.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(L.colors.soft), contentAlignment = Alignment.Center) { Icon(icon, null, tint = L.colors.accent) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) { Text(title, fontWeight = FontWeight.Medium); Muted(sub, maxLines = 1) }
        Text("›", color = L.colors.muted, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
fun AlertsScreen(ui: AppUi, data: AppData) {
    val alerts = Alerts.compute(data, LocalDate.now())
    Screen(ui, "Alerts", actions = {
        if (alerts.isNotEmpty()) TextButton(onClick = { ui.change("Cleared ${alerts.size} alerts") { d -> d.copy(dismissedAlerts = d.dismissedAlerts + alerts.map { it.id }) } }) { Text("Clear all") }
    }) { pad ->
        ScrollBody(pad) {
            if (alerts.isEmpty()) EmptyNote("You're all caught up.")
            alerts.forEach { a ->
                val c = when (a.level) { AlertLevel.BAD -> L.colors.over; AlertLevel.WARN -> L.colors.warn; AlertLevel.GOOD -> L.colors.ok; else -> L.colors.muted }
                Panel {
                    Row(verticalAlignment = Alignment.Top) {
                        Box(Modifier.padding(top = 6.dp).size(10.dp).clip(RoundedCornerShape(50)).background(c))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f).clickable { ui.openTarget(a.target) }) {
                            Text(a.title, style = MaterialTheme.typography.titleMedium)
                            Muted(a.body)
                        }
                        TextButton(onClick = { ui.repo.update { d -> d.copy(dismissedAlerts = d.dismissedAlerts + a.id) } }) { Text("Dismiss") }
                    }
                }
            }
        }
    }
}

@Composable
fun RulesScreen(ui: AppUi, data: AppData) {
    var showBuiltIn by rememberSaveable { mutableStateOf(false) }
    val mine = data.rules.filter { !it.builtIn }.sortedBy { it.order }
    val builtIn = data.rules.filter { it.builtIn }.sortedBy { it.contains }
    Screen(ui, "Rules", fab = {
        ExtendedFloatingActionButton(onClick = { ui.go("rule/new") }, icon = { Icon(Icons.Outlined.Add, null) }, text = { Text("Rule") },
            containerColor = L.colors.accent, contentColor = Color.White)
    }) { pad ->
        ScrollBody(pad) {
            Muted("Rules run on every new transaction. Your rules win over the built-in ones. A category you pick by hand on a transaction is never changed.")
            OutlinedButton(onClick = {
                ui.change("Rules applied to all transactions") { d -> d.copy(txns = RulesEngine.applyAll(d.txns, d.rules)) }
            }, modifier = Modifier.fillMaxWidth()) { Text("Re-run rules on past transactions") }
            Panel {
                PanelHeader("Your rules")
                if (mine.isEmpty()) Muted("None yet. Change a transaction's category and tick \"Always use this category\" to make one.")
                mine.forEach { RuleRow(ui, it) }
            }
            Panel {
                PanelHeader("Built-in rules (${builtIn.size})", if (showBuiltIn) "Hide" else "Show") { showBuiltIn = !showBuiltIn }
                if (showBuiltIn) builtIn.forEach { RuleRow(ui, it) } else Muted("Common merchants, from Amazon to Xfinity. You can edit or delete any of them.")
            }
        }
    }
}

@Composable
private fun RuleRow(ui: AppUi, r: Rule) {
    Column(Modifier.fillMaxWidth().clickable { ui.go("rule/${r.id}") }.heightIn(min = 52.dp).padding(vertical = 8.dp)) {
        Text("Contains \"${r.contains}\"", fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Muted("→ ${r.category}" + (if (r.rename.isNotBlank()) ", named ${r.rename}" else "") +
            (r.minAmount?.let { ", at least ${Money.format(it)}" } ?: "") + (r.maxAmount?.let { ", at most ${Money.format(it)}" } ?: ""))
    }
}

@Composable
fun RuleScreen(ui: AppUi, data: AppData, id: String) {
    val isNew = id == "new"
    val r = data.rules.firstOrNull { it.id == id }
    var contains by rememberSaveable { mutableStateOf(r?.contains ?: "") }
    var cat by rememberSaveable { mutableStateOf(r?.category ?: ui.presetCategory ?: "") }
    var rename by rememberSaveable { mutableStateOf(r?.rename ?: "") }
    var min by rememberSaveable { mutableStateOf(r?.minAmount?.let { moneyInput(it) } ?: "") }
    var max by rememberSaveable { mutableStateOf(r?.maxAmount?.let { moneyInput(it) } ?: "") }
    var pick by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val matches = if (contains.isBlank()) emptyList() else data.txns.filter { it.raw.contains(contains.trim(), true) }
    Screen(ui, if (isNew) "New rule" else "Edit rule", actions = { if (!isNew) IconButton(onClick = { confirm = true }) { Icon(Icons.Outlined.Delete, "Delete rule") } }) { pad ->
        FormBody(pad) {
            OutlinedTextField(contains, { contains = it }, label = { Text("When the bank description contains") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                supportingText = { Text(if (contains.isBlank()) "Not case sensitive" else "${matches.size} past transactions match") })
            PickerField("Set the category to", cat.ifEmpty { "Choose a category" }) { pick = true }
            OutlinedTextField(rename, { rename = it }, label = { Text("Rename to (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MoneyField("Min amount", min, { min = it }, Modifier.weight(1f))
                MoneyField("Max amount", max, { max = it }, Modifier.weight(1f))
            }
            if (matches.isNotEmpty()) Muted("For example: " + matches.take(3).joinToString(", ") { it.raw })
            Button(onClick = {
                if (contains.isBlank() || cat.isEmpty()) { ui.message("Add the text to match and a category"); return@Button }
                val order = if (r?.builtIn == true) r!!.order else (data.rules.minOfOrNull { it.order } ?: 0).coerceAtMost(0) - 1
                val rule = Rule(r?.id ?: newId(), contains.trim(), cat, rename.trim(), Money.parse(min)?.let { kotlin.math.abs(it) }, Money.parse(max)?.let { kotlin.math.abs(it) },
                    r?.builtIn ?: false, if (isNew) order else r!!.order)
                ui.change(if (isNew) "Rule added and applied" else "Rule saved and applied") { d ->
                    val rules = if (isNew) listOf(rule) + d.rules else d.rules.map { if (it.id == id) rule else it }
                    d.copy(rules = rules, txns = RulesEngine.applyAll(d.txns, rules))
                }
                ui.presetCategory = null
                ui.back()
            }, modifier = Modifier.fillMaxWidth()) { Text("Save and apply") }
        }
    }
    if (pick) ChoiceDialog("Category", categoryOptions(Categories.tree(data.customCategories), parents = false), cat, { cat = it; pick = false }, { pick = false })
    if (confirm) ConfirmDialog("Delete this rule?", "Transactions it already categorized keep their category.", "Delete",
        { ui.change("Rule deleted") { d -> d.copy(rules = d.rules.filter { it.id != id }) }; ui.back() }, { confirm = false })
}

@Composable
fun CategoriesScreen(ui: AppUi, data: AppData) {
    var parent by rememberSaveable { mutableStateOf("Personal") }
    var name by rememberSaveable { mutableStateOf("") }
    var pick by remember { mutableStateOf(false) }
    Screen(ui, "Categories") { pad ->
        ScrollBody(pad) {
            Panel {
                PanelHeader("Add a category")
                PickerField("Inside", parent) { pick = true }
                Spacer(Modifier.size(8.dp))
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.size(8.dp))
                Button(onClick = {
                    val n = name.trim()
                    val exists = Categories.tree(data.customCategories).any { (p, subs) -> p.equals(n, true) || subs.any { it.equals(n, true) } }
                    if (n.isEmpty() || exists) { ui.message(if (exists) "$n already exists" else "Add a name"); return@Button }
                    ui.change("Added $n") { d -> d.copy(customCategories = d.customCategories + CustomCategory(n, parent)) }
                    name = ""
                }) { Text("Add") }
            }
            Categories.tree(data.customCategories).forEach { (p, subs) ->
                Panel {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        app.ledgerline.ui.Dot(app.ledgerline.ui.catColor(p)); Spacer(Modifier.width(8.dp))
                        Text(p, style = MaterialTheme.typography.titleMedium)
                    }
                    subs.forEach { s ->
                        val custom = data.customCategories.any { it.name == s }
                        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(s, Modifier.weight(1f).padding(start = 18.dp))
                            if (custom) TextButton(onClick = {
                                ui.change("Removed $s") { d ->
                                    d.copy(customCategories = d.customCategories.filter { it.name != s },
                                        txns = d.txns.map { if (it.category == s) it.copy(category = p, userCategory = true) else it },
                                        budgets = d.budgets.filter { it.category != s })
                                }
                            }) { Text("Remove") }
                        }
                    }
                }
            }
        }
    }
    if (pick) ChoiceDialog("Parent", Categories.defaults.keys.filter { it != Categories.UNCATEGORIZED }.map { Triple(it, it, null) }, parent, { parent = it; pick = false }, { pick = false })
}

@Composable
fun ImportScreen(ui: AppUi, data: AppData) {
    val ctx = LocalContext.current
    var parsed by remember { mutableStateOf<StatementImport.Parsed?>(null) }
    var mapping by remember { mutableStateOf(StatementImport.Mapping()) }
    var fileName by remember { mutableStateOf("") }
    var acct by rememberSaveable { mutableStateOf(data.accounts.firstOrNull()?.id ?: "") }
    var newName by rememberSaveable { mutableStateOf("") }
    var pick by remember { mutableStateOf<String?>(null) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
        if (text.isNullOrBlank()) { ui.message("Couldn't read that file"); return@rememberLauncherForActivityResult }
        val p = StatementImport.parse(text)
        if (!p.isOfx && p.rows.isEmpty() || p.isOfx && p.ofx.isEmpty()) { ui.message("No transactions found in that file"); return@rememberLauncherForActivityResult }
        parsed = p; mapping = p.mapping; fileName = uri.lastPathSegment?.substringAfterLast('/') ?: "statement"
    }
    Screen(ui, "Import a statement") { pad ->
        FormBody(pad) {
            val p = parsed
            if (p == null) {
                Muted("Download a CSV, OFX or QFX file from your bank's website (look for \"Download transactions\" or \"Export\"), then pick it here. Duplicates are skipped, so importing the same months twice is safe.")
                Button(onClick = { open.launch(arrayOf("text/*", "application/*", "*/*")) }, modifier = Modifier.fillMaxWidth()) { Text("Choose a file") }
                return@FormBody
            }
            Text(fileName, style = MaterialTheme.typography.titleMedium)
            PickerField("Import into", if (acct.isEmpty()) "A new account" else data.accounts.firstOrNull { it.id == acct }?.name ?: "A new account") { pick = "acct" }
            if (acct.isEmpty()) OutlinedTextField(newName, { newName = it }, label = { Text("New account name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            val header = p.rows.firstOrNull().orEmpty()
            fun colName(i: Int) = if (i < 0) "Not in this file" else if (mapping.hasHeader) header.getOrNull(i) ?: "Column ${i + 1}" else "Column ${i + 1}"
            if (!p.isOfx) Panel {
                PanelHeader("Columns")
                PickerField("Date", colName(mapping.date)) { pick = "date" }
                Spacer(Modifier.size(8.dp))
                PickerField("Description", colName(mapping.description)) { pick = "description" }
                Spacer(Modifier.size(8.dp))
                PickerField("Amount", colName(mapping.amount)) { pick = "amount" }
                if (mapping.amount < 0) {
                    Spacer(Modifier.size(8.dp)); PickerField("Money out (debit)", colName(mapping.debit)) { pick = "debit" }
                    Spacer(Modifier.size(8.dp)); PickerField("Money in (credit)", colName(mapping.credit)) { pick = "credit" }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    Column(Modifier.weight(1f)) { Text("Spending shows as positive numbers"); Muted("Common in credit card files") }
                    Switch(mapping.flip, { mapping = mapping.copy(flip = it) })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("First row is a header", Modifier.weight(1f)); Switch(mapping.hasHeader, { mapping = mapping.copy(hasHeader = it) })
                }
            }
            val preview = remember(p, mapping, acct) {
                if (!p.isOfx && !mapping.valid) null else StatementImport.build(p, mapping, acct.ifEmpty { "new" }, data.txns, data.rules, 0)
            }
            if (preview == null) Muted("Pick the date, description and amount columns.") else Panel {
                PanelHeader("${preview.txns.size} to import")
                if (preview.skippedDuplicates > 0) Muted("${preview.skippedDuplicates} already in Ledgerline will be skipped.")
                if (preview.badRows > 0) Muted("${preview.badRows} rows couldn't be read and will be skipped.")
                preview.txns.take(6).forEach { t ->
                    Row(Modifier.padding(vertical = 6.dp)) {
                        Column(Modifier.weight(1f)) { Text(t.name, maxLines = 1, overflow = TextOverflow.Ellipsis); Muted("${t.date} · ${t.category}") }
                        Text(Money.format(t.amount), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Button(enabled = preview != null && preview.txns.isNotEmpty(), onClick = {
                val now = System.currentTimeMillis()
                ui.change("Imported ${preview!!.txns.size} transactions") { d ->
                    var accounts = d.accounts
                    var id = acct
                    if (id.isEmpty()) {
                        val a = Account(newId(), newName.ifBlank { fileName.substringBeforeLast('.') }, "Imported", AccountType.CHECKING, balance = 0, lastSynced = now)
                        accounts = accounts + a; id = a.id
                    }
                    val res = StatementImport.build(p, mapping, id, d.txns, d.rules, now)
                    // Manual accounts move with what's imported; linked ones get their balance from the bank.
                    accounts = accounts.map { if (it.id == id && it.source == "manual") it.copy(balance = it.balance + res.txns.sumOf { t -> t.amount }) else it }
                    d.copy(accounts = accounts, txns = d.txns + res.txns)
                }
                ui.openTransactions(account = acct.ifEmpty { null })
            }, modifier = Modifier.fillMaxWidth()) { Text("Import") }
            TextButton(onClick = { parsed = null }) { Text("Choose a different file") }
        }
    }
    val cols = parsed?.rows?.firstOrNull()?.indices?.map { i -> Triple("$i", if (mapping.hasHeader) parsed!!.rows.first()[i].ifBlank { "Column ${i + 1}" } else "Column ${i + 1}: ${parsed!!.rows.first()[i]}", null) }.orEmpty()
    val none = listOf(Triple("-1", "Not in this file", null))
    when (pick) {
        "acct" -> ChoiceDialog("Account", listOf(Triple("", "A new account", null)) + data.accounts.map { Triple(it.id, it.name, it.institution) }, acct, { acct = it; pick = null }, { pick = null })
        "date" -> ChoiceDialog("Date column", cols, "${mapping.date}", { mapping = mapping.copy(date = it.toInt()); pick = null }, { pick = null })
        "description" -> ChoiceDialog("Description column", cols, "${mapping.description}", { mapping = mapping.copy(description = it.toInt()); pick = null }, { pick = null })
        "amount" -> ChoiceDialog("Amount column", none + cols, "${mapping.amount}", { mapping = mapping.copy(amount = it.toInt()); pick = null }, { pick = null })
        "debit" -> ChoiceDialog("Money out column", none + cols, "${mapping.debit}", { mapping = mapping.copy(debit = it.toInt()); pick = null }, { pick = null })
        "credit" -> ChoiceDialog("Money in column", none + cols, "${mapping.credit}", { mapping = mapping.copy(credit = it.toInt()); pick = null }, { pick = null })
    }
}

@Composable
fun SettingsScreen(ui: AppUi, data: AppData) {
    val ctx = LocalContext.current
    val p = data.prefs
    var server by rememberSaveable { mutableStateOf(p.serverUrl) }
    var key by rememberSaveable { mutableStateOf(p.serverKey) }
    var big by rememberSaveable { mutableStateOf(moneyInput(p.largeTxn)) }
    var low by rememberSaveable { mutableStateOf(moneyInput(p.lowBalance)) }
    var warn by rememberSaveable { mutableStateOf(p.budgetWarnPercent.toString()) }
    var askPassword by remember { mutableStateOf<String?>(null) } // "backup" or "restore"
    var pendingRestore by remember { mutableStateOf<ByteArray?>(null) }
    var confirm by remember { mutableStateOf<String?>(null) }
    fun setPrefs(f: (app.ledgerline.core.Prefs) -> app.ledgerline.core.Prefs) = ui.repo.update { d -> d.copy(prefs = f(d.prefs)) }
    var backupPassword by remember { mutableStateOf("") }

    val saveBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val pw = backupPassword
        ui.launch {
            try {
                val bytes = withContext(Dispatchers.Default) { Backup.encrypt(ui.repo.data.value, pw) }
                withContext(Dispatchers.IO) { ctx.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } }
                ui.message("Backup saved")
            } catch (e: Exception) { ui.message("Backup failed: ${e.message}") }
        }
    }
    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        pendingRestore = runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
        if (pendingRestore == null) ui.message("Couldn't read that file") else askPassword = "restore"
    }

    Screen(ui, "Settings") { pad ->
        ScrollBody(pad) {
            Panel {
                PanelHeader("Security")
                SettingRow("App lock", "Ask for fingerprint, face or screen lock when opening Ledgerline", trailing = {
                    Switch(p.appLock, { v -> setPrefs { it.copy(appLock = v) } })
                })
                Muted("Your data is stored only on this phone, in an encrypted database. It is never put in Android's cloud backup.", Modifier.padding(horizontal = 16.dp))
            }
            Panel {
                PanelHeader("Alerts")
                SettingRow("Bill reminders", trailing = { Switch(p.billReminders, { v -> setPrefs { it.copy(billReminders = v) } }) })
                SettingRow("Budget alerts", trailing = { Switch(p.budgetAlerts, { v -> setPrefs { it.copy(budgetAlerts = v) } }) })
                SettingRow("Unusual spending", trailing = { Switch(p.unusualSpending, { v -> setPrefs { it.copy(unusualSpending = v) } }) })
                Spacer(Modifier.size(8.dp))
                OutlinedTextField(warn, { s -> warn = s.filter { it.isDigit() }.take(3) }, label = { Text("Warn when a budget is this % used") }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.size(8.dp))
                MoneyField("Large purchase alert above", big, { big = it })
                Spacer(Modifier.size(8.dp))
                MoneyField("Low balance alert below", low, { low = it })
                TextButton(onClick = {
                    setPrefs { it.copy(budgetWarnPercent = warn.toIntOrNull()?.coerceIn(10, 100) ?: it.budgetWarnPercent,
                        largeTxn = Money.parse(big) ?: it.largeTxn, lowBalance = Money.parse(low) ?: it.lowBalance) }
                    ui.message("Alert settings saved")
                }) { Text("Save alert settings") }
            }
            Panel {
                PanelHeader("Bank linking server")
                Muted("Real bank links go through Plaid and a small server you run, which keeps Plaid's keys and your bank tokens off the phone. See SETUP.md in the project.")
                Spacer(Modifier.size(8.dp))
                OutlinedTextField(server, { server = it.trim() }, label = { Text("Server address") }, placeholder = { Text("https://ledgerline.example.com") }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.size(8.dp))
                OutlinedTextField(key, { key = it.trim() }, label = { Text("App key") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                TextButton(onClick = {
                    if (server.isNotEmpty() && !server.startsWith("https://")) ui.message("Use an https:// address so your data is encrypted on the way")
                    setPrefs { it.copy(serverUrl = server, serverKey = key) }
                    ui.message("Server saved")
                }) { Text("Save server") }
            }
            Panel {
                PanelHeader("Backup")
                Muted("Saves everything into one file locked with a password you choose. Save it to Google Drive from the file picker to keep a copy off the phone. Without the password the file can't be opened, so keep it somewhere safe.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState())) {
                    Button(onClick = { askPassword = "backup" }) { Text("Back up now") }
                    OutlinedButton(onClick = { openBackup.launch(arrayOf("*/*")) }) { Text("Restore") }
                }
            }
            Panel {
                PanelHeader("Your data")
                SettingRow("Remove sample data", "Deletes the demo accounts, transactions, budgets, bills and goals", onClick = { confirm = "samples" })
                SettingRow("Erase everything", "Starts Ledgerline fresh. This can't be undone without a backup", onClick = { confirm = "erase" })
            }
            Muted("Ledgerline 0.1.0", Modifier.padding(start = 4.dp))
        }
    }

    askPassword?.let { mode ->
        var pw by remember { mutableStateOf("") }
        var pw2 by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { askPassword = null }, title = { Text(if (mode == "backup") "Choose a backup password" else "Backup password") }, text = {
            Column {
                OutlinedTextField(pw, { pw = it }, label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                if (mode == "backup") {
                    Spacer(Modifier.size(8.dp))
                    OutlinedTextField(pw2, { pw2 = it }, label = { Text("Type it again") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                    Muted("At least 8 characters.")
                }
            }
        }, confirmButton = { TextButton(onClick = {
            if (mode == "backup") {
                if (pw.length < 8 || pw != pw2) { ui.message(if (pw != pw2) "The passwords don't match" else "Use at least 8 characters"); return@TextButton }
                backupPassword = pw; askPassword = null
                saveBackup.launch("ledgerline-backup-${LocalDate.now()}.ldgr")
            } else {
                val bytes = pendingRestore ?: return@TextButton
                askPassword = null
                ui.launch {
                    try {
                        val restored = withContext(Dispatchers.Default) { Backup.decrypt(bytes, pw) }
                        ui.repo.replaceAll(restored)
                        ui.message("Restored ${restored.txns.size} transactions")
                    } catch (e: Exception) { ui.message(e.message ?: "Couldn't restore that backup") }
                }
            }
        }) { Text(if (mode == "backup") "Continue" else "Restore") } }, dismissButton = { TextButton(onClick = { askPassword = null }) { Text("Cancel") } })
    }
    when (confirm) {
        "samples" -> ConfirmDialog("Remove sample data?", "Your own accounts, imports and settings stay.", "Remove", {
            ui.change("Sample data removed") { d ->
                val demoAccts = d.accounts.filter { it.id.startsWith("demo-") || it.id.startsWith("sbx-") }.map { it.id }.toSet()
                d.copy(accounts = d.accounts.filter { it.id !in demoAccts }, txns = d.txns.filter { it.accountId !in demoAccts },
                    budgets = d.budgets.filter { !it.id.startsWith("demo-") }, bills = d.bills.filter { !it.id.startsWith("demo-") },
                    goals = d.goals.filter { !it.id.startsWith("demo-") }, scores = d.scores.filter { !it.id.startsWith("demo-") },
                    rules = d.rules.filter { !it.id.startsWith("demo-") }, netWorth = emptyList(), dismissedAlerts = emptyList())
            }
        }, { confirm = null })
        "erase" -> ConfirmDialog("Erase everything?", "All accounts, transactions, budgets, bills, goals and settings are deleted from this phone.", "Erase", {
            ui.launch { ui.repo.replaceAll(AppData(rules = RulesEngine.builtIns())); ui.message("Ledgerline is empty now") }
        }, { confirm = null })
    }
}

@Suppress("unused") private val unusedLedger: Ledger? = null
