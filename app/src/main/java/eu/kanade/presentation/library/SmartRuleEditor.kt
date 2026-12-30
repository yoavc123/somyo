package eu.kanade.presentation.library

// KMK -->
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import eu.kanade.tachiyomi.data.library.SmartRules
import tachiyomi.core.common.preference.Preference
import tachiyomi.i18n.MR
import tachiyomi.i18n.kmk.KMR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
internal fun SmartRuleEditor(preference: Preference<String>) {
    var open by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { open = true }) { Text(stringResource(KMR.strings.smart_edit)) }
    if (!open) return
    var text by rememberSaveable { mutableStateOf(preference.get()) }
    val valid = remember(text) { runCatching { SmartRules.parse(text) }.isSuccess }
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(stringResource(KMR.strings.smart_edit)) },
        text = {
            Column(androidx.compose.ui.Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(KMR.strings.smart_help))
                Text(stringResource(KMR.strings.personal_rules))
                OutlinedTextField(text, { text = it }, minLines = 4, maxLines = 10, isError = !valid)
                if (!valid) Text(stringResource(KMR.strings.smart_invalid))
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                preference.set(text)
                open = false
            }) { Text(stringResource(MR.strings.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = { open = false }) { Text(stringResource(MR.strings.action_cancel)) }
        },
    )
}
// KMK <--
