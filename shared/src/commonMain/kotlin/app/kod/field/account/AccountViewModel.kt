package app.kod.field.account

import app.kod.field.resources.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.kod.field.data.AccountRepository
import app.kod.field.data.DemoSessions
import app.kod.field.data.Role
import app.kod.field.data.Member
import app.kod.field.data.Membership
import app.kod.field.data.Offline
import app.kod.field.push.PushPlatform
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.exceptions.HttpRequestException
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.StringResource

sealed interface AccountScreen {
    data object Loading : AccountScreen
    data object SignedOut : AccountScreen
    data class NeedsCompany(val email: String) : AccountScreen
    data class Ready(val membership: Membership, val members: List<Member>) : AccountScreen
    data class LoadFailed(val error: AccountError) : AccountScreen
}

/** What the forms show while a request runs or after it fails. */
data class FormState(
    val busy: Boolean = false,
    val error: AccountError? = null,
    val notice: StringResource? = null,
)

class AccountViewModel(private val repository: AccountRepository) : ViewModel() {

    private val _screen = MutableStateFlow<AccountScreen>(AccountScreen.Loading)
    val screen: StateFlow<AccountScreen> = _screen.asStateFlow()

    private val _form = MutableStateFlow(FormState())
    val form: StateFlow<FormState> = _form.asStateFlow()

    /** The last invite code created in this session, shown to the owner until dismissed. */
    private val _newInviteCode = MutableStateFlow<String?>(null)
    val newInviteCode: StateFlow<String?> = _newInviteCode.asStateFlow()

    private var loadJob: Job? = null

    private val demoSessions = DemoSessions()

    /** True while the demo starts or switches person: the session changes several times, and the screens must not flash. */
    private var changingSession = false

    /** The push token this app run registered, so sign-out can remove it. */
    private var pushToken: String? = null

    /** A code-like business name the user already saw the warning for. */
    private var confirmedCodeLikeName: String? = null

    init {
        viewModelScope.launch {
            repository.sessionStatus.collect { status ->
                when (status) {
                    is SessionStatus.Authenticated -> if (!changingSession) loadMembership()
                    is SessionStatus.NotAuthenticated -> if (!changingSession) {
                        loadJob?.cancel()
                        _screen.value = AccountScreen.SignedOut
                    }
                    // The client reloads the session each time the app comes back to the front. Keep the
                    // open screens instead of flashing the spinner, which would drop their back stack.
                    SessionStatus.Initializing -> if (_screen.value !is AccountScreen.Ready) _screen.value = AccountScreen.Loading
                    // The stored session couldn't be refreshed (usually no connection). The client keeps
                    // retrying; meanwhile the app works from what's saved on the phone.
                    is SessionStatus.RefreshFailure -> {
                        loadJob?.cancel()
                        loadJob = viewModelScope.launch { openOffline(userId = null) }
                    }
                }
            }
        }
    }

    fun retry() = loadMembership()

    fun clearFormMessages() = _form.update { it.copy(error = null, notice = null) }

    fun signIn(email: String, password: String) {
        if (!Validation.isValidEmail(email) || password.isEmpty()) return fail(AccountError.InvalidCredentials)
        submit { repository.signIn(email, password) }
    }

    fun signUp(email: String, password: String) {
        if (!Validation.isValidEmail(email)) return fail(AccountError.InvalidCredentials)
        if (!Validation.isValidPassword(password)) return fail(AccountError.WeakPassword)
        submit {
            val ready = repository.signUp(email, password)
            if (!ready) {
                _form.update { it.copy(notice = Res.string.account_notice_check_inbox) }
            }
        }
    }

    fun createCompany(companyName: String, yourName: String) {
        if (!Validation.isValidName(companyName, Validation.MAX_COMPANY_NAME) ||
            !Validation.isValidName(yourName, Validation.MAX_PERSON_NAME)
        ) return fail(AccountError.InvalidName)
        // A code-like name gets one warning; tapping Create again with the same name goes ahead.
        val name = companyName.trim()
        if (Validation.looksLikeInviteCode(name) && confirmedCodeLikeName != name) {
            confirmedCodeLikeName = name
            return fail(AccountError.NameLooksLikeCode)
        }
        submit {
            repository.createCompany(companyName, yourName)
            loadMembership()
        }
    }

    fun joinCompany(code: String, yourName: String) {
        if (!Validation.isValidInviteCode(code)) return fail(AccountError.InviteInvalid)
        if (!Validation.isValidName(yourName, Validation.MAX_PERSON_NAME)) return fail(AccountError.InvalidName)
        submit {
            repository.joinCompany(Validation.normalizeInviteCode(code), yourName)
            loadMembership()
        }
    }

    /** Starts a sample business for someone without an account. [lang] picks the language of its data. */
    fun tryDemo(lang: String) {
        if (_form.value.busy) return
        changingSession = true
        submit {
            try {
                repository.startDemo(lang)
                repository.currentSession()?.let { demoSessions.save(Role.Owner, it) }
            } finally {
                changingSession = false
            }
            loadMembership()
        }
    }

