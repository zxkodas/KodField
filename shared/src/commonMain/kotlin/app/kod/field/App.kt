package app.kod.field

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kod.field.account.AccountScreen
import app.kod.field.account.AccountViewModel
import app.kod.field.data.AccountRepository
import app.kod.field.data.Backend
import app.kod.field.data.Offline
import app.kod.field.get
import app.kod.field.jobs.JobsViewModel
import app.kod.field.resources.*
import org.jetbrains.compose.resources.stringResource
import app.kod.field.ui.AuthScreen
import app.kod.field.ui.components.CenteredProgress
import app.kod.field.ui.components.FormPage
import app.kod.field.ui.MainScreen
import app.kod.field.ui.KodFieldTheme
import app.kod.field.ui.components.ErrorState
import app.kod.field.ui.SetupScreen

@Composable
fun App() {
    val dark = when (AppSettings.theme) {
        ThemeChoice.System -> isSystemInDarkTheme()
        ThemeChoice.Light -> false
        ThemeChoice.Dark -> true
    }
    KodFieldTheme(dark = dark) {
        Surface(modifier = Modifier.fillMaxSize()) {
            if (Backend.isConfigured) AccountFlow() else NotConfigured()
        }
    }
}

@Composable
private fun AccountFlow() {
    val vm = viewModel { AccountViewModel(AccountRepository(Backend.client)) }
    val screen by vm.screen.collectAsStateWithLifecycle()
    val form by vm.form.collectAsStateWithLifecycle()
    val newInviteCode by vm.newInviteCode.collectAsStateWithLifecycle()

    when (val s = screen) {
        AccountScreen.Loading -> CenteredProgress()
        AccountScreen.SignedOut -> AuthScreen(
            form = form,
            onSignIn = vm::signIn,
            onSignUp = vm::signUp,
            onModeChange = vm::clearFormMessages,
            onTryDemo = vm::tryDemo,
        )
        is AccountScreen.NeedsCompany -> SetupScreen(
            email = s.email,
            form = form,
            onCreateCompany = vm::createCompany,
            onJoinCompany = vm::joinCompany,
            onModeChange = vm::clearFormMessages,
            onSignOut = vm::signOut,
        )
        is AccountScreen.Ready -> MainScreen(
            // One per signed-in user, so switching accounts never shows the previous user's jobs.
            jobsVm = viewModel(key = "jobs-${s.membership.userId}") {
                JobsViewModel(Offline.engine(s.membership), s.members)
            },
            accountForm = form,
            newInviteCode = newInviteCode,
            onCreateInvite = vm::createInvite,
            onDismissInvite = vm::dismissInvite,
            onSignOut = vm::signOut,
            onSwitchDemo = vm::switchDemoRole,
        )
        is AccountScreen.LoadFailed -> FormPage {
            Text(stringResource(Res.string.app_title), style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
            ErrorState(s.error.message.get(), onRetry = vm::retry)
        }
    }
}

/** Shown when local.properties has no Supabase settings (see README). */
@Composable
private fun NotConfigured() {
    FormPage {
        Text(stringResource(Res.string.app_title), style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
        Text(
            stringResource(Res.string.not_configured),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
