package app.kod.field.pdf

/**
 * What a PDF page can draw. Coordinates are points from the page's top-left corner; pages are A4
 * ([PAGE_WIDTH] x [PAGE_HEIGHT]). Each platform draws with its own PDF API; layout is shared.
 */
interface PdfCanvas {
    fun textWidth(text: String, style: PdfStyle): Float

    /** The distance between two lines of text in this style. */
    fun lineHeight(style: PdfStyle): Float

    /** Draws one line of text with its top at [top]. */
    fun drawText(text: String, x: Float, top: Float, style: PdfStyle)

    fun line(x1: Float, y1: Float, x2: Float, y2: Float, width: Float, color: Long)
    fun fillRect(x: Float, y: Float, w: Float, h: Float, color: Long)
    fun strokeRect(x: Float, y: Float, w: Float, h: Float, width: Float, color: Long)
    fun polyline(points: List<PdfPoint>, width: Float, color: Long)
    fun image(image: PdfImage, x: Float, y: Float, w: Float, h: Float)

    /** Ends the current page and starts the next. The first page is already open. */
    fun newPage()

    companion object {
        const val PAGE_WIDTH = 595f
        const val PAGE_HEIGHT = 842f
    }
}

/** [color] is ARGB, like 0xFF000000 for black. */
data class PdfStyle(val size: Float, val bold: Boolean = false, val color: Long = PdfColors.TEXT)

data class PdfPoint(val x: Float, val y: Float)

/** A decoded picture ready to draw. [width] and [height] are in pixels; [handle] is the platform's image. */
class PdfImage(val width: Int, val height: Int, val handle: Any?)

object PdfColors {
    const val TEXT = 0xFF1F2328
    const val GREY = 0xFF6B7280
    const val LINE = 0xFFD9DCE1
    const val HEADER_FILL = 0xFFF0F2F5
    const val ACCENT = 0xFF1F5FAD
}

/** Measures with [measure] but draws nothing: the first of two passes, to count the pages. */
class CountingCanvas(private val measure: PdfCanvas) : PdfCanvas {
    var pages = 1
        private set

    override fun textWidth(text: String, style: PdfStyle) = measure.textWidth(text, style)
    override fun lineHeight(style: PdfStyle) = measure.lineHeight(style)
    override fun drawText(text: String, x: Float, top: Float, style: PdfStyle) = Unit
    override fun line(x1: Float, y1: Float, x2: Float, y2: Float, width: Float, color: Long) = Unit
    override fun fillRect(x: Float, y: Float, w: Float, h: Float, color: Long) = Unit
    override fun strokeRect(x: Float, y: Float, w: Float, h: Float, width: Float, color: Long) = Unit
    override fun polyline(points: List<PdfPoint>, width: Float, color: Long) = Unit
    override fun image(image: PdfImage, x: Float, y: Float, w: Float, h: Float) = Unit
    override fun newPage() {
        pages++
    }
}
