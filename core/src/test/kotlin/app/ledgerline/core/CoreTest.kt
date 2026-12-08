package app.ledgerline.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CoreTest {
    private val today = LocalDate.of(2026, 12, 8)
    private val now = today.atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val demo = Demo.seed(today, now)

    private fun tx(raw: String, amt: Long, date: String = "2026-12-03", acct: String = "a") =
        Txn(newId(), acct, date, raw, "", amt)

    @Test fun moneyParsesAndFormats() {
        assertEquals(123456L, Money.parse("$1,234.56"))
        assertEquals(-1200L, Money.parse("(12.00)"))
        assertEquals(-450L, Money.parse("-4.5"))
        assertEquals(null, Money.parse("abc"))
        assertEquals("$1,234.56", Money.format(123456))
        assertEquals("−$12.00", Money.format(-1200))
        assertEquals("$1,235", Money.format(123456, cents = false))
    }

    @Test fun rulesCategorizeAndUserEditsWin() {
        val rules = Demo.rulesWithBuiltIns()
        val a = RulesEngine.apply(tx("UBER EATS ORDER 22", -2500), rules)
        assertEquals("Food delivery", a.category); assertEquals("Uber Eats", a.name)
        val b = RulesEngine.apply(tx("UBER *TRIP", -1800), rules)
        assertEquals("Rideshare", b.category)
        val c = RulesEngine.apply(tx("MYSTERY SHOP 1234", -999), rules)
        assertEquals(Categories.UNCATEGORIZED, c.category)
        val refund = RulesEngine.apply(tx("SOME REFUND", 999), rules)
        assertEquals("Other income", refund.category)
        val user = RulesEngine.apply(tx("STARBUCKS 1", -500).copy(category = "Gifts", userCategory = true), rules)
        assertEquals("Gifts", user.category)
        val custom = listOf(Rule("u", "starbucks", "Restaurants", "Team coffee", order = -1)) + rules
        assertEquals("Team coffee", RulesEngine.apply(tx("STARBUCKS 1", -500), custom).name)
        assertEquals("BLUE BOTTLE COFFEE", RulesEngine.suggestKey("BLUE BOTTLE COFFEE #123 SF"))
    }

    @Test fun amountLimitsOnRules() {
        val r = listOf(Rule("x", "AMAZON", "Electronics", minAmount = 200_00, order = -1)) + RulesEngine.builtIns()
        assertEquals("Electronics", RulesEngine.apply(tx("AMAZON MKTPL", -300_00), r).category)
        assertEquals("General merchandise", RulesEngine.apply(tx("AMAZON MKTPL", -30_00), r).category)
    }

    @Test fun demoDataLooksReal() {
        assertTrue("txns ${demo.txns.size}", demo.txns.size > 300)
        val l = Ledger(demo)
        val uncategorized = demo.txns.count { it.category == Categories.UNCATEGORIZED }
        assertTrue("too many uncategorized: $uncategorized", uncategorized < 16)
        val nov = l.spent("2026-11")
        assertTrue("November spending $nov", nov in 3_000_00..9_000_00)
        assertEquals(5_700_00L, l.income("2026-11") - demo.txns.filter { it.date.startsWith("2026-11") && it.category == "Interest" }.sumOf { it.amount })
        assertTrue("nw ${l.netWorth()}", l.netWorth().net > 100_000_00)
        assertEquals(12, l.netWorthSeries(today).size)
    }

    @Test fun transfersAndHiddenDontCountAsSpending() {
        val data = AppData(accounts = listOf(Account("a", "C", "B", AccountType.CHECKING, balance = 0)), txns = listOf(
            tx("X", -100_00).copy(category = "Groceries"),
            tx("Y", -500_00).copy(category = "Transfer"),
            tx("Z", -50_00).copy(category = "Groceries", hidden = true),
            tx("R", 20_00).copy(category = "Groceries"),
        ))
        assertEquals(80_00L, Ledger(data).spent("2026-12"))
        assertEquals(80_00L, Ledger(data).spent("2026-12", "Food"))
    }

    @Test fun budgetsRolloverAndEverythingElse() {
        val acct = listOf(Account("a", "C", "B", AccountType.CHECKING, balance = 0))
        val txns = listOf(
            tx("G1", -300_00, "2026-11-04").copy(category = "Groceries"),
            tx("G2", -100_00, "2026-12-02").copy(category = "Groceries"),
            tx("M", -40_00, "2026-12-02").copy(category = "Movies & events"),
        )
        val budgets = listOf(Budget("b1", "Groceries", 400_00, rollover = true), Budget("b2", Budgets.EVERYTHING_ELSE, 100_00))
        val l = Ledger(AppData(accounts = acct, txns = txns, budgets = budgets))
        val g = l.budgetStatus(budgets[0], "2026-12")
        assertEquals(500_00L, g.available) // 400 + 100 left over from November
        assertEquals(400_00L, g.left)
        assertEquals(40_00L, l.budgetStatus(budgets[1], "2026-12").spent)
    }

    @Test fun billsKnowWhatIsPaidAndDue() {
        val due = BillMath.upcoming(demo, today).associateBy { it.bill.name }
        // Rent was paid on Dec 1, so the next one is January 1.
        assertEquals(LocalDate.of(2027, 1, 1), due["Rent"]!!.date)
        assertEquals(LocalDate.of(2026, 12, 12), due["Verizon"]!!.date)
        assertEquals(BillMath.State.UPCOMING, due["Verizon"]!!.state)
        assertTrue(due["Rewards Visa"]!!.amount > 0)
        assertEquals(LocalDate.of(2027, 3, 14), due["Amazon Prime"]!!.date)
        val soon = BillMath.status(demo.bills.first { it.name == "Verizon" }, LocalDate.of(2026, 12, 10), demo)
        assertEquals(BillMath.State.DUE_SOON, soon.state)
    }

    @Test fun overdueBillWhenNoPayment() {
        val b = Bill("b", "Gym", 30_00, dueDay = 2, match = "GYM CLUB")
        val s = BillMath.status(b, today, AppData(bills = listOf(b)))
        assertEquals(BillMath.State.OVERDUE, s.state)
        val paid = BillMath.status(b.copy(paidCycles = listOf("2026-12-02")), today, AppData())
        assertEquals(BillMath.State.UPCOMING, paid.state)
        assertEquals(LocalDate.of(2027, 1, 2), paid.date)
    }

    @Test fun recurringChargesAreFound() {
        val names = BillMath.detectRecurring(demo, today).map { it.name }
        assertTrue(names.toString(), names.containsAll(listOf("Netflix", "Spotify", "Planet Fitness")))
        assertFalse(names.contains("Verizon"))
    }

    @Test fun alertsCoverTheBasics() {
        val alerts = Alerts.compute(demo, today)
        assertTrue(alerts.isNotEmpty())
        val ids = alerts.map { it.id }
        val dismissed = Alerts.compute(demo.copy(dismissedAlerts = ids), today)
        assertTrue(dismissed.isEmpty())
    }

    @Test fun csvImportWithHeaderAndDedupe() {
        val csv = """Date,Description,Amount
            |12/01/2026,"STARBUCKS STORE 1",-5.25
            |12/02/2026,ACME CORP PAYROLL,"2,850.00"
            |12/02/2026,MYSTERY,-10
            |bad,row,x
            |""".trimMargin()
        val p = StatementImport.parse(csv)
        assertTrue(p.mapping.valid)
        val r = StatementImport.build(p, p.mapping, "a", emptyList(), RulesEngine.builtIns(), 0)
        assertEquals(3, r.txns.size); assertEquals(1, r.badRows)
        assertEquals("Coffee", r.txns[0].category); assertEquals(-525L, r.txns[0].amount)
        assertEquals("Paycheck", r.txns[1].category)
        val again = StatementImport.build(p, p.mapping, "a", r.txns, RulesEngine.builtIns(), 0)
        assertEquals(0, again.txns.size); assertEquals(3, again.skippedDuplicates)
    }

    @Test fun csvCardStatementPositiveSpending() {
        val csv = "Transaction Date,Posted Date,Description,Category,Debit,Credit\n2026-12-01,2026-12-02,SHELL OIL,Gas,45.10,\n2026-12-03,2026-12-03,PAYMENT THANK YOU,,,500.00\n"
        val p = StatementImport.parse(csv)
        val r = StatementImport.build(p, p.mapping, "c", emptyList(), RulesEngine.builtIns(), 0)
        assertEquals(listOf(-4510L, 50000L), r.txns.map { it.amount })
        assertEquals("2026-12-01", r.txns[0].date)
        val amountOnly = "Date,Description,Amount\n2026-12-01,TARGET,25.00\n2026-12-02,WALMART,10.00\n"
        val p2 = StatementImport.parse(amountOnly)
        assertTrue(p2.mapping.flip)
    }

    @Test fun ofxImport() {
        val ofx = """OFXHEADER:100
            |<OFX><BANKMSGSRSV1><STMTTRNRS><STMTRS><BANKTRANLIST>
            |<STMTTRN><TRNTYPE>DEBIT<DTPOSTED>20261205120000<TRNAMT>-42.10<FITID>abc1<NAME>WHOLE FOODS MKT</STMTTRN>
            |<STMTTRN><TRNTYPE>CREDIT<DTPOSTED>20261206<TRNAMT>100.00<FITID>abc2<NAME>REFUND<MEMO>Store credit</STMTTRN>
            |</BANKTRANLIST></STMTRS></STMTTRNRS></BANKMSGSRSV1></OFX>""".trimMargin()
        val p = StatementImport.parse(ofx)
        assertTrue(p.isOfx)
        val r = StatementImport.build(p, p.mapping, "a", emptyList(), RulesEngine.builtIns(), 0)
        assertEquals(2, r.txns.size)
        assertEquals("Groceries", r.txns[0].category)
        assertEquals("2026-12-05", r.txns[0].date)
        assertEquals(1, StatementImport.build(p, p.mapping, "a", r.txns.take(1), RulesEngine.builtIns(), 0).txns.size)
    }

    @Test fun backupRoundTripAndWrongPassword() {
        val bytes = Backup.encrypt(demo, "correct horse")
        val back = Backup.decrypt(bytes, "correct horse")
        assertEquals(demo.txns.size, back.txns.size)
        assertEquals(demo.budgets, back.budgets)
        try { Backup.decrypt(bytes, "nope"); throw AssertionError("should fail") } catch (e: Backup.WrongPasswordException) {}
        try { Backup.decrypt("hello".toByteArray(), "x"); throw AssertionError("should fail") } catch (e: Backup.NotABackupException) {}
    }

    @Test fun trendsAndGoals() {
        val l = Ledger(demo)
        val cats = Trends.byCategory(l, Period.LAST_3.months(today))
        assertTrue(cats.first().amount >= cats.last().amount)
        assertEquals(1.0, cats.sumOf { it.share }, 0.001)
        val food = Trends.byCategory(l, Period.LAST_3.months(today), "Food")
        assertTrue(food.any { it.name == "Groceries" })
        val cum = Trends.cumulative(l, "2026-12", 8)
        assertEquals(31, cum.size); assertNotNull(cum[7]); assertEquals(null, cum[8])
        val g = demo.goals.map { l.goalStatus(it, today) }
        assertEquals(18_240_12L, g[0].progress)
        assertEquals(18_500_00L - 9_850_18L, g[2].progress)
        assertNotNull(g[1].monthlyNeeded)
    }

    @Test fun demoSyncAddsNewDays() {
        val tomorrow = today.plusDays(3)
        val synced = Demo.sync(demo, tomorrow, now + 3 * 86_400_000L)
        assertTrue(synced.txns.size > demo.txns.size)
        val card = synced.accounts.first { it.id == Demo.CARD }
        val before = demo.accounts.first { it.id == Demo.CARD }
        val delta = synced.txns.filter { it.accountId == Demo.CARD && it.date > today.toString() }.sumOf { it.amount }
        assertEquals(before.balance + delta, card.balance)
    }
}

