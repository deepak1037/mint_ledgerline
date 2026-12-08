package app.ledgerline.core

import java.util.Locale
import kotlin.math.abs

object RulesEngine {

    /** Built-in rules: common merchants, so most transactions arrive categorized. Users can edit or delete them. */
    private val builtInTable: List<Triple<String, String, String>> = listOf(
        Triple("PAYROLL", "Paycheck", ""), Triple("DIR DEP", "Paycheck", ""), Triple("DIRECT DEP", "Paycheck", ""),
        Triple("INTEREST PAID", "Interest", "Interest paid"), Triple("INTEREST PAYMENT", "Interest", "Interest paid"),
        Triple("DIVIDEND", "Dividends", "Dividend"),
        Triple("INTEREST CHARGE", "Interest charged", "Interest charged"),
        Triple("LATE FEE", "Late fees", "Late fee"), Triple("OVERDRAFT", "Bank fees", "Overdraft fee"),
        Triple("MONTHLY SERVICE FEE", "Bank fees", "Monthly service fee"), Triple("ATM FEE", "Bank fees", "ATM fee"),
        Triple("ATM", "Cash & ATM", "ATM withdrawal"),
        Triple("PAYMENT THANK YOU", "Credit card payment", "Payment received"),
        Triple("AUTOPAY PAYMENT", "Credit card payment", "Card autopay"),
        Triple("CARD PAYMENT", "Credit card payment", ""), Triple("CRCARDPMT", "Credit card payment", ""),
        Triple("TRANSFER", "Transfer", ""), Triple("XFER", "Transfer", ""),
        Triple("ZELLE", "Transfer", ""), Triple("VENMO", "Transfer", "Venmo"),
        Triple("AUTO LOAN", "Car payment", ""), Triple("MORTGAGE", "Mortgage", ""), Triple("RENT", "Rent", ""),
        Triple("PG&E", "Utilities", "PG&E"), Triple("CON ED", "Utilities", "Con Edison"), Triple("DUKE ENERGY", "Utilities", "Duke Energy"),
        Triple("WATER", "Utilities", ""), Triple("ELECTRIC", "Utilities", ""),
        Triple("XFINITY", "Internet", "Xfinity"), Triple("COMCAST", "Internet", "Comcast"), Triple("SPECTRUM", "Internet", "Spectrum"),
        Triple("AT&T", "Phone", "AT&T"), Triple("VERIZON", "Phone", "Verizon"), Triple("T-MOBILE", "Phone", "T-Mobile"),
        Triple("GEICO", "Auto insurance", "GEICO"), Triple("PROGRESSIVE", "Auto insurance", "Progressive"), Triple("STATE FARM", "Insurance", "State Farm"),
        Triple("NETFLIX", "Streaming", "Netflix"), Triple("HULU", "Streaming", "Hulu"), Triple("DISNEY PLUS", "Streaming", "Disney+"),
        Triple("SPOTIFY", "Music", "Spotify"), Triple("YOUTUBE", "Streaming", "YouTube"), Triple("HBO", "Streaming", "Max"),
        Triple("APPLE.COM/BILL", "Subscriptions", "Apple"), Triple("GOOGLE *", "Subscriptions", "Google"),
        Triple("AMAZON PRIME", "Subscriptions", "Amazon Prime"), Triple("PRIME VIDEO", "Streaming", "Prime Video"),
        Triple("AMAZON", "General merchandise", "Amazon"), Triple("AMZN", "General merchandise", "Amazon"),
        Triple("WALMART", "General merchandise", "Walmart"), Triple("TARGET", "General merchandise", "Target"), Triple("COSTCO", "Groceries", "Costco"),
        Triple("WHOLE FOODS", "Groceries", "Whole Foods"), Triple("TRADER JOE", "Groceries", "Trader Joe's"), Triple("SAFEWAY", "Groceries", "Safeway"),
        Triple("KROGER", "Groceries", "Kroger"), Triple("ALDI", "Groceries", "Aldi"), Triple("PUBLIX", "Groceries", "Publix"), Triple("H-E-B", "Groceries", "H-E-B"),
        Triple("STARBUCKS", "Coffee", "Starbucks"), Triple("DUNKIN", "Coffee", "Dunkin'"), Triple("BLUE BOTTLE", "Coffee", "Blue Bottle"), Triple("PEETS", "Coffee", "Peet's Coffee"),
        Triple("DOORDASH", "Food delivery", "DoorDash"), Triple("UBER EATS", "Food delivery", "Uber Eats"), Triple("GRUBHUB", "Food delivery", "Grubhub"), Triple("INSTACART", "Groceries", "Instacart"),
        Triple("UBER", "Rideshare", "Uber"), Triple("LYFT", "Rideshare", "Lyft"),
        Triple("CHIPOTLE", "Restaurants", "Chipotle"), Triple("MCDONALD", "Restaurants", "McDonald's"), Triple("SWEETGREEN", "Restaurants", "Sweetgreen"),
        Triple("CHICK-FIL-A", "Restaurants", "Chick-fil-A"), Triple("PANERA", "Restaurants", "Panera"), Triple("SUBWAY", "Restaurants", "Subway"),
        Triple("SHELL", "Gas", "Shell"), Triple("CHEVRON", "Gas", "Chevron"), Triple("EXXON", "Gas", "Exxon"), Triple("BP#", "Gas", "BP"), Triple("76 -", "Gas", "76"),
        Triple("PARKING", "Parking", ""), Triple("PARKMOBILE", "Parking", "ParkMobile"),
        Triple("CVS", "Pharmacy", "CVS"), Triple("WALGREENS", "Pharmacy", "Walgreens"),
        Triple("PLANET FITNESS", "Fitness", "Planet Fitness"), Triple("EQUINOX", "Fitness", "Equinox"), Triple("PELOTON", "Fitness", "Peloton"),
        Triple("BEST BUY", "Electronics", "Best Buy"), Triple("APPLE STORE", "Electronics", "Apple Store"),
        Triple("DELTA AIR", "Flights", "Delta"), Triple("UNITED AIR", "Flights", "United"), Triple("AMERICAN AIR", "Flights", "American Airlines"), Triple("SOUTHWEST", "Flights", "Southwest"),
        Triple("MARRIOTT", "Hotels", "Marriott"), Triple("HILTON", "Hotels", "Hilton"), Triple("AIRBNB", "Hotels", "Airbnb"),
        Triple("AMC ", "Movies & events", "AMC Theatres"), Triple("TICKETMASTER", "Movies & events", "Ticketmaster"),
        Triple("STEAM", "Games", "Steam"), Triple("PLAYSTATION", "Games", "PlayStation"), Triple("NINTENDO", "Games", "Nintendo"),
        Triple("IRS", "Federal tax", "IRS"),
    )

