package app.ledgerline.ui

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.ledgerline.LedgerlineApp
import app.ledgerline.core.AppData
import app.ledgerline.core.Ledger
import app.ledgerline.data.Repository
import app.ledgerline.ui.screens.AccountScreen
import app.ledgerline.ui.screens.AccountsScreen
import app.ledgerline.ui.screens.AddTxnScreen
import app.ledgerline.ui.screens.AlertsScreen
import app.ledgerline.ui.screens.BillScreen
import app.ledgerline.ui.screens.BillsScreen
import app.ledgerline.ui.screens.BudgetScreen
import app.ledgerline.ui.screens.BudgetsScreen
import app.ledgerline.ui.screens.CategoriesScreen
import app.ledgerline.ui.screens.CreditScreen
import app.ledgerline.ui.screens.GoalScreen
import app.ledgerline.ui.screens.GoalsScreen
import app.ledgerline.ui.screens.ImportScreen
import app.ledgerline.ui.screens.LinkScreen
import app.ledgerline.ui.screens.MoreScreen
import app.ledgerline.ui.screens.NetWorthScreen
import app.ledgerline.ui.screens.OverviewScreen
import app.ledgerline.ui.screens.RuleScreen
import app.ledgerline.ui.screens.RulesScreen
import app.ledgerline.ui.screens.SettingsScreen
import app.ledgerline.ui.screens.TransactionsScreen
import app.ledgerline.ui.screens.TrendsScreen
import app.ledgerline.ui.screens.TxnScreen
import kotlinx.coroutines.launch

/** Filters for the Transactions screen, shared so other screens can open it pre-filtered. */
class TxFilter {
    var query by mutableStateOf("")
    var account by mutableStateOf<String?>(null)
    var category by mutableStateOf<String?>(null)
    var month by mutableStateOf<String?>(null)
    var needsReview by mutableStateOf(false)
    fun clear() { query = ""; account = null; category = null; month = null; needsReview = false }
}

/** What every screen needs: data, the repository, navigation and a way to show messages. */
class AppUi(
    val repo: Repository,
    val nav: NavHostController,
    val snackbar: SnackbarHostState,
    val filter: TxFilter,
    private val scope: kotlinx.coroutines.CoroutineScope,
) {
    var trendsTab by mutableStateOf(0)
    var trendsParent by mutableStateOf<String?>(null)
    var syncing by mutableStateOf(false)
    /** Category to start a new budget or rule with, set by the screen that opens it. */
    var presetCategory by mutableStateOf<String?>(null)

    /** Refreshes demo and Plaid-linked accounts, like pulling to refresh. */
    fun sync() {
        if (syncing) return
        syncing = true
        scope.launch {
            try {
                val before = repo.data.value
                val out = app.ledgerline.core.BankSync.syncAll(before)
                repo.updateNow { d -> if (d === before) out.data else d }
                message(when {
                    out.errors.isNotEmpty() -> out.errors.first()
                    out.newTxns == 0 -> "Everything is up to date"
                    else -> "${out.newTxns} new transaction${if (out.newTxns == 1) "" else "s"}"
                })
            } finally { syncing = false }
        }
    }

    fun launch(block: suspend kotlinx.coroutines.CoroutineScope.() -> Unit) = scope.launch(block = block)

    fun go(route: String) = nav.navigate(route) { launchSingleTop = true }
    fun back() { nav.popBackStack() }

    fun message(text: String, undo: Boolean = false) = scope.launch {
        snackbar.currentSnackbarData?.dismiss()
        val r = snackbar.showSnackbar(text, actionLabel = if (undo) "Undo" else null, duration = SnackbarDuration.Short)
        if (r == SnackbarResult.ActionPerformed) repo.undo()
    }

    /** Saves a change and shows [label] with an Undo button. */
    fun change(label: String, f: (AppData) -> AppData) {
        repo.update(label, f)
        message(label, undo = true)
    }

    fun openTransactions(category: String? = null, account: String? = null, month: String? = null, review: Boolean = false) {
        filter.clear(); filter.category = category; filter.account = account; filter.month = month; filter.needsReview = review
        go("transactions")
    }

    /** Handles an alert's target, such as "budgets" or "tx:<id>". */
    fun openTarget(t: String) {
        when {
            t.startsWith("tx:") -> go("txn/${t.removePrefix("tx:")}")
            t.startsWith("account:") -> go("account/${t.removePrefix("account:")}")
            t.startsWith("trends:") -> { trendsTab = 0; trendsParent = t.removePrefix("trends:"); go("trends") }
            t == "review" -> openTransactions(review = true)
            else -> go(t)
        }
    }
}

