package app.kod.field.pdf

/** A canvas with fixed-width letters (half the font size each) that records what was drawn on which page. */
class FakeCanvas : PdfCanvas {
    data class Text(val page: Int, val text: String, val x: Float, val top: Float, val style: PdfStyle)
    data class Image(val page: Int, val x: Float, val y: Float, val w: Float, val h: Float)

    var pages = 1
        private set
    val texts = mutableListOf<Text>()
    val images = mutableListOf<Image>()
    val polylines = mutableListOf<List<PdfPoint>>()
    var rects = 0
        private set

    override fun textWidth(text: String, style: PdfStyle) = text.length * style.size * 0.5f
    override fun lineHeight(style: PdfStyle) = style.size * 1.2f
    override fun drawText(text: String, x: Float, top: Float, style: PdfStyle) {
        texts.add(Text(pages, text, x, top, style))
    }
    override fun line(x1: Float, y1: Float, x2: Float, y2: Float, width: Float, color: Long) = Unit
    override fun fillRect(x: Float, y: Float, w: Float, h: Float, color: Long) {
        rects++
    }
    override fun strokeRect(x: Float, y: Float, w: Float, h: Float, width: Float, color: Long) {
        rects++
    }
    override fun polyline(points: List<PdfPoint>, width: Float, color: Long) {
        polylines.add(points)
    }
    override fun image(image: PdfImage, x: Float, y: Float, w: Float, h: Float) {
        images.add(Image(pages, x, y, w, h))
    }
    override fun newPage() {
        pages++
    }

    fun textsOn(page: Int) = texts.filter { it.page == page }.map { it.text }
    fun pageOf(text: String) = texts.first { it.text == text }.page
}
