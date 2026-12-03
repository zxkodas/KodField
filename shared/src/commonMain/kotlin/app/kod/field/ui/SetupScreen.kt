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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import app.kod.field.account.FormState

/** After signing up: start a company as its owner, or join one with a code from the owner. */
@Composable
fun SetupScreen(
    email: String,
    form: FormState,
    onCreateCompany: (companyName: String, yourName: String) -> Unit,
    onJoinCompany: (code: String, yourName: String) -> Unit,
    onModeChange: () -> Unit,
    onSignOut: () -> Unit,
) {
    var joining by rememberSaveable { mutableStateOf(false) }
    var yourName by rememberSaveable { mutableStateOf("") }
    var companyName by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }

    FormPage {
        Text("Set up your team", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Signed in as $email",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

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

        Field(yourName, { yourName = it }, "Your name")
        if (joining) {
            Field(
                code,
                { code = it.uppercase() },
                "Invite code",
                imeAction = ImeAction.Done,
                supportingText = "8 characters, from the business owner",
            )
        } else {
            Field(companyName, { companyName = it }, "Business name", imeAction = ImeAction.Done)
        }
        FormMessage(form)
        PrimaryButton(if (joining) "Join the team" else "Create the business", form.busy) {
            if (joining) onJoinCompany(code, yourName) else onCreateCompany(companyName, yourName)
        }
        TextButton(onClick = onSignOut) { Text("Sign out") }
    }
}
