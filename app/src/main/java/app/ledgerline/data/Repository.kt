package app.ledgerline.data

import android.content.Context
import app.ledgerline.core.Account
import app.ledgerline.core.AppData
import app.ledgerline.core.Backup
import app.ledgerline.core.Bill
import app.ledgerline.core.Budget
import app.ledgerline.core.CreditScore
import app.ledgerline.core.CustomCategory
import app.ledgerline.core.Dates
import app.ledgerline.core.Demo
import app.ledgerline.core.Goal
import app.ledgerline.core.Ledger
import app.ledgerline.core.NetWorthPoint
import app.ledgerline.core.Prefs
import app.ledgerline.core.Rule
import app.ledgerline.core.RulesEngine
import app.ledgerline.core.Txn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import java.time.LocalDate

/**
 * The single source of truth. Screens read [data]; every change goes through [update], which writes only
 * the rows that changed to the encrypted database and keeps one step of undo.
 */
class Repository(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val db by lazy { LedgerDb.open(context) }
    private val mutex = Mutex()
    private val json = Backup.json

    private val _data = MutableStateFlow(AppData())
    val data: StateFlow<AppData> = _data
    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded
    private var undoState: AppData? = null
    private val _canUndo = MutableStateFlow<String?>(null)
    /** A short label for the last change that can be undone, or null. */
    val canUndo: StateFlow<String?> = _canUndo

    fun load() = scope.launch {
        mutex.withLock {
            val rows = db.records().all()
            _data.value = if (rows.isEmpty()) {
                val seeded = Demo.seed(LocalDate.now(), System.currentTimeMillis())
                db.records().replaceAll(encode(seeded))
                seeded
            } else decode(rows)
            _loaded.value = true
        }
    }

    suspend fun loadNow(): AppData = withContext(Dispatchers.IO) {
        if (!_loaded.value) {
            mutex.withLock {
                if (!_loaded.value) {
                    val rows = db.records().all()
                    _data.value = if (rows.isEmpty()) Demo.seed(LocalDate.now(), System.currentTimeMillis()).also { db.records().replaceAll(encode(it)) } else decode(rows)
                    _loaded.value = true
                }
            }
        }
        _data.value
    }

    /** Applies [change] and saves it. Pass [undoLabel] to offer Undo for it. */
    fun update(undoLabel: String? = null, change: (AppData) -> AppData) = scope.launch { updateNow(undoLabel, change) }

    suspend fun updateNow(undoLabel: String? = null, change: (AppData) -> AppData): AppData = mutex.withLock {
        val before = _data.value
        val after = snapshotNetWorth(change(before))
        _data.value = after
        if (undoLabel != null) { undoState = before; _canUndo.value = undoLabel }
        persist(before, after)
        after
    }

    fun undo() = scope.launch {
        mutex.withLock {
            val prev = undoState ?: return@withLock
            val cur = _data.value
            _data.value = prev
            undoState = null
            _canUndo.value = null
            persist(cur, prev)
        }
    }

    fun clearUndo() { undoState = null; _canUndo.value = null }

    /** Replaces everything, e.g. after restoring a backup or erasing. */
    suspend fun replaceAll(newData: AppData) = mutex.withLock {
        withContext(Dispatchers.IO) { db.records().replaceAll(encode(newData)) }
        _data.value = newData
        clearUndo()
    }

    /** Keeps one net-worth point per finished month, so the history chart grows on its own. */
    private fun snapshotNetWorth(d: AppData): AppData {
        val cur = Dates.monthOf(LocalDate.now())
        val prev = Dates.addMonths(cur, -1)
        if (d.netWorth.any { it.month == prev } || d.accounts.isEmpty()) return d
        val nw = Ledger(d).netWorth()
        return d.copy(netWorth = d.netWorth + NetWorthPoint(prev, nw.assets, nw.debts))
    }

    // ---------- Encoding ----------

    private class Kind<T>(val name: String, val ser: KSerializer<T>, val get: (AppData) -> List<T>, val id: (T) -> String) {
        fun rows(d: AppData): List<Record> = get(d).map { Record(name, id(it), Backup.json.encodeToString(ser, it)) }

        fun diff(before: AppData, after: AppData, up: MutableList<Record>, del: MutableMap<String, List<String>>) {
            val old = get(before); val new = get(after)
            if (old === new) return
            val oldById = old.associateBy(id)
            val newIds = HashSet<String>(new.size)
            for (item in new) {
                val key = id(item); newIds += key
                if (oldById[key] != item) up += Record(name, key, Backup.json.encodeToString(ser, item))
            }
            val gone = oldById.keys.filter { it !in newIds }
            if (gone.isNotEmpty()) del[name] = gone
        }
    }

    private val kinds: List<Kind<*>> = listOf(
        Kind("account", Account.serializer(), { it.accounts }, { it.id }),
        Kind("txn", Txn.serializer(), { it.txns }, { it.id }),
        Kind("rule", Rule.serializer(), { it.rules }, { it.id }),
        Kind("budget", Budget.serializer(), { it.budgets }, { it.id }),
        Kind("bill", Bill.serializer(), { it.bills }, { it.id }),
        Kind("goal", Goal.serializer(), { it.goals }, { it.id }),
        Kind("score", CreditScore.serializer(), { it.scores }, { it.id }),
        Kind("networth", NetWorthPoint.serializer(), { it.netWorth }, { it.month }),
    )

    private val strings = ListSerializer(String.serializer())
    private val customs = ListSerializer(CustomCategory.serializer())

    private fun meta(d: AppData): List<Record> = listOf(
        Record("meta", "prefs", json.encodeToString(Prefs.serializer(), d.prefs)),
        Record("meta", "dismissed", json.encodeToString(strings, d.dismissedAlerts.takeLast(500))),
        Record("meta", "ignored", json.encodeToString(strings, d.ignoredRecurring)),
        Record("meta", "custom", json.encodeToString(customs, d.customCategories)),
    )

    private fun encode(d: AppData): List<Record> = kinds.flatMap { it.rows(d) } + meta(d)

    private fun decode(rows: List<Record>): AppData {
        val by = rows.groupBy { it.kind }
        fun <T> list(k: String, s: KSerializer<T>): List<T> = by[k].orEmpty().mapNotNull { runCatching { json.decodeFromString(s, it.json) }.getOrNull() }
        val m = by["meta"].orEmpty().associateBy { it.id }
        return AppData(
            accounts = list("account", Account.serializer()),
            txns = list("txn", Txn.serializer()),
            rules = list("rule", Rule.serializer()).ifEmpty { RulesEngine.builtIns() },
            budgets = list("budget", Budget.serializer()),
            bills = list("bill", Bill.serializer()),
            goals = list("goal", Goal.serializer()),
            scores = list("score", CreditScore.serializer()),
            netWorth = list("networth", NetWorthPoint.serializer()).sortedBy { it.month },
            prefs = m["prefs"]?.let { runCatching { json.decodeFromString(Prefs.serializer(), it.json) }.getOrNull() } ?: Prefs(),
            dismissedAlerts = m["dismissed"]?.let { json.decodeFromString(strings, it.json) }.orEmpty(),
            ignoredRecurring = m["ignored"]?.let { json.decodeFromString(strings, it.json) }.orEmpty(),
            customCategories = m["custom"]?.let { json.decodeFromString(customs, it.json) }.orEmpty(),
        )
    }

    private suspend fun persist(before: AppData, after: AppData) = withContext(Dispatchers.IO) {
        val upserts = mutableListOf<Record>()
        val deletes = mutableMapOf<String, List<String>>()
        for (k in kinds) k.diff(before, after, upserts, deletes)
        val mb = meta(before); val ma = meta(after)
        ma.forEachIndexed { i, r -> if (r != mb[i]) upserts += r }
        if (upserts.isNotEmpty() || deletes.isNotEmpty()) db.records().apply(upserts, deletes)
    }

}
