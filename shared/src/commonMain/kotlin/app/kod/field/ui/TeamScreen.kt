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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import app.kod.field.jobs.shareText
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
import app.kod.field.get
import app.kod.field.jobs.Schedule
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

/** "Fri 11 Dec" for the demo's end, in the phone's time zone (the raw value if it won't parse). */
@Composable
private fun demoEndLabel(expiresAt: String): String {
    val zone = TimeZone.currentSystemDefault()
    val date = runCatching { Instant.parse(expiresAt).toLocalDateTime(zone).date }.getOrNull()
        ?: return expiresAt.take(10)
    return Schedule.dayLabel(date, Clock.System.todayIn(zone)).get()
}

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
            KodCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(Res.string.demo_card_title), style = MaterialTheme.typography.titleMedium)
                    membership.demoExpiresAt?.let {
                        Text(
                            stringResource(Res.string.demo_expires, demoEndLabel(it)),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    SecondaryButton(
                        stringResource(if (isOwner) Res.string.demo_switch_worker else Res.string.demo_switch_owner),
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        icon = KodIcons.SwitchView,
                        enabled = !form.busy,
                        onClick = onSwitchDemo,
                    )
                }
            }
        }

        FormSection(stringResource(Res.string.team_title, members.size))
        KodCard(contentPadding = false) {
            members.forEachIndexed { index, member ->
                if (index > 0) HorizontalDivider(Modifier.padding(start = 56.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                ListRow(
                    title = if (member.userId == membership.userId) stringResource(Res.string.team_member_you, member.displayName) else member.displayName,
                    leading = { KodIcon(KodIcons.Person, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                    trailing = {
                        Text(member.role.label(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    },
                )
            }
        }
        if (isOwner && members.size <= 1) {
            EmptyState(
                title = stringResource(Res.string.team_empty_title),
                body = stringResource(Res.string.team_empty_body),
                modifier = Modifier.padding(vertical = 0.dp),
            )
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
                PrimaryButton(stringResource(Res.string.team_invite_button), form.busy, icon = KodIcons.Add, onClick = onCreateInvite)
            }
            SecondaryButton(stringResource(Res.string.team_business_details), modifier = Modifier.fillMaxWidth(), icon = KodIcons.Business, onClick = onOpenBusiness)
        }
        FormMessage(form)
        QuietButton(
            stringResource(if (demo) Res.string.action_leave_demo else Res.string.action_sign_out),
            modifier = Modifier.fillMaxWidth(),
            onClick = onSignOut,
        )
    }

    if (newInviteCode != null) {
        val clipboard = LocalClipboardManager.current
        val formatted = Validation.formatInviteCode(newInviteCode)
        val message = stringResource(Res.string.invite_share_message, formatted)
        AlertDialog(
            onDismissRequest = onDismissInvite,
            title = { Text(stringResource(Res.string.invite_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SelectionContainer {
                        Text(
                            formatted,
                            style = MaterialTheme.typography.displaySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(stringResource(Res.string.invite_dialog_body), style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryButton(stringResource(Res.string.invite_copy), modifier = Modifier.weight(1f), icon = KodIcons.Copy) {
                            clipboard.setText(AnnotatedString(formatted))
                        }
                        SecondaryButton(stringResource(Res.string.invite_share), modifier = Modifier.weight(1f), icon = KodIcons.Share) {
                            shareText(message)
                        }
                    }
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
