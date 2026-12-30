// KMK -->
package eu.kanade.tachiyomi.profile

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import eu.kanade.presentation.more.settings.widget.SwitchPreferenceWidget
import eu.kanade.tachiyomi.App
import eu.kanade.tachiyomi.data.BackupRestoreStatus
import eu.kanade.tachiyomi.data.LibraryUpdateStatus
import eu.kanade.tachiyomi.data.SyncStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tachiyomi.i18n.MR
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
    val profiles by ProfileRuntime.registry.state.collectAsState()
    var visible by rememberSaveable { mutableStateOf(false) }
    val ask = profiles.askOnLaunch
    val name = profiles.profiles.first { it.id == profiles.active }.name
    val label = stringResource(KMR.strings.reader_switch)
    if (expanded) {
        Surface(
            onClick = { visible = true },
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, end = 16.dp),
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
    val registry = ProfileRuntime.registry
    val profiles by registry.state.collectAsState()
    val activity = LocalActivity.current as? ComponentActivity ?: return
    var busy by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<ProfileDialog?>(null) }
    var menuId by remember { mutableStateOf<String?>(null) }
    val waitMessage = stringResource(KMR.strings.reader_wait)
    val failureMessage = stringResource(KMR.strings.profile_operation_failed)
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
        error = null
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

    fun manage(operation: ProfileDialog, value: String) {
        if (busy) return
        dialog = null
        busy = true
        error = null
        activity.lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    check(!ProfileRuntime.locked)
                    when (operation) {
                        is ProfileDialog.Name -> {
                            if (operation.profile == null) {
                                registry.create(value)
                            } else {
                                registry.update(operation.profile.id) { it.copy(name = value.trim()) }
                            }
                        }
                        is ProfileDialog.Pin -> {
                            check(operation.profile.id == ProfileRuntime.id)
                            val pin = value.takeIf { it.isNotEmpty() }?.let { ProfilePin.create(it) }
                            registry.update(operation.profile.id) { it.copy(pin = pin) }
                        }
                        is ProfileDialog.Delete -> {
                            val profile = registry.read().profiles.first { it.id == operation.profile.id }
                            check(profile.pin == null || ProfilePin.matches(value, profile.pin))
                            registry.delete(profile.id) { (activity.application as App).deleteProfileData(profile.id) }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = failureMessage
            } finally {
                busy = false
            }
        }
    }

    val content: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(if (launch) KMR.strings.reader_who else KMR.strings.profiles_title),
                style = MaterialTheme.typography.headlineSmall,
            )
            // Null represents the add tile; incomplete rows keep the same column width.
            profileGridRows(profiles.profiles).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    row.forEach { profile ->
                        if (profile == null) {
                            AddProfileTile(
                                modifier = Modifier.weight(1f),
                                enabled = !busy,
                                onClick = { dialog = ProfileDialog.Name(null) },
                            )
                        } else {
                            ProfileTile(
                                modifier = Modifier.weight(1f),
                                profile = profile,
                                active = profile.id == profiles.active,
                                enabled = !busy,
                                menuExpanded = menuId == profile.id,
                                onClick = { select(profile.id) },
                                onManage = { menuId = profile.id },
                                onCloseMenu = { menuId = null },
                                onAction = { action ->
                                    menuId = null
                                    dialog = when (action) {
                                        ProfileManagementAction.Rename -> ProfileDialog.Name(profile)
                                        ProfileManagementAction.ChangePin -> ProfileDialog.Pin(profile)
                                        ProfileManagementAction.Delete -> ProfileDialog.Delete(profile)
                                    }
                                },
                            )
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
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

    dialog?.let { operation ->
        ProfileOperationDialog(
            currentDialog = operation,
            onDismiss = { dialog = null },
            onConfirm = { manage(operation, it) },
        )
    }
}

internal fun profileGridRows(profiles: List<Profile>): List<List<Profile?>> = (profiles + listOf(null)).chunked(2)

internal enum class ProfileManagementAction {
    Rename,
    ChangePin,
    Delete,
}

internal fun profileManagementActions(profile: Profile, active: Boolean): List<ProfileManagementAction> = buildList {
    add(ProfileManagementAction.Rename)
    if (active) {
        add(ProfileManagementAction.ChangePin)
    } else if (!profile.isOriginal) {
        add(ProfileManagementAction.Delete)
    }
}

@Composable
private fun ProfileTile(
    modifier: Modifier,
    profile: Profile,
    active: Boolean,
    enabled: Boolean,
    menuExpanded: Boolean,
    onClick: () -> Unit,
    onManage: () -> Unit,
    onCloseMenu: () -> Unit,
    onAction: (ProfileManagementAction) -> Unit,
) {
    val manageLabel = stringResource(KMR.strings.profile_manage)
    val lockedLabel = stringResource(KMR.strings.profile_locked)
    val colors = MaterialTheme.colorScheme
    Box(modifier) {
        Column(
            modifier = Modifier.fillMaxWidth()
                .combinedClickable(
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                    onLongClickLabel = manageLabel,
                    onLongClick = onManage,
                )
                .semantics {
                    selected = active
                    if (profile.pin != null) stateDescription = lockedLabel
                }
                .padding(vertical = 8.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier.size(56.dp).clearAndSetSemantics {},
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier.matchParentSize()
                        .background(if (active) colors.secondaryContainer else colors.surfaceVariant, CircleShape)
                        .then(if (active) Modifier.border(2.dp, colors.primary, CircleShape) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = profile.name.substring(0, profile.name.offsetByCodePoints(0, 1)).uppercase(),
                        color = if (active) colors.primary else colors.onSurfaceVariant,
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 1,
                    )
                }
                if (active) {
                    Box(
                        Modifier.align(Alignment.BottomEnd).size(20.dp).background(colors.primary, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Default.Check, null, Modifier.size(14.dp), tint = colors.onPrimary)
                    }
                }
                if (profile.pin != null) {
                    Box(
                        Modifier.align(Alignment.TopEnd).size(18.dp).background(colors.surfaceContainerHighest, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Default.Lock, null, Modifier.size(12.dp), tint = colors.onSurfaceVariant)
                    }
                }
            }
            Text(
                text = profile.name,
                style = MaterialTheme.typography.labelLarge,
                color = if (active) colors.primary else colors.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        DropdownMenu(expanded = menuExpanded, onDismissRequest = onCloseMenu) {
            profileManagementActions(profile, active).forEach { action ->
                DropdownMenuItem(
                    text = {
                        Text(
                            when (action) {
                                ProfileManagementAction.Rename -> stringResource(KMR.strings.profile_rename)
                                ProfileManagementAction.ChangePin -> stringResource(KMR.strings.profile_set_pin)
                                ProfileManagementAction.Delete -> stringResource(MR.strings.action_delete)
                            },
                        )
                    },
                    onClick = { onAction(action) },
                )
            }
        }
    }
}

@Composable
private fun AddProfileTile(modifier: Modifier, enabled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val addLabel = stringResource(KMR.strings.profile_add)
    Column(
        modifier = modifier
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = addLabel }
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier.size(56.dp).border(1.dp, colors.outline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.Add, null, tint = colors.onSurface)
        }
        Text(
            text = stringResource(KMR.strings.profile_add_short),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}
// KMK <--
