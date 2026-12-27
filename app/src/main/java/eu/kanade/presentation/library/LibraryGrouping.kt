// KMK -->
package eu.kanade.presentation.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.category.visualName
import eu.kanade.presentation.library.components.SubcategorySheet
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.library.LibraryScreenModel
import eu.kanade.tachiyomi.ui.library.SecondaryGroup
import eu.kanade.tachiyomi.ui.library.Subcategories
import eu.kanade.tachiyomi.ui.library.Subcategory
import eu.kanade.tachiyomi.ui.library.subcategoryKey
import tachiyomi.domain.library.model.LibraryGroup
import tachiyomi.i18n.MR
import tachiyomi.i18n.kmk.KMR
import tachiyomi.i18n.sy.SYMR
import tachiyomi.presentation.core.i18n.stringResource

private val SecondaryGroup.label
    get() = when (this) {
        SecondaryGroup.Subcategories -> KMR.strings.sub_categories
        SecondaryGroup.Source -> MR.strings.label_sources
        SecondaryGroup.Status -> MR.strings.status
        SecondaryGroup.Genre -> KMR.strings.sub_genre
        SecondaryGroup.Language -> KMR.strings.sub_language
        SecondaryGroup.Author -> KMR.strings.sub_author
        SecondaryGroup.Ungrouped -> SYMR.strings.ungrouped
    }

@Composable
internal fun ColumnScope.LibraryGrouping(
    libraryState: LibraryScreenModel.State,
    save: (String, Subcategories) -> Unit,
    mainOptions: @Composable ColumnScope.() -> Unit,
) {
    var secondary by rememberSaveable { mutableStateOf(true) }
    val category = libraryState.activeCategory
    val type = libraryState.displayedGroup
    GroupHeader(
        stringResource(KMR.strings.sub_library_tabs),
        stringResource(LibraryGroup.groupTypeStringRes(libraryState.groupType)),
        !secondary || category == null,
    ) { secondary = false }
    if (!secondary || category == null) mainOptions()
    if (category == null) return

    val id = subcategoryKey(type, category.id)
    val data = libraryState.subcategoriesFor(category)
    val name = if (type == LibraryGroup.BY_DEFAULT) category.visualName else category.name
    GroupHeader(
        stringResource(KMR.strings.sub_within, name),
        stringResource(data.grouping.label),
        secondary,
    ) { secondary = true }
    if (!secondary) return

    key(id) {
        var editing by remember { mutableStateOf<Subcategory?>(null) }
        SecondaryGroup.entries.forEach { mode ->
            val selected = mode == data.grouping
            val color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            Row(
                Modifier.fillMaxWidth().selectable(selected) { save(id, data.withGrouping(mode)) }
                    .padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (mode == SecondaryGroup.Author) {
                    Icon(Icons.Default.PersonOutline, null, tint = color)
                } else {
                    val icon = when (mode) {
                        SecondaryGroup.Status -> R.drawable.ic_progress_clock_24dp
                        SecondaryGroup.Source -> R.drawable.ic_browse_filled_24dp
                        SecondaryGroup.Ungrouped -> R.drawable.ic_ungroup_24dp
                        SecondaryGroup.Genre -> R.drawable.ic_book_24dp
                        SecondaryGroup.Language -> R.drawable.ic_sub_language
                        else -> R.drawable.ic_label_24dp
                    }
                    Icon(painterResource(icon), null, tint = color)
                }
                Text(
                    stringResource(mode.label),
                    Modifier.weight(1f).padding(start = 18.dp, top = 14.dp, bottom = 14.dp),
                    color = color,
                )
                if (mode == SecondaryGroup.Subcategories) {
                    Box {
                        var menu by remember { mutableStateOf(false) }
                        TextButton(onClick = { menu = true }) { Text(stringResource(KMR.strings.sub_edit_rules)) }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            (data.entries + Subcategory(smart = true)).forEach { child ->
                                DropdownMenuItem(
                                    text = { Text(child.name.ifEmpty { stringResource(KMR.strings.sub_new) }) },
                                    onClick = {
                                        menu = false
                                        editing = child
                                    },
                                )
                            }
                        }
                    }
                }
                if (selected) Icon(Icons.Default.Check, null, tint = color)
            }
        }
        editing?.let { original ->
            SubcategorySheet(
                original = original,
                data = data,
                titles = libraryState.parentItems(category),
                dismiss = { editing = null },
                save = {
                    save(id, it.withGrouping(SecondaryGroup.Subcategories))
                    editing = null
                },
            )
        }
    }
}

@Composable
private fun GroupHeader(label: String, value: String, expanded: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = if (expanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleSmall,
        )
        Text(value, style = MaterialTheme.typography.bodySmall)
        val arrow = if (expanded) R.drawable.ic_keyboard_arrow_up_white_32dp else R.drawable.ic_keyboard_arrow_down_white_32dp
        Icon(painterResource(arrow), null)
    }
    HorizontalDivider()
}
// KMK <--