    /**
     * Switches between the demo's owner and its worker. [unsent] is how many changes this phone still
     * has to send: they belong to the person being left, so the switch waits until there are none.
     */
    fun switchDemoRole(unsent: Int) {
        val ready = _screen.value as? AccountScreen.Ready ?: return
        if (!ready.membership.isDemo) return
        if (unsent > 0) return fail(AccountError.DemoWaitSync)
        val from = ready.membership.role
        val to = if (from == Role.Owner) Role.Worker else Role.Owner
        changingSession = true
        submit {
            try {
                pushToken?.let { token -> withTimeoutOrNull(3_000) { runCatching { repository.deletePushToken(token) } } }
                pushToken = null
                repository.currentSession()?.let { demoSessions.save(from, it) }
                val saved = demoSessions.load(to)
                if (saved != null) {
                    repository.forgetSession()
                    Offline.clear()
                    repository.useSession(saved)
                } else {
                    // First time as the worker: ask for a code as the owner, then become a new user with it.
                    val code = repository.demoWorkerCode()
                    repository.forgetSession()
                    Offline.clear()
                    try {
                        repository.signInAnonymously()
                        repository.claimDemoWorker(code)
                    } catch (e: Exception) {
                        // Go back to the owner rather than staying signed in as nobody.
                        runCatching { repository.forgetSession() }
                        demoSessions.load(from)?.let { runCatching { repository.useSession(it) } }
                        throw e
                    }
                    repository.currentSession()?.let { demoSessions.save(to, it) }
                }
            } finally {
                changingSession = false
            }
            loadMembership()
        }
    }

    fun createInvite() = submit { _newInviteCode.value = repository.createInvite() }

    fun dismissInvite() {
        _newInviteCode.value = null
    }

    /** Signs out and wipes this phone's copy, including changes not sent yet (the screen warns first). */
    fun signOut() = submit {
        _newInviteCode.value = null
        pushToken?.let { token ->
            // Best effort: without it the old account could still get this phone's notifications.
            withTimeoutOrNull(3_000) { runCatching { repository.deletePushToken(token) } }
        }
        pushToken = null
        val demo = (_screen.value as? AccountScreen.Ready)?.membership?.isDemo == true
        changingSession = demo
        try {
            repository.signOut()
            if (demo) leaveOtherDemoPerson()
        } finally {
            changingSession = false
        }
        Offline.clear()
        demoSessions.clear()
        if (demo) _screen.value = AccountScreen.SignedOut
    }

    /** Signs out the saved demo sessions too (the current one is already out), so none stays valid. Best effort. */
    private suspend fun leaveOtherDemoPerson() {
        for (role in Role.entries) {
            val saved = demoSessions.load(role) ?: continue
            runCatching {
                withTimeoutOrNull(3_000) {
                    repository.useSession(saved)
                    repository.signOut()
                }
            }
        }
    }

    /** Once per app run, once the user is known, when this build has push. Errors are ignored. */
    private fun registerPush() {
        if (!PushPlatform.available || pushToken != null) return
        viewModelScope.launch {
            try {
                val token = PushPlatform.token() ?: return@launch
                repository.savePushToken(token)
                pushToken = token
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    private fun loadMembership() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            try {
                val membership = repository.membership()
                _screen.value = if (membership == null) {
                    AccountScreen.NeedsCompany(repository.currentEmail().orEmpty())
                } else {
                    val members = repository.members(membership.companyId)
                    Offline.store.saveMembership(membership, members, onNewUser = { Offline.clear() })
                    AccountScreen.Ready(membership, members)
                }
                registerPush()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val error = e.toAccountError()
                if (error == AccountError.Network) {
                    openOffline(repository.currentUserId())
                } else {
                    _screen.value = AccountScreen.LoadFailed(error)
                }
            }
        }
    }

    /**
     * Opens with the membership saved at the last online start, if it's this user's ([userId] null:
     * the session's user isn't known, so the saved one is used). Otherwise there's nothing to show.
     */
    private suspend fun openOffline(userId: String?) {
        val saved = Offline.store.membership()?.takeIf { userId == null || it.first.userId == userId }
        _screen.value = if (saved != null) {
            AccountScreen.Ready(saved.first, saved.second)
        } else {
            AccountScreen.LoadFailed(AccountError.Network)
        }
    }

    private fun submit(action: suspend () -> Unit) {
        if (_form.value.busy) return
        _form.value = FormState(busy = true)
        viewModelScope.launch {
            try {
                action()
                _form.update { it.copy(busy = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _form.value = FormState(error = e.toAccountError())
            }
        }
    }

    private fun fail(error: AccountError) {
        _form.value = FormState(error = error)
    }

    private fun Exception.toAccountError(): AccountError = when (this) {
        is HttpRequestException, is HttpRequestTimeoutException -> AccountError.Network
        else -> AccountError.fromServerMessage(message)
    }
}
