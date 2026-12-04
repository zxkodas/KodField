package app.kod.field.ui

import app.kod.field.ui.components.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.kod.field.get
import app.kod.field.resources.*
import org.jetbrains.compose.resources.stringResource
import app.kod.field.jobs.EditorState
import app.kod.field.jobs.Job
import app.kod.field.jobs.Point
import app.kod.field.jobs.SignaturePath

private const val PAD_ASPECT = 1.6f

/**
 * The client signs with a finger. Points are saved from 0 to 1 on each axis, with the pad's
 * proportions, so the signature looks the same on any screen and in the report.
 */
@Composable
fun SignaturePad(
    job: Job,
    clientName: String?,
    editor: EditorState,
    onSave: (signerName: String, strokes: List<List<Point>>, aspect: Float) -> Unit,
    onBack: () -> Unit,
) {
    var signerName by rememberSaveable { mutableStateOf(clientName.orEmpty()) }
    val strokes = remember { mutableStateListOf<SnapshotStateList<Point>>() }
    var padSize by remember { mutableStateOf(IntSize.Zero) }

    fun save() {
        val aspect = if (padSize.height > 0) padSize.width.toFloat() / padSize.height else PAD_ASPECT
        onSave(signerName, strokes.map { it.toList() }, aspect)
    }

    EditorPage(title = stringResource(Res.string.title_signature), onBack = onBack) {
        Text(
            if (clientName != null) {
                stringResource(Res.string.signature_ask_name, clientName, job.title)
            } else {
                stringResource(Res.string.signature_ask_client, job.title)
            },
            style = MaterialTheme.typography.bodyLarge,
        )
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(PAD_ASPECT)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp)),
        ) {
            val ink = MaterialTheme.colorScheme.onSurface
            Canvas(
                Modifier
                    .fillMaxSize()
                    .onSizeChanged { padSize = it }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            // Consumed, so drawing never scrolls the page.
                            down.consume()
                            val stroke = mutableStateListOf(down.position.toPoint(size))
                            strokes.add(stroke)
                            var last = down.position
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                change.consume()
                                // Skip tiny moves: the line looks the same and the data stays small.
                                if ((change.position - last).getDistance() >= 2f) {
                                    stroke.add(change.position.toPoint(size))
                                    last = change.position
                                }
                            }
                        }
                    },
            ) { drawStrokes(strokes, ink) }
            if (strokes.isEmpty()) {
                Text(
                    stringResource(Res.string.signature_here),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { strokes.clear() }, enabled = strokes.isNotEmpty()) { Text(stringResource(Res.string.signature_clear)) }
        }
        Field(
            value = signerName,
            onValueChange = { signerName = it },
            label = stringResource(Res.string.signature_name),
            capitalization = KeyboardCapitalization.Words,
            onDone = ::save,
        )
        editor.error?.let {
            Text(it.message.get(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        Button(onClick = ::save, enabled = !editor.busy, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Text(stringResource(if (editor.busy) Res.string.signature_saving else Res.string.signature_save))
        }
    }
}

private fun Offset.toPoint(size: IntSize) = Point(
    (x / size.width).coerceIn(0f, 1f),
    (y / size.height).coerceIn(0f, 1f),
)
