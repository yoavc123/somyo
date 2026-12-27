// KMK -->
package eu.kanade.presentation.library.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.library.Condition
import eu.kanade.tachiyomi.ui.library.LibraryItem
import eu.kanade.tachiyomi.ui.library.SecondaryGroup
import eu.kanade.tachiyomi.ui.library.Subcategories
import eu.kanade.tachiyomi.ui.library.Subcategory
import eu.kanade.tachiyomi.util.system.LocaleHelper
import tachiyomi.i18n.MR
import tachiyomi.i18n.kmk.KMR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
internal fun SubcategoryBar(
    data: Subcategories,
    titles: List<LibraryItem>,
    save: (Subcategories) -> Unit,
) {
    if (data.grouping != SecondaryGroup.Subcategories) {
        AutomaticGroups(data, titles, save)
        return
    }
    var editing by remember { mutableStateOf<Subcategory?>(null) }
    val scroll = rememberLazyListState()
    LaunchedEffect(data.selected) {
        scroll.scrollToItem(data.entries.indexOfFirst { it.name == data.selected } + 1)
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        LazyRow(
            modifier = Modifier.weight(1f).padding(start = 8.dp),
            state = scroll,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item {
                FilterChip(
                    selected = data.current == null,
                    onClick = { save(data.copy(selected = null)) },
                    label = { Text(stringResource(KMR.strings.sub_all) + " " + titles.size) },
                )
            }
            items(data.entries, key = { it.name }) { child ->
                val selected = child == data.current
                val count = remember(child, titles) { titles.count(child::visible) }
                FilterChip(
                    selected = selected,
                    onClick = {
                        if (selected) editing = child else save(data.copy(selected = child.name))
                    },
                    label = {
                        val suffix = if (selected) " ▾" else ""
                        Text(child.name + " " + count + suffix)
                    },
                )
            }
        }
        IconButton(onClick = { editing = Subcategory(smart = true) }) {
            Icon(Icons.Default.Add, stringResource(KMR.strings.sub_new))
        }
    }
    editing?.let { original ->
        SubcategorySheet(
            original = original,
            titles = titles,
            data = data,
            dismiss = { editing = null },
            save = {
                save(it)
                editing = null
            },
        )
    }
}

@Composable
private fun Choice(label: String, selected: Boolean, choose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = choose).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioButton(selected, onClick = null)
        Text(label)
    }
}

private data class GroupChip(val key: String, val label: String, val count: Int)

