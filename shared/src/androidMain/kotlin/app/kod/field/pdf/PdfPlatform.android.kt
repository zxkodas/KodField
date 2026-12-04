package app.kod.field.pdf

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import app.kod.field.data.local.AndroidPlatform
import java.io.File

internal actual fun writePdf(path: String, render: (PdfCanvas) -> Unit) {
    val document = PdfDocument()
    try {
        val canvas = AndroidPdfCanvas(document)
        render(canvas)
        canvas.finish()
        File(path).outputStream().use { document.writeTo(it) }
    } finally {
        document.close()
    }
}

/** Draws on Android's PdfDocument pages, whose units are points like ours. */
private class AndroidPdfCanvas(private val document: PdfDocument) : PdfCanvas {
    private var number = 1
    private var page: PdfDocument.Page = document.startPage(pageInfo(number))

    private val regular = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.SANS_SERIF }
    private val bold = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    private fun pageInfo(n: Int) =
        PdfDocument.PageInfo.Builder(PdfCanvas.PAGE_WIDTH.toInt(), PdfCanvas.PAGE_HEIGHT.toInt(), n).create()

    private fun text(style: PdfStyle): Paint = (if (style.bold) bold else regular).apply {
        textSize = style.size
        color = style.color.toInt()
    }

    private fun stroke(width: Float, color: Long): Paint = stroke.apply {
        strokeWidth = width
        this.color = color.toInt()
    }

    override fun textWidth(text: String, style: PdfStyle): Float = text(style).measureText(text)

    override fun lineHeight(style: PdfStyle): Float = text(style).fontSpacing

    override fun drawText(text: String, x: Float, top: Float, style: PdfStyle) {
        val paint = text(style)
        page.canvas.drawText(text, x, top - paint.ascent(), paint)
    }

    override fun line(x1: Float, y1: Float, x2: Float, y2: Float, width: Float, color: Long) {
        page.canvas.drawLine(x1, y1, x2, y2, stroke(width, color))
    }

    override fun fillRect(x: Float, y: Float, w: Float, h: Float, color: Long) {
        page.canvas.drawRect(x, y, x + w, y + h, fill.apply { this.color = color.toInt() })
    }

    override fun fillRoundRect(x: Float, y: Float, w: Float, h: Float, radius: Float, color: Long) {
        page.canvas.drawRoundRect(RectF(x, y, x + w, y + h), radius, radius, fill.apply { this.color = color.toInt() })
    }

    override fun strokeRect(x: Float, y: Float, w: Float, h: Float, width: Float, color: Long) {
        page.canvas.drawRect(x, y, x + w, y + h, stroke(width, color))
    }

    override fun polyline(points: List<PdfPoint>, width: Float, color: Long) {
        if (points.isEmpty()) return
        val path = Path()
        path.moveTo(points[0].x, points[0].y)
        points.drop(1).forEach { path.lineTo(it.x, it.y) }
        page.canvas.drawPath(path, stroke(width, color))
    }

    override fun image(image: PdfImage, x: Float, y: Float, w: Float, h: Float) {
        val bitmap = image.handle as? Bitmap ?: return
        page.canvas.drawBitmap(bitmap, null, RectF(x, y, x + w, y + h), bitmapPaint)
    }

    override fun newPage() {
        document.finishPage(page)
        number++
        page = document.startPage(pageInfo(number))
    }

    fun finish() {
        document.finishPage(page)
    }
}

private const val MAX_IMAGE_SIDE = 1000

internal actual fun decodePdfImage(bytes: ByteArray): PdfImage? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_IMAGE_SIDE) sample *= 2
    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        ?: return null
    val longSide = maxOf(decoded.width, decoded.height)
    val bitmap = if (longSide > MAX_IMAGE_SIDE) {
        val scale = MAX_IMAGE_SIDE.toFloat() / longSide
        Bitmap.createScaledBitmap(decoded, (decoded.width * scale).toInt().coerceAtLeast(1), (decoded.height * scale).toInt().coerceAtLeast(1), true)
            .also { if (it !== decoded) decoded.recycle() }
    } else {
        decoded
    }
    return PdfImage(bitmap.width, bitmap.height, bitmap)
}

internal actual fun pdfDir(): String = File(AndroidPlatform.context.cacheDir, "pdfs").absolutePath

private fun uriFor(path: String) = AndroidPlatform.context.let { context ->
    FileProvider.getUriForFile(context, "${context.packageName}.files", File(path))
}

actual fun sharePdf(path: String, subject: String) {
    val context = AndroidPlatform.context
    val uri = uriFor(path)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, subject)
        clipData = ClipData.newRawUri(subject, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(send, subject).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(chooser)
}

actual fun openPdf(path: String): Boolean {
    val context = AndroidPlatform.context
    val view = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uriFor(path), "application/pdf")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return try {
        context.startActivity(view)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}
