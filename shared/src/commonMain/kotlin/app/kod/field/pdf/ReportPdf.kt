package app.kod.field.pdf

import app.kod.field.jobs.ChecklistItem
import app.kod.field.jobs.Client
import app.kod.field.jobs.CompanyProfile
import app.kod.field.jobs.Job
import app.kod.field.jobs.Schedule
import app.kod.field.jobs.Signature
import app.kod.field.resources.*
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** Everything a job report shows. Photos are already decoded, in the order they were taken. */
class ReportPdfData(
    val labels: PdfLabels,
    val company: CompanyProfile,
    val logo: PdfImage?,
    val job: Job,
    val client: Client?,
    val technician: String?,
    val checklist: List<ChecklistItem>,
    val before: List<PdfImage>,
    val after: List<PdfImage>,
    val signature: Signature?,
    val zone: TimeZone,
)

object ReportPdf {
    const val PHOTO_MAX_HEIGHT = 220f
    private const val PHOTO_GAP = 10f
    private const val BOX = 9f
    private const val SIGNATURE_MAX_WIDTH = 260f
    private const val SIGNATURE_MAX_HEIGHT = 120f

    /** Draws the report and returns its number of pages. */
    fun draw(canvas: PdfCanvas, data: ReportPdfData): Int = PdfLayout.render(
        canvas,
        footer = { standardFooter("${data.company.name} · ${data.labels[Res.string.pdf_report_word]} · ${data.job.title}", data.labels) },
    ) { content(data) }

    private fun PdfLayout.content(data: ReportPdfData) {
        val job = data.job
        val labels = data.labels
        val start = job.start.toLocalDateTime(data.zone)
        letterhead(data.company, data.logo, labels)
        titleRow(labels[Res.string.pdf_report_title], listOf(StyledText(labels.longDate(start.date), PdfStyles.heading)))

        columns(
            listOf(
                buildList {
                    add(StyledText(labels[Res.string.pdf_client], PdfStyles.label))
                    data.client?.let { client ->
                        add(StyledText(client.name, PdfStyles.body.copy(bold = true)))
                        client.address?.takeIf { it.isNotBlank() }?.let { add(StyledText(it, PdfStyles.body)) }
                        client.phone?.takeIf { it.isNotBlank() }?.let { add(StyledText(it, PdfStyles.body)) }
                    }
                },
                buildList {
                    add(StyledText(labels[Res.string.pdf_job], PdfStyles.label))
                    add(StyledText(job.title, PdfStyles.body.copy(bold = true)))
                    add(StyledText("${labels[Res.string.pdf_when]}: ${labels.longDate(start.date)}, ${Schedule.timeWindow(job.start, job.end, data.zone)}", PdfStyles.body))
                    data.technician?.let { add(StyledText("${labels[Res.string.pdf_technician]}: $it", PdfStyles.body)) }
                    add(StyledText("${labels[Res.string.pdf_status]}: ${labels.status(job.status)}", PdfStyles.body))
                },
            ),
        )

        job.description?.takeIf { it.isNotBlank() }?.let { description ->
            space(SECTION_GAP)
            section(labels[Res.string.pdf_work_requested], canvas.lineHeight(PdfStyles.body))
            paragraph(description, PdfStyles.body)
        }

        if (data.checklist.isNotEmpty()) {
            space(SECTION_GAP)
            checklist(data.checklist, labels)
        }

        photos(labels[Res.string.photo_before], data.before)
        photos(labels[Res.string.photo_after], data.after)

        space(SECTION_GAP)
        signature(data)
    }