class MainActivity : FragmentActivity() {
    private var unlocked = mutableStateOf(false)
    private var lastStop = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val repo = (application as LedgerlineApp).repo
        lifecycle.addObserver(LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_STOP) lastStop = System.currentTimeMillis()
            // Lock again after a minute in the background.
            if (e == Lifecycle.Event.ON_START && lastStop > 0 && System.currentTimeMillis() - lastStop > 60_000) unlocked.value = false
        })
        setContent {
            LedgerTheme {
                val loaded by repo.loaded.collectAsStateWithLifecycle()
                val data by repo.data.collectAsStateWithLifecycle()
                val needLock = data.prefs.appLock && !unlocked.value
                when {
                    !loaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    needLock -> LockScreen { authenticate() }
                    else -> AppRoot(repo)
                }
                LaunchedEffect(loaded, data.prefs.appLock) { if (loaded && data.prefs.appLock && !unlocked.value) authenticate() }
            }
        }
    }

    private fun authenticate() {
        val allowed = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (BiometricManager.from(this).canAuthenticate(allowed) != BiometricManager.BIOMETRIC_SUCCESS) { unlocked.value = true; return }
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { unlocked.value = true }
        })
        prompt.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("Unlock Ledgerline").setAllowedAuthenticators(allowed).build())
    }
}

@Composable
private fun LockScreen(onUnlock: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Outlined.Lock, null, tint = L.colors.accent)
        Spacer(Modifier.height(16.dp))
        Text("Ledgerline is locked", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Muted("Use your fingerprint, face or screen lock to open it.")
        Spacer(Modifier.height(24.dp))
        Button(onClick = onUnlock) { Text("Unlock") }
    }
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("overview", "Overview", Icons.Outlined.Home),
    Tab("transactions", "Transactions", Icons.Outlined.ReceiptLong),
    Tab("budgets", "Budgets", Icons.Outlined.PieChart),
    Tab("trends", "Trends", Icons.Outlined.ShowChart),
    Tab("more", "More", Icons.Outlined.MoreHoriz),
)

@Composable
fun AppRoot(repo: Repository) {
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val filter = remember { TxFilter() }
    val ui = remember { AppUi(repo, nav, snackbar, filter, scope) }
    val data by repo.data.collectAsStateWithLifecycle()
    val ledger = remember(data) { Ledger(data) }
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val tabRoute = tabs.firstOrNull { it.route == route }?.route

    val notifyPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (tabRoute != null) NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                tabs.forEach { t ->
                    NavigationBarItem(
                        selected = tabRoute == t.route,
                        onClick = {
                            if (t.route == "transactions") filter.clear()
                            nav.navigate(t.route) { popUpTo("overview") { saveState = true }; launchSingleTop = true; restoreState = t.route != "transactions" }
                        },
                        icon = { Icon(t.icon, null) },
                        label = { Text(t.label, maxLines = 1, textAlign = TextAlign.Center) },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = L.colors.accent, selectedTextColor = L.colors.accent,
                            indicatorColor = L.colors.accent.copy(alpha = 0.12f)),
                    )
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(bottom = pad.calculateBottomPadding())) {
            NavHost(nav, startDestination = "overview") {
                composable("overview") { OverviewScreen(ui, data, ledger) }
                composable("transactions") { TransactionsScreen(ui, data, ledger) }
                composable("txn/{id}") { TxnScreen(ui, data, it.arguments?.getString("id").orEmpty()) }
                composable("addtxn") { AddTxnScreen(ui, data) }
                composable("budgets") { BudgetsScreen(ui, data, ledger) }
                composable("budget/{id}") { BudgetScreen(ui, data, ledger, it.arguments?.getString("id").orEmpty()) }
                composable("trends") { TrendsScreen(ui, data, ledger) }
                composable("more") { MoreScreen(ui, data, ledger) }
                composable("alerts") { AlertsScreen(ui, data) }
                composable("accounts") { AccountsScreen(ui, data, ledger) }
                composable("account/{id}") { AccountScreen(ui, data, it.arguments?.getString("id").orEmpty()) }
                composable("link") { LinkScreen(ui, data) }
                composable("bills") { BillsScreen(ui, data) }
                composable("bill/{id}") { BillScreen(ui, data, it.arguments?.getString("id").orEmpty()) }
                composable("goals") { GoalsScreen(ui, data, ledger) }
                composable("goal/{id}") { GoalScreen(ui, data, it.arguments?.getString("id").orEmpty()) }
                composable("networth") { NetWorthScreen(ui, data, ledger) }
                composable("rules") { RulesScreen(ui, data) }
                composable("rule/{id}") { RuleScreen(ui, data, it.arguments?.getString("id").orEmpty()) }
                composable("categories") { CategoriesScreen(ui, data) }
                composable("import") { ImportScreen(ui, data) }
                composable("credit") { CreditScreen(ui, data) }
                composable("settings") { SettingsScreen(ui, data) }
            }
        }
    }
}
