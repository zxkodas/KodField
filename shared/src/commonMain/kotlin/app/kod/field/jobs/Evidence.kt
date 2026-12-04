package app.kod.field.jobs

import app.kod.field.resources.*
import org.jetbrains.compose.resources.StringResource
import kotlin.math.roundToInt
import kotlin.time.Instant

enum class PhotoKind(val key: String, val label: StringResource) {
    Before("before", Res.string.photo_before),
    After("after", Res.string.photo_after),
    ;

    companion object {
        fun fromKey(key: String): PhotoKind = entries.firstOrNull { it.key == key } ?: error("Unknown photo kind: $key")
    }
}

/**
 * A job photo. [url] is a short-lived signed link to the private file. A photo taken on this phone
 * that is still [waiting] to upload shows from its [localFile].
 */
data class Photo(
    val id: String,
    val jobId: String,
    val kind: PhotoKind,
    val path: String,
    val url: String?,
    val localFile: String? = null,
    val waiting: Boolean = false,
)

/** The client's signature: the drawn lines, see [SignaturePath]. */
data class Signature(
    val jobId: String,
    val signerName: String,
    val strokes: List<List<Point>>,
    /** The pad's width divided by its height, so it's drawn in the same proportions. */
    val aspect: Float,
    val signedAt: Instant,
)

/** A point in a signature, with both coordinates from 0 to 1. */
data class Point(val x: Float, val y: Float)

/**
 * Signatures are saved as SVG-style path data in a 1000x1000 box ("M120 340L125 338L..."): small,
 * the same on every platform, and easy to draw sharply in the PDF report later. Only M, L, digits
 * and spaces, which the database checks.
 */
object SignaturePath {
    private const val SCALE = 1000
    const val MAX_LENGTH = 100_000
    const val MAX_SIGNER_NAME = 80

    fun encode(strokes: List<List<Point>>): String = buildString {
        strokes.filter { it.isNotEmpty() }.forEach { stroke ->
            stroke.forEachIndexed { index, point ->
                append(if (index == 0) 'M' else 'L')
                append(scaled(point.x)).append(' ').append(scaled(point.y))
            }
        }
    }

    fun decode(path: String): List<List<Point>> {
        val strokes = mutableListOf<MutableList<Point>>()
        Regex("([ML])(\\d+) (\\d+)").findAll(path).forEach { match ->
            val (command, x, y) = match.destructured
            if (command == "M" || strokes.isEmpty()) strokes.add(mutableListOf())
            strokes.last().add(Point(x.toFloat() / SCALE, y.toFloat() / SCALE))
        }
        return strokes
    }

    /** Null when the signature can be saved, else why not. */
    fun validate(signerName: String, strokes: List<List<Point>>): JobError? = when {
        signerName.trim().length !in 1..MAX_SIGNER_NAME -> JobError.InvalidSignerName
        strokes.sumOf { it.size } < 2 -> JobError.EmptySignature
        encode(strokes).length > MAX_LENGTH -> JobError.InvalidSignature
        else -> null
    }

    private fun scaled(value: Float): Int = (value.coerceIn(0f, 1f) * SCALE).roundToInt()
}