    private fun PdfLayout.checklist(items: List<ChecklistItem>, labels: PdfLabels) {
        val style = PdfStyles.body
        val lineHeight = canvas.lineHeight(style)
        val textX = left + BOX + 8f
        val textWidth = right - textX
        val first = wrap(items.first().text, style, textWidth).size * lineHeight + 4f
        section(labels.checklist(items.count { it.done }, items.size), first)
        items.forEach { item ->
            val lines = wrap(item.text, style, textWidth)
            ensureSpace(lines.size * lineHeight + 4f)
            val boxTop = y + (lineHeight - BOX) / 2
            canvas.strokeRect(left, boxTop, BOX, BOX, 0.8f, PdfColors.TEXT)
            if (item.done) {
                canvas.polyline(
                    listOf(
                        PdfPoint(left + 1.8f, boxTop + BOX * 0.55f),
                        PdfPoint(left + BOX * 0.42f, boxTop + BOX - 1.8f),
                        PdfPoint(left + BOX - 1.4f, boxTop + 1.6f),
                    ),
                    1.4f,
                    PdfColors.ACCENT,
                )
            }
            lines.forEach { line ->
                canvas.drawText(line, textX, y, style)
                y += lineHeight
            }
            y += 4f
        }
    }

    /** Where each photo of a row goes: [width] x [height] at [x]. */
    internal data class PhotoBox(val x: Float, val width: Float, val height: Float)

    /** Two photos per row, each as tall as its proportions need, capped at [PHOTO_MAX_HEIGHT]. */
    internal fun photoRows(images: List<PdfImage>, left: Float, contentWidth: Float): List<List<Pair<PdfImage, PhotoBox>>> {
        val cell = (contentWidth - PHOTO_GAP) / 2
        return images.chunked(2).map { row ->
            row.mapIndexed { index, image ->
                val ratio = if (image.width > 0) image.height.toFloat() / image.width else 1f
                var w = cell
                var h = cell * ratio
                if (h > PHOTO_MAX_HEIGHT) {
                    h = PHOTO_MAX_HEIGHT
                    w = h / ratio
                }
                image to PhotoBox(left + index * (cell + PHOTO_GAP), w, h)
            }
        }
    }

    private fun PdfLayout.photos(title: String, images: List<PdfImage>) {
        if (images.isEmpty()) return
        val rows = photoRows(images, left, contentWidth)
        space(SECTION_GAP)
        section(title, rows.first().maxOf { it.second.height })
        rows.forEach { row ->
            val height = row.maxOf { it.second.height }
            ensureSpace(height)
            row.forEach { (image, box) ->
                canvas.image(image, box.x, y, box.width, box.height)
                canvas.strokeRect(box.x, y, box.width, box.height, 0.5f, PdfColors.LINE)
            }
            y += height + PHOTO_GAP
        }
    }

    private fun PdfLayout.signature(data: ReportPdfData) {
        val signature = data.signature
        val textHeight = canvas.lineHeight(PdfStyles.body)
        if (signature == null) {
            section(data.labels[Res.string.pdf_client_signature], textHeight)
            canvas.drawText(data.labels[Res.string.pdf_not_signed], left, y, PdfStyles.small)
            y += textHeight
            return
        }
        val aspect = signature.aspect.coerceIn(0.2f, 5f)
        var w = SIGNATURE_MAX_WIDTH
        var h = w / aspect
        if (h > SIGNATURE_MAX_HEIGHT) {
            h = SIGNATURE_MAX_HEIGHT
            w = h * aspect
        }
        section(data.labels[Res.string.pdf_client_signature], h + 6f + textHeight)
        val top = y
        canvas.strokeRect(left, top, w, h, 0.5f, PdfColors.LINE)
        signature.strokes.forEach { stroke ->
            val points = stroke.map { PdfPoint(left + it.x * w, top + it.y * h) }
            if (points.size == 1) {
                val p = points.first()
                canvas.polyline(listOf(p, PdfPoint(p.x + 0.5f, p.y)), 1.4f, PdfColors.TEXT)
            } else {
                canvas.polyline(points, 1.4f, PdfColors.TEXT)
            }
        }
        y = top + h + 6f
        val signedAt = signature.signedAt.toLocalDateTime(data.zone)
        val at = data.labels.longDate(signedAt.date) + ", " + Schedule.time(signedAt.time)
        paragraph(data.labels.signedBy(signature.signerName, at), PdfStyles.small)
    }

    private const val SECTION_GAP = 16f
}