class PlaidMergeTest {
    private fun obj(s: String) = kotlinx.serialization.json.Json.parseToJsonElement(s) as kotlinx.serialization.json.JsonObject

    @Test fun mergesAccountsTransactionsAndPendingUpdates() {
        val base = AppData(rules = RulesEngine.builtIns())
        val acct = obj("""{"account_id":"p1","name":"Plaid Checking","mask":"0000","type":"depository","subtype":"checking","balances":{"current":110.5}}""")
        val card = obj("""{"account_id":"p2","name":"Plaid Credit Card","mask":"3333","type":"credit","subtype":"credit card","balances":{"current":410,"limit":2000}}""")
        val t1 = obj("""{"transaction_id":"t1","account_id":"p2","date":"2026-12-05","name":"Starbucks","amount":4.33,"pending":true}""")
        val t2 = obj("""{"transaction_id":"t2","account_id":"p1","date":"2026-12-04","name":"INTRST PYMNT","amount":-4.22,"pending":false}""")
        val (d1, n1) = BankSync.merge(base, "item1", PlaidServer.SyncResult(listOf(acct, card), listOf(t1, t2), emptyList(), emptyList(), "First Platypus Bank"), 0)
        assertEquals(2, n1)
        val c = d1.accounts.first { it.plaidAccountId == "p2" }
        assertEquals(AccountType.CREDIT, c.type); assertEquals(-41000L, c.balance); assertEquals(200000L, c.creditLimit)
        val sb = d1.txns.first { it.externalId == "t1" }
        assertEquals(-433L, sb.amount); assertEquals("Coffee", sb.category); assertTrue(sb.pending)
        assertEquals(422L, d1.txns.first { it.externalId == "t2" }.amount)
        // The pending charge posts with a new id and a different amount (tip added).
        val posted = obj("""{"transaction_id":"t1b","pending_transaction_id":"t1","account_id":"p2","date":"2026-12-06","name":"Starbucks","amount":5.33,"pending":false}""")
        val (d2, n2) = BankSync.merge(d1, "item1", PlaidServer.SyncResult(listOf(card), listOf(posted), emptyList(), emptyList(), "First Platypus Bank"), 0)
        assertEquals(0, n2)
        assertEquals(2, d2.txns.size)
        assertEquals(-533L, d2.txns.first { it.externalId == "t1b" }.amount)
        val (d3, _) = BankSync.merge(d2, "item1", PlaidServer.SyncResult(emptyList(), emptyList(), emptyList(), listOf("t2"), "x"), 0)
        assertEquals(1, d3.txns.size)
    }
}
