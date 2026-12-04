package app.kod.field.ui

import app.kod.field.ui.components.*
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import app.kod.field.account.FormState
import app.kod.field.account.Validation
import app.kod.field.resources.*
import org.jetbrains.compose.resources.stringResource

/**
 * After signing up: start a company as its owner, or join one with a code from the owner.
 * Neither is picked at first, so nobody creates a business by accident when they meant to join.
 */
@Composable
fun SetupScreen(
    email: String,
    form: FormState,
    onCreateCompany: (companyName: String, yourName: String) -> Unit,
    onJoinCompany: (code: String, yourName: String) -> Unit,
    onModeChange: () -> Unit,
    onSignOut: () -> Unit,
) {
    // null until the user picks: false = owns the business, true = has a code.
    var joining by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var yourName by rememberSaveable { mutableStateOf("") }
    var companyName by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }

    fun submit() {
        if (form.busy) return
        when (joining) {
            true -> onJoinCompany(code, yourName)
            false -> onCreateCompany(companyName, yourName)
            null -> Unit
        }
    }

    FormPage {
        Text(stringResource(Res.string.setup_title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 16.dp))
        Text(
            stringResource(Res.string.setup_signed_in_as, email),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(stringResource(Res.string.setup_question), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            listOf(Res.string.setup_own, Res.string.setup_have_code).forEachIndexed { index, label ->
                SegmentedButton(
                    selected = joining == (index == 1),
                    onClick = {
                        joining = index == 1
                        onModeChange()
                    },
                    shape = SegmentedButtonDefaults.itemShape(index, 2),
                ) { Text(stringResource(label)) }
            }
        }

        val mode = joining
        if (mode == null) {
            QuietButton(stringResource(Res.string.action_sign_out), modifier = Modifier.fillMaxWidth(), onClick = onSignOut)
            return@FormPage
        }

        Field(yourName, { yourName = it }, stringResource(Res.string.setup_your_name), capitalization = KeyboardCapitalization.Words)
        if (mode) {
            Field(
                code,
                { code = it },
                stringResource(Res.string.setup_invite_code),
                capitalization = KeyboardCapitalization.Characters,
                supportingText = stringResource(Res.string.setup_invite_hint),
                onDone = ::submit,
            )
        } else {
            val looksLikeCode = Validation.looksLikeInviteCode(companyName)
            Field(
                companyName,
                { companyName = it },
                stringResource(Res.string.setup_business_name),
                capitalization = KeyboardCapitalization.Words,
                isError = looksLikeCode,
                supportingText = if (looksLikeCode) stringResource(Res.string.setup_looks_like_code) else null,
                onDone = ::submit,
            )
        }
        FormMessage(form)
        PrimaryButton(stringResource(if (mode) Res.string.setup_join else Res.string.setup_create), form.busy, onClick = ::submit)
        QuietButton(stringResource(Res.string.action_sign_out), modifier = Modifier.fillMaxWidth(), onClick = onSignOut)
    }
}
