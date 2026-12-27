package eu.kanade.tachiyomi.profile

// KMK -->
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.App
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import tachiyomi.i18n.MR
import tachiyomi.i18n.kmk.KMR
import tachiyomi.presentation.core.i18n.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProfileTitleTransferSheet(
    mangaIds: List<Long>,
    onDismiss: () -> Unit,
    onComplete: (TitleTransferResult) -> Unit,
) {
    val app = LocalContext.current.applicationContext as App
    val state by ProfileRuntime.registry.state.collectAsState()
    val sourceName = state.profiles.first { it.id == ProfileRuntime.id }.name
    val scope = rememberCoroutineScope()
    var pendingPin by remember { mutableStateOf<Profile?>(null) }
    var pin by remember { mutableStateOf("") }
    var plan by remember { mutableStateOf<TitleTransferPlan?>(null) }
    var busy by remember { mutableStateOf(false) }
    var executing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<TitleTransferResult?>(null) }
    var error by remember { mutableStateOf<TransferProblem?>(null) }
    val choices = remember { mutableStateMapOf<Long, DuplicateTransferChoice>() }

    fun prepare(profile: Profile, enteredPin: String) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                plan = ProfileTitleTransfer.prepare(app, mangaIds, profile.id, enteredPin)
                choices.clear()
                pendingPin = null
                pin = ""
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = (e as? TransferException)?.problem ?: TransferProblem.Failed
                if (error != TransferProblem.Pin) {
                    pendingPin = null
                    pin = ""
                }
            } finally {
                busy = false
            }
        }
    }

    BackHandler(enabled = busy) {}
    ModalBottomSheet(onDismissRequest = { if (!busy) onDismiss() }) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val transferResult = result
            val review = plan
            if (transferResult != null) {
                Text(
                    stringResource(
                        KMR.strings.profile_transfer_result,
                        transferResult.moved,
                        transferResult.skipped,
                        transferResult.failures.size,
                    ),
                    style = MaterialTheme.typography.titleLarge,
                )
                transferResult.failures.forEach { failure ->
                    Text(failure.title.name, style = MaterialTheme.typography.titleSmall)
                    Text(problemMessage(failure.problem), color = MaterialTheme.colorScheme.error)
                }
                if (transferResult.skipped > 0 || transferResult.failures.isNotEmpty()) {
                    Text(stringResource(KMR.strings.profile_transfer_kept))
                }
                Button(onClick = { onComplete(transferResult) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(MR.strings.action_ok))
                }
            } else if (busy) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(Modifier.size(24.dp))
                    Text(
                        stringResource(if (executing) KMR.strings.profile_transfer_working else KMR.strings.profile_transfer_preparing),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            } else if (review == null) {
                Text(stringResource(KMR.strings.profile_transfer_picker, mangaIds.size), style = MaterialTheme.typography.headlineSmall)
                val destinations = state.profiles.filterNot { it.id == ProfileRuntime.id }
                if (destinations.isEmpty()) Text(stringResource(KMR.strings.profile_transfer_no_destination))
                destinations.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { profile ->
                            TransferDestination(
                                profile,
                                Modifier.weight(1f),
                                onClick = {
                                    if (profile.pin != null) {
                                        pendingPin = profile
                                        pin = ""
                                        error = null
                                    } else {
                                        prepare(profile, "")
                                    }
                                },
                            )
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            } else {
                Text(stringResource(KMR.strings.profile_transfer_review), style = MaterialTheme.typography.headlineSmall)
                Text("$sourceName → ${review.destination.name}", style = MaterialTheme.typography.titleMedium)
                Text(stringResource(KMR.strings.profile_transfer_titles, review.titles.size), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(KMR.strings.profile_transfer_summary), style = MaterialTheme.typography.bodyMedium)
                val duplicates = review.titles.filter { it.duplicate }
                if (duplicates.isNotEmpty()) {
                    HorizontalDivider()
                    Text(stringResource(KMR.strings.profile_transfer_duplicates, duplicates.size), style = MaterialTheme.typography.titleMedium)
                    duplicates.forEach { title ->
                        Text(title.name, style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(KMR.strings.profile_transfer_duplicate, review.destination.name),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = choices[title.id] == DuplicateTransferChoice.Merge,
                                onClick = { choices[title.id] = DuplicateTransferChoice.Merge },
                                label = { Text(stringResource(KMR.strings.profile_transfer_merge)) },
                            )
                            FilterChip(
                                selected = choices[title.id] == DuplicateTransferChoice.Skip,
                                onClick = { choices[title.id] = DuplicateTransferChoice.Skip },
                                label = { Text(stringResource(KMR.strings.profile_transfer_skip)) },
                            )
                        }
                    }
                }
                Text(stringResource(KMR.strings.profile_transfer_safe), style = MaterialTheme.typography.bodySmall)
                val count = review.titles.size - choices.values.count { it == DuplicateTransferChoice.Skip }
                Button(
                    enabled = duplicates.all { it.id in choices } && count > 0,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        busy = true
                        executing = true
                        error = null
                        val confirmedChoices = choices.toMap()
                        scope.launch {
                            try {
                                result = ProfileTitleTransfer.execute(app, review, confirmedChoices)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                error = (e as? TransferException)?.problem ?: TransferProblem.Failed
                                plan = null
                            } finally {
                                executing = false
                                busy = false
                            }
                        }
                    },
                ) {
                    Text(stringResource(KMR.strings.profile_transfer_confirm, count))
                }
            }
            if (pendingPin == null) {
                error?.let { Text(problemMessage(it), color = MaterialTheme.colorScheme.error) }
            }
        }
    }

    pendingPin?.let { profile ->
        AlertDialog(
            onDismissRequest = { if (!busy) pendingPin = null },
            title = { Text(stringResource(KMR.strings.profile_unlock_title, profile.name)) },
            text = {
                Column {
                    PinInput(pin, {
                        pin = it
                        error = null
                    }, error == TransferProblem.Pin)
                    if (error == TransferProblem.Pin) Text(stringResource(KMR.strings.profile_wrong_pin), color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(enabled = !busy && pin.length >= 4, onClick = { prepare(profile, pin) }) {
                    Text(stringResource(KMR.strings.profile_unlock))
                }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = {
                    pendingPin = null
                    pin = ""
                    error = null
                }) {
                    Text(stringResource(MR.strings.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun TransferDestination(profile: Profile, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier.clickable(role = Role.Button, onClick = onClick).padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier.matchParentSize().background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(profile.name.substring(0, profile.name.offsetByCodePoints(0, 1)).uppercase(), style = MaterialTheme.typography.headlineSmall)
            }
            if (profile.pin != null) {
                Box(
                    Modifier.align(Alignment.BottomEnd).size(20.dp).background(MaterialTheme.colorScheme.primary, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Default.Lock,
                        stringResource(KMR.strings.profile_locked),
                        Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        }
        Text(profile.name, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun problemMessage(problem: TransferProblem): String = stringResource(
    when (problem) {
        TransferProblem.Pin -> KMR.strings.profile_wrong_pin
        TransferProblem.Busy -> KMR.strings.profile_transfer_busy
        TransferProblem.Changed -> KMR.strings.profile_transfer_changed
        TransferProblem.Unsupported -> KMR.strings.profile_transfer_unsupported
        TransferProblem.Storage -> KMR.strings.profile_transfer_storage
        TransferProblem.Failed -> KMR.strings.profile_transfer_failed
    },
)
// KMK <--
