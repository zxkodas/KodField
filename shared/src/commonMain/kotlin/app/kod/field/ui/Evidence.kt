package app.kod.field.ui

import app.kod.field.ui.components.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.kod.field.get
import app.kod.field.jobs.Photo
import app.kod.field.jobs.PhotoKind
import app.kod.field.jobs.Point
import app.kod.field.jobs.Signature
import app.kod.field.resources.*
import org.jetbrains.compose.resources.stringResource
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.compressImage
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.compose.rememberCameraPickerLauncher
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher

/** Shrinks a picked photo to a JPEG of at most 1600 px a side, upright. */
private suspend fun PlatformFile.toJpeg(): ByteArray =
    FileKit.compressImage(this, quality = 80, maxWidth = 1600, maxHeight = 1600)

/**
 * Before and after photos. Whoever works on the job adds them from the camera or the gallery;
 * tapping one opens it full screen, where owners can delete it.
 */
@Composable
fun PhotosSection(
    photos: (PhotoKind) -> List<Photo>,
    uploads: (PhotoKind) -> Int,
    canAdd: Boolean,
    canDelete: Boolean,
    onAdd: (PhotoKind, suspend () -> ByteArray) -> Unit,
    onDelete: (Photo) -> Unit,
) {
    // Which section opened the camera or gallery; saved because the camera may recreate the app.
    var pendingKind by rememberSaveable { mutableStateOf(PhotoKind.Before) }
    var viewing by remember { mutableStateOf<Photo?>(null) }
    val camera = rememberCameraPickerLauncher { file -> file?.let { onAdd(pendingKind) { it.toJpeg() } } }
    val gallery = rememberFilePickerLauncher(type = FileKitType.Image) { file ->
        file?.let { onAdd(pendingKind) { it.toJpeg() } }
    }

    PhotoKind.entries.forEach { kind ->
        val list = photos(kind)
        val uploading = uploads(kind)
        if (list.isEmpty() && uploading == 0 && !canAdd) return@forEach
        Text(stringResource(if (kind == PhotoKind.Before) Res.string.photos_before else Res.string.photos_after), style = MaterialTheme.typography.titleSmall)
        if (list.isNotEmpty() || uploading > 0) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            ) {
                list.forEach { photo -> Thumbnail(photo, onClick = { viewing = photo }) }
                repeat(uploading) {
                    Box(ThumbnailShape, contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(28.dp))
                    }
                }
            }
        }
        if (canAdd) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    pendingKind = kind
                    camera.launch()
                }) { Text(stringResource(Res.string.photo_take)) }
                OutlinedButton(onClick = {
                    pendingKind = kind
                    gallery.launch()
                }) { Text(stringResource(Res.string.photo_gallery)) }
            }
        }
    }

    viewing?.let { photo ->
        PhotoViewer(
            photo = photo,
            canDelete = canDelete,
            onDelete = {
                viewing = null
                onDelete(photo)
            },
            onClose = { viewing = null },
        )
    }
}

private val ThumbnailShape: Modifier
    @Composable get() = Modifier
        .size(96.dp)
        .clip(RoundedCornerShape(8.dp))
        .background(MaterialTheme.colorScheme.surfaceContainerHigh)

@Composable
private fun Thumbnail(photo: Photo, onClick: () -> Unit) {
    Box {
        PhotoImage(
            photo = photo,
            contentScale = ContentScale.Crop,
            modifier = ThumbnailShape.clickable(onClick = onClick),
        )
        if (photo.waiting) {
            Text(
                stringResource(Res.string.photo_waiting),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(4.dp)
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
    }
}

/**
 * Signed links change on every visit, so images are cached by their file path instead: a photo
 * downloads once, and shows without a connection after that. A photo still waiting to upload
 * shows from its file on the phone; once uploaded, its image is put in the cache under the same
 * path. Without a signed link (offline), any web address works as a stand-in, because the cache is
 * checked first.
 */
@Composable
private fun PhotoImage(photo: Photo, contentScale: ContentScale, modifier: Modifier) {
    val context = LocalPlatformContext.current
    val data = photo.localFile?.let { "file://$it" } ?: photo.url ?: "https://offline.invalid/${photo.path}"
    val request = remember(photo.path, data) {
        ImageRequest.Builder(context)
            .data(data)
            .memoryCacheKey(photo.path)
            .diskCacheKey(photo.path)
            .build()
    }
    AsyncImage(
        model = request,
        contentDescription = stringResource(if (photo.kind == PhotoKind.Before) Res.string.change_photo_before else Res.string.change_photo_after),
        contentScale = contentScale,
        modifier = modifier,
    )
}

@Composable
private fun PhotoViewer(photo: Photo, canDelete: Boolean, onDelete: () -> Unit, onClose: () -> Unit) {
    var confirmDelete by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            PhotoImage(photo, ContentScale.Fit, Modifier.fillMaxSize())
            Row(
                Modifier.fillMaxWidth().safeDrawingPadding().padding(8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TextButton(onClick = onClose) { Text(stringResource(Res.string.action_close), color = Color.White) }
                if (canDelete) {
                    TextButton(onClick = { confirmDelete = true }) { Text(stringResource(Res.string.action_delete), color = Color.White) }
                }
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(Res.string.photo_delete_title)) },
            text = { Text(stringResource(Res.string.photo_delete_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete()
                }) { Text(stringResource(Res.string.action_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(Res.string.cancel_dialog_keep)) } },
        )
    }
}

/** The client's signature on the job page, and the button to get it (again). */
@Composable
fun SignatureSection(signature: Signature?, signedAt: String?, canSign: Boolean, onSign: () -> Unit) {
    if (signature == null && !canSign) return
    Text(stringResource(Res.string.title_signature), style = MaterialTheme.typography.titleSmall)
    if (signature != null) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SignatureImage(
                strokes = signature.strokes,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(signature.aspect)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)),
            )
            Text(
                stringResource(Res.string.signature_signed_by, signature.signerName) + (signedAt?.let { " · $it" } ?: ""),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (canSign) {
        OutlinedButton(onClick = onSign) { Text(stringResource(if (signature == null) Res.string.signature_get else Res.string.signature_again)) }
    }
}

/** Draws strokes whose points go from 0 to 1 on each axis, stretched to the box. */
@Composable
fun SignatureImage(strokes: List<List<Point>>, modifier: Modifier = Modifier) {
    val ink = MaterialTheme.colorScheme.onSurface
    Canvas(modifier) { drawStrokes(strokes, ink) }
}

fun DrawScope.drawStrokes(strokes: List<List<Point>>, ink: Color) {
    val style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    strokes.forEach { stroke ->
        if (stroke.isEmpty()) return@forEach
        val path = Path()
        stroke.forEachIndexed { index, point ->
            val at = point.toOffset(size)
            if (index == 0) path.moveTo(at.x, at.y) else path.lineTo(at.x, at.y)
        }
        // A tap is a single point: draw it as a dot.
        if (stroke.size == 1 || stroke.all { it == stroke[0] }) {
            drawCircle(ink, radius = style.width / 2, center = stroke[0].toOffset(size))
        } else {
            drawPath(path, ink, style = style)
        }
    }
}

private fun Point.toOffset(size: Size) = Offset(x * size.width, y * size.height)
