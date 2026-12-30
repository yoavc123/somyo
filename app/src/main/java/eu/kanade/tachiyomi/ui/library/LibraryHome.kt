package eu.kanade.tachiyomi.ui.library

// KMK -->
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.data.library.ReadingFacts
import eu.kanade.tachiyomi.data.library.dropped
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.i18n.MR
import tachiyomi.i18n.kmk.KMR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
internal fun LibraryHome(
    state: LibraryScreenModel.State,
    preferences: LibraryPreferences,
    modifier: Modifier,
    close: () -> Unit,
    open: (Long) -> Unit,
    downloads: () -> Unit,
    stats: () -> Unit,
) {
    var edit by rememberSaveable { mutableStateOf(false) }
    var startup by remember { mutableStateOf(preferences.homeStart.get()) }
    var layout by remember { mutableStateOf(HomeLayout.decode(preferences.homeLayout.get())) }
    fun save(next: List<String>) {
        layout = next
        preferences.homeLayout.set(next.joinToString(","))
    }
    BackHandler { if (edit) edit = false else close() }
    val labels = mapOf(
        "continue" to stringResource(KMR.strings.smart_continue),
        "recent" to stringResource(KMR.strings.home_recent),
        "rules" to stringResource(KMR.strings.home_rules),
        "stats" to stringResource(KMR.strings.home_stats),
        "shortcuts" to stringResource(KMR.strings.home_shortcuts),
    )
    val visible = remember(state) {
        state.displayedCategories.flatMap { state.getItemsForCategory(it) }.distinctBy { it.id }.map { it.libraryManga }
    }
    val snapshot by remember(preferences) { ReadingFacts().observe(preferences) }.collectAsState(initial = null)
    val facts = remember(visible, snapshot) { snapshot?.let { s -> visible.map(s::facts) }.orEmpty() }
    LazyColumn(modifier.padding(horizontal = 16.dp)) {
        item {
            TextButton(onClick = close) { Text(stringResource(KMR.strings.home_back)) }
            TextButton(onClick = { edit = !edit }) {
                Text(stringResource(if (edit) MR.strings.action_save else KMR.strings.home_open))
            }
        }
        if (edit) {
            item {
                Row {
                    Checkbox(startup, {
                        startup = it
                        preferences.homeStart.set(it)
                    })
                    Text(stringResource(KMR.strings.home_start))
                }
            }
            items((layout + HomeLayout.sections).distinct(), key = { it }) { key ->
                val index = layout.indexOf(key)
                Column {
                    Row {
                        Checkbox(index >= 0, { save(if (it) layout + key else layout - key) }, enabled = index < 0 || layout.size > 1)
                        Text(labels.getValue(key))
                    }
                    if (index >= 0) {
                        Row {
                            TextButton(enabled = index > 0, onClick = { save(HomeLayout.move(layout, index, -1)) }) { Text(stringResource(KMR.strings.home_up)) }
                            TextButton(enabled = index < layout.lastIndex, onClick = { save(HomeLayout.move(layout, index, 1)) }) { Text(stringResource(KMR.strings.home_down)) }
                        }
                    }
                }
            }
        } else {
            for (section in layout) {
                item(key = section) {
                    Text(labels.getValue(section), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(vertical = 8.dp))
                }
                when (section) {
                    "continue" -> item {
                        HomeTitles(remember(facts) { facts.filter { it.started && !it.item.manga.dropped && (it.ahead ?: 0L) > 0 }.map { it.item }.sortedByDescending { it.lastRead }.take(6) }, open)
                    }
                    "recent" -> item {
                        HomeTitles(remember(visible) { visible.filter { it.latestUpload > 0 }.sortedByDescending { it.latestUpload }.take(6) }, open)
                    }
                    "stats" -> item {
                        Text(stringResource(KMR.strings.home_numbers, visible.size, visible.sumOf { it.readCount }, visible.sumOf { it.unreadCount }))
                    }
                    "rules" -> {
                        items(snapshot?.rules.orEmpty()) { rule ->
                            HomeTitles(remember(facts, rule) { facts.asSequence().filter { rule.matches(it) }.take(4).map { it.item }.toList() }, open, rule.name)
                        }
                    }
                    "shortcuts" -> item {
                        TextButton(onClick = downloads) { Text(stringResource(MR.strings.label_download_queue)) }
                        TextButton(onClick = stats) { Text(stringResource(MR.strings.label_stats)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeTitles(titles: List<LibraryManga>, open: (Long) -> Unit, label: String? = null) {
    Column {
        if (label != null) Text(label, style = MaterialTheme.typography.titleMedium)
        if (titles.isEmpty()) Text(stringResource(KMR.strings.home_empty))
        titles.forEach { title ->
            TextButton(onClick = { open(title.id) }) { Text(title.manga.title) }
        }
    }
}
// KMK <--
