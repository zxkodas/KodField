package app.kod.field.pdf

import app.kod.field.jobs.CompanyProfile
import app.kod.field.pdf.PdfCanvas.Companion.PAGE_HEIGHT

/** Every piece of text the PDFs print, in one place for M7's translations. */
object PdfText {
    const val QUOTE = "QUOTE"
    const val JOB_REPORT = "JOB REPORT"
    const val DATE = "Date"
    const val VALID_UNTIL = "Valid until"
    const val FOR = "For"
    const val JOB = "Job"
    const val CLIENT = "Client"
    const val DESCRIPTION = "Description"
    const val QTY = "Qty"
    const val UNIT_PRICE = "Unit price"
    const val AMOUNT = "Amount"
    const val SUBTOTAL = "Subtotal"
    const val TOTAL = "Total"
    const val NOTES = "Notes"
    const val WORK_REQUESTED = "Work requested"
    const val BEFORE = "Before"
    const val AFTER = "After"
    const val CLIENT_SIGNATURE = "Client signature"
    const val NOT_SIGNED = "Not signed"
    const val TECHNICIAN = "Technician"
    const val STATUS = "Status"
    const val WHEN = "When"
    const val QUOTE_WORD = "Quote"
    const val REPORT_WORD = "Job report"

    fun taxLine(rate: String) = "Tax ($rate%)"
    fun taxId(value: String) = "Tax ID: $value"
    fun checklist(done: Int, total: Int) = "Checklist ($done/$total done)"
    fun signedBy(name: String, at: String) = "Signed by $name on $at"
    fun page(page: Int, total: Int) = "Page $page of $total"
}

object PdfStyles {
    val body = PdfStyle(10f)
    val small = PdfStyle(9f, color = PdfColors.GREY)
    val label = PdfStyle(9f, bold = true, color = PdfColors.GREY)
    val heading = PdfStyle(12f, bold = true)
    val title = PdfStyle(20f, bold = true, color = PdfColors.ACCENT)
    val footer = PdfStyle(8f, color = PdfColors.GREY)
}

/** The business's logo and details at the top of the first page, with a rule under them. */
fun PdfLayout.letterhead(company: CompanyProfile, logo: PdfImage?) {
    val top = y
    var textX = left
    var logoHeight = 0f
    if (logo != null && logo.width > 0 && logo.height > 0) {
        val scale = minOf(LOGO_MAX_WIDTH / logo.width, LOGO_MAX_HEIGHT / logo.height)
        val w = logo.width * scale
        logoHeight = logo.height * scale
        canvas.image(logo, left, top, w, logoHeight)
        textX = left + w + 14f
    }
    val lines = buildList {
        add(StyledText(company.name, PdfStyle(16f, bold = true)))
        company.address?.takeIf { it.isNotBlank() }?.let { add(StyledText(it, PdfStyles.small)) }
        listOfNotNull(company.phone, company.email).filter { it.isNotBlank() }.takeIf { it.isNotEmpty() }
            ?.let { add(StyledText(it.joinToString(" · "), PdfStyles.small)) }
        company.taxId?.takeIf { it.isNotBlank() }?.let { add(StyledText(PdfText.taxId(it), PdfStyles.small)) }
    }
    val textHeight = block(lines, textX, top, right - textX)
    y = top + maxOf(logoHeight, textHeight) + 10f
    rule(PdfColors.ACCENT, 1.25f)
    y += 18f
}

/** "<company> · Quote Q-0007" on the left and "Page 1 of 2" on the right of each page. */
fun PdfLayout.standardFooter(leftText: String) {
    val top = PAGE_HEIGHT - PdfLayout.MARGIN + 12f
    canvas.line(left, top - 4f, right, top - 4f, 0.5f, PdfColors.LINE)
    val pageText = PdfText.page(page, totalPages)
    val pageWidth = canvas.textWidth(pageText, PdfStyles.footer)
    val leftLines = wrap(leftText, PdfStyles.footer, contentWidth - pageWidth - 16f)
    canvas.drawText(leftLines.first(), left, top, PdfStyles.footer)
    canvas.drawText(pageText, right - pageWidth, top, PdfStyles.footer)
}

/** A bold section title, kept on the same page as the [following] space after it. */
fun PdfLayout.section(title: String, following: Float = 0f) {
    val height = canvas.lineHeight(PdfStyles.heading)
    ensureSpace(height + 4f + following)
    canvas.drawText(title, left, y, PdfStyles.heading)
    y += height + 4f
}

private const val LOGO_MAX_WIDTH = 140f
private const val LOGO_MAX_HEIGHT = 60f