    fun builtIns(): List<Rule> = builtInTable.mapIndexed { i, (m, c, r) ->
        Rule(id = "builtin-$i", contains = m, category = c, rename = r, builtIn = true, order = 1000 + i)
    }

    fun matches(rule: Rule, t: Txn): Boolean {
        if (rule.contains.isBlank()) return false
        if (!t.raw.uppercase(Locale.US).contains(rule.contains.uppercase(Locale.US))) return false
        val a = abs(t.amount)
        if (rule.minAmount != null && a < rule.minAmount) return false
        if (rule.maxAmount != null && a > rule.maxAmount) return false
        return true
    }

    /**
     * Categorizes and renames one transaction. Anything the user set by hand is kept.
     * Positive amounts that no rule claims become "Other income".
     */
    fun apply(t: Txn, rules: List<Rule>): Txn {
        val rule = rules.sortedBy { it.order }.firstOrNull { matches(it, t) }
        val name = when {
            t.userName -> t.name
            rule != null && rule.rename.isNotBlank() -> rule.rename
            else -> cleanName(t.raw)
        }
        val cat = when {
            t.userCategory -> t.category
            rule != null -> rule.category
            t.amount > 0 -> "Other income"
            else -> Categories.UNCATEGORIZED
        }
        return t.copy(name = name, category = cat)
    }

    fun applyAll(txns: List<Txn>, rules: List<Rule>): List<Txn> {
        val sorted = rules.sortedBy { it.order }
        return txns.map { apply(it, sorted) }
    }

    /** Turns "SQ *BLUE BOTTLE #123 OAKLAND CA" into "Sq Blue Bottle". */
    fun cleanName(raw: String): String {
        var s = raw.replace(Regex("[*#].*?(?=\\s|$)"), " ")
        s = s.replace(Regex("\\b\\d{3,}\\b.*$"), "")
        s = s.replace(Regex("\\s{2,}"), " ").trim()
        if (s.isBlank()) s = raw.trim()
        return titleCase(s).take(40)
    }

    /** The text a new rule should match, suggested from a transaction: its merchant words without store numbers. */
    fun suggestKey(raw: String): String {
        val s = raw.uppercase(Locale.US).replace(Regex("[#*].*$"), "").replace(Regex("\\d{3,}.*$"), "").trim()
        val words = s.split(Regex("\\s+")).filter { it.isNotBlank() }
        return words.take(3).joinToString(" ").ifBlank { raw.trim().uppercase(Locale.US) }
    }
}
