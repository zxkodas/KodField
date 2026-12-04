package app.kod.field.jobs

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class QuotesTest {

    @Test
    fun moneyIsWrittenTheWayEachCurrencyIs() {
        assertEquals("$ 1.234,56", Money.format(123_456, Currency.ARS))
        assertEquals("€ 1.234,56", Money.format(123_456, Currency.EUR))
        assertEquals("US$ 1,234.56", Money.format(123_456, Currency.USD))
        assertEquals("$ 0,05", Money.format(5, Currency.ARS))
        assertEquals("$ 1.000.000,00", Money.format(100_000_000, Currency.ARS))
        assertEquals("12.345,67", Money.plain(1_234_567, Currency.ARS))
    }

    @Test
    fun moneyIsReadInEitherStyle() {
        assertEquals(123_400, Money.parse("1234"))
        assertEquals(123_450, Money.parse("1234,5"))
        assertEquals(123_456, Money.parse("1.234,56"))
        assertEquals(123_456, Money.parse("1,234.56"))
        assertEquals(1_234_500, Money.parse("12.345"))
        assertEquals(123_400_000, Money.parse("1.234.000"))
        assertEquals(50, Money.parse(",5"))
        assertEquals(250_000, Money.parse(" $ 2500 "))
        assertEquals(0, Money.parse("0"))
    }

    @Test
    fun badAmountsAreRefused() {
        assertNull(Money.parse(""))
        assertNull(Money.parse("abc"))
        assertNull(Money.parse("-5"))
        assertNull(Money.parse("12,3,4"))
        assertNull(Money.parse("1,2.3"))
        assertNull(Money.parse("12,345.6.7"))
        assertNull(Money.parse("1234.567"))
        assertNull(Money.parse(",5,6,7"))
        assertNull(Money.parse("12,"))
        assertNull(Money.parse("1,234,5"))
        assertEquals(Money.MAX_CENTS, Money.parse("10.000.000"))
        assertNull(Money.parse("10.000.000,01"))
    }

    @Test
    fun quantitiesHaveUpToTwoDecimals() {
        assertEquals(100, Quantity.parse("1"))
        assertEquals(150, Quantity.parse("1,5"))
        assertEquals(150, Quantity.parse("1.5"))
        assertEquals(125, Quantity.parse("1,25"))
        assertNull(Quantity.parse("0"))
        assertNull(Quantity.parse("1,2555"))
        assertEquals(125_500, Quantity.parse("1.255"))
        assertNull(Quantity.parse("10.000"))
        assertEquals("1", Quantity.format(100, Currency.ARS))
        assertEquals("1,5", Quantity.format(150, Currency.ARS))
        assertEquals("1.5", Quantity.format(150, Currency.USD))
        assertEquals("0,05", Quantity.format(5, Currency.EUR))
    }

    @Test
    fun taxRatesAreReadAsPercentages() {
        assertEquals(2100, TaxRate.parse("21"))
        assertEquals(2100, TaxRate.parse("21 %"))
        assertEquals(1050, TaxRate.parse("10,5"))
        assertEquals(0, TaxRate.parse(""))
        assertNull(TaxRate.parse("101"))
        assertEquals("21", TaxRate.format(2100, Currency.ARS))
        assertEquals("10,5", TaxRate.format(1050, Currency.ARS))
    }

    @Test
    fun roundingMatchesTheDatabase() {
        // 1,5 x $ 3,33 = $ 5,00 (4,995 rounds up) and 21% of $ 5,00 = $ 1,05
        val item = QuoteItem("Gas", 150, 333)
        assertEquals(500, item.amountCents)
        assertEquals(QuoteTotals(500, 105, 605), QuoteMath.totals(listOf(item), 2100))
        assertEquals(QuoteTotals(500, 0, 500), QuoteMath.totals(listOf(item), 0))
        // Half a cent of tax rounds up: 21% of 0,50 = 0,105
        assertEquals(11, QuoteMath.tax(50, 2100))
    }

    @Test
    fun thePhoneTestQuoteAddsUp() {
        val items = listOf(
            QuoteItem("Service visit", 100, 2_500_000),
            QuoteItem("Gas refill R410A", 150, 1_234_567),
            QuoteItem("Filter", 200, 350_000),
        )
        assertEquals(QuoteTotals(5_051_851, 1_060_889, 6_112_740), QuoteMath.totals(items, 2100))
    }

    @Test
    fun theLargestQuoteDoesNotOverflow() {
        val items = List(Quotes.MAX_ITEMS) { QuoteItem("Big", Quantity.MAX, Money.MAX_CENTS) }
        val totals = QuoteMath.totals(items, TaxRate.MAX_BP)
        assertEquals(totals.subtotalCents, totals.taxCents)
    }

    @Test
    fun draftsAreChecked() {
        val ok = QuoteDraft("j1", listOf(QuoteItem("Visit", 100, 0)), 0, "", LocalDate(2026, 12, 18))
        assertNull(ok.validate())
        assertEquals(JobError.InvalidItems, ok.copy(items = emptyList()).validate())
        assertEquals(JobError.InvalidItems, ok.copy(items = List(51) { QuoteItem("x", 100, 1) }).validate())
        assertEquals(JobError.InvalidItemDescription, ok.copy(items = listOf(QuoteItem("  ", 100, 1))).validate())
        assertEquals(JobError.InvalidItemDescription, ok.copy(items = listOf(QuoteItem("x".repeat(201), 100, 1))).validate())
        assertEquals(JobError.InvalidQuantity, ok.copy(items = listOf(QuoteItem("x", 0, 1))).validate())
        assertEquals(JobError.InvalidUnitPrice, ok.copy(items = listOf(QuoteItem("x", 100, Money.MAX_CENTS + 1))).validate())
        assertEquals(JobError.InvalidTaxRate, ok.copy(taxRateBp = 10_001).validate())
        assertEquals(JobError.InvalidQuoteNotes, ok.copy(notes = "x".repeat(2001)).validate())
    }

    @Test
    fun quotesAreLabelledAndValidForFifteenDays() {
        assertEquals("Q-0007", Quotes.label(7))
        assertEquals("Q-12345", Quotes.label(12345))
        assertEquals(LocalDate(2026, 12, 18), Quotes.defaultValidUntil(LocalDate(2026, 12, 3)))
        assertEquals("1.50", Quotes.quantityForServer(150))
        assertEquals("0.05", Quotes.quantityForServer(5))
    }

    @Test
    fun serverErrorsMapToMessages() {
        assertEquals(JobError.InvalidItems, JobError.fromServerMessage("invalid_items"))
        assertEquals(JobError.InvalidItemDescription, JobError.fromServerMessage("violates check constraint \"invalid_item_description\""))
        assertEquals(JobError.InvalidQuantity, JobError.fromServerMessage("violates check constraint \"invalid_quantity\""))
        assertEquals(JobError.InvalidTaxRate, JobError.fromServerMessage("invalid_tax_rate"))
        assertEquals(JobError.InvalidTaxId, JobError.fromServerMessage("violates check constraint \"invalid_tax_id\""))
        assertEquals(JobError.QuoteNotFound, JobError.fromServerMessage("quote_not_found"))
        assertEquals(JobError.InvalidEmail, JobError.fromServerMessage("violates check constraint \"invalid_email\""))
        assertEquals(JobError.InvalidLogo, JobError.fromServerMessage("violates check constraint \"invalid_logo_path\""))
        assertEquals(JobError.InvalidBusinessName, JobError.fromServerMessage("violates check constraint \"companies_name_check\""))
        assertEquals(JobError.NotFound, JobError.fromServerMessage("job_not_found"))
        assertEquals(JobError.InvalidDescription, JobError.fromServerMessage("invalid_description"))
    }
}
