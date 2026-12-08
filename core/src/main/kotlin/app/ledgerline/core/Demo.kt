package app.ledgerline.core

import java.time.LocalDate
import kotlin.math.roundToLong

/**
 * Sample data, so the app opens mid-use the first time, and the offline "sandbox bank" used when no
 * Plaid server is set up. Everything here is clearly marked as demo data in the app.
 */
object Demo {

    private class Rng(seed: Long) {
        private var s = (seed % 2147483646 + 2147483646) % 2147483646 + 1
        fun next(): Double { s = s * 16807 % 2147483647; return (s - 1) / 2147483646.0 }
        fun chance(p: Double) = next() < p
        fun <T> pick(l: List<T>) = l[(next() * l.size).toInt().coerceAtMost(l.size - 1)]
        fun cents(lo: Double, hi: Double): Cents = ((lo + next() * (hi - lo)) * 100).roundToLong()
    }

    const val CHECKING = "demo-checking"
    const val SAVINGS = "demo-savings"
    const val CARD = "demo-card"

    fun accounts(now: Long) = listOf(
        Account(CHECKING, "Everyday Checking", "Harbor Bank", AccountType.CHECKING, "4821", 4_312_55, source = "demo", lastSynced = now),
        Account(SAVINGS, "High-Yield Savings", "Harbor Bank", AccountType.SAVINGS, "7710", 18_240_12, source = "demo", lastSynced = now),
        Account(CARD, "Rewards Visa", "Northstar Card", AccountType.CREDIT, "0932", -1_284_33, creditLimit = 12_000_00, source = "demo", lastSynced = now),
        Account("demo-brokerage", "Brokerage", "Summit Invest", AccountType.INVESTMENT, "5521", 42_870_40, source = "demo", lastSynced = now),
        Account("demo-401k", "401(k)", "Summit Invest", AccountType.INVESTMENT, "9013", 61_305_77, source = "demo", lastSynced = now),
        Account("demo-auto", "Auto loan", "Harbor Bank", AccountType.LOAN, "3307", -9_850_18, source = "demo", lastSynced = now),
        Account("demo-car", "2021 Honda Civic", "Estimated value", AccountType.PROPERTY, "", 17_400_00, source = "manual"),
    )

    /** Raw bank-style transactions for one account between two dates, inclusive. */
    fun generate(acct: Account, from: LocalDate, to: LocalDate, seed: Long, light: Boolean = false): List<Txn> {
        val r = Rng(seed + acct.id.hashCode())
        val out = mutableListOf<Txn>()
        var d = from
        fun add(raw: String, amt: Cents, pending: Boolean = false) {
            out += Txn(newId(), acct.id, d.toString(), raw, "", amt, pending = pending, source = acct.source)
        }
        val rate = if (light) 0.45 else 1.0
        while (!d.isAfter(to)) {
            val day = d.dayOfMonth
            val dow = d.dayOfWeek.value // 1 = Monday
            val last = d.lengthOfMonth()
            when (acct.type) {
                AccountType.CHECKING -> if (!light) {
                    if (day == 1 || day == 15) add("ACME CORP PAYROLL DIR DEP", 2_850_00)
                    if (day == 1) add("OAK PARK APTS RENT WEB PMT", -1_950_00)
                    if (day == 5) add("PG&E WEB ONLINE PMT", -r.cents(85.0, 140.0))
                    if (day == 8) add("XFINITY INTERNET 8774", -70_00)
                    if (day == 12) add("VERIZON WIRELESS PMT", -65_20)
                    if (day == 18) add("HARBOR AUTO LOAN PMT 3307", -385_00)
                    if (day == 22) add("GEICO AUTO INS PREM", -132_40)
                    if (day == 16) add("ONLINE TRANSFER TO SAVINGS 7710", -500_00)
                    if (day == 25) add("NORTHSTAR CARD PAYMENT", -r.cents(900.0, 1500.0))
                    if (r.chance(0.035)) add("ATM WITHDRAWAL 0049 MAIN ST", -60_00)
                    if (day == 10 && r.chance(0.5)) add("ZELLE PAYMENT TO J SMITH", -r.cents(40.0, 100.0))
                } else {
                    if (day == 3) add("MOBILE DEPOSIT", r.cents(120.0, 400.0))
                    if (r.chance(0.03)) add("ATM WITHDRAWAL", -40_00)
                    if (day == 20) add("CITY WATER UTIL PMT", -r.cents(35.0, 60.0))
                }
                AccountType.SAVINGS -> {
                    if (!light && day == 16) add("ONLINE TRANSFER FROM CHK 4821", 500_00)
                    if (day == last) add("INTEREST PAID", r.cents(14.0, 24.0))
                }
                AccountType.CREDIT -> {
                    if (!light) {
                        if (day == 2) add("PLANET FITNESS CLUB FEES", -24_99)
                        if (day == 3) add("APPLE.COM/BILL 866-712-7753", -2_99)
                        if (day == 14) add("NETFLIX.COM", -15_49)
                        if (day == 20) add("SPOTIFY USA", -11_99)
                        if (day == 26) add("PAYMENT THANK YOU", r.cents(900.0, 1500.0))
                    } else if (day == 26) add("AUTOPAY PAYMENT", r.cents(150.0, 450.0))
                    val p = to.minusDays(2) <= d
                    if ((dow == 7 || dow == 3) && r.chance(0.8 * rate)) add(r.pick(listOf("WHOLE FOODS MKT #10234", "TRADER JOE S #552", "SAFEWAY #1453")), -r.cents(45.0, 155.0), p)
                    if (r.chance(0.4 * rate)) add(r.pick(listOf("CHIPOTLE 2291", "SWEETGREEN MISSION", "THE LOCAL TAP", "PHO HOUSE 88", "SUSHI KO SF")), -r.cents(14.0, 68.0), p)
                    if (dow <= 5 && r.chance(0.55 * rate)) add(r.pick(listOf("STARBUCKS STORE 11208", "SQ *BLUE BOTTLE COFFEE", "PEETS COFFEE 0412")), -r.cents(4.5, 8.0), p)
                    if (dow == 6 && r.chance(0.85 * rate)) add(r.pick(listOf("SHELL OIL 57444", "CHEVRON 0091")), -r.cents(38.0, 62.0), p)
                    if (r.chance(0.07 * rate)) add("UBER *TRIP HELP.UBER.COM", -r.cents(12.0, 38.0), p)
                    if (r.chance(0.1 * rate)) add("AMAZON MKTPL*2K4L19", -r.cents(12.0, 120.0), p)
                    if (r.chance(0.05 * rate)) add("TARGET 00012", -r.cents(20.0, 110.0), p)
                    if (r.chance(0.06 * rate)) add("DOORDASH*THAI BASIL", -r.cents(22.0, 52.0), p)
                    if (r.chance(0.03 * rate)) add("CVS/PHARMACY #0921", -r.cents(8.0, 48.0), p)
                    if (r.chance(0.02 * rate)) add("AMC 1032 ONLINE", -r.cents(18.0, 43.0), p)
                    if (r.chance(0.01 * rate)) add("BEST BUY 00011", -r.cents(60.0, 460.0), p)
                    if (r.chance(0.006 * rate)) add("DELTA AIR 0062384", -r.cents(220.0, 520.0), p)
                    if (r.chance(0.004 * rate)) add("MONTHLY LATE FEE", -29_00)
                }
                else -> {}
            }
            d = d.plusDays(1)
        }
        return out
    }

