package app.kod.field.jobs

import app.kod.field.resources.*
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.StringResource
import kotlin.time.Instant

/** The currencies a business can quote in. The database checks the same codes. */
@Serializable
enum class Currency(val code: String) {
    ARS("ARS"),
    USD("USD"),
    EUR("EUR"),
    ;

    /** "$", "US$" or "€", put before amounts. */
    val symbol: String get() = when (this) {
        ARS -> "$"
        USD -> "US$"
        EUR -> "€"
    }

    /** Argentine pesos and euros are written 1.234,56; dollars 1,234.56. */
    internal val decimalComma: Boolean get() = this != USD

    companion object {
        fun fromCode(code: String?): Currency = entries.firstOrNull { it.code == code } ?: ARS
    }
}

/**
 * Amounts are kept in cents (Long) everywhere, so nothing is lost to floating point. One place to
 * revisit when the app speaks Spanish and English (M7).
 */
object Money {
    const val MAX_CENTS = 1_000_000_000L

    /** "$ 1.234,56", "€ 1.234,56", "US$ 1,234.56". */
    fun format(cents: Long, currency: Currency): String = currency.symbol + " " + plain(cents, currency)

    /** "1.234,56" (or "1,234.56" for dollars), without the symbol, as typed in a form. */
    fun plain(cents: Long, currency: Currency): String {
        val (thousands, decimal) = if (currency.decimalComma) '.' to ',' else ',' to '.'
        val sign = if (cents < 0) "-" else ""
        val abs = if (cents < 0) -cents else cents
        val whole = (abs / 100).toString().reversed().chunked(3).joinToString(thousands.toString()).reversed()
        return sign + whole + decimal + (abs % 100).toString().padStart(2, '0')
    }

    /**
     * Cents from what the user typed: "1234", "1234,5", "1.234,56", "1,234.56", "12.345" (twelve
     * thousand). Null when it isn't an amount or is over [MAX_CENTS].
     */
    fun parse(text: String): Long? {
        val cleaned = text.trim().removePrefix("US$").removePrefix("$").removePrefix("€").trim()
        return Decimals.parseHundredths(cleaned)?.takeIf { it <= MAX_CENTS }
    }
}

/** Quantities in hundredths: 150 is 1.5. */
object Quantity {
    const val MAX = 999_999L

    fun parse(text: String): Long? = Decimals.parseHundredths(text.trim())?.takeIf { it in 1..MAX }

    /** "1", "1,5" or "1,25" ("1.5" for dollars). */
    fun format(hundredths: Long, currency: Currency): String = Decimals.formatHundredths(hundredths, currency)
}

/** Tax rates in basis points: 2100 is 21%. */
object TaxRate {
    const val MAX_BP = 10_000
    const val COMMON_BP = 2100

    /** Basis points from a percentage as typed: "21", "10,5". Empty means no tax. */
    fun parse(text: String): Int? {
        val value = text.trim().removeSuffix("%").trim()
        if (value.isEmpty()) return 0
        return Decimals.parseHundredths(value)?.takeIf { it <= MAX_BP }?.toInt()
    }

    /** "21", "10,5": the number without the % sign. */
    fun format(bp: Int, currency: Currency): String = Decimals.formatHundredths(bp.toLong(), currency)
}

/** Reading and writing numbers with up to two decimals, in either comma or dot style. */
internal object Decimals {
    /** Enough digits for any limit used here, so nothing overflows. */
    private const val MAX_DIGITS = 13

    /**
     * When both "." and "," appear, the last one is the decimal separator. A single separator
     * followed by exactly three digits separates thousands; repeated separators always do.
     */
    fun parseHundredths(text: String): Long? {
        if (text.isEmpty() || text.any { !it.isDigit() && it != '.' && it != ',' }) return null
        val lastDot = text.lastIndexOf('.')
        val lastComma = text.lastIndexOf(',')
        val whole: String
        val fraction: String
        when {
            lastDot < 0 && lastComma < 0 -> { whole = text; fraction = "" }
            lastDot >= 0 && lastComma >= 0 -> {
                val decimal = if (lastDot > lastComma) '.' else ','
                val thousands = if (decimal == '.') ',' else '.'
                val at = text.lastIndexOf(decimal)
                if (text.count { it == decimal } != 1) return null
                whole = groups(text.substring(0, at), thousands) ?: return null
                fraction = text.substring(at + 1)
            }
            else -> {
                val separator = if (lastDot >= 0) '.' else ','
                val parts = text.split(separator)
                if (parts.size > 2 || parts[1].length == 3) {
                    whole = groups(text, separator) ?: return null
                    fraction = ""
                } else {
                    whole = parts[0]
                    fraction = parts[1]
                }
            }
        }
        if (fraction.length > 2 || (fraction.isEmpty() && text.lastOrNull()?.isDigit() == false)) return null
        if (whole.isEmpty() && fraction.isEmpty()) return null
        if (whole.length > MAX_DIGITS) return null
        return (whole.ifEmpty { "0" }.toLong()) * 100 + fraction.padEnd(2, '0').ifEmpty { "00" }.toLong()
    }

