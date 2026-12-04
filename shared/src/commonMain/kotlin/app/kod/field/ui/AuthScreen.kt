package app.kod.field.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.unit.dp
import app.kod.field.account.FormState
import app.kod.field.account.Validation
import app.kod.field.resources.*
import app.kod.field.ui.components.*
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

    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
        val screenHeight = maxHeight
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Centred when it all fits, scrolls from the top when it doesn't (keyboard open, small phone).
            Column(
                modifier = Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .heightIn(min = screenHeight)
                    .padding(horizontal = 16.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            ) {
                Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.size(56.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            KodIcon(KodIcons.Brand, contentDescription = null, modifier = Modifier.size(32.dp))
                        }
                    }
                    Text(
                        stringResource(Res.string.app_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                    Text(
                        stringResource(Res.string.auth_tagline),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                KodCard {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            stringResource(if (creating) Res.string.auth_create_title else Res.string.auth_sign_in_title),
                            style = MaterialTheme.typography.titleLarge,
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
                        QuietButton(
                            stringResource(if (creating) Res.string.auth_have_account else Res.string.auth_new_here),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            creating = !creating
                            onModeChange()
                        }
                    }
                }
                KodCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(Res.string.auth_demo_title), style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(Res.string.auth_demo_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        SecondaryButton(
                            stringResource(Res.string.auth_try_demo),
                            enabled = !form.busy,
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        ) { onTryDemo(language) }
                    }
                }
            }
        }
    }
}
