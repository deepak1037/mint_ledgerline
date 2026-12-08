package app.ledgerline.core

import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

object Categories {
    const val UNCATEGORIZED = "Uncategorized"
    const val INCOME = "Income"
    const val TRANSFERS = "Transfers"

    /** Parent category to its subcategories. */
    val defaults: LinkedHashMap<String, List<String>> = linkedMapOf(
        INCOME to listOf("Paycheck", "Interest", "Dividends", "Refunds", "Other income"),
        "Housing" to listOf("Rent", "Mortgage", "Utilities", "Internet", "Home supplies", "Home insurance"),
        "Food" to listOf("Groceries", "Restaurants", "Coffee", "Food delivery", "Alcohol & bars"),
        "Transport" to listOf("Gas", "Rideshare", "Public transit", "Parking", "Auto insurance", "Car payment", "Car service"),
        "Shopping" to listOf("Clothing", "Electronics", "General merchandise", "Books", "Hobbies"),
        "Bills" to listOf("Phone", "Subscriptions", "Insurance"),
        "Entertainment" to listOf("Streaming", "Movies & events", "Games", "Music"),
        "Health" to listOf("Pharmacy", "Doctor", "Dentist", "Fitness"),
        "Travel" to listOf("Flights", "Hotels", "Rental car", "Vacation"),
        "Personal" to listOf("Cash & ATM", "Haircut", "Gifts", "Charity", "Education", "Kids", "Pets"),
        "Fees" to listOf("Bank fees", "Interest charged", "Late fees"),
        "Taxes" to listOf("Federal tax", "State tax", "Property tax"),
        TRANSFERS to listOf("Transfer", "Credit card payment", "Loan payment"),
        UNCATEGORIZED to listOf(UNCATEGORIZED),
    )

    /** Chart colours for each parent, as ARGB. Kept here so every screen agrees. */
    val colors: Map<String, Long> = mapOf(
        INCOME to 0xFF1D7FA6, "Housing" to 0xFF3B5BDB, "Food" to 0xFFFF2E7E, "Transport" to 0xFFF59F00,
        "Shopping" to 0xFF7950F2, "Bills" to 0xFF15AABF, "Entertainment" to 0xFFFD7E14, "Health" to 0xFF12B886,
        "Travel" to 0xFF4DABF7, "Personal" to 0xFFA9744F, "Fees" to 0xFF868E96, "Taxes" to 0xFF5C7CFA,
        TRANSFERS to 0xFFADB5BD, UNCATEGORIZED to 0xFFADB5BD,
    )

    fun tree(custom: List<CustomCategory>): LinkedHashMap<String, List<String>> {
        val out = LinkedHashMap<String, List<String>>()
        defaults.forEach { (p, subs) -> out[p] = subs + custom.filter { it.parent == p }.map { it.name } }
        return out
    }

    /** The parent of a category. A parent maps to itself. */
    fun parentOf(category: String, custom: List<CustomCategory> = emptyList()): String {
        if (defaults.containsKey(category)) return category
        defaults.forEach { (p, subs) -> if (category in subs) return p }
        custom.firstOrNull { it.name == category }?.let { return it.parent }
        return UNCATEGORIZED
    }

    fun colorOf(category: String, custom: List<CustomCategory> = emptyList()): Long =
        colors[parentOf(category, custom)] ?: 0xFFADB5BD
}

object Money {
    fun format(c: Cents, cents: Boolean = true, sign: Boolean = false): String {
        val neg = c < 0
        val a = abs(c)
        val whole = String.format(Locale.US, "%,d", a / 100)
        val body = if (cents) "$whole.${(a % 100).toString().padStart(2, '0')}" else {
            String.format(Locale.US, "%,d", (a + 50) / 100)
        }
        return when {
            neg -> "−$$body"
            sign && c > 0 -> "+$$body"
            else -> "$$body"
        }
    }

    fun short(c: Cents): String {
        val d = abs(c) / 100.0
        val s = when {
            d >= 1_000_000 -> String.format(Locale.US, "%.1fM", d / 1_000_000)
            d >= 10_000 -> String.format(Locale.US, "%.0fk", d / 1000)
            d >= 1_000 -> String.format(Locale.US, "%.1fk", d / 1000)
            else -> String.format(Locale.US, "%.0f", d)
        }
        return (if (c < 0) "−$" else "$") + s
    }

    /** Parses "$1,234.56", "(12.00)", "-4.5" into cents. Null when it is not a number. */
    fun parse(text: String): Cents? {
        var s = text.trim().replace("$", "").replace(",", "").replace(" ", "").replace("−", "-")
        if (s.isEmpty()) return null
        var neg = false
        if (s.startsWith("(") && s.endsWith(")")) { neg = true; s = s.substring(1, s.length - 1) }
        if (s.startsWith("-")) { neg = !neg; s = s.substring(1) } else if (s.startsWith("+")) s = s.substring(1)
        if (s.endsWith("-")) { neg = !neg; s = s.dropLast(1) }
        val v = s.toBigDecimalOrNull() ?: return null
        val c = v.movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).toLong()
        return if (neg) -c else c
    }
}

object Dates {
    private val iso = DateTimeFormatter.ISO_LOCAL_DATE
    fun parse(s: String): LocalDate = LocalDate.parse(s, iso)
    fun month(date: String): String = date.substring(0, 7)
    fun ym(month: String): YearMonth = YearMonth.parse(month)
    fun monthOf(d: LocalDate): String = YearMonth.from(d).toString()
    fun addMonths(month: String, n: Long): String = ym(month).plusMonths(n).toString()
    fun monthLabel(month: String, long: Boolean = false): String =
        ym(month).format(DateTimeFormatter.ofPattern(if (long) "MMMM yyyy" else "MMM", Locale.US))
    fun pretty(date: String): String = parse(date).format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US))
    fun short(date: String): String = parse(date).format(DateTimeFormatter.ofPattern("MMM d", Locale.US))
}

fun newId(): String = UUID.randomUUID().toString()

fun titleCase(s: String): String =
    s.lowercase(Locale.US).split(" ").filter { it.isNotBlank() }
        .joinToString(" ") { w -> w.replaceFirstChar { it.titlecase(Locale.US) } }
