package app.ledgerline.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.ledgerline.core.Account
import app.ledgerline.core.AccountType
import app.ledgerline.core.AppData
import app.ledgerline.core.BankSync
import app.ledgerline.core.Demo
import app.ledgerline.core.Ledger
import app.ledgerline.core.Money
import app.ledgerline.core.PlaidServer
import app.ledgerline.core.newId
import app.ledgerline.ui.AppUi
import app.ledgerline.ui.ChoiceDialog
import app.ledgerline.ui.ConfirmDialog
import app.ledgerline.ui.Divider
import app.ledgerline.ui.EmptyNote
import app.ledgerline.ui.L
import app.ledgerline.ui.Meter
import app.ledgerline.ui.MoneyField
import app.ledgerline.ui.Muted
import app.ledgerline.ui.Panel
import app.ledgerline.ui.PanelHeader
import app.ledgerline.ui.PickerField
import com.plaid.link.OpenPlaidLink
import com.plaid.link.Plaid
import com.plaid.link.configuration.LinkTokenConfiguration
import com.plaid.link.result.LinkExit
import com.plaid.link.result.LinkSuccess
import kotlinx.coroutines.delay
import java.time.LocalDate
import kotlin.math.abs

@Composable
fun AccountsScreen(ui: AppUi, data: AppData, ledger: Ledger) {
    Screen(ui, "Accounts", actions = {
        IconButton(onClick = { ui.sync() }) { if (ui.syncing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Icon(Icons.Outlined.Sync, "Refresh") }
        IconButton(onClick = { ui.go("link") }) { Icon(Icons.Outlined.Add, "Add account") }
    }) { pad ->
        ScrollBody(pad) {
            val nw = ledger.netWorth()
            Panel {
                Muted("Net worth")
                Text(Money.format(nw.net, false), style = MaterialTheme.typography.headlineMedium)
                Muted("${Money.format(nw.assets, false)} assets − ${Money.format(nw.debts, false)} debts")
            }
            if (data.accounts.isEmpty()) EmptyNote("No accounts yet. Add one to get started.")
            AccountType.groups.forEach { g ->
                val accts = data.accounts.filter { it.type.group == g }
                if (accts.isEmpty()) return@forEach
                Panel {
                    Row { Text(g, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f)); Text(Money.format(ledger.groupTotal(g)), fontWeight = FontWeight.SemiBold) }
                    Spacer(Modifier.size(4.dp))
                    accts.forEach { a ->
                        Row(Modifier.fillMaxWidth().clickable { ui.go("account/${a.id}") }.heightIn(min = 60.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(a.name + if (a.mask.isNotBlank()) " ••${a.mask}" else "", fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Muted(a.institution + when (a.source) {
                                    "plaid" -> " · Linked · ${ago(a.lastSynced)}"; "demo" -> " · Sample · ${ago(a.lastSynced)}"; else -> " · Manual"
                                } + if (a.hidden) " · Hidden" else "")
                                a.creditLimit?.takeIf { it > 0 && a.type == AccountType.CREDIT }?.let { lim ->
                                    val used = abs(minOf(0, a.balance)).toFloat() / lim
                                    Spacer(Modifier.size(4.dp)); Meter(used, if (used > 0.3f) L.colors.warn else L.colors.ok, height = 6)
                                    Muted("${(used * 100).toInt()}% of ${Money.format(lim, false)} limit")
                                }
                            }
                            Text(Money.format(a.balance), fontWeight = FontWeight.SemiBold, color = if (a.balance < 0) L.colors.over else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AccountScreen(ui: AppUi, data: AppData, id: String) {
    val a = data.accounts.firstOrNull { it.id == id }
    if (a == null) { Screen(ui, "Account") { EmptyNote("This account was removed.") }; return }
    var name by rememberSaveable(id) { mutableStateOf(a.name) }
    var type by rememberSaveable(id) { mutableStateOf(a.type) }
    var balance by rememberSaveable(id) { mutableStateOf(moneyInput(abs(a.balance))) }
    var limit by rememberSaveable(id) { mutableStateOf(a.creditLimit?.let { moneyInput(it) } ?: "") }
    var hidden by rememberSaveable(id) { mutableStateOf(a.hidden) }
    var pickType by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val count = data.txns.count { it.accountId == id }
    Screen(ui, a.name, actions = { IconButton(onClick = { confirm = true }) { Icon(Icons.Outlined.Delete, "Remove account") } }) { pad ->
        FormBody(pad) {
            Panel {
                Text(Money.format(a.balance), style = MaterialTheme.typography.headlineMedium)
                Muted("${a.institution}${if (a.mask.isNotBlank()) " ••${a.mask}" else ""} · ${a.type.label}")
                Muted(when (a.source) { "plaid" -> "Linked through Plaid. Updated ${ago(a.lastSynced)}."; "demo" -> "Sample account. Updated ${ago(a.lastSynced)}."; else -> "Manual account. You keep the balance up to date." })
                TextButton(onClick = { ui.openTransactions(account = id) }) { Text("See $count transactions") }
            }
            OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            PickerField("Type", type.label) { pickType = true }
            if (a.source == "manual") MoneyField(if (type.isDebt) "Amount owed" else "Balance", balance, { balance = it })
            if (type == AccountType.CREDIT) MoneyField("Credit limit", limit, { limit = it }, supporting = "Used for the card-use alert")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("Hide this account"); Muted("Leaves it out of net worth, budgets and trends") }
                Switch(hidden, { hidden = it })
            }
            Button(onClick = {
                val bal = Money.parse(balance)?.let { if (type.isDebt) -abs(it) else it }
                ui.change("Account saved") { d ->
                    d.copy(accounts = d.accounts.map {
                        if (it.id != id) it else it.copy(name = name.ifBlank { it.name }, type = type, hidden = hidden,
                            balance = if (it.source == "manual" && bal != null) bal else if (it.type.isDebt != type.isDebt) -it.balance else it.balance,
                            creditLimit = Money.parse(limit) ?: it.creditLimit)
                    })
                }
                ui.back()
            }, modifier = Modifier.fillMaxWidth()) { Text("Save") }
        }
    }
    if (pickType) ChoiceDialog("Account type", AccountType.entries.map { Triple(it.name, it.label, it.group) }, type.name,
        { type = AccountType.valueOf(it); pickType = false }, { pickType = false })
    if (confirm) ConfirmDialog("Remove ${a.name}?", "This deletes the account and its $count transactions from this phone." +
        if (a.plaidItemId != null) " Other accounts from the same bank login stay linked." else "", "Remove", {
        val item = a.plaidItemId
        ui.change("Account removed") { d ->
            d.copy(accounts = d.accounts.filter { it.id != id }, txns = d.txns.filter { it.accountId != id },
                goals = d.goals.map { if (it.accountId == id) it.copy(accountId = null) else it },
                bills = d.bills.map { if (it.accountId == id) it.copy(accountId = null) else it })
        }
        // When the last account of a bank login goes, tell the server to forget its access token too.
        if (item != null && data.accounts.count { it.plaidItemId == item } == 1) ui.launch { runCatching { PlaidServer(data.prefs).remove(item) } }
        ui.back()
    }, { confirm = false })
}

/** Adding accounts: real banks through Plaid, the offline sandbox bank, or a manual account. */
@Composable
fun LinkScreen(ui: AppUi, data: AppData) {
    var mode by rememberSaveable { mutableStateOf("choose") }
    val ctx = LocalContext.current
    var busy by remember { mutableStateOf(false) }
    val plaid = rememberLauncherForActivityResult(OpenPlaidLink()) { result ->
        when (result) {
            is LinkSuccess -> {
                busy = true
                ui.launch {
                    try {
                        val server = PlaidServer(ui.repo.data.value.prefs)
                        val (item, _) = server.exchange(result.publicToken)
                        val r = server.sync(item)
                        var added = 0
                        ui.repo.updateNow { d -> val (nd, n) = BankSync.merge(d, item, r, System.currentTimeMillis()); added = n; nd }
                        ui.message("Linked ${r.institution}: ${r.accounts.size} accounts, $added transactions")
                        ui.back()
                    } catch (e: Exception) {
                        ui.message(e.message ?: "Linking failed")
                    } finally { busy = false }
                }
            }
            is LinkExit -> result.error?.let { ui.message(it.displayMessage ?: it.errorMessage) }
            else -> {}
        }
    }
    Screen(ui, "Add an account") { pad ->
        FormBody(pad) {
            when (mode) {
                "choose" -> {
                    Panel {
                        PanelHeader("Link a bank or card")
                        Muted("Connects through Plaid, which works with most US banks, cards, loans and brokerages. Your bank login goes to Plaid, never to this app.")
                        Spacer(Modifier.size(10.dp))
                        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        Button(enabled = !busy, onClick = {
                            val server = PlaidServer(data.prefs)
                            if (!server.configured) { mode = "server"; return@Button }
                            busy = true
                            ui.launch {
                                try {
                                    val token = server.linkToken()
                                    val session = Plaid.createPlaidLinkSession(ctx.applicationContext as android.app.Application, LinkTokenConfiguration.Builder().token(token).build())
                                    plaid.launch(session)
                                } catch (e: Exception) { ui.message(e.message ?: "Couldn't reach your server") } finally { busy = false }
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("Link with Plaid") }
                        if (!PlaidServer(data.prefs).configured) Muted("Needs your Ledgerline server. Set it up once, then add its address in Settings.", Modifier.padding(top = 6.dp))
                    }
                    Panel {
                        PanelHeader("Try the sandbox bank")
                        Muted("A pretend bank with 60 days of made-up transactions. Good for seeing how linking feels. Remove it anytime.")
                        Spacer(Modifier.size(10.dp))
                        OutlinedButton(onClick = { mode = "sandbox" }, modifier = Modifier.fillMaxWidth()) { Text("Open the sandbox bank") }
                    }
                    Panel {
                        PanelHeader("Add a manual account")
                        Muted("For cash, a house, a car, a private loan, or any account you'd rather update yourself.")
                        Spacer(Modifier.size(10.dp))
                        OutlinedButton(onClick = { mode = "manual" }, modifier = Modifier.fillMaxWidth()) { Text("Add manually") }
                    }
                    Panel {
                        PanelHeader("Import a statement")
                        Muted("CSV, OFX or QFX files from your bank's website.")
                        Spacer(Modifier.size(10.dp))
                        OutlinedButton(onClick = { ui.go("import") }, modifier = Modifier.fillMaxWidth()) { Text("Import a file") }
                    }
                }
                "server" -> {
                    Text("Set up your server first", style = MaterialTheme.typography.titleLarge)
                    Muted("Plaid only gives bank access to a server that keeps its keys secret, so Ledgerline uses a small server you run (instructions are in the project's server folder). Add its address and app key in Settings, then come back here.")
                    Button(onClick = { ui.go("settings") }, modifier = Modifier.fillMaxWidth()) { Text("Open Settings") }
                    TextButton(onClick = { mode = "choose" }) { Text("Back") }
                }
                "sandbox" -> SandboxFlow(ui, data) { mode = "choose" }
                "manual" -> ManualAccount(ui)
            }
        }
    }
}

@Composable
private fun SandboxFlow(ui: AppUi, data: AppData, onCancel: () -> Unit) {
    var step by rememberSaveable { mutableStateOf(0) }
    var bank by rememberSaveable { mutableStateOf("") }
    var user by rememberSaveable { mutableStateOf("user_good") }
    var pass by rememberSaveable { mutableStateOf("pass_good") }
    val found = remember { mutableStateListOf<Account>() }
    val chosen = remember { mutableStateListOf<String>() }
    when (step) {
        0 -> {
            Text("Pick your bank", style = MaterialTheme.typography.titleLarge)
            Muted("Sandbox banks. Nothing here touches a real account.")
            Demo.sandboxBanks.forEach { b ->
                Row(Modifier.fillMaxWidth().clickable { bank = b; step = 1 }.heightIn(min = 52.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(b, Modifier.weight(1f), fontWeight = FontWeight.Medium); Text("›", color = L.colors.muted)
                }
                Divider()
            }
            TextButton(onClick = onCancel) { Text("Back") }
        }
        1 -> {
            Text("Sign in to $bank", style = MaterialTheme.typography.titleLarge)
            Muted("Sandbox sign-in: any username and password work.")
            OutlinedTextField(user, { user = it }, label = { Text("Username") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(pass, { pass = it }, label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            Button(onClick = { step = 2 }, modifier = Modifier.fillMaxWidth()) { Text("Continue") }
        }
        2 -> {
            LaunchedEffect(Unit) {
                delay(1400)
                found.clear(); found.addAll(Demo.sandboxAccounts(bank, System.currentTimeMillis()))
                chosen.clear(); chosen.addAll(found.map { it.id })
                step = 3
            }
            Text("Connecting to $bank…", style = MaterialTheme.typography.titleLarge)
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Muted("Checking your accounts and pulling the last 60 days.")
        }
        else -> {
            Text("We found ${found.size} accounts", style = MaterialTheme.typography.titleLarge)
            found.forEach { a ->
                Row(Modifier.fillMaxWidth().clickable { if (a.id in chosen) chosen.remove(a.id) else chosen.add(a.id) }.heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(a.id in chosen, { if (it) chosen.add(a.id) else chosen.remove(a.id) })
                    Column(Modifier.weight(1f)) { Text("${a.name} ••${a.mask}", fontWeight = FontWeight.Medium); Muted(a.type.label) }
                    Text(Money.format(a.balance), fontWeight = FontWeight.SemiBold)
                }
            }
            Button(enabled = chosen.isNotEmpty(), onClick = {
                val picked = found.filter { it.id in chosen }
                ui.change("Added ${picked.size} accounts from $bank") { d ->
                    d.copy(accounts = d.accounts + picked, txns = d.txns + Demo.sandboxHistory(picked, d.rules, LocalDate.now(), System.currentTimeMillis()))
                }
                ui.back()
            }, modifier = Modifier.fillMaxWidth()) { Text("Add accounts") }
        }
    }
}

@Composable
private fun ManualAccount(ui: AppUi) {
    var name by rememberSaveable { mutableStateOf("") }
    var inst by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf(AccountType.CASH) }
    var balance by rememberSaveable { mutableStateOf("") }
    var pick by remember { mutableStateOf(false) }
    Text("Manual account", style = MaterialTheme.typography.titleLarge)
    OutlinedTextField(name, { name = it }, label = { Text("Name") }, placeholder = { Text("Wallet, House, Car loan") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(inst, { inst = it }, label = { Text("Bank or description (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    PickerField("Type", type.label) { pick = true }
    MoneyField(if (type.isDebt) "Amount owed" else if (type == AccountType.PROPERTY) "Estimated value" else "Balance", balance, { balance = it })
    Button(onClick = {
        val b = Money.parse(balance) ?: 0L
        if (name.isBlank()) { ui.message("Give the account a name"); return@Button }
        ui.change("Account added") { d ->
            d.copy(accounts = d.accounts + Account(newId(), name.trim(), inst.ifBlank { "Manual" }, type, balance = if (type.isDebt) -abs(b) else b))
        }
        ui.back()
    }, modifier = Modifier.fillMaxWidth()) { Text("Add account") }
    if (pick) ChoiceDialog("Account type", AccountType.entries.map { Triple(it.name, it.label, it.group) }, type.name, { type = AccountType.valueOf(it); pick = false }, { pick = false })
}

