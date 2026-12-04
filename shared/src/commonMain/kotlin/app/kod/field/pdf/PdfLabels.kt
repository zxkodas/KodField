package app.kod.field.pdf

import app.kod.field.jobs.JobStatus
import app.kod.field.resources.*
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

/**
 * Every piece of text a PDF prints, in the language of the phone that makes it. Built once per
 * PDF by [load] (resource lookups are suspend), so the layout code stays plain and testable.
 */
class PdfLabels(private val texts: Map<String, String>, private val months: List<String>) {

    /** The plain text of [res]; the key itself when it wasn't loaded (tests). */
    operator fun get(res: StringResource): String = texts[res.key] ?: res.key

    fun status(status: JobStatus): String = this[status.label]

    fun taxLine(rate: String) = fill(this[Res.string.pdf_tax_line], rate)
    fun taxId(value: String) = fill(this[Res.string.pdf_tax_id], value)
    fun checklist(done: Int, total: Int) = fill(this[Res.string.pdf_checklist], done, total)
    fun signedBy(name: String, at: String) = fill(this[Res.string.pdf_signed_by], name, at)
    fun page(page: Int, total: Int) = fill(this[Res.string.pdf_page], page, total)

    /** "3 Dec 2026". */
    fun longDate(date: LocalDate) =
        fill(this[Res.string.date_long], date.day, months[date.month.ordinal], date.year)

    private fun fill(template: String, vararg args: Any): String {
        var result = template
        args.forEachIndexed { index, arg -> result = result.replace("%${index + 1}\$s", arg.toString()) }
        return result
    }

    companion object {
        private val plain = listOf(
            Res.string.pdf_quote_title, Res.string.pdf_report_title, Res.string.pdf_date, Res.string.pdf_valid_until,
            Res.string.pdf_for, Res.string.pdf_job, Res.string.pdf_client, Res.string.pdf_description,
            Res.string.pdf_qty, Res.string.pdf_unit_price, Res.string.pdf_amount, Res.string.pdf_subtotal,
            Res.string.pdf_total, Res.string.pdf_notes, Res.string.pdf_work_requested, Res.string.photo_before,
            Res.string.photo_after, Res.string.pdf_client_signature, Res.string.pdf_not_signed,
            Res.string.pdf_technician, Res.string.pdf_status, Res.string.pdf_when, Res.string.pdf_quote_word,
            Res.string.pdf_report_word,
        ) + JobStatus.entries.map { it.label }

        /** Texts with numbered blanks and how many blanks each has. */
        private val templates = listOf(
            Res.string.pdf_tax_line to 1, Res.string.pdf_tax_id to 1, Res.string.pdf_checklist to 2,
            Res.string.pdf_signed_by to 2, Res.string.pdf_page to 2, Res.string.date_long to 3,
        )

        private val monthNames = listOf(
            Res.string.month_jan, Res.string.month_feb, Res.string.month_mar, Res.string.month_apr,
            Res.string.month_may, Res.string.month_jun, Res.string.month_jul, Res.string.month_aug,
            Res.string.month_sep, Res.string.month_oct, Res.string.month_nov, Res.string.month_dec,
        )

        suspend fun load(): PdfLabels {
            val texts = HashMap<String, String>()
            plain.forEach { texts[it.key] = getString(it) }
            // Asking for the text with "%1$s", "%2$s" as the arguments keeps the blanks to fill later.
            templates.forEach { (res, blanks) ->
                texts[res.key] = getString(res, *Array<Any>(blanks) { "%${it + 1}\$s" })
            }
            return PdfLabels(texts, monthNames.map { getString(it) })
        }
    }
}
