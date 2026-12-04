package app.kod.field.pdf

import app.kod.field.jobs.ChecklistItem
import app.kod.field.jobs.Client
import app.kod.field.jobs.CompanyProfile
import app.kod.field.jobs.Currency
import app.kod.field.jobs.Job
import app.kod.field.jobs.JobStatus
import app.kod.field.jobs.Point
import app.kod.field.jobs.Quote
import app.kod.field.jobs.QuoteItem
import app.kod.field.jobs.QuoteMath
import app.kod.field.jobs.QuoteStatus
import app.kod.field.jobs.Signature
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class DocumentPdfTest {
    private val zone = TimeZone.UTC
    private val company = CompanyProfile("Clima Sur", "+54 11 5555-0000", "info@climasur.com", "Av. Siempre Viva 742", "30-71234567-8")
    private val client = Client("c1", "Laura Gomez", "11 5555 0001", "Calle Falsa 123")
    private val job = Job(
        "j1", "c1", "w1", "Fix AC", "Not cooling", Instant.parse("2026-12-03T12:00:00Z"),
        Instant.parse("2026-12-03T14:00:00Z"), JobStatus.Done,
    )

    private fun quote(items: List<QuoteItem>, taxBp: Int) = Quote(
        id = "q1", jobId = "j1", number = 7, status = QuoteStatus.Draft, currency = Currency.ARS,
        taxRateBp = taxBp, notes = "Prices include labour.", validUntil = LocalDate(2026, 12, 18),
        items = items, totals = QuoteMath.totals(items, taxBp), createdAt = Instant.parse("2026-12-03T15:00:00Z"),
    )

    private fun drawQuote(items: List<QuoteItem>, taxBp: Int): Pair<FakeCanvas, Int> {
        val canvas = FakeCanvas()
        val pages = QuotePdf.draw(canvas, QuotePdfData(englishLabels(), company, null, quote(items, taxBp), client, job, zone))
        return canvas to pages
    }

    @Test
    fun aQuoteShowsItsRowsAndTotals() {
        val (canvas, pages) = drawQuote(listOf(QuoteItem("Gas refill", 150, 333)), 2100)
        val texts = canvas.texts.map { it.text }
        assertEquals(1, pages)
        listOf(
            "Clima Sur", "QUOTE", "Q-0007", "Date: 3 Dec 2026", "Valid until: 18 Dec 2026", "Laura Gomez", "Fix AC",
            "Gas refill", "1,5", "$ 3,33", "$ 5,00", "Subtotal", "Tax (21%)", "$ 1,05", "Total", "$ 6,05",
            "Prices include labour.", "Tax ID: 30-71234567-8", "+54 11 5555-0000 · info@climasur.com",
            "Clima Sur · Quote Q-0007", "Page 1 of 1",
        ).forEach { assertTrue(it in texts, "\"$it\" is on the quote") }
    }

    @Test
    fun taxLinesAreHiddenWithoutTax() {
        val (canvas, _) = drawQuote(listOf(QuoteItem("Visit", 100, 2_500_000)), 0)
        val texts = canvas.texts.map { it.text }
        assertFalse("Subtotal" in texts)
        assertFalse(texts.any { it.startsWith("Tax (") })
        assertTrue("$ 25.000,00" in texts)
        assertEquals(1, texts.count { it == "Total" })
    }

    @Test
    fun aLongQuoteKeepsItsTotalsWithTheTable() {
        val items = List(45) { QuoteItem("Item $it " + "word ".repeat(it % 7), 100, 1000) }
        val (canvas, pages) = drawQuote(items, 2100)
        assertTrue(pages >= 2)
        assertEquals(pages, canvas.texts.count { it.text == "Description" }, "the header is on every page of the table")
        assertEquals(canvas.texts.last { it.text.startsWith("Item 44") }.page, canvas.pageOf("Total"))
        assertTrue(canvas.texts.any { it.text == "Page 1 of $pages" })
    }

    private val photo = PdfImage(800, 600, null)
    private val tall = PdfImage(600, 1200, null)

    private fun report(checklist: List<ChecklistItem>, before: List<PdfImage>, after: List<PdfImage>, signature: Signature?) =
        ReportPdfData(englishLabels(), company, PdfImage(300, 100, null), job, client, "Walter", checklist, before, after, signature, zone)

    @Test
    fun aReportShowsTheJob() {
        val canvas = FakeCanvas()
        val checklist = listOf(ChecklistItem("i1", "j1", "Clean filters", true, 0), ChecklistItem("i2", "j1", "Check gas", false, 1))
        ReportPdf.draw(canvas, report(checklist, listOf(photo), emptyList(), null))
        val texts = canvas.texts.map { it.text }
        listOf(
            "JOB REPORT", "3 Dec 2026", "Laura Gomez", "Fix AC", "When: 3 Dec 2026, 12:00–14:00", "Technician: Walter",
            "Status:", "Done","Work requested", "Not cooling", "Checklist (1/2 done)", "Clean filters", "Check gas", "Before",
            "Client signature", "Not signed",
        ).forEach { assertTrue(it in texts, "\"$it\" is on the report") }
        assertFalse("After" in texts, "no After heading without after photos")
        assertEquals(1, canvas.polylines.size, "one tick for the one done item")
        // The logo (300x100) fits 140 wide; the photo is a whole cell wide.
        assertEquals(140f, canvas.images.first().w)
        assertEquals(PdfLayout.MARGIN + 140f + 14f, canvas.texts.first { it.text == "Clima Sur" }.x)
        assertEquals(2, canvas.images.size)
    }

    @Test
    fun photosGoTwoPerRowAndTallOnesAreCapped() {
        val rows = ReportPdf.photoRows(listOf(photo, tall, photo), 40f, 515f)
        assertEquals(listOf(2, 1), rows.map { it.size })
        val (first, second) = rows[0].map { it.second }
        assertEquals(252.5f, first.width)
        assertEquals(252.5f * 0.75f, first.height)
        assertEquals(ReportPdf.PHOTO_MAX_HEIGHT, second.height)
        assertEquals(110f, second.width)
        assertEquals(40f + 252.5f + 10f, second.x)
    }

    @Test
    fun photoRowsStayWhole() {
        val canvas = FakeCanvas()
        ReportPdf.draw(canvas, report(emptyList(), List(7) { tall }, List(3) { photo }, null))
        val photos = canvas.images.drop(1) // the logo
        assertEquals(10, photos.size)
        photos.forEach { assertTrue(it.y + it.h <= PdfCanvas.PAGE_HEIGHT - PdfLayout.MARGIN, "a photo crosses the page end") }
        // Photos side by side share a page and a top.
        val pairs = photos.take(6).chunked(2) + listOf(photos.subList(7, 9))
        pairs.forEach { pair -> assertEquals(pair[0].page to pair[0].y, pair[1].page to pair[1].y) }
        assertTrue(photos[6].y != photos[7].y, "the After photos start a new row")
    }

    @Test
    fun theSignatureIsDrawnFromItsStrokes() {
        val canvas = FakeCanvas()
        val signature = Signature(
            "j1", "Laura Gomez", listOf(listOf(Point(0f, 0f), Point(1f, 1f)), listOf(Point(0.5f, 0.5f))), 2f,
            Instant.parse("2026-12-03T14:32:00Z"),
        )
        ReportPdf.draw(canvas, report(emptyList(), emptyList(), emptyList(), signature))
        val texts = canvas.texts.map { it.text }
        assertTrue("Signed by Laura Gomez on 3 Dec 2026, 14:32" in texts)
        assertFalse("Not signed" in texts)
        assertEquals(2, canvas.polylines.size)
        val line = canvas.polylines.first()
        // 260 wide, 130 tall would be over the 120 cap: 120 tall, 240 wide.
        assertEquals(240f, line[1].x - line[0].x)
        assertEquals(120f, line[1].y - line[0].y)
    }
}
