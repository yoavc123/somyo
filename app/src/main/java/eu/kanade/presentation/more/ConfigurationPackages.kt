package eu.kanade.presentation.more

// KMK -->
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import eu.kanade.presentation.more.settings.widget.TextPreferenceWidget
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.i18n.MR
import tachiyomi.i18n.kmk.KMR
import tachiyomi.presentation.core.i18n.stringResource
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

@Composable
internal fun ConfigurationPackages() {
    val library = remember { Injekt.get<LibraryPreferences>() }
    val reader = remember { Injekt.get<ReaderPreferences>() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by rememberSaveable { mutableStateOf(false) }
    var pending by remember { mutableStateOf<SomyoPackage?>(null) }
    val success = stringResource(KMR.strings.pack_done)
    val failure = stringResource(KMR.strings.pack_failed)
    fun report(ok: Boolean) {
        Toast.makeText(context, if (ok) success else failure, Toast.LENGTH_LONG).show()
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            scope.launch {
                report(
                    withContext(Dispatchers.IO) {
                        runCatching {
                            val bytes = SomyoPackage.capture(library, reader).encode().encodeToByteArray()
                            requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
                        }.isSuccess
                    },
                )
            }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                pending = withContext(Dispatchers.IO) {
                    runCatching {
                        val data = requireNotNull(context.contentResolver.openInputStream(uri)).bufferedReader().use { input ->
                            buildString {
                                while (true) {
                                    val next = input.read()
                                    if (next == -1) break
                                    require(length < 65536)
                                    append(next.toChar())
                                }
                            }
                        }
                        SomyoPackage.decode(data).also { it.validate(library, reader) }
                    }.getOrNull()
                }
                if (pending == null) report(false)
            }
        }
    }
    TextPreferenceWidget(
        title = stringResource(KMR.strings.pack_title),
        icon = Icons.Outlined.Settings,
        onPreferenceClick = { open = true },
    )
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(stringResource(KMR.strings.pack_title)) },
            text = {
                Column {
                    Text(stringResource(KMR.strings.pack_help))
                    TextButton(onClick = {
                        open = false
                        export.launch("somyo-settings.json")
                    }) { Text(stringResource(KMR.strings.pack_export)) }
                    TextButton(onClick = {
                        open = false
                        picker.launch(arrayOf("application/json", "text/plain"))
                    }) { Text(stringResource(KMR.strings.pack_import)) }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text(stringResource(MR.strings.action_cancel)) } },
        )
    }
    pending?.let { pack ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(stringResource(KMR.strings.pack_import)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(stringResource(KMR.strings.pack_review))
                    Text(pack.rules)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    report(runCatching { pack.applyTo(library, reader) }.isSuccess)
                    pending = null
                }) { Text(stringResource(MR.strings.action_save)) }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(stringResource(MR.strings.action_cancel)) } },
        )
    }
}
// KMK <--
