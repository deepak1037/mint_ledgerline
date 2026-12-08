package app.ledgerline.core

import java.time.LocalDate
import java.util.Locale

/** Statement import: CSV files from any bank, plus OFX/QFX (the "Quicken" / "Money" downloads most banks offer). */
object StatementImport {

    data class Mapping(
        val date: Int = -1,
        val description: Int = -1,
        val amount: Int = -1,
        val debit: Int = -1,
        val credit: Int = -1,
        val category: Int = -1,
        /** Flip signs when the file shows spending as positive numbers. */
        val flip: Boolean = false,
        val hasHeader: Boolean = true,
    ) {
        val valid: Boolean get() = date >= 0 && description >= 0 && (amount >= 0 || debit >= 0 || credit >= 0)
    }

    data class Parsed(val rows: List<List<String>>, val mapping: Mapping, val isOfx: Boolean = false, val ofx: List<Txn> = emptyList())

    data class Result(val txns: List<Txn>, val skippedDuplicates: Int, val badRows: Int)

    fun parseCsv(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val f = StringBuilder()
        var q = false
        var i = 0
        val delim = if (text.lineSequence().firstOrNull()?.let { it.count { c -> c == ';' } > it.count { c -> c == ',' } } == true) ';' else ','
        while (i < text.length) {
            val c = text[i]
            if (q) {
                if (c == '"') { if (i + 1 < text.length && text[i + 1] == '"') { f.append('"'); i++ } else q = false } else f.append(c)
            } else when (c) {
                '"' -> q = true
                delim -> { row.add(f.toString()); f.clear() }
                '\r', '\n' -> {
                    if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    row.add(f.toString()); f.clear(); rows.add(row); row = mutableListOf()
                }
                else -> f.append(c)
            }
            i++
        }
        if (f.isNotEmpty() || row.isNotEmpty()) { row.add(f.toString()); rows.add(row) }
        return rows.map { r -> r.map { it.trim() } }.filter { r -> r.any { it.isNotBlank() } }
    }

    fun guess(header: List<String>, sample: List<List<String>>): Mapping {
        val h = header.map { it.lowercase(Locale.US) }
        fun find(vararg keys: String) = h.indexOfFirst { col -> keys.any { col.contains(it) } }
        val hasHeader = header.none { parseDate(it) != null } && header.none { Money.parse(it) != null && it.any(Char::isDigit) }
        if (!hasHeader) {
            // No header: pick the first date-like column, the first money column, and the longest text column.
            val r = sample.firstOrNull() ?: header
            val d = r.indexOfFirst { parseDate(it) != null }
            val a = r.indices.firstOrNull { it != d && Money.parse(r[it]) != null && r[it].any(Char::isDigit) } ?: -1
            val desc = r.indices.filter { it != d && it != a }.maxByOrNull { r[it].length } ?: -1
            return Mapping(date = d, description = desc, amount = a, hasHeader = false)
        }
        val date = find("posted date", "transaction date", "date")
        val desc = find("description", "payee", "merchant", "name", "memo", "details")
        val amount = h.indexOfFirst { it == "amount" || it.contains("amount") && !it.contains("debit") && !it.contains("credit") }
        val debit = find("debit", "withdrawal", "money out", "outflow")
        val credit = find("credit", "deposit", "money in", "inflow")
        val category = find("category")
        // Card statements often list purchases as positive amounts.
        var flip = false
        if (amount >= 0) {
            val vals = sample.mapNotNull { it.getOrNull(amount)?.let(Money::parse) }
            if (vals.isNotEmpty() && vals.count { it > 0 } > vals.size * 0.8) flip = true
        }
        return Mapping(date, desc, amount, if (amount >= 0) -1 else debit, if (amount >= 0) -1 else credit, category, flip, true)
    }

    fun parse(text: String): Parsed {
        if (text.contains("<OFX>", ignoreCase = true) || text.contains("<STMTTRN>", ignoreCase = true)) {
            return Parsed(emptyList(), Mapping(), true, parseOfx(text))
        }
        val rows = parseCsv(text)
        if (rows.isEmpty()) return Parsed(rows, Mapping())
        return Parsed(rows, guess(rows.first(), rows.drop(1).take(20)))
    }

    private val dateFormats = listOf(
        Regex("^(\\d{4})-(\\d{1,2})-(\\d{1,2})") to "ymd",
        Regex("^(\\d{4})/(\\d{1,2})/(\\d{1,2})") to "ymd",
        Regex("^(\\d{1,2})/(\\d{1,2})/(\\d{4})") to "mdy",
        Regex("^(\\d{1,2})/(\\d{1,2})/(\\d{2})$") to "mdy2",
        Regex("^(\\d{1,2})-(\\d{1,2})-(\\d{4})") to "mdy",
        Regex("^(\\d{4})(\\d{2})(\\d{2})") to "ymd",
    )