    /** "1.234.567" → "1234567"; null unless every group after the first has three digits. */
    private fun groups(text: String, separator: Char): String? {
        val parts = text.split(separator)
        if (parts.first().isEmpty() || parts.first().length > 3 && parts.size > 1) return null
        if (parts.drop(1).any { it.length != 3 }) return null
        return parts.joinToString("")
    }

    fun formatHundredths(value: Long, currency: Currency): String {
        val whole = value / 100
        val fraction = value % 100
        if (fraction == 0L) return whole.toString()
        val digits = fraction.toString().padStart(2, '0').trimEnd('0')
        return whole.toString() + (if (currency.decimalComma) ',' else '.') + digits
    }
}

/** One line of a quote. */
@Serializable
data class QuoteItem(val description: String, val quantityHundredths: Long, val unitPriceCents: Long) {
    val amountCents: Long get() = QuoteMath.amount(quantityHundredths, unitPriceCents)
}

data class QuoteTotals(val subtotalCents: Long, val taxCents: Long, val totalCents: Long)

/** The same arithmetic as the database: half up to the cent (every value is ≥ 0). */
object QuoteMath {
    fun amount(quantityHundredths: Long, unitPriceCents: Long): Long = (quantityHundredths * unitPriceCents + 50) / 100

    fun tax(subtotalCents: Long, taxRateBp: Int): Long = (subtotalCents * taxRateBp + 5000) / 10000

    fun totals(items: List<QuoteItem>, taxRateBp: Int): QuoteTotals {
        val subtotal = items.sumOf { it.amountCents }
        val tax = tax(subtotal, taxRateBp)
        return QuoteTotals(subtotal, tax, subtotal + tax)
    }
}

enum class QuoteStatus(val key: String, val label: StringResource) {
    Draft("draft", Res.string.quote_status_draft),
    Sent("sent", Res.string.quote_status_sent),
    Accepted("accepted", Res.string.quote_status_accepted),
    Declined("declined", Res.string.quote_status_declined),
    ;

    companion object {
        fun fromKey(key: String): QuoteStatus = entries.firstOrNull { it.key == key } ?: Draft
    }
}

/** A saved quote. Amounts were worked out by the server. */
data class Quote(
    val id: String,
    val jobId: String,
    val number: Int,
    val status: QuoteStatus,
    val currency: Currency,
    val taxRateBp: Int,
    val notes: String?,
    val validUntil: LocalDate,
    val items: List<QuoteItem>,
    val totals: QuoteTotals,
    val createdAt: Instant,
) {
    /** "Q-0007". */
    val label: String get() = Quotes.label(number)
}

/** What the quote form sends. */
data class QuoteDraft(
    val jobId: String,
    val items: List<QuoteItem>,
    val taxRateBp: Int,
    val notes: String,
    val validUntil: LocalDate,
) {
    fun validate(): JobError? = when {
        items.size !in 1..Quotes.MAX_ITEMS -> JobError.InvalidItems
        items.any { it.description.trim().length !in 1..Quotes.MAX_DESCRIPTION } -> JobError.InvalidItemDescription
        items.any { it.quantityHundredths !in 1..Quantity.MAX } -> JobError.InvalidQuantity
        items.any { it.unitPriceCents !in 0..Money.MAX_CENTS } -> JobError.InvalidUnitPrice
        taxRateBp !in 0..TaxRate.MAX_BP -> JobError.InvalidTaxRate
        notes.trim().length > Quotes.MAX_NOTES -> JobError.InvalidQuoteNotes
        else -> null
    }
}

/** Limits that mirror the database. */
object Quotes {
    const val MAX_ITEMS = 50
    const val MAX_DESCRIPTION = 200
    const val MAX_NOTES = 2000
    const val VALID_DAYS = 15

    fun label(number: Int): String = "Q-" + number.toString().padStart(4, '0')

    fun defaultValidUntil(today: LocalDate): LocalDate = today.plus(VALID_DAYS, DateTimeUnit.DAY)

    /** "1.5" style quantity for the server, which keeps two decimals. */
    fun quantityForServer(hundredths: Long): String =
        (hundredths / 100).toString() + "." + (hundredths % 100).toString().padStart(2, '0')
}
