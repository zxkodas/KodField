package app.kod.field.ui

import app.kod.field.ui.components.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.kod.field.get
import app.kod.field.resources.*
import org.jetbrains.compose.resources.stringResource
import app.kod.field.jobs.CompanyDraft
import app.kod.field.jobs.CompanyProfile
import app.kod.field.jobs.Currency
import app.kod.field.jobs.EditorState
import app.kod.field.jobs.JobError
import coil3.compose.AsyncImage
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.ImageFormat
import io.github.vinceglb.filekit.compressImage
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** What happens to the logo when the form is saved. */
sealed interface LogoChange {
    data object Keep : LogoChange
    data object Remove : LogoChange
    class Replace(val png: ByteArray) : LogoChange
}

/**
 * Owner only: the business details printed on quotes and reports. The logo is shrunk to a PNG of
 * at most 600 px a side before it's uploaded.
 */
@Composable
fun BusinessEditor(
    company: CompanyProfile,
    editor: EditorState,
    loadLogo: suspend () -> ByteArray?,
    onSave: (CompanyDraft, LogoChange) -> Unit,
    onBack: () -> Unit,
) {
    val initial = remember { CompanyDraft.from(company) }
    var name by rememberSaveable { mutableStateOf(initial.name) }
    var phone by rememberSaveable { mutableStateOf(initial.phone) }
    var email by rememberSaveable { mutableStateOf(initial.email) }
    var address by rememberSaveable { mutableStateOf(initial.address) }
    var taxId by rememberSaveable { mutableStateOf(initial.taxId) }
    var currencyCode by rememberSaveable { mutableStateOf(initial.currency.code) }
    // The picked logo is kept in memory only: a bundle is no place for an image.
    var logoChange by remember { mutableStateOf<LogoChange>(LogoChange.Keep) }
    var pickError by remember { mutableStateOf<JobError?>(null) }
    val savedLogo by produceState<ByteArray?>(null) { value = if (company.logoPath != null) loadLogo() else null }
    val scope = rememberCoroutineScope()

    val picker = rememberFilePickerLauncher(type = FileKitType.Image) { file ->
        if (file == null) return@rememberFilePickerLauncher
        scope.launch {
            pickError = null
            try {
                logoChange = LogoChange.Replace(FileKit.compressImage(file, imageFormat = ImageFormat.PNG, maxWidth = 600, maxHeight = 600))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                pickError = JobError.InvalidLogo
            }
        }
    }

    fun submit() {
        if (editor.busy) return
        onSave(CompanyDraft(name, phone, email, address, taxId, Currency.fromCode(currencyCode)), logoChange)
    }

    EditorPage(title = stringResource(Res.string.team_business_details), onBack = onBack) {
        Text(
            stringResource(Res.string.business_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        FormSection(stringResource(Res.string.business_section_logo))
        val preview = when (val change = logoChange) {
            is LogoChange.Replace -> change.png
            LogoChange.Remove -> null
            LogoChange.Keep -> savedLogo
        }
        if (preview != null) {
            Box(
                Modifier.width(200.dp).height(80.dp).background(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.medium),
                contentAlignment = Alignment.CenterStart,
            ) {
                AsyncImage(model = preview, contentDescription = stringResource(Res.string.business_logo), contentScale = ContentScale.Fit, modifier = Modifier.width(200.dp).height(80.dp))
            }
        } else if (logoChange == LogoChange.Keep && company.logoPath != null) {
            Text(stringResource(Res.string.business_logo_missing), style = MaterialTheme.typography.bodyMedium)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SecondaryButton(stringResource(if (preview == null) Res.string.business_logo_choose else Res.string.business_logo_change), icon = KodIcons.Gallery) { picker.launch() }
            val hasLogo = logoChange is LogoChange.Replace || (logoChange == LogoChange.Keep && company.logoPath != null)
            if (hasLogo) DangerButton(stringResource(Res.string.business_logo_remove)) { logoChange = LogoChange.Remove }
        }

        FormSection(stringResource(Res.string.business_section_letterhead))
        Field(name, { name = it }, stringResource(Res.string.setup_business_name), capitalization = KeyboardCapitalization.Words)
        FormSection(stringResource(Res.string.business_section_contact))
        Field(phone, { phone = it }, stringResource(Res.string.client_phone), keyboardType = KeyboardType.Phone)
        Field(email, { email = it }, stringResource(Res.string.auth_email), keyboardType = KeyboardType.Email)
        Field(address, { address = it }, stringResource(Res.string.client_address), capitalization = KeyboardCapitalization.Words)
        Field(taxId, { taxId = it }, stringResource(Res.string.business_tax_id), keyboardType = KeyboardType.Text, capitalization = KeyboardCapitalization.Characters)
        MenuField(
            label = stringResource(Res.string.business_currency),
            value = currencyCode,
            options = Currency.entries,
            optionLabel = { "${it.code} (${it.symbol})" },
            onSelect = { currencyCode = it.code },
            supportingText = stringResource(Res.string.business_currency_hint),
        )

        (pickError ?: editor.error)?.let {
            Text(it.message.get(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        PrimaryButton(stringResource(Res.string.action_save), editor.busy, onClick = ::submit)
    }
}
