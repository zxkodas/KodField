package app.kod.field.pdf

/** Writes an A4 PDF to [path]; [render] draws its pages. Throws when it can't. */
internal expect fun writePdf(path: String, render: (PdfCanvas) -> Unit)

/** Decodes a PNG or JPEG for drawing, scaled down to at most 1000 pixels on its long side. Null when it can't. */
internal expect fun decodePdfImage(bytes: ByteArray): PdfImage?

/** The folder PDFs are written to before sharing (in the cache, so the system may clear it). */
internal expect fun pdfDir(): String

/** Opens the system's share sheet for the PDF at [path]. */
expect fun sharePdf(path: String, subject: String)

/** Opens the PDF in a viewer app. False when no app can open it. */
expect fun openPdf(path: String): Boolean
