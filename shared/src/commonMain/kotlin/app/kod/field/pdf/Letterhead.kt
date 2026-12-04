package app.kod.field.pdf

import app.kod.field.jobs.CompanyProfile
import app.kod.field.pdf.PdfCanvas.Companion.PAGE_HEIGHT

object PdfStyles {
    val body = PdfStyle(10f)
    val small = PdfStyle(9f, color = PdfColors.GREY)
    val label = PdfStyle(9f, bold = true, color = PdfColors.GREY)
    val heading = PdfStyle(12f, bold = true)
    val title = PdfStyle(20f, bold = true, color = PdfColors.ACCENT)
    val footer = PdfStyle(8f, color = PdfColors.GREY)
}

/** The business's logo and details at the top of the first page, with a rule under them. */
fun PdfLayout.letterhead(company: CompanyProfile, logo: PdfImage?, labels: PdfLabels) {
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
        company.taxId?.takeIf { it.isNotBlank() }?.let { add(StyledText(labels.taxId(it), PdfStyles.small)) }
    }
    val textHeight = block(lines, textX, top, right - textX)
    y = top + maxOf(logoHeight, textHeight) + 10f
    rule(PdfColors.ACCENT, 1.25f)
    y += 18f
}

/** "<company> · Quote Q-0007" on the left and "Page 1 of 2" on the right of each page. */
fun PdfLayout.standardFooter(leftText: String, labels: PdfLabels) {
    val top = PAGE_HEIGHT - PdfLayout.MARGIN + 12f
    canvas.line(left, top - 4f, right, top - 4f, 0.5f, PdfColors.LINE)
    val pageText = labels.page(page, totalPages)
    val pageWidth = canvas.textWidth(pageText, PdfStyles.footer)
    val leftLines = wrap(leftText, PdfStyles.footer, contentWidth - pageWidth - 16f)
    canvas.drawText(leftLines.first(), left, top, PdfStyles.footer)
    canvas.drawText(pageText, right - pageWidth, top, PdfStyles.footer)
}

/** "Label:" followed by [text] in a small rounded tag in the status's own colours, like the app's status chip. */
fun PdfLayout.statusRow(label: String, text: String, status: app.kod.field.jobs.JobStatus) {
    val labelStyle = PdfStyles.body.copy(bold = true)
    val chipStyle = PdfStyle(9f, bold = true, color = PdfColors.status(status).second)
    val padX = 7f
    val padY = 2.5f
    val height = canvas.lineHeight(chipStyle) + 2 * padY
    ensureSpace(height)
    val labelText = "$label "
    canvas.drawText(label, left, y + (height - canvas.lineHeight(labelStyle)) / 2, labelStyle)
    val chipX = left + canvas.textWidth(labelText, labelStyle)
    canvas.fillRoundRect(chipX, y, canvas.textWidth(text, chipStyle) + 2 * padX, height, 4f, PdfColors.status(status).first)
    canvas.drawText(text, chipX + padX, y + padY, chipStyle)
    y += height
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
