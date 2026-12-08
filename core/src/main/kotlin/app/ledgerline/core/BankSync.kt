package app.ledgerline.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import kotlin.math.roundToLong

/**
 * Talks to your own small Ledgerline server (see server/ in the project), which holds the Plaid keys and
 * access tokens. The phone only ever sees transactions and balances, never your bank password.
 */
class PlaidServer(prefs: Prefs) {
    private val base = prefs.serverUrl.trimEnd('/')
    private val key = prefs.serverKey
    val configured = base.startsWith("https://") || base.startsWith("http://")

    class ServerException(msg: String) : IOException(msg)

    private suspend fun post(path: String, body: JsonObject): JsonObject = withContext(Dispatchers.IO) {
        if (!configured) throw ServerException("Add your server address in Settings first.")
        val conn = (URL("$base$path").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000; readTimeout = 60_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Authorization", "Bearer $key")
        }
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.readText().orEmpty()
            if (code == 401) throw ServerException("The server rejected the app key. Check it in Settings.")
            if (code !in 200..299) throw ServerException(runCatching { Json.parseToJsonElement(text).jsonObject["error"]?.jsonPrimitive?.content }.getOrNull() ?: "Server error $code")
            Json.parseToJsonElement(text).jsonObject
        } finally { conn.disconnect() }
    }

    suspend fun linkToken(itemId: String? = null): String =
        post("/api/link-token", JsonObject(if (itemId != null) mapOf("item_id" to JsonPrimitive(itemId)) else emptyMap()))["link_token"]!!.jsonPrimitive.content

    /** Returns (itemId, institution name). */
    suspend fun exchange(publicToken: String): Pair<String, String> {
        val r = post("/api/exchange", JsonObject(mapOf("public_token" to JsonPrimitive(publicToken))))
        return r["item_id"]!!.jsonPrimitive.content to (r["institution"]?.jsonPrimitive?.content ?: "Bank")
    }

    suspend fun remove(itemId: String) { post("/api/remove", JsonObject(mapOf("item_id" to JsonPrimitive(itemId)))) }

    data class SyncResult(val accounts: List<JsonObject>, val added: List<JsonObject>, val modified: List<JsonObject>, val removed: List<String>, val institution: String)

    suspend fun sync(itemId: String): SyncResult {
        val r = post("/api/sync", JsonObject(mapOf("item_id" to JsonPrimitive(itemId))))
        fun arr(k: String) = (r[k] as? JsonArray)?.map { it.jsonObject }.orEmpty()
        return SyncResult(arr("accounts"), arr("added"), arr("modified"),
            (r["removed"] as? JsonArray)?.map { it.jsonPrimitive.content }.orEmpty(),
            r["institution"]?.jsonPrimitive?.content ?: "Bank")
    }
}

object BankSync {

    data class Outcome(val data: AppData, val newTxns: Int, val errors: List<String>)

    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonObject.num(k: String) = (this[k] as? JsonPrimitive)?.doubleOrNull

    private fun typeOf(type: String?, subtype: String?): AccountType = when (type) {
        "credit" -> AccountType.CREDIT
        "loan" -> AccountType.LOAN
        "investment", "brokerage" -> AccountType.INVESTMENT
        "depository" -> if (subtype == "savings" || subtype == "money market" || subtype == "cd") AccountType.SAVINGS else AccountType.CHECKING
        else -> AccountType.CHECKING
    }

    /** Plaid reports money leaving an account as positive; Ledgerline uses negative for spending. */
    private fun toTxn(o: JsonObject, accountId: String, now: Long): Txn {
        val name = o.str("name") ?: o.str("merchant_name") ?: "Transaction"
        val amt = -((o.num("amount") ?: 0.0) * 100).roundToLong()
        return Txn(newId(), accountId, o.str("authorized_date") ?: o.str("date") ?: LocalDate.now().toString(), name, "",
            amt, pending = (o["pending"] as? JsonPrimitive)?.booleanOrNull == true, externalId = o.str("transaction_id"),
            source = "plaid", createdAt = now)
    }

    suspend fun syncAll(current: AppData, today: LocalDate = LocalDate.now(), now: Long = System.currentTimeMillis()): Outcome {
        var data = Demo.sync(current, today, now)
        var added = data.txns.size - current.txns.size
        val errors = mutableListOf<String>()
        val server = PlaidServer(data.prefs)
        val items = data.accounts.mapNotNull { it.plaidItemId }.distinct()
        if (items.isNotEmpty() && !server.configured) errors += "Bank links need your server address in Settings."
        if (server.configured) for (item in items) {
            try {
                val r = server.sync(item)
                val (d, n) = merge(data, item, r, now)
                data = d; added += n
            } catch (e: Exception) {
                errors += (e.message ?: "Couldn't reach your server.")
            }
        }
        return Outcome(data, added, errors)
    }

    fun merge(data: AppData, itemId: String, r: PlaidServer.SyncResult, now: Long): Pair<AppData, Int> {
        val accounts = data.accounts.toMutableList()
        for (a in r.accounts) {
            val pid = a.str("account_id") ?: continue
            val type = typeOf(a.str("type"), a.str("subtype"))
            val bal = a["balances"]?.jsonObject
            val current = ((bal?.let { (it["current"] as? JsonPrimitive)?.doubleOrNull } ?: 0.0) * 100).roundToLong()
            val limit = bal?.let { (it["limit"] as? JsonPrimitive)?.doubleOrNull }?.let { (it * 100).roundToLong() }
            val signed = if (type.isDebt) -current else current
            val i = accounts.indexOfFirst { it.plaidAccountId == pid }
            if (i >= 0) accounts[i] = accounts[i].copy(balance = signed, creditLimit = limit ?: accounts[i].creditLimit, lastSynced = now)
            else accounts += Account(newId(), a.str("official_name") ?: a.str("name") ?: "Account", r.institution, type,
                a.str("mask").orEmpty(), signed, limit, "plaid", itemId, pid, lastSynced = now)
        }
        val byPlaid = accounts.filter { it.plaidAccountId != null }.associateBy { it.plaidAccountId }
        val txns = data.txns.toMutableList()
        val removed = r.removed.toSet()
        txns.removeAll { it.externalId != null && it.externalId in removed }
        val index = txns.withIndex().filter { it.value.externalId != null }.associate { it.value.externalId to it.index }.toMutableMap()
        var added = 0
        for (o in r.added + r.modified) {
            val acct = byPlaid[o.str("account_id")] ?: continue
            val fresh = toTxn(o, acct.id, now)
            // When a pending charge posts, Plaid sends a new transaction that points back at the pending one.
            val pendingId = o.str("pending_transaction_id")
            val prevIdx = index[fresh.externalId] ?: pendingId?.let { index[it] }
            if (prevIdx != null) {
                val prev = txns[prevIdx]
                txns[prevIdx] = RulesEngine.apply(prev.copy(date = fresh.date, raw = fresh.raw, amount = fresh.amount, pending = fresh.pending,
                    externalId = fresh.externalId), data.rules)
                index[fresh.externalId] = prevIdx
            } else {
                txns += RulesEngine.apply(fresh, data.rules)
                index[fresh.externalId] = txns.size - 1
                added++
            }
        }
        return data.copy(accounts = accounts, txns = txns) to added
    }
}
