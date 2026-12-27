package eu.kanade.tachiyomi.profile

// KMK -->
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tachiyomi.i18n.MR
import tachiyomi.i18n.kmk.KMR
import tachiyomi.presentation.core.i18n.stringResource

internal class ProfileUnlockActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        ProfileRuntime.registry.completeStartup(ProfileRuntime.id)
        setContent {
            MaterialTheme {
                Surface {
                    UnlockProfile(this)
                }
            }
        }
    }
}

@Composable
private fun UnlockProfile(activity: ProfileUnlockActivity) {
    val scope = rememberCoroutineScope()
    val registry = ProfileRuntime.registry
    val profiles = remember { registry.read().profiles }
    val active = profiles.first { it.id == ProfileRuntime.id }
    var pin by remember { mutableStateOf("") }
    var incorrect by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(stringResource(KMR.strings.profile_unlock_title, active.name), style = MaterialTheme.typography.headlineSmall)
            PinInput(pin, {
                pin = it
                incorrect = false
            }, incorrect)
            if (incorrect) Text(stringResource(KMR.strings.profile_wrong_pin))
            Button(
                enabled = pin.length >= 4 && !busy,
                onClick = {
                    busy = true
                    scope.launch {
                        val unlocked = withContext(Dispatchers.Default) { ProfileRuntime.unlock(pin) }
                        busy = false
                        if (unlocked) {
                            activity.startActivity(ProfileRuntime.mainIntent(activity))
                            activity.finish()
                        } else {
                            incorrect = true
                        }
                    }
                },
            ) { Text(stringResource(KMR.strings.profile_unlock)) }
            if (error) Text(stringResource(KMR.strings.profile_operation_failed))
        }
        items(profiles.filterNot { it.id == active.id }, key = { it.id }) { profile ->
            TextButton(
                enabled = !busy,
                onClick = {
                    busy = true
                    scope.launch {
                        try {
                            ProfileRuntime.switch(activity, profile.id)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            error = true
                        } finally {
                            busy = false
                        }
                    }
                },
            ) { Text(stringResource(KMR.strings.profile_switch_to, profile.name)) }
        }
    }
}

@Composable
internal fun ProfileOperationDialog(
    currentDialog: ProfileDialog,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var input by remember(currentDialog) { mutableStateOf((currentDialog as? ProfileDialog.Name)?.profile?.name.orEmpty()) }
    val title = when (currentDialog) {
        is ProfileDialog.Name -> if (currentDialog.profile == null) KMR.strings.profile_add else KMR.strings.profile_rename
        is ProfileDialog.Pin -> KMR.strings.profile_set_pin
        is ProfileDialog.Delete -> KMR.strings.profile_delete_title
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            when (currentDialog) {
                is ProfileDialog.Name -> OutlinedTextField(
                    value = input,
                    onValueChange = { input = it.take(64) },
                    label = { Text(stringResource(KMR.strings.profile_name)) },
                    singleLine = true,
                )
                is ProfileDialog.Pin -> Column {
                    Text(stringResource(KMR.strings.profile_pin_summary))
                    PinInput(input, { input = it }, false)
                }
                is ProfileDialog.Delete -> Column {
                    Text(stringResource(KMR.strings.profile_delete_confirm, currentDialog.profile.name))
                    if (currentDialog.profile.pin != null) PinInput(input, { input = it }, false)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = when (currentDialog) {
                    is ProfileDialog.Name -> input.isNotBlank()
                    is ProfileDialog.Pin -> input.isEmpty() || input.length >= 4
                    is ProfileDialog.Delete -> currentDialog.profile.pin == null || input.length >= 4
                },
                onClick = { onConfirm(input) },
            ) { Text(stringResource(MR.strings.action_ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(MR.strings.action_cancel)) }
        },
    )
}

@Composable
internal fun PinInput(value: String, onChange: (String) -> Unit, error: Boolean) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.filter { digit -> digit in '0'..'9' }.take(12)) },
        label = { Text(stringResource(KMR.strings.profile_pin)) },
        singleLine = true,
        isError = error,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
    )
}

internal sealed interface ProfileDialog {
    data class Name(val profile: Profile?) : ProfileDialog
    data class Pin(val profile: Profile) : ProfileDialog
    data class Delete(val profile: Profile) : ProfileDialog
}
// KMK <--
