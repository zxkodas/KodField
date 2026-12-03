package app.kod.field.ui

import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import app.kod.field.account.FormState
import app.kod.field.account.Validation

@Composable
fun AuthScreen(
    form: FormState,
    onSignIn: (email: String, password: String) -> Unit,
    onSignUp: (email: String, password: String) -> Unit,
    onModeChange: () -> Unit,
) {
    var creating by rememberSaveable { mutableStateOf(false) }
    var email by rememberSaveable { mutableStateOf("") }
    val password = rememberTextFieldState()

    fun submit() {
        if (form.busy) return
        val text = password.text.toString()
        if (creating) onSignUp(email, text) else onSignIn(email, text)
    }

    FormPage {
        Text("Kod Field", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
        Text(
            if (creating) "Create your account" else "Sign in to your team",
            style = MaterialTheme.typography.titleMedium,
        )
        Field(email, { email = it }, "Email", keyboardType = KeyboardType.Email)
        PasswordField(
            password,
            "Password",
            supportingText = if (creating) "At least ${Validation.MIN_PASSWORD_LENGTH} characters" else null,
            onDone = ::submit,
        )
        FormMessage(form)
        PrimaryButton(if (creating) "Create account" else "Sign in", form.busy, ::submit)
        TextButton(onClick = {
            creating = !creating
            onModeChange()
        }) {
            Text(if (creating) "I already have an account" else "New here? Create an account")
        }
    }
}
