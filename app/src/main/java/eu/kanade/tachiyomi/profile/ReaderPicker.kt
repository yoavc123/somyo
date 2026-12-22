// KMK -->
package eu.kanade.tachiyomi.profile

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import eu.kanade.presentation.more.settings.widget.SwitchPreferenceWidget
import eu.kanade.tachiyomi.data.BackupRestoreStatus
import eu.kanade.tachiyomi.data.LibraryUpdateStatus
import eu.kanade.tachiyomi.data.SyncStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import tachiyomi.i18n.kmk.KMR
import tachiyomi.presentation.core.i18n.stringResource
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

@Composable
private fun Avatar(name: String, small: Boolean = false) {
    Box(
        modifier = Modifier.size(if (small) 20.dp else 36.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = name.substring(0, name.offsetByCodePoints(0, 1)).uppercase(),
            style = if (small) MaterialTheme.typography.labelSmall else MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
fun ProfileButton(expanded: Boolean = false) {
    val profiles = remember { ProfileRuntime.registry.read() }
    var visible by rememberSaveable { mutableStateOf(false) }
    var ask by remember { mutableStateOf(profiles.askOnLaunch) }
    val name = profiles.profiles.first { it.id == profiles.active }.name
    val label = stringResource(KMR.strings.reader_switch)
    if (expanded) {
        Surface(
            onClick = { visible = true },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.secondaryContainer,
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Avatar(name)
                Column {
                    Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(label, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        SwitchPreferenceWidget(
            title = stringResource(KMR.strings.reader_ask),
            subtitle = stringResource(if (ask) KMR.strings.reader_ask_on else KMR.strings.reader_ask_off),
            checked = ask,
            onCheckedChanged = {
                ProfileRuntime.registry.setAskOnLaunch(it)
                ask = it
            },
        )
    } else {
        IconButton(
            onClick = { visible = true },
            modifier = Modifier.semantics { contentDescription = "$label, $name" },
        ) {
            Avatar(name, small = true)
        }
    }
    if (visible) ReaderPicker(onDismiss = { visible = false })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderPicker(onDismiss: () -> Unit, launch: Boolean = false) {
    val profiles = remember { ProfileRuntime.registry.read() }
    val activity = LocalActivity.current as? ComponentActivity ?: return
    var busy by remember { mutableStateOf(false) }
    val waitMessage = stringResource(KMR.strings.reader_wait)
    val failureMessage = stringResource(KMR.strings.reader_failed)
    var error by remember { mutableStateOf<String?>(null) }

    fun select(id: String) {
        if (busy) return
        if (id == profiles.active) {
            onDismiss()
            return
        }
        if (
            Injekt.get<BackupRestoreStatus>().runningNow ||
            Injekt.get<SyncStatus>().runningNow ||
            Injekt.get<LibraryUpdateStatus>().runningNow
        ) {
            error = waitMessage
            return
        }
        busy = true
        activity.lifecycleScope.launch {
            try {
                ProfileRuntime.switch(activity, id)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = failureMessage
                busy = false
            }
        }
    }

    val content: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(if (launch) KMR.strings.reader_who else KMR.strings.reader_switch),
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(stringResource(KMR.strings.reader_restart))
            profiles.profiles.forEach { profile ->
                Row(
                    modifier = Modifier.fillMaxWidth().clickable(enabled = !busy) { select(profile.id) }.padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Avatar(profile.name)
                    Text(profile.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    if (profile.id == profiles.active) Text(stringResource(KMR.strings.reader_active))
                }
            }
            TextButton(
                enabled = !busy,
                onClick = {
                    onDismiss()
                    activity.startActivity(Intent(activity, ProfilesActivity::class.java))
                },
            ) {
                Text(stringResource(KMR.strings.profiles_title))
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
    if (launch) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Box(Modifier.systemBarsPadding(), contentAlignment = Alignment.Center) { content() }
        }
    } else {
        ModalBottomSheet(onDismissRequest = { if (!busy) onDismiss() }) { content() }
    }
}
// KMK <--