    fun rulesWithBuiltIns(): List<Rule> = RulesEngine.builtIns() + listOf(
        Rule("demo-r1", "OAK PARK APTS", "Rent", "Oak Park Apartments", order = -10),
        Rule("demo-r2", "ACME CORP", "Paycheck", "Acme Corp paycheck", order = -9),
        Rule("demo-r3", "HARBOR AUTO LOAN", "Car payment", "Harbor auto loan", order = -8),
        Rule("demo-r4", "NORTHSTAR CARD", "Credit card payment", "Northstar card payment", order = -7),
        Rule("demo-r5", "PHO HOUSE", "Restaurants", "Pho House", order = -6),
        Rule("demo-r6", "SUSHI KO", "Restaurants", "Sushi Ko", order = -5),
    )

    fun seed(today: LocalDate, now: Long): AppData {
        val accounts = accounts(now)
        val from = today.minusMonths(5).withDayOfMonth(1)
        val rules = rulesWithBuiltIns()
        val txns = accounts.filter { it.source == "demo" }
            .flatMap { generate(it, from, today, 20261208) }
            .map { RulesEngine.apply(it.copy(createdAt = now), rules) }
        val budgets = listOf(
            "Groceries" to 550_00, "Restaurants" to 300_00, "Coffee" to 60_00, "Gas" to 200_00, "Rideshare" to 60_00,
            "General merchandise" to 250_00, "Food delivery" to 80_00, "Utilities" to 150_00, "Rent" to 1_950_00,
            "Entertainment" to 90_00, Budgets.EVERYTHING_ELSE to 400_00,
        ).mapIndexed { i, (c, a) -> Budget("demo-b$i", c, a.toLong(), rollover = c == "Groceries") }
        val bills = listOf(
            Bill("demo-bill-rent", "Rent", 1_950_00, dueDay = 1, category = "Rent", match = "OAK PARK APTS"),
            Bill("demo-bill-pge", "PG&E", 120_00, dueDay = 5, category = "Utilities", match = "PG&E", autopay = true),
            Bill("demo-bill-net", "Xfinity internet", 70_00, dueDay = 8, category = "Internet", match = "XFINITY", autopay = true),
            Bill("demo-bill-phone", "Verizon", 65_20, dueDay = 12, category = "Phone", match = "VERIZON"),
            Bill("demo-bill-car", "Auto loan", 385_00, dueDay = 18, category = "Car payment", match = "AUTO LOAN"),
            Bill("demo-bill-geico", "GEICO", 132_40, dueDay = 22, category = "Auto insurance", match = "GEICO", autopay = true),
            Bill("demo-bill-card", "Rewards Visa", 0, dueDay = 26, category = "Credit card payment", match = "NORTHSTAR CARD", accountId = CARD, remindDaysBefore = 5),
            Bill("demo-bill-prime", "Amazon Prime", 139_00, frequency = Frequency.YEARLY, dueDay = 14,
                anchorDate = LocalDate.of(today.year, 3, 14).toString(), category = "Subscriptions", match = "AMAZON PRIME"),
        )
        val goals = listOf(
            Goal("demo-g1", "Emergency fund", GoalKind.SAVE, 25_000_00, targetDate = today.plusMonths(7).withDayOfMonth(1).toString(), accountId = SAVINGS),
            Goal("demo-g2", "Japan trip", GoalKind.SAVE, 6_000_00, saved = 2_150_00, targetDate = today.plusMonths(9).withDayOfMonth(15).toString()),
            Goal("demo-g3", "Pay off the car", GoalKind.PAY_OFF, 0, targetDate = today.plusMonths(26).withDayOfMonth(1).toString(), accountId = "demo-auto", startBalance = 18_500_00),
        )
        val scores = listOf(712, 716, 719, 724, 728, 731).mapIndexed { i, s ->
            CreditScore("demo-s$i", today.minusMonths((5 - i).toLong()).withDayOfMonth(1).toString(), s, "Sample")
        }
        val base = AppData(accounts = accounts, txns = txns, rules = rules, budgets = budgets, bills = bills, goals = goals, scores = scores)
        val nw = Ledger(base).netWorth()
        val cur = Dates.monthOf(today)
        val r = Rng(7)
        val history = (12 downTo 1).map { i ->
            NetWorthPoint(Dates.addMonths(cur, -i.toLong()),
                (nw.assets * (1 - 0.011 * i) + r.cents(-900.0, 900.0)).roundToLong(),
                (nw.debts * (1 + 0.035 * i)).roundToLong())
        }
        return base.copy(netWorth = history)
    }

