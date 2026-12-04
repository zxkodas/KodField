package app.kod.field.ui

import app.kod.field.ui.components.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import app.kod.field.resources.*
import org.jetbrains.compose.resources.stringResource

/** The team, inviting workers (owners), and signing out. */
@Composable
fun TeamScreen(
    membership: Membership,
    members: List<Member>,
    form: FormState,
    newInviteCode: String?,
    contentPadding: PaddingValues,
    onCreateInvite: () -> Unit,
    onDismissInvite: () -> Unit,
    onOpenBusiness: () -> Unit,
    onSignOut: () -> Unit,
    onSwitchDemo: () -> Unit,
) {
    val isOwner = membership.role == Role.Owner
    val demo = membership.isDemo

    FormPage(modifier = Modifier.padding(contentPadding)) {
        if (demo) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(Res.string.demo_card_title), style = MaterialTheme.typography.titleSmall)
                    membership.demoExpiresAt?.let {
                        Text(stringResource(Res.string.demo_expires, it.take(10)), style = MaterialTheme.typography.bodyMedium)
                    }
                    OutlinedButton(onClick = onSwitchDemo, enabled = !form.busy, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(if (isOwner) Res.string.demo_switch_worker else Res.string.demo_switch_owner))
                    }
                }
            }
        }
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(vertical = 8.dp)) {
                Text(
                    stringResource(Res.string.team_title, members.size),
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
                        val name = if (member.userId == membership.userId) stringResource(Res.string.team_member_you, member.displayName) else member.displayName
                        Text(name, style = MaterialTheme.typography.bodyLarge)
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
            if (demo) {
                Text(
                    stringResource(Res.string.demo_invites_off),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    stringResource(Res.string.team_invite_help),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                PrimaryButton(stringResource(Res.string.team_invite_button), form.busy, onClick = onCreateInvite)
            }
            OutlinedButton(onClick = onOpenBusiness, modifier = Modifier.fillMaxWidth()) { Text(stringResource(Res.string.team_business_details)) }
        }
        FormMessage(form)
        OutlinedButton(onClick = onSignOut, modifier = Modifier.fillMaxWidth()) { Text(stringResource(if (demo) Res.string.action_leave_demo else Res.string.action_sign_out)) }
    }

    if (newInviteCode != null) {
        AlertDialog(
            onDismissRequest = onDismissInvite,
            title = { Text(stringResource(Res.string.invite_dialog_title)) },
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
                    Text(stringResource(Res.string.invite_dialog_body))
                }
            },
            confirmButton = { TextButton(onClick = onDismissInvite) { Text(stringResource(Res.string.action_done)) } },
        )
    }
}

@Composable
fun Role.label(): String = stringResource(
    when (this) {
        Role.Owner -> Res.string.role_owner
        Role.Worker -> Res.string.role_worker
    },
)