    /** US-style dates first (MM/DD/YYYY), as US banks export them. */
    fun parseDate(s: String): LocalDate? {
        val t = s.trim()
        for ((re, kind) in dateFormats) {
            val m = re.find(t) ?: continue
            val (a, b, c) = m.destructured
            return try {
                when (kind) {
                    "ymd" -> LocalDate.of(a.toInt(), b.toInt(), c.toInt())
                    "mdy" -> LocalDate.of(c.toInt(), a.toInt(), b.toInt())
                    else -> LocalDate.of(2000 + c.toInt(), a.toInt(), b.toInt())
                }
            } catch (e: Exception) { null }
        }
        return null
    }

    fun parseOfx(text: String): List<Txn> {
        val out = mutableListOf<Txn>()
        val blocks = Regex("<STMTTRN>(.*?)(</STMTTRN>|(?=<STMTTRN>)|</BANKTRANLIST>)", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).findAll(text)
        fun tag(b: String, name: String) = Regex("<$name>([^<\\r\\n]*)", RegexOption.IGNORE_CASE).find(b)?.groupValues?.get(1)?.trim()
        for (m in blocks) {
            val b = m.groupValues[1]
            val date = tag(b, "DTPOSTED")?.let { parseDate(it) } ?: continue
            val amt = tag(b, "TRNAMT")?.let { Money.parse(it) } ?: continue
            val name = tag(b, "NAME").orEmpty()
            val memo = tag(b, "MEMO").orEmpty()
            val raw = listOf(name, memo).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Transaction" }
            out += Txn(newId(), "", date.toString(), raw.replace("&amp;", "&"), "", amt, externalId = tag(b, "FITID"), source = "csv")
        }
        return out
    }

    fun dedupeKey(t: Txn) = "${t.accountId}|${t.date}|${t.amount}|${t.raw.uppercase(Locale.US).replace(Regex("\\s+"), " ").trim()}"

    /** Builds transactions for [accountId], skipping rows already in [existing]. */
    fun build(parsed: Parsed, mapping: Mapping, accountId: String, existing: List<Txn>, rules: List<Rule>, now: Long): Result {
        val seen = existing.map(::dedupeKey).toMutableSet()
        val seenExt = existing.mapNotNull { it.externalId }.toMutableSet()
        var dup = 0; var bad = 0
        val known = Categories.defaults.values.flatten().toSet()
        val candidates: List<Txn> = if (parsed.isOfx) parsed.ofx.map { it.copy(accountId = accountId) } else {
            val body = if (mapping.hasHeader) parsed.rows.drop(1) else parsed.rows
            body.mapNotNull { r ->
                val d = r.getOrNull(mapping.date)?.let(::parseDate)
                val desc = r.getOrNull(mapping.description).orEmpty()
                var amt: Cents? = if (mapping.amount >= 0) r.getOrNull(mapping.amount)?.let(Money::parse) else {
                    val deb = r.getOrNull(mapping.debit)?.let(Money::parse) ?: 0L
                    val cre = r.getOrNull(mapping.credit)?.let(Money::parse) ?: 0L
                    if (deb == 0L && cre == 0L && r.getOrNull(mapping.debit).isNullOrBlank() && r.getOrNull(mapping.credit).isNullOrBlank()) null
                    else kotlin.math.abs(cre) - kotlin.math.abs(deb)
                }
                if (amt != null && mapping.flip) amt = -amt
                if (d == null || amt == null || desc.isBlank()) { bad++; null } else {
                    val cat = r.getOrNull(mapping.category)?.takeIf { it in known }
                    Txn(newId(), accountId, d.toString(), desc, "", amt, category = cat ?: Categories.UNCATEGORIZED,
                        userCategory = cat != null, source = "csv")
                }
            }
        }
        val out = mutableListOf<Txn>()
        for (t in candidates) {
            val key = dedupeKey(t)
            if (key in seen || (t.externalId != null && t.externalId in seenExt)) { dup++; continue }
            seen += key; t.externalId?.let { seenExt += it }
            out += RulesEngine.apply(t.copy(createdAt = now), rules)
        }
        return Result(out, dup, bad)
    }

    /** Exports transactions as CSV for spreadsheets or taxes. */
    fun toCsv(data: AppData, txns: List<Txn>): String {
        fun q(s: String) = if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
        val acct = data.accounts.associateBy { it.id }
        val sb = StringBuilder("Date,Name,Original description,Amount,Category,Account,Tags,Note\n")
        txns.sortedByDescending { it.date }.forEach { t ->
            sb.append(listOf(t.date, q(t.name), q(t.raw), String.format(Locale.US, "%.2f", t.amount / 100.0), q(t.category),
                q(acct[t.accountId]?.name.orEmpty()), q(t.tags), q(t.note)).joinToString(",")).append('\n')
        }
        return sb.toString()
    }
}
