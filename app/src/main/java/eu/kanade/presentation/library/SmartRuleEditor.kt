package eu.kanade.presentation.library

// KMK -->
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import eu.kanade.tachiyomi.data.library.Policies
import eu.kanade.tachiyomi.data.library.Progress
import eu.kanade.tachiyomi.data.library.ReadingFacts
import eu.kanade.tachiyomi.data.library.SmartActions
import eu.kanade.tachiyomi.data.library.SmartRules
import eu.kanade.tachiyomi.data.library.SmartSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.i18n.MR
import tachiyomi.i18n.kmk.KMR
import tachiyomi.presentation.core.i18n.stringResource
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

private data class Preview(
    val matches: Map<String, Set<Long>>,
    val original: Map<Long, Set<Long>>,
    val winners: Map<String, Int>,
    val unknown: Int,
    val cleanup: Int,
)

private suspend fun preview(text: String, policy: String, threshold: Int, cleanup: Boolean) = withContext(Dispatchers.IO) {
    val library = Injekt.get<GetLibraryManga>().await().distinctBy { it.id }
    val progress = ReadingFacts().rows().groupBy { it.series }.mapValues { Progress.from(it.value) }
    val snapshot = SmartSnapshot(SmartRules.parse(text), threshold, progress)
    val entries = library.map(snapshot::facts)
    val policies = Policies(policy)
    Preview(
        snapshot.rules.associate { rule -> rule.name to entries.filter { rule.matches(it) }.map { it.item.id }.toSet() },
        library.flatMap { item -> item.categories.map { it to item.id } }.groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() },
        policies.entries.associate { rule ->
            "${rule.line}. " + policy.lines()[rule.line - 1] to entries.count { policies.winner(rule.family, it) == rule }
        },
        entries.count { it.ahead == null },
        if (cleanup) SmartActions().cleanup(policy, threshold, preview = true) else 0,
    )
}

@Composable
internal fun SmartRuleEditor(prefs: LibraryPreferences) {
    var open by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { open = true }) { Text(stringResource(KMR.strings.smart_edit)) }
    if (!open) return
    val original = remember { prefs.smartRules.get() }
    var text by rememberSaveable { mutableStateOf(original.ifBlank { SmartRules.templates }) }
    var threshold by rememberSaveable { mutableStateOf(prefs.smartThreshold.get().toString()) }
    var policy by rememberSaveable { mutableStateOf(prefs.smartPolicies.get()) }
    var cleanup by rememberSaveable { mutableStateOf(prefs.smartCleanup.get()) }
    var categories by remember { mutableStateOf(emptyList<Category>()) }
    LaunchedEffect(Unit) { categories = Injekt.get<GetCategories>().await().filterNot { it.isSystemCategory || it.hidden } }
    val templates = remember { SmartRules.templates.lines() }
    var mappings by remember { mutableStateOf(emptyMap<Long, Int>()) }
    val draft = remember(text, mappings, categories) {
        runCatching {
            SmartRules.mapped(
                text,
                categories.mapNotNull { category ->
                    mappings[category.id]?.let { category.name to it }
                }.toMap(),
            )
        }.getOrDefault("")
    }
    val valid = remember(draft, policy, threshold) {
        threshold.toIntOrNull() in 0..100000 && runCatching {
            Policies(policy)
            SmartRules.parse(draft).isNotEmpty()
        }.getOrDefault(false)
    }
    var requested by remember(draft, policy, threshold, cleanup) { mutableStateOf(false) }
    var result by remember(draft, policy, threshold, cleanup) { mutableStateOf<Preview?>(null) }
    var failed by remember(draft, policy, threshold, cleanup) { mutableStateOf(false) }
    LaunchedEffect(requested, draft, policy, threshold, cleanup) {
        if (requested) {
            try {
                result = preview(draft, policy, threshold.toInt(), cleanup)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                failed = true
                requested = false
            }
        }
    }
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(stringResource(KMR.strings.smart_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(threshold, { threshold = it }, label = { Text(stringResource(KMR.strings.smart_threshold)) }, singleLine = true)
                Text(stringResource(KMR.strings.smart_help))
                Text(stringResource(KMR.strings.personal_rules))
                if ("->" in text) Text(stringResource(KMR.strings.smart_legacy))
                OutlinedTextField(text, { text = it }, minLines = 4, maxLines = 10)
                TextButton(onClick = {
                    val names = text.lines().map { it.substringBefore('=').trim() }
                    text = (text.lines() + templates.filterNot { it.substringBefore('=').trim() in names }).joinToString("\n").trim()
                }) { Text(stringResource(KMR.strings.smart_templates)) }
                if (categories.isNotEmpty()) Text(stringResource(KMR.strings.smart_map))
                categories.forEach { category ->
                    val selected = mappings[category.id]
                    TextButton(onClick = {
                        val next = (selected ?: -1) + 1
                        mappings = if (next == templates.size) mappings - category.id else mappings + (category.id to next)
                    }) { Text(category.name + (selected?.let { " → " + templates[it].substringBefore('=') } ?: "")) }
                }
                Text(stringResource(KMR.strings.smart_policy_help))
                OutlinedTextField(policy, { policy = it }, minLines = 3, maxLines = 8)
                Text(stringResource(KMR.strings.smart_cleanup_enable))
                Checkbox(cleanup, { cleanup = it })
                if (!valid) Text(stringResource(KMR.strings.smart_invalid))
                TextButton(enabled = valid && !requested, onClick = { requested = true }) { Text(stringResource(KMR.strings.smart_preview)) }
                if (requested && result == null) Text(stringResource(KMR.strings.smart_busy))
                if (failed) Text(stringResource(KMR.strings.smart_preview_error))
                result?.let { report ->
                    report.matches.forEach { (name, ids) ->
                        val mapped = categories.find { it.name == name && it.id in mappings }
                        if (mapped == null) {
                            Text(stringResource(KMR.strings.smart_preview_count, name, ids.size))
                        } else {
                            val old = report.original[mapped.id].orEmpty()
                            Text(stringResource(KMR.strings.smart_mapping_count, name, old.intersect(ids).size, (ids - old).size, (old - ids).size))
                        }
                    }
                    Text(stringResource(KMR.strings.smart_unknown_count, report.unknown))
                    report.winners.forEach { (line, count) -> Text(stringResource(KMR.strings.smart_preview_count, line, count)) }
                    if (cleanup) Text(stringResource(KMR.strings.smart_cleanup_preview, report.cleanup))
                }
            }
        },
        confirmButton = {
            TextButton(enabled = valid && result != null, onClick = {
                prefs.smartCleanup.set(false)
                prefs.smartThreshold.set(threshold.toInt())
                prefs.smartRules.set(draft)
                prefs.smartPolicies.set(policy)
                prefs.smartCleanup.set(cleanup)
                open = false
            }) { Text(stringResource(MR.strings.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = { open = false }) { Text(stringResource(MR.strings.action_cancel)) }
        },
    )
}
// KMK <--
