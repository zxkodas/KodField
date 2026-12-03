package app.kod.field.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.kod.field.account.FormState
import app.kod.field.account.Validation
import app.kod.field.data.Member
import app.kod.field.data.Membership
import app.kod.field.data.Role

/** M1 home: the company, the team, and inviting workers. Jobs arrive in M2. */
@Composable
fun HomeScreen(
    membership: Membership,
    members: List<Member>,
    form: FormState,
    newInviteCode: String?,
    onCreateInvite: () -> Unit,
    onDismissInvite: () -> Unit,
    onSignOut: () -> Unit,
) {
    val isOwner = membership.role == Role.Owner

    FormPage {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(membership.companyName, style = MaterialTheme.typography.headlineSmall)
            Text(
                "${membership.displayName} · ${membership.role.label()}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(vertical = 8.dp)) {
                Text(
                    "Team (${members.size})",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                members.forEachIndexed { index, member ->
                    if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val you = if (member.userId == membership.userId) " (you)" else ""
                        Text(member.displayName + you, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            member.role.label(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        if (isOwner) {
            Text(
                "Add a worker by sending them a code. They enter it after creating their account.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            PrimaryButton("Invite a worker", form.busy, onCreateInvite)
        }
        FormMessage(form)
        OutlinedButton(onClick = onSignOut, modifier = Modifier.fillMaxWidth()) { Text("Sign out") }
    }

    if (newInviteCode != null) {
        AlertDialog(
            onDismissRequest = onDismissInvite,
            title = { Text("Invite code") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SelectionContainer {
                        Text(
                            Validation.formatInviteCode(newInviteCode),
                            style = MaterialTheme.typography.headlineMedium,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text("Send it to your worker. It works once and expires in 7 days.")
                }
            },
            confirmButton = { TextButton(onClick = onDismissInvite) { Text("Done") } },
        )
    }
}

private fun Role.label() = when (this) {
    Role.Owner -> "Owner"
    Role.Worker -> "Worker"
}
