package app.kod.field.ui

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

    EditorPage(title = "Business details", onBack = onBack) {
        Text(
            "These go at the top of your quotes and job reports.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Text("Logo", style = MaterialTheme.typography.titleSmall)
        val preview = when (val change = logoChange) {
            is LogoChange.Replace -> change.png
            LogoChange.Remove -> null
            LogoChange.Keep -> savedLogo
        }
        if (preview != null) {
            Box(
                Modifier.width(200.dp).height(80.dp).background(MaterialTheme.colorScheme.surfaceContainer),
                contentAlignment = Alignment.CenterStart,
            ) {
                AsyncImage(model = preview, contentDescription = "Logo", contentScale = ContentScale.Fit, modifier = Modifier.width(200.dp).height(80.dp))
            }
        } else if (logoChange == LogoChange.Keep && company.logoPath != null) {
            Text("The logo isn't on this phone yet.", style = MaterialTheme.typography.bodyMedium)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { picker.launch() }) { Text(if (preview == null) "Choose logo" else "Change logo") }
            val hasLogo = logoChange is LogoChange.Replace || (logoChange == LogoChange.Keep && company.logoPath != null)
            if (hasLogo) TextButton(onClick = { logoChange = LogoChange.Remove }) { Text("Remove logo") }
        }

        Field(name, { name = it }, "Business name", capitalization = KeyboardCapitalization.Words)
        Field(phone, { phone = it }, "Phone", keyboardType = KeyboardType.Phone)
        Field(email, { email = it }, "Email", keyboardType = KeyboardType.Email)
        Field(address, { address = it }, "Address", capitalization = KeyboardCapitalization.Words)
        Field(taxId, { taxId = it }, "Tax ID (CUIT)", keyboardType = KeyboardType.Text, capitalization = KeyboardCapitalization.Characters)
        MenuField(
            label = "Currency",
            value = currencyCode,
            options = Currency.entries,
            optionLabel = { "${it.code} (${it.symbol})" },
            onSelect = { currencyCode = it.code },
            supportingText = "New quotes use it. Saved quotes keep theirs.",
        )

        (pickError ?: editor.error)?.let {
            Text(it.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        PrimaryButton("Save", editor.busy, ::submit)
    }
}
