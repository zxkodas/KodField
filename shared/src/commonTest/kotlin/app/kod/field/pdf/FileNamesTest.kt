package app.kod.field.pdf

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FileNamesTest {
    @Test
    fun quotesAreNamedAfterTheirNumberAndClient() {
        assertEquals("Quote Q-0007 - Laura Gomez.pdf", FileNames.quote("Q-0007", "Laura Gomez"))
        assertEquals("Quote Q-0007.pdf", FileNames.quote("Q-0007", null))
        assertEquals("Quote Q-0007 - José Núñez.pdf", FileNames.quote("Q-0007", "José Núñez"))
    }

    @Test
    fun reportsAreNamedAfterTheJobAndDay() {
        assertEquals("Job report - Fix AC - 2026-12-03.pdf", FileNames.report("Fix AC", LocalDate(2026, 12, 3)))
    }

    @Test
    fun unsafeCharactersBecomeDashes() {
        assertEquals("Job report - A-B- C-- - 2026-12-03.pdf", FileNames.report("A/B: C?*", LocalDate(2026, 12, 3)))
    }

    @Test
    fun namesAreShortened() {
        val name = FileNames.report("x".repeat(200), LocalDate(2026, 12, 3))
        assertTrue(name.length <= 84)
        assertTrue(name.endsWith("x.pdf"))
    }
}
