package app.kod.field.pdf

import app.kod.field.pdf.PdfCanvas.Companion.PAGE_HEIGHT
import app.kod.field.pdf.PdfCanvas.Companion.PAGE_WIDTH

enum class Align { Left, Right }

/** A table column. The first column of a table takes the width the others leave. */
class PdfColumn(val title: String, val width: Float = 0f, val align: Align = Align.Left)

/** A line of a text block: wrapped to the block's width, in its own style. */
data class StyledText(val text: String, val style: PdfStyle)

/**
 * Writes down the page with a cursor ([y]), starting a new page when something doesn't fit.
 * [footer] is drawn on every page as it's finished; it can use [page] and [totalPages].
 */
class PdfLayout internal constructor(
    val canvas: PdfCanvas,
    /** The number of pages, from the counting pass; 0 during that pass. */
    val totalPages: Int,
    private val footer: PdfLayout.() -> Unit,
) {
    var y: Float = MARGIN
    var page: Int = 1
        private set

    /** Runs after each page break, for example to repeat a table's header row. */
    private var afterBreak: (() -> Unit)? = null

    val left: Float get() = MARGIN
    val right: Float get() = PAGE_WIDTH - MARGIN
    val contentWidth: Float get() = PAGE_WIDTH - 2 * MARGIN
    val bottom: Float get() = PAGE_HEIGHT - MARGIN

    /** Starts a new page unless [height] still fits on this one. True when it started one. */
    fun ensureSpace(height: Float): Boolean {
        if (y + height <= bottom || y <= MARGIN) return false
        newPage()
        return true
    }

    fun newPage() {
        footer()
        canvas.newPage()
        page++
        y = MARGIN
        afterBreak?.invoke()
    }

    /** Draws the last page's footer. */
    fun finish() = footer()

    fun space(height: Float) {
        y += height
    }

    fun rule(color: Long = PdfColors.LINE, width: Float = 0.75f) {
        canvas.line(left, y, right, y, width, color)
    }

    /** Breaks [text] into lines no wider than [width]: at spaces, at line breaks, and inside words too long for a line. */
    fun wrap(text: String, style: PdfStyle, width: Float): List<String> {
        val lines = mutableListOf<String>()
        text.split('\n').forEach { paragraph ->
            var current = ""
            paragraph.split(' ').filter { it.isNotEmpty() }.forEach { word ->
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (canvas.textWidth(candidate, style) <= width) {
                    current = candidate
                } else {
                    if (current.isNotEmpty()) lines.add(current)
                    current = ""
                    var rest = word
                    while (canvas.textWidth(rest, style) > width) {
                        val cut = fitting(rest, style, width)
                        lines.add(rest.substring(0, cut))
                        rest = rest.substring(cut)
                    }
                    current = rest
                }
            }
            lines.add(current)
        }
        return lines
    }

    /** How many leading characters of [word] fit in [width] (at least one). */
    private fun fitting(word: String, style: PdfStyle, width: Float): Int {
        var count = 1
        while (count < word.length && canvas.textWidth(word.substring(0, count + 1), style) <= width) count++
        return count
    }

    /** Draws wrapped text at the cursor, breaking pages between lines. */
    fun paragraph(
        text: String,
        style: PdfStyle,
        x: Float = left,
        width: Float = right - x,
        align: Align = Align.Left,
    ) {
        val height = canvas.lineHeight(style)
        wrap(text, style, width).forEach { line ->
            ensureSpace(height)
            drawLine(line, style, x, width, y, align)
            y += height
        }
    }

    /** "Label: value" on one line (wrapped as needed), the label bold. */
    fun keyValue(label: String, value: String, style: PdfStyle) {
        val labelStyle = style.copy(bold = true)
        val labelText = "$label "
        val labelWidth = canvas.textWidth(labelText, labelStyle)
        val height = canvas.lineHeight(style)
        val lines = wrap(value, style, contentWidth - labelWidth)
        lines.forEachIndexed { index, line ->
            ensureSpace(height)
            if (index == 0) canvas.drawText(labelText, left, y, labelStyle)
            canvas.drawText(line, left + labelWidth, y, style)
            y += height
        }
    }

    /** The height [lines] take when wrapped to [width]. */
    fun blockHeight(lines: List<StyledText>, width: Float): Float =
        lines.sumOf { (text, style) -> (wrap(text, style, width).size * canvas.lineHeight(style)).toDouble() }.toFloat()

    /** Draws [lines] at ([x], [top]) without moving the cursor. Returns the height used. */
    fun block(lines: List<StyledText>, x: Float, top: Float, width: Float, align: Align = Align.Left): Float {
        var at = top
        lines.forEach { (text, style) ->
            val height = canvas.lineHeight(style)
            wrap(text, style, width).forEach { line ->
                drawLine(line, style, x, width, at, align)
                at += height
            }
        }
        return at - top
    }

    /** Text blocks side by side, kept together on one page. */
    fun columns(blocks: List<List<StyledText>>, gap: Float = 24f) {
        if (blocks.isEmpty()) return
        val width = (contentWidth - gap * (blocks.size - 1)) / blocks.size
        val height = blocks.maxOf { blockHeight(it, width) }
        ensureSpace(height)
        blocks.forEachIndexed { index, lines -> block(lines, left + index * (width + gap), y, width) }
        y += height
    }

    /**
     * A table with a grey header row that is repeated at the top of every page it continues on.
     * [keepWithLast] is extra space to keep free after the last row, so what follows the table
     * (the totals) isn't separated from it.
     */
    fun table(
        columns: List<PdfColumn>,
        rows: List<List<String>>,
        style: PdfStyle,
        keepWithLast: Float = 0f,
    ) {
        val headerStyle = style.copy(bold = true)
        val widths = columnWidths(columns)
        val header = columns.map { it.title }
        val headerHeight = rowHeight(header, widths, headerStyle)
        val heights = rows.map { rowHeight(it, widths, style) }

        ensureSpace(headerHeight + (heights.firstOrNull() ?: 0f) + if (rows.size == 1) keepWithLast else 0f)
        drawRow(header, columns, widths, headerStyle, headerHeight, fill = PdfColors.HEADER_FILL)
        afterBreak = { drawRow(header, columns, widths, headerStyle, headerHeight, fill = PdfColors.HEADER_FILL) }
        try {
            rows.forEachIndexed { index, row ->
                val extra = if (index == rows.lastIndex) keepWithLast else 0f
                ensureSpace(heights[index] + extra)
                drawRow(row, columns, widths, style, heights[index], fill = null)
            }
        } finally {
            afterBreak = null
        }
    }

    private fun columnWidths(columns: List<PdfColumn>): List<Float> {
        val fixed = columns.drop(1).sumOf { it.width.toDouble() }.toFloat()
        return listOf(contentWidth - fixed) + columns.drop(1).map { it.width }
    }

    private fun rowHeight(cells: List<String>, widths: List<Float>, style: PdfStyle): Float {
        val lines = cells.indices.maxOf { wrap(cells[it], style, widths[it] - 2 * CELL_PAD_X).size }
        return lines * canvas.lineHeight(style) + 2 * CELL_PAD_Y
    }

    private fun drawRow(
        cells: List<String>,
        columns: List<PdfColumn>,
        widths: List<Float>,
        style: PdfStyle,
        height: Float,
        fill: Long?,
    ) {
        if (fill != null) canvas.fillRect(left, y, contentWidth, height, fill)
        var x = left
        cells.forEachIndexed { index, cell ->
            val inner = widths[index] - 2 * CELL_PAD_X
            block(listOf(StyledText(cell, style)), x + CELL_PAD_X, y + CELL_PAD_Y, inner, columns[index].align)
            x += widths[index]
        }
        y += height
        canvas.line(left, y, right, y, 0.5f, PdfColors.LINE)
    }

    private fun drawLine(text: String, style: PdfStyle, x: Float, width: Float, top: Float, align: Align) {
        val at = when (align) {
            Align.Left -> x
            Align.Right -> x + width - canvas.textWidth(text, style)
        }
        canvas.drawText(text, at, top, style)
    }

    companion object {
        const val MARGIN = 40f
        private const val CELL_PAD_X = 5f
        private const val CELL_PAD_Y = 5f

        /**
         * Lays [content] out twice: first on a [CountingCanvas] to count the pages, then for real,
         * so each footer can say "Page 1 of 2". Returns the number of pages.
         */
        fun render(canvas: PdfCanvas, footer: PdfLayout.() -> Unit, content: PdfLayout.() -> Unit): Int {
            val counting = CountingCanvas(canvas)
            PdfLayout(counting, 0, footer).apply {
                content()
                finish()
            }
            PdfLayout(canvas, counting.pages, footer).apply {
                content()
                finish()
            }
            return counting.pages
        }
    }
}
