package eu.kanade.tachiyomi.ui.library

// KMK -->
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tachiyomi.i18n.MR
import tachiyomi.i18n.kmk.KMR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
internal fun LocalPicks(state: LibraryScreenModel.State, close: () -> Unit, open: (Long) -> Unit) {
    val picks by produceState<List<Pick>?>(null, state) {
        value = withContext(Dispatchers.Default) {
            LocalRanker.rank(state.displayedCategories.flatMap { state.getItemsForCategory(it) }.map { it.libraryManga }, System.currentTimeMillis())
        }
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(KMR.strings.local_picks)) },
        text = {
            when {
                picks == null -> Text(stringResource(KMR.strings.pick_loading))
                picks.isNullOrEmpty() -> Text(stringResource(KMR.strings.pick_empty))
                else -> LazyColumn {
                    items(picks.orEmpty(), key = { it.item.id }) { pick ->
                        TextButton(onClick = { open(pick.item.id) }) {
                            Column {
                                Text(pick.item.manga.title)
                                Text(stringResource(KMR.strings.pick_reason, pick.reasons.joinToString(", ")))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text(stringResource(MR.strings.action_cancel)) } },
    )
}
// KMK <--
