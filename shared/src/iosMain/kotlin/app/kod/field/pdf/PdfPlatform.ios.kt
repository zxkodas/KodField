@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package app.kod.field.pdf

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSData
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.UIKit.NSFontAttributeName
import platform.UIKit.NSForegroundColorAttributeName
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIBezierPath
import platform.UIKit.UIColor
import platform.UIKit.UIFont
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIGraphicsImageRendererFormat
import platform.UIKit.UIGraphicsPDFRenderer
import platform.UIKit.UIGraphicsPDFRendererContext
import platform.UIKit.UIGraphicsPDFRendererFormat
import platform.UIKit.UIImage
import platform.UIKit.UIViewController
import platform.UIKit.drawAtPoint
import platform.UIKit.sizeWithAttributes

internal actual fun writePdf(path: String, render: (PdfCanvas) -> Unit) {
    val bounds = CGRectMake(0.0, 0.0, PdfCanvas.PAGE_WIDTH.toDouble(), PdfCanvas.PAGE_HEIGHT.toDouble())
    val renderer = UIGraphicsPDFRenderer(bounds = bounds, format = UIGraphicsPDFRendererFormat())
    var failure: Throwable? = null
    val written = renderer.writePDFToURL(
        NSURL.fileURLWithPath(path),
        withActions = { context ->
            if (context != null) {
                context.beginPage()
                try {
                    render(IosPdfCanvas(context))
                } catch (e: Throwable) {
                    failure = e
                }
            }
        },
        error = null,
    )
    failure?.let { throw it }
    check(written) { "The PDF couldn't be written" }
}

/** Draws with UIKit in the PDF renderer's context, which has its origin at the top left like ours. */
private class IosPdfCanvas(private val context: UIGraphicsPDFRendererContext) : PdfCanvas {
    private fun font(style: PdfStyle): UIFont =
        if (style.bold) UIFont.boldSystemFontOfSize(style.size.toDouble()) else UIFont.systemFontOfSize(style.size.toDouble())

    private fun attributes(style: PdfStyle): Map<Any?, Any?> =
        mapOf(NSFontAttributeName to font(style), NSForegroundColorAttributeName to color(style.color))

    override fun textWidth(text: String, style: PdfStyle): Float =
        NSString.create(string = text).sizeWithAttributes(attributes(style)).useContents { width.toFloat() }

    override fun lineHeight(style: PdfStyle): Float = font(style).lineHeight.toFloat()

    override fun drawText(text: String, x: Float, top: Float, style: PdfStyle) {
        NSString.create(string = text).drawAtPoint(CGPointMake(x.toDouble(), top.toDouble()), withAttributes = attributes(style))
    }

    override fun line(x1: Float, y1: Float, x2: Float, y2: Float, width: Float, color: Long) {
        polyline(listOf(PdfPoint(x1, y1), PdfPoint(x2, y2)), width, color)
    }

    override fun fillRect(x: Float, y: Float, w: Float, h: Float, color: Long) {
        color(color).setFill()
        UIBezierPath.bezierPathWithRect(rect(x, y, w, h)).fill()
    }

    override fun strokeRect(x: Float, y: Float, w: Float, h: Float, width: Float, color: Long) {
        color(color).setStroke()
        UIBezierPath.bezierPathWithRect(rect(x, y, w, h)).apply { lineWidth = width.toDouble() }.stroke()
    }

    override fun polyline(points: List<PdfPoint>, width: Float, color: Long) {
        if (points.isEmpty()) return
        val path = UIBezierPath()
        path.moveToPoint(CGPointMake(points[0].x.toDouble(), points[0].y.toDouble()))
        points.drop(1).forEach { path.addLineToPoint(CGPointMake(it.x.toDouble(), it.y.toDouble())) }
        path.lineWidth = width.toDouble()
        color(color).setStroke()
        path.stroke()
    }

    override fun image(image: PdfImage, x: Float, y: Float, w: Float, h: Float) {
        (image.handle as? UIImage)?.drawInRect(rect(x, y, w, h))
    }

    override fun newPage() {
        context.beginPage()
    }

    private fun rect(x: Float, y: Float, w: Float, h: Float) = CGRectMake(x.toDouble(), y.toDouble(), w.toDouble(), h.toDouble())

    private fun color(argb: Long): UIColor = UIColor.colorWithRed(
        red = ((argb shr 16) and 0xFF) / 255.0,
        green = ((argb shr 8) and 0xFF) / 255.0,
        blue = (argb and 0xFF) / 255.0,
        alpha = ((argb shr 24) and 0xFF) / 255.0,
    )
}

private const val MAX_IMAGE_SIDE = 1000.0

internal actual fun decodePdfImage(bytes: ByteArray): PdfImage? {
    if (bytes.isEmpty()) return null
    val data = bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }
    val image = UIImage.imageWithData(data) ?: return null
    val (width, height) = image.size.useContents { width * image.scale to height * image.scale }
    if (width <= 0.0 || height <= 0.0) return null
    val scale = minOf(1.0, MAX_IMAGE_SIDE / maxOf(width, height))
    val w = (width * scale).coerceAtLeast(1.0)
    val h = (height * scale).coerceAtLeast(1.0)
    // Redrawing also applies the photo's orientation.
    val format = UIGraphicsImageRendererFormat().apply { this.scale = 1.0 }
    val scaled = UIGraphicsImageRenderer(size = CGSizeMake(w, h), format = format).imageWithActions { _ ->
        image.drawInRect(CGRectMake(0.0, 0.0, w, h))
    }
    return PdfImage(w.toInt(), h.toInt(), scaled)
}

internal actual fun pdfDir(): String {
    val caches = NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true).first() as String
    return "$caches/pdfs"
}

/** Share and open both show the system sheet, which offers Mail, WhatsApp, Files and a preview. */
private fun presentShareSheet(path: String) {
    val root = UIApplication.sharedApplication.keyWindow?.rootViewController ?: return
    var top: UIViewController = root
    while (true) top = top.presentedViewController ?: break
    val sheet = UIActivityViewController(activityItems = listOf(NSURL.fileURLWithPath(path)), applicationActivities = null)
    sheet.popoverPresentationController?.sourceView = top.view
    top.presentViewController(sheet, animated = true, completion = null)
}

actual fun sharePdf(path: String, subject: String) = presentShareSheet(path)

actual fun openPdf(path: String): Boolean {
    presentShareSheet(path)
    return true
}
