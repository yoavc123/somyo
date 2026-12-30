package eu.kanade.presentation.manga

// KMK -->
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import eu.kanade.domain.manga.interactor.UpdateManga
import eu.kanade.tachiyomi.data.library.PersonalFields
import eu.kanade.tachiyomi.data.library.dropped
import eu.kanade.tachiyomi.data.library.setDrop
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaUpdate
import tachiyomi.i18n.MR
import tachiyomi.i18n.kmk.KMR
import tachiyomi.presentation.core.i18n.stringResource
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

@Composable
internal fun PersonalFieldEditor(manga: Manga) {
    var open by rememberSaveable(manga.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var changing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    TextButton(enabled = !changing, onClick = {
        changing = true
        scope.launch {
            error = !setDrop(manga.id, !manga.dropped)
            changing = false
        }
    }) { Text(stringResource(if (manga.dropped) KMR.strings.smart_resume else KMR.strings.smart_drop)) }
    if (error) Text(stringResource(KMR.strings.personal_error))
    TextButton(onClick = { open = true }) { Text(stringResource(KMR.strings.personal_fields)) }
    if (!open) return
    val original = remember(manga.id) { manga.memo[PersonalFields.KEY] as? JsonObject }
    var input by rememberSaveable(manga.id) {
        mutableStateOf(original.orEmpty().entries.joinToString("\n") { "${it.key}=${(it.value as? JsonPrimitive)?.content.orEmpty()}" })
    }
    val parsed = remember(input) { runCatching { PersonalFields.parse(input) }.getOrNull() }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!busy) open = false },
        title = { Text(stringResource(KMR.strings.personal_fields)) },
        text = {
            Column {
                Text(stringResource(KMR.strings.personal_help))
                OutlinedTextField(input, { input = it }, enabled = !busy, minLines = 3, maxLines = 6, isError = parsed == null)
                if (parsed == null) Text(stringResource(KMR.strings.personal_invalid))
                if (failed) Text(stringResource(KMR.strings.personal_error))
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && parsed != null, onClick = {
                val fields = parsed ?: return@TextButton
                busy = true
                scope.launch {
                    val current = Injekt.get<GetManga>().await(manga.id)?.memo
                    failed = current == null || current[PersonalFields.KEY] != original || !Injekt.get<UpdateManga>().await(
                        MangaUpdate(manga.id, memo = JsonObject((current - PersonalFields.KEY) + if (fields.isEmpty()) emptyMap() else mapOf(PersonalFields.KEY to fields))),
                    )
                    busy = false
                    open = failed
                }
            }) { Text(stringResource(MR.strings.action_save)) }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = { open = false }) { Text(stringResource(MR.strings.action_cancel)) }
        },
    )
}
// KMK <--
