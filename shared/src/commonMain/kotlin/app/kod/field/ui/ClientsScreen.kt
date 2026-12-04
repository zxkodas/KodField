package app.kod.field.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.Alignment
import app.kod.field.map.mapsAvailable
import app.kod.field.map.LatLng
import app.kod.field.map.PinPicker
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.kod.field.jobs.Client
import app.kod.field.jobs.ClientDraft
import app.kod.field.jobs.EditorState
import app.kod.field.jobs.JobsState

/** Owner only: the company's clients. */
@Composable
fun ClientsScreen(state: JobsState, contentPadding: PaddingValues, onOpenClient: (Client) -> Unit) {
    LazyColumn(
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 96.dp,
        ),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (!state.loading && state.clients.isEmpty()) {
            item { EmptyMessage("No clients yet. Tap New client to add the first one.") }
        }
        items(state.clients, key = { it.id }) { client ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenClient(client) }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(client.name, style = MaterialTheme.typography.bodyLarge)
                val details = listOfNotNull(client.phone, client.address).joinToString(" · ")
                if (details.isNotEmpty()) {
                    Text(details, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
        }
    }
}

/** Owner only: add a client, or edit one. [client] is null for a new client. */
@Composable
fun ClientEditor(
    client: Client?,
    editor: EditorState,
    onSave: (ClientDraft) -> Unit,
    onSetPin: (Client) -> Unit,
    onBack: () -> Unit,
) {
    var name by rememberSaveable(client?.id) { mutableStateOf(client?.name.orEmpty()) }
    var phone by rememberSaveable(client?.id) { mutableStateOf(client?.phone.orEmpty()) }
    var address by rememberSaveable(client?.id) { mutableStateOf(client?.address.orEmpty()) }

    fun submit() {
        if (!editor.busy) onSave(ClientDraft(name, phone, address))
    }

    EditorPage(title = if (client == null) "New client" else "Edit client", onBack = onBack) {
        Field(name, { name = it }, "Name", capitalization = KeyboardCapitalization.Words)
        Field(phone, { phone = it }, "Phone", keyboardType = KeyboardType.Phone)
        Field(address, { address = it }, "Address", capitalization = KeyboardCapitalization.Words, onDone = ::submit)
        if (client != null && mapsAvailable) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Location: " + if (client.position != null) "On the map" else "Not on the map",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(onClick = { onSetPin(client) }) { Text("Set pin") }
            }
        }
        editor.error?.let {
            Text(it.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        PrimaryButton(if (client == null) "Add client" else "Save changes", editor.busy, ::submit)
    }
}

/** Owner only: move a client's pin by panning the map under the crosshair. */
@Composable
fun PinPage(client: Client, editor: EditorState, onSave: (LatLng) -> Unit, onBack: () -> Unit) {
    EditorPage(title = "Set pin: ${client.name}", onBack = onBack) {
        client.address?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        editor.error?.let {
            Text(it.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        PinPicker(
            start = client.position,
            onPick = { if (!editor.busy) onSave(it) },
            modifier = Modifier.fillMaxWidth().height(480.dp),
        )
    }
}
