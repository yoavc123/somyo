// KMK -->
package eu.kanade.presentation.library.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.ui.library.Condition
import eu.kanade.tachiyomi.ui.library.LibraryItem
import eu.kanade.tachiyomi.ui.library.Subcategories
import eu.kanade.tachiyomi.ui.library.Subcategory
import tachiyomi.i18n.kmk.KMR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
internal fun SectionHeading(section: eu.kanade.tachiyomi.ui.library.LibrarySection, count: Int) {
    val arrow = if (section.collapsed) "▸" else "▾"
    Text(
        "$arrow ${section.label} · $count",
        Modifier.fillMaxWidth().clickable(onClick = section.toggle).padding(12.dp),
        style = MaterialTheme.typography.titleSmall,
    )
}

@Composable
internal fun SubcategoryBar(
    data: Subcategories,
    titles: List<LibraryItem>,
    save: (Subcategories) -> Unit,
) {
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
                        val prefix = if (child.smart) "⚡ " else ""
                        val suffix = if (selected) " ▾" else ""
                        Text(prefix + child.name + " " + count + suffix)
                    },
                )
            }
        }
        IconButton(onClick = { editing = Subcategory() }) {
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SubcategorySheet(
    original: Subcategory,
    titles: List<LibraryItem>,
    data: Subcategories,
    dismiss: () -> Unit,
    save: (Subcategories) -> Unit,
) {
    val creating = original.name.isEmpty()
    var draft by remember { mutableStateOf(original) }
    var tab by remember { mutableIntStateOf(if (creating) 3 else 0) }
    var query by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf(false) }
    val name = draft.name.trim()
    val duplicate = data.entries.any { it != original && it.name.equals(name, ignoreCase = true) }
    val matches = remember(draft, titles) { draft.arrange(titles) }
    val resources = KMR.strings
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(
                if (creating) stringResource(resources.sub_new) else original.name,
                style = MaterialTheme.typography.titleLarge,
            )
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(resources.sub_filter, resources.sub_sort, resources.sub_group, resources.sub_members)
                    .forEachIndexed { index, label ->
                        FilterChip(tab == index, { tab = index }, { Text(stringResource(label)) })
                    }
            }
            val list = rememberLazyListState()
            LaunchedEffect(tab) { list.scrollToItem(0) }
            LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 400.dp), state = list) {
                if (tab == 3) {
                    item {
                        OutlinedTextField(
                            value = draft.name,
                            onValueChange = { draft = draft.copy(name = it) },
                            label = { Text(stringResource(resources.sub_name)) },
                            singleLine = true,
                            isError = duplicate,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (duplicate) Text(stringResource(resources.sub_duplicate))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(!draft.smart, { draft = draft.copy(smart = false) }, {
                                Text(stringResource(resources.sub_manual))
                            })
                            FilterChip(draft.smart, { draft = draft.copy(smart = true) }, {
                                Text(stringResource(resources.sub_smart))
                            })
                        }
                        if (draft.smart) {
                            TextButton(onClick = { draft = draft.copy(any = !draft.any) }) {
                                Text(stringResource(if (draft.any) resources.sub_any else resources.sub_every))
                            }
                        } else {
                            OutlinedTextField(
                                value = query,
                                onValueChange = { query = it },
                                label = { Text(stringResource(resources.sub_search)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    if (!draft.smart) {
                        items(titles.filter { it.libraryManga.manga.title.contains(query, true) }) { title ->
                            val checked = title.id in draft.members
                            Row(
                                Modifier.fillMaxWidth().clickable {
                                    val ids = if (checked) draft.members - title.id else draft.members + title.id
                                    draft = draft.copy(members = ids)
                                }.padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(checked, onCheckedChange = null)
                                Text(title.libraryManga.manga.title, Modifier.padding(start = 12.dp))
                            }
                        }
                    }
                }
                if (tab == 0 || (tab == 3 && draft.smart)) {
                    val conditions = if (tab == 0) draft.filters else draft.rules
                    items(Condition.entries) { condition ->
                        val value = conditions[condition]
                        val label = when (value) {
                            true -> resources.sub_include
                            false -> resources.sub_exclude
                            null -> resources.sub_either
                        }
                        TextButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                val next = when (value) {
                                    null -> conditions + (condition to true)
                                    true -> conditions + (condition to false)
                                    false -> conditions - condition
                                }
                                draft = if (tab == 0) draft.copy(filters = next) else draft.copy(rules = next)
                            },
                        ) {
                            Text(stringResource(condition.label), Modifier.weight(1f))
                            Text(stringResource(label))
                        }
                    }
                }
                if (tab == 1 || tab == 2) {
                    val options = if (tab == 1) {
                        listOf(
                            "parent" to resources.sub_parent,
                            "title" to resources.sub_title,
                            "unread" to resources.sub_unread,
                            "last" to resources.sub_last,
                            "updated" to resources.sub_updated,
                            "added" to resources.sub_added,
                            "manual" to resources.sub_manual,
                        )
                    } else {
                        listOf(
                            "none" to resources.sub_none,
                            "status" to resources.sub_status,
                            "source" to resources.sub_source,
                            "genre" to resources.sub_genre,
                            "language" to resources.sub_language,
                            "author" to resources.sub_author,
                        )
                    }
                    items(options) { (id, label) ->
                        val chosen = if (tab == 1) draft.sort else draft.group
                        Choice(stringResource(label), chosen == id) {
                            draft = if (tab == 1) draft.copy(sort = id, reverse = false) else draft.copy(group = id, collapsed = emptySet())
                        }
                    }
                }
                if (tab == 1 && draft.sort != "manual") {
                    item {
                        TextButton(onClick = { draft = draft.copy(reverse = !draft.reverse) }) {
                            Text(stringResource(if (draft.reverse) resources.sub_reverse else resources.sub_forward))
                        }
                    }
                }
                if (tab == 1 && draft.sort == "manual") {
                    val ordered = draft.copy(group = "none").arrange(titles)
                    items(ordered.size) { index ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(ordered[index].libraryManga.manga.title, Modifier.weight(1f))
                            for (offset in listOf(-1, 1)) {
                                val target = index + offset
                                TextButton(
                                    enabled = target in ordered.indices,
                                    onClick = {
                                        val ids = ordered.map { it.id }.toMutableList()
                                        ids.add(target, ids.removeAt(index))
                                        draft = draft.copy(order = ids + (draft.order - ids.toSet()))
                                    },
                                ) { Text(if (offset < 0) "↑" else "↓") }
                            }
                        }
                    }
                }
                if (tab == 3 && !creating) {
                    item {
                        TextButton(onClick = {
                            if (deleting) save(Subcategories(data.entries - original)) else deleting = true
                        }) {
                            Text(stringResource(if (deleting) resources.sub_confirm else resources.sub_delete))
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${matches.size} / ${titles.size}", Modifier.weight(1f))
                TextButton(onClick = dismiss) { Text(stringResource(resources.sub_cancel)) }
                Button(
                    enabled = name.isNotEmpty() && !duplicate && (!draft.smart || draft.rules.isNotEmpty()),
                    onClick = {
                        val updated = draft.copy(name = name)
                        val children = if (creating) {
                            data.entries + updated
                        } else {
                            data.entries.map {
                                if (it == original) updated else it
                            }
                        }
                        save(Subcategories(children, name))
                    },
                ) { Text(stringResource(resources.sub_save)) }
            }
        }
    }
}
// KMK <--
