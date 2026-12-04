package app.kod.field.pdf

import app.kod.field.resources.*
import org.jetbrains.compose.resources.StringResource

/** The English PDF texts, so layout tests can read what is printed without loading resources. */
fun englishLabels(): PdfLabels {
    val texts: Map<StringResource, String> = mapOf(
        Res.string.pdf_quote_title to "QUOTE",
        Res.string.pdf_report_title to "JOB REPORT",
        Res.string.pdf_date to "Date",
        Res.string.pdf_valid_until to "Valid until",
        Res.string.pdf_for to "For",
        Res.string.pdf_job to "Job",
        Res.string.pdf_client to "Client",
        Res.string.pdf_description to "Description",
        Res.string.pdf_qty to "Qty",
        Res.string.pdf_unit_price to "Unit price",
        Res.string.pdf_amount to "Amount",
        Res.string.pdf_subtotal to "Subtotal",
        Res.string.pdf_total to "Total",
        Res.string.pdf_notes to "Notes",
        Res.string.pdf_work_requested to "Work requested",
        Res.string.photo_before to "Before",
        Res.string.photo_after to "After",
        Res.string.pdf_client_signature to "Client signature",
        Res.string.pdf_not_signed to "Not signed",
        Res.string.pdf_technician to "Technician",
        Res.string.pdf_status to "Status",
        Res.string.pdf_when to "When",
        Res.string.pdf_quote_word to "Quote",
        Res.string.pdf_report_word to "Job report",
        Res.string.status_scheduled to "Scheduled",
        Res.string.status_on_the_way to "On the way",
        Res.string.status_in_progress to "In progress",
        Res.string.status_done to "Done",
        Res.string.status_cancelled to "Cancelled",
        Res.string.pdf_tax_line to "Tax (%1\$s%)",
        Res.string.pdf_tax_id to "Tax ID: %1\$s",
        Res.string.pdf_checklist to "Checklist (%1\$s/%2\$s done)",
        Res.string.pdf_signed_by to "Signed by %1\$s on %2\$s",
        Res.string.pdf_page to "Page %1\$s of %2\$s",
        Res.string.date_long to "%1\$s %2\$s %3\$s",
    )
    return PdfLabels(
        texts.mapKeys { it.key.key },
        listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"),
    )
}
