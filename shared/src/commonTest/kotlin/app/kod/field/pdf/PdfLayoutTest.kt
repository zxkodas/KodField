package app.kod.field.pdf

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PdfLayoutTest {
    // 10pt text is 5pt per letter and 12pt per line in the fake canvas.
    private val style = PdfStyle(10f)

    private fun layout(canvas: FakeCanvas = FakeCanvas()) = PdfLayout(canvas, 0) {}

    @Test
    fun textWrapsAtSpaces() {
        val lines = layout().wrap("the quick brown fox jumps", style, 50f) // 10 letters per line
        assertEquals(listOf("the quick", "brown fox", "jumps"), lines)
    }

    @Test
    fun lineBreaksAreKept() {
        assertEquals(listOf("one", "", "two"), layout().wrap("one\n\ntwo", style, 100f))
    }

    @Test
    fun longWordsAreBrokenByLetters() {
        val lines = layout().wrap("ab " + "x".repeat(25), style, 50f)
        assertEquals(listOf("ab", "x".repeat(10), "x".repeat(10), "x".repeat(5)), lines)
    }

    @Test
    fun emptyTextIsOneEmptyLine() {
        assertEquals(listOf(""), layout().wrap("", style, 50f))
    }

    @Test
    fun paragraphsContinueOnTheNextPage() {
        val canvas = FakeCanvas()
        val layout = layout(canvas)
        layout.paragraph(List(100) { "line$it" }.joinToString("\n"), style)
        assertEquals(2, canvas.pages) // (842 - 80) / 12 = 63 lines per page
        assertEquals(1, canvas.pageOf("line62"))
        assertEquals(2, canvas.pageOf("line63"))
        assertEquals(PdfLayout.MARGIN, canvas.texts.first { it.text == "line63" }.top)
    }

    @Test
    fun tablesRepeatTheirHeaderOnEveryPage() {
        val canvas = FakeCanvas()
        val layout = layout(canvas)
        layout.table(
            listOf(PdfColumn("Description"), PdfColumn("Amount", 80f, Align.Right)),
            List(120) { listOf("Item $it", "$it") },
            style,
        )
        assertTrue(canvas.pages >= 3)
        assertEquals(canvas.pages, canvas.texts.count { it.text == "Description" })
        (1..canvas.pages).forEach { page ->
            assertEquals("Description", canvas.textsOn(page).first(), "page $page starts with the header")
        }
        // Right-aligned cells end at the right margin, less the cell padding.
        val amount = canvas.texts.first { it.text == "119" }
        assertEquals(layout.right - 5f, amount.x + 3 * 5f)
    }

    @Test
    fun aTableKeepsItsLastRowWithWhatFollows() {
        val canvas = FakeCanvas()
        val layout = layout(canvas)
        // Rows are 22pt; fill the page so the last row would just fit without the extra space.
        layout.y = layout.bottom - 22f * 3 - 22f
        layout.table(listOf(PdfColumn("D")), List(3) { listOf("row$it") }, style, keepWithLast = 40f)
        assertEquals(1, canvas.pageOf("row1"))
        assertEquals(2, canvas.pageOf("row2"))
        assertEquals(listOf("D", "row2"), canvas.textsOn(2))
    }

    @Test
    fun footersCountThePages() {
        val canvas = FakeCanvas()
        val pages = PdfLayout.render(canvas, footer = { standardFooter("Clima Sur", englishLabels()) }) {
            paragraph(List(150) { "line $it" }.joinToString("\n"), style)
        }
        assertEquals(3, pages)
        assertEquals(3, canvas.pages)
        assertEquals(listOf("Page 1 of 3", "Page 2 of 3", "Page 3 of 3"), canvas.texts.map { it.text }.filter { it.startsWith("Page ") })
        assertEquals(3, canvas.texts.count { it.text == "Clima Sur" })
        assertEquals(1, canvas.pageOf("Page 1 of 3"))
        assertEquals(3, canvas.pageOf("Page 3 of 3"))
    }

    @Test
    fun aOnePageDocumentSaysSo() {
        val canvas = FakeCanvas()
        assertEquals(1, PdfLayout.render(canvas, footer = { standardFooter("X", englishLabels()) }) { paragraph("Hello", style) })
        assertTrue(canvas.texts.any { it.text == "Page 1 of 1" })
    }

    @Test
    fun nothingBreaksAtTheTopOfAPage() {
        val canvas = FakeCanvas()
        val layout = layout(canvas)
        assertEquals(false, layout.ensureSpace(2000f))
        assertEquals(1, canvas.pages)
    }
}