@Composable
private fun AutomaticGroups(data: Subcategories, titles: List<LibraryItem>, save: (Subcategories) -> Unit) {
    val context = LocalContext.current
    val unknown = stringResource(MR.strings.unknown)
    val chips = remember(titles, data.grouping, context, unknown) {
        titles.groupBy(data.grouping::key).map { (key, items) ->
            val first = items.first()
            val label = when (data.grouping) {
                SecondaryGroup.Status -> first.subStatus
                SecondaryGroup.Source -> first.subSource + first.subLanguage.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                SecondaryGroup.Language -> if (key.isEmpty()) unknown else LocaleHelper.getSourceDisplayName(key, context)
                else -> key
            }
            GroupChip(key, label.ifBlank { unknown }, items.size)
        }.sortedBy { it.label.lowercase() }
    }
    val scroll = rememberLazyListState()
    LaunchedEffect(data.groupKey, chips) {
        scroll.scrollToItem(chips.indexOfFirst { it.key == data.groupKey } + 1)
    }
    LazyRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        state = scroll,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item {
            FilterChip(
                selected = data.groupKey == null,
                onClick = { save(data.copy(groupKey = null)) },
                label = { Text(stringResource(KMR.strings.sub_all) + " " + titles.size) },
            )
        }
        items(chips, key = { it.key }) { chip ->
            FilterChip(
                selected = chip.key == data.groupKey,
                onClick = { save(data.copy(groupKey = chip.key)) },
                label = { Text("${chip.label} ${chip.count}") },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SubcategorySheet(
    original: Subcategory,
    titles: List<LibraryItem>,
    data: Subcategories,
    dismiss: () -> Unit,
    save: (Subcategories) -> Unit,
) {
    val creating = original.name.isEmpty()
    var draft by remember { mutableStateOf(original) }
    var tab by remember { mutableIntStateOf(0) }
    var deleting by remember { mutableStateOf(false) }
    val resources = KMR.strings
    val name = draft.name.trim()
    val duplicate = data.entries.any { it != original && it.name.equals(name, ignoreCase = true) }
    val error = when {
        name.isEmpty() -> resources.sub_name_required
        duplicate -> resources.sub_duplicate
        draft.smart && draft.rules.isEmpty() -> resources.sub_rules_required
        else -> null
    }
    val sorts = listOf(
        "parent" to resources.sub_parent,
        "title" to resources.sub_title,
        "unread" to resources.sub_unread,
        "last" to resources.sub_last,
        "updated" to resources.sub_updated,
        "added" to resources.sub_added,
    ) + if (original.sort == "manual") listOf("manual" to resources.sub_manual) else emptyList()
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
    ) {
        Column(Modifier.fillMaxHeight(0.85f).padding(horizontal = 16.dp)) {
            Text(
                stringResource(if (creating) resources.sub_new else resources.sub_edit),
                style = MaterialTheme.typography.titleLarge,
            )
            OutlinedTextField(
                value = draft.name,
                onValueChange = { draft = draft.copy(name = it) },
                label = { Text(stringResource(resources.sub_name)) },
                singleLine = true,
                isError = duplicate,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            PrimaryTabRow(selectedTabIndex = tab) {
                listOf(resources.sub_rules, resources.sub_filter, resources.sub_sort).forEachIndexed { index, label ->
                    val count = when (index) {
                        0 -> draft.rules.size
                        1 -> draft.filters.size
                        else -> 0
                    }
                    Tab(
                        selected = index == tab,
                        onClick = { tab = index },
                        text = { Text(stringResource(label) + if (count > 0) " ($count)" else "") },
                    )
                }
            }
            val list = rememberLazyListState()
            LaunchedEffect(tab) { list.scrollToItem(0) }
            LazyColumn(Modifier.weight(1f), state = list) {
                when {
                    tab == 2 -> {
                        items(sorts) { (id, label) ->
                            Choice(stringResource(label), draft.sort == id) {
                                draft = draft.copy(sort = id, reverse = false)
                            }
                        }
                        item {
                            TextButton(onClick = { draft = draft.copy(reverse = !draft.reverse) }) {
                                Text(stringResource(if (draft.reverse) resources.sub_reverse else resources.sub_forward))
                            }
                        }
                    }
                    tab == 0 && !draft.smart -> item {
                        Text(stringResource(resources.sub_legacy), Modifier.padding(vertical = 12.dp))
                        TextButton(onClick = { draft = draft.copy(smart = true, members = emptySet()) }) {
                            Text(stringResource(resources.sub_convert))
                        }
                    }
                    else -> {
                        val rules = tab == 0
                        val conditions = if (rules) draft.rules else draft.filters
                        fun update(next: Map<Condition, Boolean>) {
                            draft = if (rules) draft.copy(rules = next) else draft.copy(filters = next)
                        }
                        item {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    stringResource(if (rules) resources.sub_match else resources.sub_filter_matches),
                                    Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                TextButton(onClick = { update(emptyMap()) }) { Text(stringResource(resources.sub_clear)) }
                            }
                            if (rules) {
                                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                                    listOf(resources.sub_every, resources.sub_any).forEachIndexed { index, label ->
                                        SegmentedButton(
                                            selected = draft.any == (index == 1),
                                            onClick = { draft = draft.copy(any = index == 1) },
                                            shape = SegmentedButtonDefaults.itemShape(index, 2),
                                        ) { Text(stringResource(label)) }
                                    }
                                }
                            }
                        }
                        items(Condition.entries) { condition ->
                            ConditionRow(condition, conditions[condition]) { value ->
                                update(if (value == null) conditions - condition else conditions + (condition to value))
                            }
                        }
                    }
                }
                if (!creating && tab == 0) {
                    item {
                        TextButton(onClick = {
                            if (deleting) {
                                save(data.copy(entries = data.entries - original, selected = data.selected?.takeUnless { it == original.name }))
                            } else {
                                deleting = true
                            }
                        }) {
                            Text(
                                stringResource(if (deleting) resources.sub_confirm else resources.sub_delete),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
            HorizontalDivider()
            val sort = sorts.firstOrNull { it.first == draft.sort }?.second ?: resources.sub_parent
            Text(
                stringResource(resources.sub_filter) + " (${draft.filters.size})  ·  " +
                    stringResource(sort) + if (draft.reverse) " ↓" else " ↑",
                Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (error != null) {
                    Text(
                        stringResource(error),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    val count = remember(draft, titles) { titles.count(draft::visible) }
                    Text(stringResource(resources.sub_count, count, titles.size), Modifier.weight(1f))
                }
                TextButton(onClick = dismiss) { Text(stringResource(resources.sub_cancel)) }
                Button(
                    enabled = error == null,
                    onClick = {
                        val updated = draft.copy(name = name)
                        val entries = if (creating) {
                            data.entries + updated
                        } else {
                            data.entries.map {
                                if (it == original) updated else it
                            }
                        }
                        save(data.copy(entries = entries, selected = name))
                    },
                ) { Text(stringResource(if (creating) resources.sub_create else resources.sub_save)) }
            }
        }
    }
}

@Composable
private fun ConditionRow(condition: Condition, value: Boolean?, onChange: (Boolean?) -> Unit) {
    val label = stringResource(condition.label)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (condition == Condition.Bookmarked) {
            Icon(Icons.Default.Bookmark, null, Modifier.size(18.dp))
        } else {
            val icon = when (condition) {
                Condition.Unread -> R.drawable.ic_book_24dp
                Condition.Downloaded -> R.drawable.ic_download_chapter_24dp
                Condition.Started -> R.drawable.ic_play_arrow_24dp
                Condition.Completed -> R.drawable.ic_done_24dp
                else -> R.drawable.ic_progress_clock_24dp
            }
            Icon(painterResource(icon), null, Modifier.size(18.dp))
        }
        Text(label, Modifier.weight(1f).padding(horizontal = 6.dp), style = MaterialTheme.typography.bodySmall)
        listOf(true, false).forEach { include ->
            FilterChip(
                selected = value == include,
                colors = if (include) {
                    FilterChipDefaults.filterChipColors()
                } else {
                    FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.errorContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onErrorContainer,
                    )
                },
                onClick = { onChange(include) },
                label = {
                    Text(
                        stringResource(if (include) KMR.strings.sub_include else KMR.strings.sub_exclude),
                        style = MaterialTheme.typography.labelSmall,
                    )
                },
                modifier = Modifier.padding(end = 4.dp),
            )
        }
        if (value != null) {
            IconButton(onClick = { onChange(null) }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Close, stringResource(KMR.strings.sub_remove, label), Modifier.size(16.dp))
            }
        } else {
            androidx.compose.foundation.layout.Spacer(Modifier.size(32.dp))
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}
// KMK <--
