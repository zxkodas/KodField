package app.kod.field.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import app.kod.field.account.FormState
import app.kod.field.account.Validation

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
        Text("Set up your team", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Signed in as $email",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text("Are you starting a business account, or joining a team?", style = MaterialTheme.typography.bodyLarge)

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            listOf("I own the business", "I have a code").forEachIndexed { index, label ->
                SegmentedButton(
                    selected = joining == (index == 1),
                    onClick = {
                        joining = index == 1
                        onModeChange()
                    },
                    shape = SegmentedButtonDefaults.itemShape(index, 2),
                ) { Text(label) }
            }
        }

        val mode = joining
        if (mode == null) {
            TextButton(onClick = onSignOut) { Text("Sign out") }
            return@FormPage
        }

        Field(yourName, { yourName = it }, "Your name", capitalization = KeyboardCapitalization.Words)
        if (mode) {
            Field(
                code,
                { code = it },
                "Invite code",
                capitalization = KeyboardCapitalization.Characters,
                supportingText = "8 characters, from the business owner",
                onDone = ::submit,
            )
        } else {
            val looksLikeCode = Validation.looksLikeInviteCode(companyName)
            Field(
                companyName,
                { companyName = it },
                "Business name",
                capitalization = KeyboardCapitalization.Words,
                isError = looksLikeCode,
                supportingText = if (looksLikeCode) "This looks like an invite code. If the owner sent it to you, pick \"I have a code\"." else null,
                onDone = ::submit,
            )
        }
        FormMessage(form)
        PrimaryButton(if (mode) "Join the team" else "Create the business", form.busy, ::submit)
        TextButton(onClick = onSignOut) { Text("Sign out") }
    }
}
