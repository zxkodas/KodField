package app.kod.field.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxWidth
import app.kod.field.AppSettings
import app.kod.field.ThemeChoice
import app.kod.field.appLanguage
import app.kod.field.data.Membership
import app.kod.field.languageSupported
import app.kod.field.resources.*
import app.kod.field.setAppLanguage
import app.kod.field.ui.components.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Appearance, language and the account (with sign out). Opens over the tabs. */
@Composable
fun SettingsScreen(membership: Membership, companyName: String, onSignOut: () -> Unit, onBack: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    val demo = membership.isDemo

    EditorPage(title = stringResource(Res.string.action_settings), onBack = onBack) {
        FormSection(stringResource(Res.string.settings_appearance))
        Choice(
            options = listOf(
                Res.string.option_system to ThemeChoice.System,
                Res.string.option_light to ThemeChoice.Light,
                Res.string.option_dark to ThemeChoice.Dark,
            ),
            selected = AppSettings.theme,
            onSelect = AppSettings::chooseTheme,
        )

        if (languageSupported) {
            var language by remember { mutableStateOf(appLanguage()) }
            FormSection(stringResource(Res.string.settings_language))
            Choice(
                options = listOf(
                    Res.string.option_system to null,
                    Res.string.option_english to "en",
                    Res.string.option_spanish to "es",
                ),
                selected = language,
                onSelect = {
                    language = it
                    setAppLanguage(it)
                },
            )
        }

        FormSection(stringResource(Res.string.settings_account))
        InfoRows(
            listOf(
                stringResource(Res.string.settings_name) to membership.displayName,
                stringResource(Res.string.settings_role) to membership.role.label(),
                stringResource(Res.string.settings_business) to companyName,
            ),
        )
        DangerButton(
            stringResource(if (demo) Res.string.action_leave_demo else Res.string.action_sign_out),
            modifier = Modifier.fillMaxWidth(),
            onClick = { confirm = true },
        )
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(if (demo) Res.string.settings_leave_demo_title else Res.string.settings_sign_out_title)) },
            confirmButton = {
                DangerButton(stringResource(if (demo) Res.string.action_leave_demo else Res.string.action_sign_out)) {
                    confirm = false
                    onSignOut()
                }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(Res.string.action_cancel)) } },
        )
    }
}

@Composable
private fun <T> Choice(options: List<Pair<StringResource, T>>, selected: T, onSelect: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (label, value) ->
            SegmentedButton(
                selected = value == selected,
                onClick = { onSelect(value) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                label = { Text(stringResource(label)) },
            )
        }
    }
}
