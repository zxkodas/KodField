package app.kod.field.ui

import app.kod.field.ui.components.*
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.intl.Locale
import app.kod.field.account.FormState
import app.kod.field.account.Validation
import app.kod.field.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
fun AuthScreen(
    form: FormState,
    onSignIn: (email: String, password: String) -> Unit,
    onSignUp: (email: String, password: String) -> Unit,
    onModeChange: () -> Unit,
    onTryDemo: (lang: String) -> Unit,
) {
    val language = Locale.current.language
    var creating by rememberSaveable { mutableStateOf(false) }
    var email by rememberSaveable { mutableStateOf("") }
    val password = rememberTextFieldState()

    fun submit() {
        if (form.busy) return
        val text = password.text.toString()
        if (creating) onSignUp(email, text) else onSignIn(email, text)
    }

    FormPage {
        Text(stringResource(Res.string.app_title), style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
        PrimaryButton(stringResource(Res.string.auth_try_demo), form.busy) { onTryDemo(language) }
        Text(
            stringResource(Res.string.auth_demo_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HorizontalDivider()
        Text(
            stringResource(if (creating) Res.string.auth_create_title else Res.string.auth_sign_in_title),
            style = MaterialTheme.typography.titleMedium,
        )
        Field(email, { email = it }, stringResource(Res.string.auth_email), keyboardType = KeyboardType.Email)
        PasswordField(
            password,
            stringResource(Res.string.auth_password),
            supportingText = if (creating) stringResource(Res.string.auth_password_hint, Validation.MIN_PASSWORD_LENGTH) else null,
            onDone = ::submit,
        )
        FormMessage(form)
        PrimaryButton(stringResource(if (creating) Res.string.auth_create else Res.string.auth_sign_in), form.busy, onClick = ::submit)
        TextButton(onClick = {
            creating = !creating
            onModeChange()
        }) {
            Text(stringResource(if (creating) Res.string.auth_have_account else Res.string.auth_new_here))
        }
    }
}
