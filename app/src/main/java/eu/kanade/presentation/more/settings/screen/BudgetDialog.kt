package eu.kanade.presentation.more.settings.screen

// KMK -->
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.data.download.MIB
import eu.kanade.tachiyomi.data.download.StorageBudget
import eu.kanade.tachiyomi.data.download.StoredChapter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.download.service.DownloadPreferences
import tachiyomi.i18n.MR
import tachiyomi.i18n.kmk.KMR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState

@Composable
internal fun BudgetDialog(prefs: DownloadPreferences, categories: List<Category>, close: () -> Unit) {
    var scan by remember { mutableStateOf<StorageBudget.Scan?>(null) }
    var error by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var scope by remember { mutableStateOf<Pair<String, String>?>(null) }
    var amount by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<List<StoredChapter>?>(null) }
    var approved by remember { mutableStateOf<List<StoredChapter>?>(null) }
    var removed by remember { mutableStateOf<Int?>(null) }
    val largest by prefs.largestFirst.collectAsState()
    val limits by prefs.storageLimits.collectAsState()
    LaunchedEffect(limits, approved) {
        try {
            val budget = StorageBudget()
            val batch = approved
            if (batch != null) {
                removed = withContext(Dispatchers.IO) { budget.remove(batch) }
                approved = null
            } else {
                scan = withContext(Dispatchers.IO) { budget.scan() }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            error = true
        }
    }
    val data = scan
    val selected = scope
    val batch = preview
    val profile = stringResource(KMR.strings.budget_profile)
    val back = {
        if (scope != null || preview != null) {
            scope = null
            preview = null
        } else {
            close()
        }
    }
    AlertDialog(
        onDismissRequest = back,
        title = { Text(selected?.second ?: stringResource(KMR.strings.storage_budget)) },
        text = {
            Column {
                when {
                    error -> Text(stringResource(KMR.strings.budget_error))
                    data == null -> CircularProgressIndicator()
                    selected != null -> {
                        Text(stringResource(KMR.strings.budget_help))
                        OutlinedTextField(amount, { amount = it }, singleLine = true, label = { Text("MiB") })
                    }
                    batch != null -> {
                        Text(stringResource(KMR.strings.budget_confirm, batch.size))
                        LazyColumn(Modifier.heightIn(max = 280.dp)) {
                            items(batch) { Text(it.item.manga.title + " · " + it.chapter.name) }
                        }
                    }
                    else -> {
                        val scopes = remember(data, categories, profile) {
                            listOf("all" to profile) +
                                categories.filterNot { it.hidden }.map { "category${it.id}" to "# " + it.name } +
                                data.titles.map { "title${it.id}" to it.manga.title }
                        }
                        removed?.let { Text(stringResource(KMR.strings.budget_removed, it)) }
                        Text(stringResource(KMR.strings.budget_summary))
                        OutlinedTextField(search, { search = it }, singleLine = true, label = {
                            Text(stringResource(KMR.strings.budget_search))
                        })
                        TextButton(onClick = { prefs.largestFirst.set(!largest) }) {
                            Text(stringResource(if (largest) KMR.strings.budget_largest else KMR.strings.budget_oldest))
                        }
                        LazyColumn(Modifier.heightIn(max = 260.dp)) {
                            items(scopes.filter { it.second.contains(search, true) }) { pair ->
                                val key = pair.first
                                val limit = data.plan.limits[key]
                                val value = when (limit) {
                                    -1L -> "-1"
                                    null -> "0"
                                    else -> (limit / MIB).toString()
                                }
                                val used = data.plan.usage.getOrDefault(key, 0L)
                                TextButton(onClick = {
                                    scope = pair
                                    amount = value
                                }) {
                                    Text("${pair.second} · ${(used + MIB - 1) / MIB} / $value MiB")
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (!error && data != null) {
                when {
                    selected != null -> TextButton(
                        enabled = amount.toLongOrNull() in -1L..10_000_000L,
                        onClick = {
                            val key = selected.first
                            val updated = limits.filterNot { it.startsWith("$key:") }.toMutableSet()
                            if (amount.toLong() != 0L) updated.add("$key:${amount.toLong()}")
                            if (updated != limits) {
                                scan = null
                                prefs.storageLimits.set(updated)
                            }
                            scope = null
                        },
                    ) { Text(stringResource(MR.strings.action_save)) }
                    batch != null -> TextButton(enabled = batch.isNotEmpty(), onClick = {
                        scan = null
                        approved = batch
                        preview = null
                    }) { Text(stringResource(KMR.strings.budget_delete)) }
                    else -> TextButton(onClick = {
                        preview = data.plan.select(largest).map { data.files.getValue(it.id) }
                    }) { Text(stringResource(KMR.strings.budget_preview)) }
                }
            }
        },
        dismissButton = { TextButton(onClick = back) { Text(stringResource(MR.strings.action_cancel)) } },
    )
}
// KMK <--