    /** Pulls "new" transactions for demo accounts since their last sync, like a bank refresh. */
    fun sync(data: AppData, today: LocalDate, now: Long): AppData {
        val rules = data.rules
        val added = mutableListOf<Txn>()
        val accounts = data.accounts.map { a ->
            if (a.source != "demo") return@map a
            if (a.type == AccountType.INVESTMENT) {
                val drift = Rng(now / 3_600_000 + a.id.hashCode()).cents(-0.4, 0.6) // percent * 100
                return@map a.copy(balance = a.balance + a.balance * drift / 10_000, lastSynced = now)
            }
            val last = java.time.Instant.ofEpochMilli(a.lastSynced).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
            val fresh = if (last.isBefore(today)) generate(a, last.plusDays(1), today, now / 86_400_000, light = a.id.startsWith("sbx-")) else emptyList()
            val withRules = fresh.map { RulesEngine.apply(it.copy(createdAt = now), rules) }
            added += withRules
            a.copy(balance = a.balance + withRules.sumOf { it.amount }, lastSynced = now)
        }
        // Pending charges settle after two days.
        val cutoff = today.minusDays(2).toString()
        val settled = data.txns.map { if (it.pending && it.date < cutoff) it.copy(pending = false) else it }
        return data.copy(accounts = accounts, txns = settled + added)
    }

    val sandboxBanks = listOf("Bayview Credit Union", "Pioneer National Bank", "Cedar Federal", "Lakeshore Bank", "Meridian Trust", "Granite State Bank")

    /** Accounts "found" when linking a sandbox bank. */
    fun sandboxAccounts(bank: String, now: Long): List<Account> {
        val r = Rng(bank.hashCode().toLong() + now % 1000)
        fun mask() = (1000 + (r.next() * 8999).toInt()).toString()
        return listOf(
            Account("sbx-" + newId(), "Checking", bank, AccountType.CHECKING, mask(), r.cents(900.0, 3200.0), source = "demo", lastSynced = now),
            Account("sbx-" + newId(), "Cash Back Card", bank, AccountType.CREDIT, mask(), -r.cents(150.0, 900.0), creditLimit = 5_000_00, source = "demo", lastSynced = now),
            Account("sbx-" + newId(), "Savings", bank, AccountType.SAVINGS, mask(), r.cents(2000.0, 9000.0), source = "demo", lastSynced = now),
        )
    }

    /** 60 days of history for newly linked sandbox accounts. */
    fun sandboxHistory(accounts: List<Account>, rules: List<Rule>, today: LocalDate, now: Long): List<Txn> =
        accounts.flatMap { generate(it, today.minusDays(60), today, now, light = true) }
            .map { RulesEngine.apply(it.copy(createdAt = now), rules) }
}
