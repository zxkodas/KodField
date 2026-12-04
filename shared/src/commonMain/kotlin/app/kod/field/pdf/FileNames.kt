package app.kod.field.pdf

import kotlinx.datetime.LocalDate

/** File names for shared PDFs: readable in a chat or email, safe on every file system. */
object FileNames {
    private const val MAX_LENGTH = 80

    /** "Quote Q-0007 - Laura Gomez.pdf"; [word] is "Quote" in the phone's language. */
    fun quote(word: String, label: String, client: String?): String =
        pdf(listOfNotNull("$word $label", client?.takeIf { it.isNotBlank() }).joinToString(" - "))

    /** "Report - Fix AC - 2026-12-03.pdf"; [word] is "Report" in the phone's language. */
    fun report(word: String, title: String, date: LocalDate): String = pdf("$word - $title - $date")

    private fun pdf(name: String): String {
        val safe = name
            .map { if (it.isLetterOrDigit() || it == ' ' || it == '-' || it == '_') it else '-' }
            .joinToString("")
            .replace(Regex(" {2,}"), " ")
            .trim()
            .take(MAX_LENGTH)
            .trim()
        return "${safe.ifEmpty { "document" }}.pdf"
    }
}
