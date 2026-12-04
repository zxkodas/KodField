package app.kod.field.pdf

import app.kod.field.jobs.Client
import app.kod.field.jobs.CompanyProfile
import app.kod.field.jobs.Job
import app.kod.field.jobs.Money
import app.kod.field.jobs.Quantity
import app.kod.field.jobs.Quote
import app.kod.field.jobs.TaxRate
import app.kod.field.resources.*
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** Everything a quote's PDF shows. */
class QuotePdfData(
    val labels: PdfLabels,
    val company: CompanyProfile,
    val logo: PdfImage?,
    val quote: Quote,
    val client: Client?,
    val job: Job,
    val zone: TimeZone,
)

object QuotePdf {
    private val totalStyle = PdfStyle(13f, bold = true)
    private const val TOTALS_WIDTH = 230f

    /** Draws the quote and returns its number of pages. */
    fun draw(canvas: PdfCanvas, data: QuotePdfData): Int = PdfLayout.render(
        canvas,
        footer = { standardFooter("${data.company.name} · ${data.labels[Res.string.pdf_quote_word]} ${data.quote.label}", data.labels) },
    ) { content(data) }

    private fun PdfLayout.content(data: QuotePdfData) {
        val quote = data.quote
        val currency = quote.currency
        val labels = data.labels
        letterhead(data.company, data.logo, data.labels)

        titleRow(
            labels[Res.string.pdf_quote_title],
            listOf(
                StyledText(quote.label, PdfStyles.heading),
                StyledText("${labels[Res.string.pdf_date]}: ${labels.longDate(quote.createdAt.toLocalDateTime(data.zone).date)}", PdfStyles.small),
                StyledText("${labels[Res.string.pdf_valid_until]}: ${labels.longDate(quote.validUntil)}", PdfStyles.small),
            ),
        )

        columns(
            listOf(
                buildList {
                    add(StyledText(labels[Res.string.pdf_for], PdfStyles.label))
                    data.client?.let { client ->
                        add(StyledText(client.name, PdfStyles.body.copy(bold = true)))
                        client.address?.takeIf { it.isNotBlank() }?.let { add(StyledText(it, PdfStyles.body)) }
                        client.phone?.takeIf { it.isNotBlank() }?.let { add(StyledText(it, PdfStyles.body)) }
                    }
                },
                listOf(
                    StyledText(labels[Res.string.pdf_job], PdfStyles.label),
                    StyledText(data.job.title, PdfStyles.body.copy(bold = true)),
                ),
            ),
        )
        space(18f)

        table(
            columns = listOf(
                PdfColumn(labels[Res.string.pdf_description]),
                PdfColumn(labels[Res.string.pdf_qty], 50f, Align.Right),
                PdfColumn(labels[Res.string.pdf_unit_price], 105f, Align.Right),
                PdfColumn(labels[Res.string.pdf_amount], 105f, Align.Right),
            ),
            rows = quote.items.map {
                listOf(
                    it.description,
                    Quantity.format(it.quantityHundredths, currency),
                    Money.format(it.unitPriceCents, currency),
                    Money.format(it.amountCents, currency),
                )
            },
            style = PdfStyles.body,
            keepWithLast = totalsHeight(data),
        )

        totals(data)

        quote.notes?.takeIf { it.isNotBlank() }?.let { notes ->
            space(18f)
            section(labels[Res.string.pdf_notes], canvas.lineHeight(PdfStyles.body))
            paragraph(notes, PdfStyles.body)
        }
    }

    private fun totalLines(data: QuotePdfData): List<Pair<StyledText, String>> {
        val quote = data.quote
        val totals = quote.totals
        return buildList {
            if (totals.taxCents > 0) {
                add(StyledText(data.labels[Res.string.pdf_subtotal], PdfStyles.body) to Money.format(totals.subtotalCents, quote.currency))
                add(
                    StyledText(data.labels.taxLine(TaxRate.format(quote.taxRateBp, quote.currency)), PdfStyles.body) to
                        Money.format(totals.taxCents, quote.currency),
                )
            }
            add(StyledText(data.labels[Res.string.pdf_total], totalStyle) to Money.format(totals.totalCents, quote.currency))
        }
    }

    private fun PdfLayout.totalsHeight(data: QuotePdfData): Float =
        TOTALS_GAP + RULE_ABOVE + RULE_BELOW +
            totalLines(data).sumOf { (label, _) -> (canvas.lineHeight(label.style) + 3f).toDouble() }.toFloat()

    private fun PdfLayout.totals(data: QuotePdfData) {
        ensureSpace(totalsHeight(data))
        y += TOTALS_GAP
        val x = right - TOTALS_WIDTH
        totalLines(data).forEach { (label, value) ->
            if (label.style == totalStyle) {
                // A rule with room on both sides, so it doesn't read as underlining the tax line.
                y += RULE_ABOVE
                canvas.line(x, y, right, y, 0.75f, PdfColors.TEXT)
                y += RULE_BELOW
            }
            canvas.drawText(label.text, x, y, label.style)
            canvas.drawText(value, right - canvas.textWidth(value, label.style), y, label.style)
            y += canvas.lineHeight(label.style) + 3f
        }
    }

    private const val TOTALS_GAP = 10f
    private const val RULE_ABOVE = 3f
    private const val RULE_BELOW = 5f
}

/** A big title on the left and a right-aligned block (number, dates) beside it. */
internal fun PdfLayout.titleRow(title: String, side: List<StyledText>) {
    val sideWidth = 220f
    val height = maxOf(canvas.lineHeight(PdfStyles.title), blockHeight(side, sideWidth))
    ensureSpace(height)
    canvas.drawText(title, left, y, PdfStyles.title)
    block(side, right - sideWidth, y, sideWidth, Align.Right)
    y += height + 16f
}
