package app.kod.field.ui

import app.kod.field.ui.components.*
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
import app.kod.field.get
import app.kod.field.resources.*
import org.jetbrains.compose.resources.stringResource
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
            item {
                EmptyState(
                    title = stringResource(Res.string.clients_empty_title),
                    body = stringResource(Res.string.clients_empty_body),
                    modifier = Modifier.padding(top = 48.dp),
                )
            }
        }
        items(state.clients, key = { it.id }) { client ->
            val details = listOfNotNull(client.address, client.phone).joinToString(" · ")
            ListRow(
                title = client.name,
                subtitle = details.ifEmpty { null },
                leading = { KodIcon(KodIcons.Person, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                onClick = { onOpenClient(client) },
            )
            HorizontalDivider(Modifier.padding(start = 56.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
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

    EditorPage(title = stringResource(if (client == null) Res.string.fab_new_client else Res.string.client_edit), onBack = onBack) {
        FormSection(stringResource(Res.string.client_section_contact))
        Field(name, { name = it }, stringResource(Res.string.client_name), capitalization = KeyboardCapitalization.Words)
        Field(phone, { phone = it }, stringResource(Res.string.client_phone), keyboardType = KeyboardType.Phone)
        Field(address, { address = it }, stringResource(Res.string.client_address), capitalization = KeyboardCapitalization.Words, onDone = ::submit)
        if (client != null && mapsAvailable) {
            FormSection(stringResource(Res.string.client_section_location))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(if (client.position != null) Res.string.client_on_map else Res.string.client_not_on_map),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                SecondaryButton(stringResource(Res.string.title_set_pin), icon = KodIcons.Place) { onSetPin(client) }
            }
        }
        editor.error?.let {
            Text(it.message.get(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        PrimaryButton(stringResource(if (client == null) Res.string.client_add else Res.string.action_save_changes), editor.busy, onClick = ::submit)
    }
}

/** Owner only: move a client's pin by panning the map under the crosshair. */
@Composable
fun PinPage(client: Client, editor: EditorState, onSave: (LatLng) -> Unit, onBack: () -> Unit) {
    EditorPage(title = stringResource(Res.string.client_pin_title, client.name), onBack = onBack) {
        client.address?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        editor.error?.let {
            Text(it.message.get(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        PinPicker(
            start = client.position,
            onPick = { if (!editor.busy) onSave(it) },
            modifier = Modifier.fillMaxWidth().height(480.dp),
        )
    }
}
